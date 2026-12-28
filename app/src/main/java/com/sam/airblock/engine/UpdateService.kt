package com.sam.airblock.engine

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.IBinder
import android.util.Log
import com.sam.airblock.R
import com.sam.airblock.data.EventLog
import com.sam.airblock.data.NetMode
import com.sam.airblock.data.SettingsStore
import com.sam.airblock.data.WidgetState
import com.sam.airblock.data.WidgetStateStore
import com.sam.airblock.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min

/**
 * The 15-second update engine. A silent, minimum-importance foreground service
 * whose loop does ZERO work unless every gate passes:
 *   screen on · launcher in foreground, widget in view · no battery saver · widget placed.
 * When gated it just suspends — no timers spinning, no wakelocks, no network.
 *
 * Android 12+ forbids starting an FGS from the background, so [start] can be
 * denied (e.g. from the keep-alive worker). That's fine: [KeepAliveWorker]
 * refreshes the widget inline as a fallback, and any widget tap (temporary
 * background-start exemption) revives this service.
 */
class UpdateService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    private val tickNowRequested = java.util.concurrent.atomic.AtomicBoolean(false)

    private lateinit var gates: Gates
    private lateinit var ticker: Ticker
    private var lastPhase: String? = null
    // Set while gated/hidden so the FIRST tick after the widget becomes
    // visible again fires immediately instead of waiting out the interval
    private var wasInactive = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            wake.update { it + 1 } // counter, not wall time: same-ms bumps must not conflate
        }
    }

    // Wi-Fi <-> mobile-data switches re-evaluate the per-network mode instantly.
    // onCapabilitiesChanged fires constantly (signal changes etc.) — only bump
    // the loop when the actual TRANSPORT flips.
    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        private var lastTransport: String? = null
        private fun transportOf(caps: NetworkCapabilities?): String? = when {
            caps == null -> null
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cell"
            else -> "other"
        }
        private fun maybeBump(transport: String?) {
            if (transport != lastTransport) {
                lastTransport = transport
                wake.update { it + 1 }
            }
        }
        override fun onAvailable(network: Network) = maybeBump("pending")
        override fun onLost(network: Network) = maybeBump(null)
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
            maybeBump(transportOf(caps))
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        gates = Gates(this)
        ticker = Ticker(this)
        startForeground()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT) // unlock — leave idle without waiting
            addAction("android.os.action.POWER_SAVE_MODE_CHANGED")
        })
        getSystemService(ConnectivityManager::class.java)
            .registerDefaultNetworkCallback(netCallback)
        loop = scope.launch { runLoop() }
        Log.d(TAG, "service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_TICK_NOW) {
            tickNowRequested.set(true)
            wake.update { it + 1 }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        unregisterReceiver(screenReceiver)
        getSystemService(ConnectivityManager::class.java)
            .unregisterNetworkCallback(netCallback)
        scope.cancel()
        Log.d(TAG, "service destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ------------------------------------------------------------------ loop

    private suspend fun runLoop() {
        while (true) {
            try {
                runLoopIteration()?.let { return } // null = continue, Unit = stop
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // The loop must survive ANY single failure — a dead loop with a
                // live foreground service would silently freeze the widget.
                Log.e(TAG, "loop iteration failed", e)
                delay(15_000)
            }
        }
    }

    /** One gate-check/tick cycle. Returns non-null to stop the service. */
    private suspend fun runLoopIteration(): Unit? {
        run {
            if (!widgetPlaced()) {
                Log.d(TAG, "no widget placed — stopping")
                stopSelf()
                return Unit
            }
            val forced = tickNowRequested.getAndSet(false)
            // Before the gates: a change while they are read must still wake the loop
            val woken = wake.value
            // Our own screen shows the same data, so it counts as a widget in view
            val seen = if (gates.selfUiVisible()) listOf(true) else Widgets.seen(this)
            when {
                // A tap on the widget PROVES it is visible — refresh right now,
                // bypassing the launcher/battery-saver gates for this one tick.
                forced && gates.screenOn() -> {
                    Log.d(TAG, "tap — forced tick")
                    logPhase("active", "manual refresh (tap)")
                    tickAndWait(SettingsStore.read(this).intervalSec * 1000L, force = true)
                }
                !gates.screenOn() || !gates.unlocked() || gates.powerSave() -> {
                    // Fully idle: wait for SCREEN_ON / USER_PRESENT / power-save
                    // broadcast, no polling at all. Battery saver is the only
                    // gated state the user can actually see — flag it.
                    Log.d(TAG, "gated (screen=${gates.screenOn()} unlocked=${gates.unlocked()} " +
                        "powerSave=${gates.powerSave()}) — idle")
                    when {
                        gates.powerSave() && gates.screenOn() -> {
                            setPausedFlag(WidgetState.PAUSE_BATTERY)
                            logPhase("powersave", "paused — battery saver")
                        }
                        !gates.screenOn() -> logPhase("screenoff", "paused — screen off")
                        else -> logPhase("locked", "paused — locked")
                    }
                    wasInactive = true
                    awaitWake(null)
                }
                seen.toSet() == setOf(false) -> {
                    // Every widget is on Cautley, which says when one comes
                    // into view: nothing to poll until then.
                    logPhase("unseen", "paused — widget not in view")
                    wasInactive = true
                    awaitWake(null, woken)
                }
                !gates.launcherForeground() -> {
                    // Another app is open (Netflix etc.) — cheap local re-check,
                    // no network. There is no broadcast for "launcher returned to
                    // front", so the poll must be tight enough that an overdue
                    // refresh fires near-instantly when the user comes home.
                    Log.d(TAG, "hidden: fg=${gates.foregroundPackage()} — recheck in ${HIDDEN_RECHECK_MS / 1000}s")
                    logPhase("hidden", "paused — ${gates.foregroundPackage() ?: "another app"} in front")
                    wasInactive = true
                    awaitWake(HIDDEN_RECHECK_MS)
                }
                !Widgets.inView(seen, gates.foregroundPackage() == Widgets.CAUTLEY) -> {
                    // Another launcher has a widget too, and won't say when it
                    // comes to the front.
                    logPhase("unseen", "paused — widget not in view")
                    wasInactive = true
                    awaitWake(HIDDEN_RECHECK_MS)
                }
                else -> {
                    // Per-network refresh mode + system Data Saver — one
                    // shared decision (Gates.effectiveMode) with the verdict
                    // always visible in logcat + activity log.
                    val s = SettingsStore.read(this)
                    val (mode, why) = gates.effectiveMode(s)
                    Log.d(TAG, "visible (fg=${gates.foregroundPackage() ?: "?"}) " +
                        "net=$why mode=$mode")
                    // Coming back from locked/hidden with data older than a few
                    // seconds: the user is LOOKING at the widget right now —
                    // refresh immediately instead of waiting out the interval.
                    val resumed = wasInactive &&
                        System.currentTimeMillis() - lastTickAt > RESUME_FORCE_AGE_MS
                    wasInactive = false
                    when (mode) {
                        NetMode.OFF -> {
                            logPhase("netoff-$why", "paused — off ($why)")
                            setPausedFlag("off ($why)")
                            wasInactive = true
                            awaitWake(NET_RECHECK_MS)
                        }
                        NetMode.SLOW -> {
                            logPhase("active-slow-$why", "updates running ($why · 10 min)")
                            tickAndWait(SLOW_INTERVAL_MS, force = resumed)
                        }
                        NetMode.NORMAL -> {
                            logPhase("active-$why", "updates running ($why · ${s.intervalSec}s)")
                            tickAndWait(s.intervalSec * 1000L, force = resumed)
                        }
                    }
                }
            }
        }
        return null
    }

    private var lastTickAt = 0L

    private suspend fun tickAndWait(intervalMs: Long, force: Boolean = false) {
        // Spurious wake-ups (screen/network events) must not shortcut the
        // interval — wait out the remainder instead of ticking early.
        val sinceLast = System.currentTimeMillis() - lastTickAt
        if (!force && sinceLast < intervalMs) {
            awaitWake(intervalMs - sinceLast)
            return
        }
        val started = System.currentTimeMillis()
        lastTickAt = started
        ticker.tick()
        // One flaky request shouldn't slow the widget down: keep the normal
        // interval on the first failure, back off only when errors repeat.
        val errs = ticker.consecutiveErrors
        val target = if (errs > 1)
            min(intervalMs * (1 shl min(errs - 1, 3)), MAX_BACKOFF_MS)
        else intervalMs
        // True cadence: the network time counts toward the interval
        val elapsed = System.currentTimeMillis() - started
        awaitWake((target - elapsed).coerceAtLeast(1_000L))
    }

    /** Activity-log a phase transition exactly once. */
    private suspend fun logPhase(phase: String, message: String) {
        if (phase == lastPhase) return
        lastPhase = phase
        if (SettingsStore.read(this).logEnabled) EventLog.append(this, message)
    }

    /** Suspend until `wake` moves on from [seen] (tap/screen event), at most [timeoutMs]. */
    private suspend fun awaitWake(timeoutMs: Long?, seen: Long = wake.value) {
        if (timeoutMs == null) wake.first { it != seen }
        else withTimeoutOrNull(timeoutMs) { wake.first { it != seen } }
    }

    /** Surface/clear the "paused" status icon without touching the rest of the state. */
    private suspend fun setPausedFlag(reason: String?) {
        val (prev, next) = WidgetStateStore.update(this) { it.copy(pausedReason = reason) }
        if (prev.pausedReason != next.pausedReason) Widgets.updateAll(this)
    }

    private fun widgetPlaced(): Boolean = Widgets.anyPlaced(this)

    // ---------------------------------------------------------- notification

    private fun startForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_MIN)
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flight)
            .setContentTitle(getString(R.string.notif_text))
            .setOngoing(true)
            .build()
        startForeground(NOTIF_ID, notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    companion object {
        private const val TAG = "Airblock"
        private const val CHANNEL_ID = "airblock_updates"
        private const val NOTIF_ID = 1
        private const val HIDDEN_RECHECK_MS = 2_500L
        private const val RESUME_FORCE_AGE_MS = 5_000L
        private const val MAX_BACKOFF_MS = 120_000L
        private const val NET_RECHECK_MS = 5L * 60 * 1000
        private const val SLOW_INTERVAL_MS = 10L * 60 * 1000
        const val ACTION_TICK_NOW = "com.sam.airblock.TICK_NOW"

        private val wake = MutableStateFlow(0L) // bumped by receivers/taps to re-check gates now
        @Volatile private var running = false

        /** Look at the gates again now; [revive] also tries to start a stopped engine. */
        fun recheck(context: Context, revive: Boolean = false) {
            wake.update { it + 1 }
            if (revive && !running) start(context, tickNow = true)
        }

        /**
         * Nuclear option for a wedged widget: kill the engine, cancel the
         * Glance render sessions (the part remove-and-re-add can leave
         * wedged), clear stuck status flags, then bring everything back up.
         */
        suspend fun forceFullRestart(context: Context) {
            Log.w(TAG, "FORCE FULL RESTART requested")
            EventLog.append(context, "FORCE RESTART — engine + widget sessions rebuilt")
            context.stopService(Intent(context, UpdateService::class.java))
            val wm = androidx.work.WorkManager.getInstance(context)
            // Only the card renders through Glance sessions; the Flight strip
            // is plain RemoteViews and has no session to wedge
            Widgets.cardIds(context)
                .forEach { id ->
                    // Glance's session worker runs under this unique name; a
                    // permanently-wedged session is exactly what freezes the
                    // widget while data keeps flowing underneath it
                    wm.cancelUniqueWork("appWidget-$id")
                }
            WidgetStateStore.update(context) {
                it.copy(refreshing = false, refreshStage = null, errorCount = 0)
            }
            // Cached render bitmaps (callsign, photo…) are drawn for one
            // display density — rebuild them for the current screen too
            Widgets.resetRenderCaches()
            delay(400)
            Widgets.updateAll(context) // recreates fresh sessions
            KeepAliveWorker.schedule(context)
            start(context, tickNow = true)
        }

        /** Try to start the engine; false when Android denies a background FGS start. */
        fun start(context: Context, tickNow: Boolean = false): Boolean {
            val intent = Intent(context, UpdateService::class.java)
            if (tickNow) intent.action = ACTION_TICK_NOW
            return try {
                context.startForegroundService(intent)
                true
            } catch (e: ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "FGS start denied (background) — will retry on next user interaction")
                false
            }
        }
    }
}
