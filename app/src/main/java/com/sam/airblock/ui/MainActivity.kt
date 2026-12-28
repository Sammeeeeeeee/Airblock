// M3 Expressive uses spring-physics motion, shape morphing and grouped cards
// throughout; most of those APIs are still flagged experimental in 1.5.0-alpha.
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.sam.airblock.ui

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.coroutineScope
import com.sam.airblock.R
import com.sam.airblock.data.AeroApi
import com.sam.airblock.data.AeroPace
import com.sam.airblock.data.AeroPrefs
import com.sam.airblock.data.AeroStore
import com.sam.airblock.data.CategoryChoice
import com.sam.airblock.data.EventLog
import com.sam.airblock.data.NetMode
import com.sam.airblock.data.NotifyPrefs
import com.sam.airblock.data.NotifyStore
import com.sam.airblock.data.PlaneAlertRepo
import com.sam.airblock.data.SecureKeyStore
import com.sam.airblock.data.Settings
import com.sam.airblock.data.SettingsStore
import com.sam.airblock.data.WidgetState
import com.sam.airblock.data.WidgetStateStore
import com.sam.airblock.engine.AlertNotifier
import com.sam.airblock.engine.Gates
import com.sam.airblock.engine.UpdateService
import com.sam.airblock.util.AlertExpiry
import com.sam.airblock.util.AlertGroup
import com.sam.airblock.util.AlertGroups
import com.sam.airblock.util.WatchEntry
import com.sam.airblock.widget.AirblockWidgetReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class PermissionsState(
    val fine: Boolean = false,
    val background: Boolean = false,
    val usage: Boolean = false,
    /** Battery set to "unrestricted" — optional, NOT part of allGranted. */
    val unrestricted: Boolean = false,
    /** App notifications allowed in system settings — alerts need it. */
    val notifications: Boolean = true,
) {
    val allGranted get() = fine && background && usage
}

class MainActivity : ComponentActivity() {

    private var perms by mutableStateOf(PermissionsState())
    private var widgetPlaced by mutableStateOf(false)

    private val requestPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshPerms()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // (Re)start the engine so refreshes resume, but do NOT force a tick:
        // opening the app — e.g. tapping the photo/route on the widget — should
        // not itself trigger a fetch. Only the widget's refresh tap, the in-app
        // refresh button and pull-to-refresh request new data.
        UpdateService.start(this, tickNow = false)
        lifecycle.coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (SettingsStore.read(this@MainActivity).logEnabled)
                EventLog.append(this@MainActivity, "app opened")
            // So the widget picker shows the Flight strip as it really looks
            com.sam.airblock.widget.FlightStrip.publishPickerPreview(this@MainActivity)
        }
        setContent {
            val dark = isSystemInDarkTheme()
            val ctx = LocalContext.current
            // MaterialExpressiveTheme = dynamic color + the expressive defaults:
            // springy MotionScheme, emphasized type styles and the M3E shapes.
            MaterialExpressiveTheme(
                colorScheme = if (dark) dynamicDarkColorScheme(ctx)
                else dynamicLightColorScheme(ctx),
            ) {
                SettingsScreen(
                    perms = perms,
                    widgetPlaced = widgetPlaced,
                    onGrantLocation = {
                        requestPerms.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        )
                    },
                    onGrantBackground = {
                        startActivity(
                            Intent(
                                AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null)
                            )
                        )
                    },
                    onGrantUsage = {
                        startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS))
                    },
                    onGrantUnrestricted = {
                        // Direct system dialog ("Allow Airblock to always run in
                        // the background?") — one tap instead of a settings dive
                        startActivity(
                            @Suppress("BatteryLife")
                            Intent(
                                AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:$packageName"),
                            )
                        )
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        UpdateService.recheck(this)
        refreshPerms()
    }

    private fun refreshPerms() {
        fun granted(p: String) =
            checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        perms = PermissionsState(
            fine = granted(Manifest.permission.ACCESS_FINE_LOCATION),
            background = granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
            usage = Gates(this).hasUsageAccess(),
            unrestricted = getSystemService(android.os.PowerManager::class.java)
                .isIgnoringBatteryOptimizations(packageName),
            notifications = getSystemService(NotificationManager::class.java)
                .areNotificationsEnabled(),
        )
        widgetPlaced = com.sam.airblock.widget.Widgets.anyPlaced(this)
    }
}

// ---- Expressive grouped-list shapes -----------------------------------------
// New Google apps render related rows as one visual unit: large outer corners,
// small inner corners, hairline gaps. These are those shapes.
private val GroupSingle = RoundedCornerShape(24.dp)
private val GroupTop = RoundedCornerShape(24.dp, 24.dp, 6.dp, 6.dp)
private val GroupMiddle = RoundedCornerShape(6.dp)
private val GroupBottom = RoundedCornerShape(6.dp, 6.dp, 24.dp, 24.dp)
private val GroupGap = 3.dp

@Composable
private fun SettingsScreen(
    perms: PermissionsState,
    widgetPlaced: Boolean,
    onGrantLocation: () -> Unit,
    onGrantBackground: () -> Unit,
    onGrantUsage: () -> Unit,
    onGrantUnrestricted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var radiusNm by remember { mutableStateOf(50f) }
    var intervalSec by remember { mutableStateOf(15) }
    var logEnabled by remember { mutableStateOf(false) }
    var wifiMode by remember { mutableStateOf(NetMode.NORMAL) }
    var dataMode by remember { mutableStateOf(NetMode.NORMAL) }
    var showLog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val s = SettingsStore.read(context)
        radiusNm = s.radiusNm.toFloat()
        intervalSec = s.intervalSec
        logEnabled = s.logEnabled
        wifiMode = s.wifiMode
        dataMode = s.dataMode
        loaded = true
    }

    // tickNow only when the change makes refreshes FASTER (or changes the
    // data, like radius) — slowing down must not trigger a pointless fetch
    fun save(tickNow: Boolean = true) {
        if (!loaded) return
        scope.launch {
            SettingsStore.write(
                context,
                Settings(
                    radiusNm = radiusNm.roundToInt().coerceIn(5, 250),
                    intervalSec = intervalSec,
                    logEnabled = logEnabled,
                    wifiMode = wifiMode,
                    dataMode = dataMode,
                )
            )
            UpdateService.start(context, tickNow = tickNow)
        }
    }

    BackHandler(enabled = showLog) { showLog = false }

    val widgetState by WidgetStateStore.flow(context)
        .collectAsState(initial = WidgetState())
    // The engine auto-refreshes every ~15 s, flipping widgetState.refreshing.
    // The pull-to-refresh indicator must ONLY react to an actual pull, never to
    // those background ticks — otherwise the loader pops up at the top whatever
    // the scroll position. So drive it from a local flag set only on pull, and
    // cleared the moment the engine's refresh finishes.
    var pullRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(widgetState.refreshing) {
        if (!widgetState.refreshing) pullRefreshing = false
    }
    fun refreshNow() {
        scope.launch {
            WidgetStateStore.update(context) { it.copy(refreshing = true) }
            UpdateService.start(context, tickNow = true)
        }
    }
    fun onPullRefresh() {
        pullRefreshing = true
        refreshNow()
    }

    // A radius change only needs a fetch when it could change the ANSWER:
    // no plane currently shown, or the shown plane is outside the new radius
    fun radiusNeedsTick(newNm: Float): Boolean =
        widgetState.status != WidgetState.Status.OK ||
            (widgetState.distanceKm ?: 0.0) > newNm * 1.852

    val scrollState = rememberScrollState()
    var setupSectionY by remember { mutableStateOf(0) }
    val pageMotion = MaterialTheme.motionScheme
    // The activity log is its own PAGE, pushed in like a forward navigation —
    // the main screen slides away left underneath it
    AnimatedContent(
        targetState = showLog,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(pageMotion.defaultSpatialSpec()) { it } +
                    fadeIn(pageMotion.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(pageMotion.defaultSpatialSpec()) { -it / 3 } +
                            fadeOut(pageMotion.defaultEffectsSpec()))
            } else {
                (slideInHorizontally(pageMotion.defaultSpatialSpec()) { -it / 3 } +
                    fadeIn(pageMotion.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(pageMotion.defaultSpatialSpec()) { it } +
                            fadeOut(pageMotion.defaultEffectsSpec()))
            }
        },
        label = "page",
        // Surface-coloured backdrop: during the slide the gap between pages
        // exposed the raw window background — a white flash in light theme
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) { logPage ->
        if (logPage) {
            LogScreen(
                logEnabled = logEnabled,
                onToggle = { on ->
                    logEnabled = on
                    save(tickNow = false)
                    if (!on) EventLog.clear(context)
                },
                onBack = { showLog = false },
            )
        } else {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        val ptrState = rememberPullToRefreshState()
        PullToRefreshBox(
            // Only an actual pull lights the indicator — not the 15 s auto-ticks
            isRefreshing = pullRefreshing,
            onRefresh = ::onPullRefresh,
            state = ptrState,
            modifier = Modifier.fillMaxSize(),
            indicator = {
                // The expressive shape-morphing indicator. It animates from the
                // pull gesture (state.distanceFraction) and sits pinned at the
                // top, below the status bar — content scrolls under it.
                PullToRefreshDefaults.LoadingIndicator(
                    state = ptrState,
                    isRefreshing = pullRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
                )
            },
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            val motion = MaterialTheme.motionScheme
            Spacer(Modifier.height(12.dp))
            // Header: title + console button — scrolls with the content
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Airblock ✈",
                        style = MaterialTheme.typography.displaySmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "Nearest-plane widget",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalIconButton(
                    onClick = { showLog = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(painterResource(R.drawable.ic_console), "Activity log")
                }
            }
            Spacer(Modifier.height(16.dp))

            // ---- Setup-required banner: a new user must not have to guess
            // what to do — point straight at the permission rows below.
            AnimatedVisibility(
                visible = !perms.allGranted,
                enter = fadeIn(motion.defaultEffectsSpec()) +
                    expandVertically(motion.defaultSpatialSpec()),
                exit = fadeOut(motion.defaultEffectsSpec()) +
                    shrinkVertically(motion.defaultSpatialSpec()),
            ) {
                Column {
                    Surface(
                        onClick = {
                            scope.launch { scrollState.animateScrollTo(setupSectionY) }
                        },
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Info, null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Give required permissions to start",
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Text(
                                    "Airblock can't refresh yet — tap to finish setup.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward, null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // ---- All-set banner (only while no widget is placed yet) ------
            AnimatedVisibility(
                visible = perms.allGranted && !widgetPlaced,
                enter = fadeIn(motion.defaultEffectsSpec()) +
                    expandVertically(motion.defaultSpatialSpec()),
                exit = fadeOut(motion.defaultEffectsSpec()) +
                    shrinkVertically(motion.defaultSpatialSpec()),
            ) {
                Column {
                    Surface(
                        onClick = {
                            val awm = context.getSystemService(AppWidgetManager::class.java)
                            if (awm.isRequestPinAppWidgetSupported) {
                                awm.requestPinAppWidget(
                                    ComponentName(context, AirblockWidgetReceiver::class.java),
                                    null, null,
                                )
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Check, null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "All set — tap to add the Airblock widget",
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // ---- Live status (mirrors the widget's top-right badge) -------
            SectionLabel("Status")
            var statusExpanded by remember { mutableStateOf(false) }
            StatusCard(
                widgetState,
                expanded = statusExpanded,
                onToggle = { statusExpanded = !statusExpanded },
                onRefresh = ::refreshNow,
            )
            Spacer(Modifier.height(GroupGap))
            NetworkCard(widgetState, intervalSec, wifiMode, dataMode)
            Spacer(Modifier.height(24.dp))

            // ---- Permissions: front and centre until granted, then parked
            // below Tuning once setup is done -------------------------------
            val setupSection: @Composable () -> Unit = {
                SectionLabel(
                    "Setup",
                    Modifier.onGloballyPositioned {
                        setupSectionY = it.positionInParent().y.roundToInt()
                    },
                )
                PermissionRow(
                    icon = Icons.Filled.LocationOn,
                    title = "Precise location",
                    rationale = "Finds the aircraft nearest to you, using Android's cached " +
                        "location.",
                    granted = perms.fine,
                    shape = GroupTop,
                    onClick = onGrantLocation,
                )
                Spacer(Modifier.height(GroupGap))
                PermissionRow(
                    icon = Icons.Filled.Settings,
                    title = "Location all the time",
                    rationale = "Allows the widget to refresh while the app is closed. In App " +
                        "info → Permissions → Location, choose “Allow all the time”.",
                    granted = perms.background,
                    shape = GroupMiddle,
                    onClick = onGrantBackground,
                )
                Spacer(Modifier.height(GroupGap))
                PermissionRow(
                    icon = Icons.Filled.Info,
                    title = "Usage access",
                    rationale = "Pauses refreshes when the widget is not visible, to reduce " +
                        "battery usage.",
                    granted = perms.usage,
                    shape = GroupMiddle,
                    onClick = onGrantUsage,
                )
                Spacer(Modifier.height(GroupGap))
                BatteryRow(
                    granted = perms.unrestricted,
                    onClick = onGrantUnrestricted,
                )
                Spacer(Modifier.height(24.dp))
            }
            if (!perms.allGranted) setupSection()

            // ---- Tuning ---------------------------------------------------
            SectionLabel("Tuning")
            Surface(
                shape = GroupTop,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Search radius",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${radiusNm.roundToInt()} nm",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = {
                                radiusNm = (radiusNm - 5f).coerceAtLeast(5f)
                                save(tickNow = radiusNeedsTick(radiusNm))
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(painterResource(R.drawable.ic_remove), "decrease radius")
                        }
                        Slider(
                            value = radiusNm,
                            onValueChange = { radiusNm = it },
                            onValueChangeFinished = { save(tickNow = radiusNeedsTick(radiusNm)) },
                            valueRange = 5f..250f,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                        )
                        FilledTonalIconButton(
                            onClick = {
                                radiusNm = (radiusNm + 5f).coerceAtMost(250f)
                                save(tickNow = radiusNeedsTick(radiusNm))
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(painterResource(R.drawable.ic_add), "increase radius")
                        }
                    }
                }
            }
            Spacer(Modifier.height(GroupGap))
            Surface(
                shape = GroupBottom,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Default refresh",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ConnectedToggleRow(
                        options = listOf(15, 30, 60).map { it to "${it}s" },
                        selected = intervalSec,
                        onSelect = {
                            val faster = it < intervalSec
                            intervalSec = it; save(tickNow = faster)
                        },
                    )
                    NetModeRow(R.drawable.ic_wifi, "On Wi-Fi", wifiMode,
                        normalLabel = "Default (${intervalSec}s)") {
                        val faster = it.ordinal < wifiMode.ordinal
                        wifiMode = it; save(tickNow = faster)
                    }
                    NetModeRow(R.drawable.ic_cell, "On mobile data", dataMode,
                        normalLabel = "Default (${intervalSec}s)") {
                        val faster = it.ordinal < dataMode.ordinal
                        dataMode = it; save(tickNow = faster)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))

            // ---- Real flight times (AeroAPI) ------------------------------
            SectionLabel("Flight times")
            FlightTimesCard()
            Spacer(Modifier.height(24.dp))

            // ---- Aircraft alert notifications -----------------------------
            SectionLabel("Notifications")
            NotificationsSection(notifAllowed = perms.notifications)
            Spacer(Modifier.height(24.dp))

            if (perms.allGranted) setupSection()

            // ---- Attribution ----------------------------------------------
            SectionLabel("Data & photos")
            Surface(
                shape = GroupSingle,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Live aircraft data from adsb.lol, the community ADS-B network. " +
                        "Aircraft photos via the Planespotters.net API — © their " +
                        "respective photographers. Airline logos via Kiwi.com. " +
                        "Aircraft silhouettes by ADS-B Radar (adsb-radar.com). " +
                        "Aircraft & manufacturer logos via Wikimedia Commons. " +
                        "Interesting-aircraft tags from sdr-enthusiasts/plane-alert-db. " +
                        "Scheduled & actual flight times via FlightAware AeroAPI (optional).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
            Spacer(Modifier.height(24.dp))

            // ---- Troubleshooting: deliberately last — a recovery tool,
            // not part of everyday use -------------------------------------
            SectionLabel("Troubleshooting")
            RestartRow {
                scope.launch { UpdateService.forceFullRestart(context) }
            }
            Spacer(Modifier.height(32.dp))
        }
        }
        }
        }
    }
}

/**
 * The M3 Expressive connected button group — replaces SegmentedButton rows.
 * Checked segments morph to a full pill; pressing squishes the neighbours.
 */
@Composable
private fun <T> ConnectedToggleRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    ButtonGroup(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEachIndexed { i, (value, label) ->
            val interaction = remember { MutableInteractionSource() }
            ToggleButton(
                checked = selected == value,
                onCheckedChange = { onSelect(value) },
                enabled = enabled,
                interactionSource = interaction,
                modifier = Modifier
                    .weight(1f)
                    .animateWidth(interaction),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.toggleButtonColors(
                    // The group sits inside a surfaceContainerLow card — the
                    // default surfaceContainer would blend into it
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                // Slim padding: the "Default (15s)" label must fit a ⅓ segment
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/**
 * Tuning card for the optional AeroAPI flight-times feature: paste or clear the
 * key (stored encrypted on-device), switch it on/off, and watch the free-quota
 * spend. The switch trips itself off automatically once the monthly allowance
 * is gone, after which the widget falls back to its ETA estimate.
 */
@Composable
private fun FlightTimesCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val aero by AeroStore.flow(context).collectAsState(initial = AeroPrefs())
    var hasKey by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var showPaceInfo by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        hasKey = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            SecureKeyStore.hasAeroKey(context)
        }
    }

    // Free /account/usage poll — refreshes the authoritative spend and may trip
    // the switch off if the budget is already gone.
    fun pollUsage() {
        scope.launch {
            checking = true
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { AeroApi(context).usageCostUsd() }
            }
            val hm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                .format(java.util.Date())
            result.fold(
                onSuccess = { AeroStore.recordUsage(context, it, "Checked $hm") },
                onFailure = {
                    if (it is AeroApi.HttpError && it.keyRejected) {
                        AeroStore.rejectKey(context, it.code)
                    } else {
                        AeroStore.recordUsage(context, null,
                            "Check failed — ${it.message ?: "error"}")
                    }
                },
            )
            checking = false
        }
    }

    fun setEnabled(on: Boolean) {
        if (on && !hasKey) { showKeyDialog = true; return }
        scope.launch {
            AeroStore.setEnabled(context, on)
            if (on) pollUsage()
        }
    }

    fun saveKey(raw: String) {
        val key = raw.trim()
        if (key.isEmpty()) return
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                SecureKeyStore.setAeroKey(context, key)
            }
            hasKey = true
            showKeyDialog = false
            AeroStore.setEnabled(context, true)
            pollUsage()
        }
    }

    fun clearKey() {
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                SecureKeyStore.clearAeroKey(context)
            }
            hasKey = false
            AeroStore.setEnabled(context, false)
        }
    }

    Surface(
        shape = GroupSingle,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Real flight times",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                    Text(
                        "Real schedules from FlightAware's AeroAPI, paced to spread the " +
                            "free monthly allowance across the whole month.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = aero.enabled,
                    enabled = hasKey,
                    onCheckedChange = ::setEnabled,
                )
            }

            if (!hasKey) {
                Button(
                    onClick = { showKeyDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add AeroAPI key")
                }
                Text(
                    "Stored encrypted in this device's keystore — never in the cloud, the " +
                        "app's backups, or the widget.",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            } else {
                // Live pacing readout: the drip rate and bucket the engine is
                // actually using (AeroPace), recomputed on a 30 s tick so the
                // "ready now" figure refills in front of you.
                var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        kotlinx.coroutines.delay(30_000)
                        nowMs = System.currentTimeMillis()
                    }
                }
                val perDay = aero.requestsPerDay(nowMs)
                val ready = aero.tokensNow(nowMs).toInt()
                val paced = aero.paced(nowMs)
                // GREEN while queries can flow, AMBER while the pacer is holding
                // them back (nothing is wrong — it's spreading the month out),
                // RED once the allowance is actually gone.
                val meterColor = when {
                    aero.exhausted() -> cs.error
                    paced -> Color(0xFFB26A00)
                    else -> Color(0xFF2E7D32)
                }
                val countFrac = (aero.requestCount.toDouble() / AeroStore.HARD_LIMIT)
                    .toFloat().coerceIn(0f, 1f)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                // Primary: FlightAware's own billed figure (note:
                                // their /account/usage total lags, so this can sit
                                // at $0.00 for a while after calls).
                                Text(
                                    "$%.2f of $%.2f used"
                                        .format(aero.lastCostUsd ?: 0.0, AeroStore.BUDGET_USD),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = cs.onSurface,
                                )
                                // Secondary, small: our own live estimate (each
                                // call is $0.005) + the request count, pace-coloured.
                                Text(
                                    "~$%.2f · %d / %d requests".format(
                                        aero.requestCount * AeroStore.PER_QUERY_USD,
                                        aero.requestCount, AeroStore.HARD_LIMIT),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = meterColor,
                                )
                            }
                            IconButton(onClick = { showPaceInfo = true }) {
                                Icon(
                                    painterResource(R.drawable.ic_info),
                                    "how these numbers are worked out",
                                    modifier = Modifier.size(20.dp),
                                    tint = cs.onSurfaceVariant,
                                )
                            }
                            FilledTonalIconButton(
                                onClick = ::pollUsage,
                                enabled = !checking,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_sync), "check usage",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        LinearWavyProgressIndicator(
                            progress = { countFrac },
                            color = meterColor,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!aero.exhausted()) {
                            // Live buffer first, then the rate it refills at
                            Text(
                                "%d ready · ~%,.0f/day".format(ready, perDay),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface,
                            )
                        }
                    }
                }
                if (aero.keyRejected) {
                    Text(
                        "FlightAware rejected this key. Replace it to turn flight times " +
                            "back on.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.error,
                    )
                } else if (aero.exhausted()) {
                    // Paused by the quota, not by the user — AeroStore turns it
                    // back on when the allowance renews
                    val resumes = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault())
                        .format(java.util.Date(AeroPace.monthEndMs(nowMs)))
                    Text(
                        "Free allowance used up. Turns back on by itself on $resumes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.error,
                    )
                } else if (paced) {
                    Text(
                        "Flights use the estimated time until the next lookup is due.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showKeyDialog = true }) { Text("Replace key") }
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = ::clearKey) { Text("Remove key") }
                }
            }
        }
    }

    if (showKeyDialog) {
        AeroKeyDialog(onDismiss = { showKeyDialog = false }, onSave = ::saveKey)
    }
    if (showPaceInfo) {
        AeroPaceDialog(aero = aero, onDismiss = { showPaceInfo = false })
    }
}

/** Epoch ms as a local "09:43", for the watchlist's seen/removes-at line. */
private fun hm(ms: Long?): String = ms?.let {
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(it))
} ?: "—"

/**
 * Aircraft-alert notifications: master switch, per-group toggles, advanced
 * per-database-category overrides and the muted-aircraft list. Evaluation
 * piggybacks on the existing refresh ticks — zero extra network requests.
 */
@Composable
private fun NotificationsSection(notifAllowed: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val prefs by NotifyStore.flow(context).collectAsState(initial = NotifyPrefs())

    // notifAllowed mirrors the system-level switch, re-read on every resume
    // (MainActivity.refreshPerms) — so fixing it in system settings and coming
    // back clears the warning, as does answering the permission dialog
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun setEnabled(on: Boolean) {
        scope.launch { NotifyStore.setEnabled(context, on) }
        if (on) {
            // Channels show up in system settings the moment the feature is on
            AlertNotifier.ensureChannels(context)
            if (!notifAllowed) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ---- Master switch ----------------------------------------------------
    Surface(
        shape = GroupTop,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Aircraft alerts",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                    Text(
                        "Notifications for out of the ordinary aircraft.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = prefs.enabled, onCheckedChange = ::setEnabled)
            }
            if (prefs.enabled && !notifAllowed) {
                Surface(
                    onClick = {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = cs.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_warning), null,
                            tint = cs.onErrorContainer,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Notifications are blocked in system settings — tap to fix.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(GroupGap))

    // ---- Group toggles ------------------------------------------------------
    Surface(
        shape = GroupMiddle,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            // Display order puts the niche "Specific aircraft" toggle at the
            // bottom; notification priority still follows the enum declaration
            // order (see AlertGroup), where WATCHLIST intentionally outranks
            // the category groups.
            val displayGroups = AlertGroup.entries.filterNot { it == AlertGroup.WATCHLIST } +
                AlertGroup.WATCHLIST
            displayGroups.forEach { g ->
                Row(
                    Modifier.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            g.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (prefs.enabled) cs.onSurface else cs.onSurfaceVariant,
                        )
                        Text(
                            g.desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = g.id in prefs.groups,
                        enabled = prefs.enabled,
                        onCheckedChange = { on ->
                            scope.launch { NotifyStore.setGroup(context, g.id, on) }
                        },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(GroupGap))

    // ---- Range + auto-clear -------------------------------------------------
    // Clearing counts from the aircraft's LAST sighting, not from when the
    // alert went up — see AlertExpiry for how it stays on time with no tick
    Surface(
        shape = GroupMiddle,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Column {
                Text(
                    "Alert range",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (prefs.enabled) cs.onSurface else cs.onSurfaceVariant,
                )
                Text(
                    "Only alert for aircraft within this distance of you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            ConnectedToggleRow(
                options = listOf(5, 10, 25).map { it to "$it km" } +
                    (NotifyStore.ANY_RANGE to "Any"),
                selected = prefs.alertRangeKm,
                onSelect = { scope.launch { NotifyStore.setAlertRange(context, it) } },
                enabled = prefs.enabled,
            )
            Spacer(Modifier.height(4.dp))
            Column {
                Text(
                    "Clear alerts",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (prefs.enabled) cs.onSurface else cs.onSurfaceVariant,
                )
                Text(
                    "Remove an alert this long after its aircraft was last seen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            ConnectedToggleRow(
                options = listOf(2, 5, 15).map { it to "$it min" } +
                    (AlertExpiry.NEVER to "Never"),
                selected = prefs.clearAfterMin,
                onSelect = { scope.launch { NotifyStore.setClearAfter(context, it) } },
                enabled = prefs.enabled,
            )
        }
    }
    Spacer(Modifier.height(GroupGap))

    // ---- Watched aircraft ----------------------------------------------------
    var showWatchDialog by remember { mutableStateOf(false) }
    Surface(
        shape = GroupMiddle,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Watched aircraft",
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.onSurface,
                    )
                    Text(
                        "Alert whenever one of these specific aircraft is the nearest one. " +
                            "Add a note to say why, or track one just for today.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                FilledTonalIconButton(
                    onClick = { showWatchDialog = true },
                    enabled = prefs.enabled,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(painterResource(R.drawable.ic_add), "add watched aircraft")
                }
            }
            prefs.watch.forEach { entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.label(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurface,
                        )
                        entry.note?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface,
                            )
                        }
                        Text(
                            listOfNotNull(
                                entry.callsign?.takeIf { it.isNotBlank() }?.let { "callsign" },
                                entry.registration?.takeIf { it.isNotBlank() }?.let { "registration" },
                                entry.hex?.takeIf { it.isNotBlank() }?.let { "hex" },
                            ).joinToString(" + "),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                        // A one-off watch deletes itself, so say plainly where
                        // it is in that lifecycle: waiting, or counting down
                        if (entry.once) {
                            val expiry = entry.expiresAtMs()
                            Text(
                                if (expiry == null)
                                    "Tracking once · removes itself 20 min after it's seen"
                                else
                                    "Tracking once · seen ${hm(entry.lastSeenMs)}, " +
                                        "removes at ${hm(expiry)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                        }
                    }
                    FilledTonalIconButton(
                        onClick = { scope.launch { NotifyStore.removeWatch(context, entry) } },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Close, "remove ${entry.label()}")
                    }
                }
            }
        }
    }
    if (showWatchDialog) {
        WatchDialog(
            onDismiss = { showWatchDialog = false },
            onSave = { entry ->
                showWatchDialog = false
                scope.launch { NotifyStore.addWatch(context, entry) }
            },
        )
    }
    Spacer(Modifier.height(GroupGap))

    // ---- Advanced per-category overrides ------------------------------------
    var advancedOpen by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(advancedOpen) {
        if (advancedOpen) {
            // May parse the whole 40k-row CSV on first call — keep off Main
            categories = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                PlaneAlertRepo(context).categories()
            }
        }
    }
    val motion = MaterialTheme.motionScheme
    Surface(
        shape = GroupMiddle,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.animateContentSize(motion.defaultSpatialSpec())) {
            Row(
                Modifier
                    .clickable { advancedOpen = !advancedOpen }
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Advanced: database categories",
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.onSurface,
                    )
                    Text(
                        "Customise specific categories.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                val chevron by animateFloatAsState(
                    if (advancedOpen) 90f else 0f,
                    motion.defaultSpatialSpec(), label = "chevron",
                )
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward, null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.rotate(chevron),
                )
            }
            if (advancedOpen) {
                Column(
                    Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    val cats = categories
                    when {
                        cats == null -> Text(
                            "Loading…",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                        cats.isEmpty() -> Text(
                            "The category list appears once the aircraft database has " +
                                "downloaded (weekly, on Wi-Fi).",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                        // The raw names are plane-alert-db in-jokes ("Da
                        // Comrade", "Radiohead") — show only what they mean
                        else -> cats.sortedBy { AlertGroups.displayName(it).lowercase() }
                            .forEach { cat ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        AlertGroups.displayName(cat),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurface,
                                    )
                                    Text(
                                        AlertGroups.groupForCategory(cat).label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                TriStateChips(
                                    choice = NotifyStore.categoryChoice(prefs, cat),
                                    enabled = prefs.enabled,
                                    onSelect = { c ->
                                        scope.launch {
                                            NotifyStore.setCategoryChoice(context, cat, c)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(GroupGap))

    // ---- Muted aircraft -----------------------------------------------------
    // What the database says each muted airframe is. Resolved locally from the
    // cached plane-alert-db (no network, no schema change), so it also fills in
    // for aircraft that were muted before this line existed.
    var mutedCategories by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(prefs.muted.keys) {
        val hexes = prefs.muted.keys
        mutedCategories =
            if (hexes.isEmpty()) emptyMap()
            else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                // May parse the whole 40k-row CSV on first call — keep off Main
                val db = PlaneAlertRepo(context)
                hexes.mapNotNull { hex ->
                    db.lookup(hex)?.category?.takeIf { it.isNotBlank() }
                        ?.let { hex to AlertGroups.displayName(it) }
                }.toMap()
            }
    }
    Surface(
        shape = GroupBottom,
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(10.dp)) {
            Text(
                "Muted aircraft",
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
            )
            if (prefs.muted.isEmpty()) {
                Text(
                    "Nothing muted. Use “Mute this aircraft” on any alert to stop a " +
                        "specific airframe notifying.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            } else {
                prefs.muted.forEach { (hex, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    hex,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = cs.onSurfaceVariant,
                                )
                                // Why this airframe was worth alerting on in the
                                // first place — the database category
                                mutedCategories[hex]?.let { category ->
                                    Text(
                                        " · $category",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        FilledTonalIconButton(
                            onClick = { scope.launch { NotifyStore.unmute(context, hex) } },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Close, "unmute $label")
                        }
                    }
                }
            }
            // Debug builds only: exercise the whole pipeline (channels, icon,
            // photo, tap, mute action) without waiting for a real military jet
            if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                TextButton(onClick = { scope.launch { AlertNotifier(context).postTest() } }) {
                    Text("Send test alert")
                }
            }
        }
    }
}

/** Compact Auto / On / Off segment for one database category. */
@Composable
private fun TriStateChips(
    choice: CategoryChoice,
    enabled: Boolean,
    onSelect: (CategoryChoice) -> Unit,
) {
    ButtonGroup(
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        val options = listOf(
            CategoryChoice.DEFAULT to "Auto",
            CategoryChoice.ALWAYS to "On",
            CategoryChoice.NEVER to "Off",
        )
        options.forEachIndexed { i, (value, label) ->
            ToggleButton(
                checked = choice == value,
                onCheckedChange = { onSelect(value) },
                enabled = enabled,
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

/** Add-a-watched-aircraft dialog — any single field is enough. */
@Composable
private fun WatchDialog(onDismiss: () -> Unit, onSave: (WatchEntry) -> Unit) {
    var callsign by remember { mutableStateOf("") }
    var registration by remember { mutableStateOf("") }
    var hex by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var once by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
                Text(
                    "Watch an aircraft",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Fill in whichever you know — one is enough. If you fill in " +
                        "more than one, all of them must match.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = callsign,
                    onValueChange = { callsign = it },
                    label = { Text("Callsign / flight (e.g. BAW117)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = registration,
                    onValueChange = { registration = it },
                    label = { Text("Registration (e.g. G-XLEA)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = hex,
                    onValueChange = { hex = it },
                    label = { Text("ICAO hex (e.g. 406A9C)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    supportingText = { Text("Shown on the alert — e.g. \"Mum's flight home\"") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // A self-deleting watch needs to say so plainly, on the screen
                // where it's switched on — not just in the list afterwards
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Track once",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Remove this aircraft from the list automatically, 20 minutes " +
                                "after it was last seen overhead. For a single flight " +
                                "you're waiting on.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = once, onCheckedChange = { once = it })
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(WatchEntry(
                                callsign = callsign.trim().ifEmpty { null },
                                registration = registration.trim().ifEmpty { null },
                                hex = hex.trim().ifEmpty { null },
                                note = note.trim().ifEmpty { null },
                                once = once,
                            ))
                        },
                        enabled = callsign.isNotBlank() || registration.isNotBlank() ||
                            hex.isNotBlank(),
                    ) {
                        Text("Add")
                    }
                }
            }
        }
    }
}

/**
 * "Where do these numbers come from?" — the quota card's (i).
 *
 * Everything here is derived live from the same values the engine gates on, and
 * shown as the actual arithmetic rather than a description of it: the point is
 * that a reader can check the maths against the card behind the dialog.
 */
@Composable
private fun AeroPaceDialog(aero: AeroPrefs, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val now = remember { System.currentTimeMillis() }
    val monthEnd = AeroPace.monthEndMs(now)
    val daysLeft = (monthEnd - now) / 86_400_000.0
    val cost = aero.lastCostUsd ?: 0.0
    val byCount = AeroStore.HARD_LIMIT - aero.requestCount
    val byCost = ((AeroStore.BUDGET_USD - cost) / AeroStore.PER_QUERY_USD).toInt()
    val remaining = aero.remainingRequests()
    val perDay = aero.requestsPerDay(now)
    val minsPer = if (perDay > 0) 1440.0 / perDay else 0.0
    val tokens = aero.tokensNow(now)
    val waitMin = AeroPace.nextTokenInMs(tokens, remaining, now) / 60_000.0
    val monthName = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault())
        .format(java.util.Date(monthEnd))

    @Composable
    fun Section(title: String, body: String, sum: String? = null) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            sum?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = cs.primary,
                )
            }
            Text(body, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
        ) {
            Column(
                Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "Where these numbers come from",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = cs.onSurface,
                )
                Section(
                    "Spend",
                    "Top line is FlightAware's bill%s. It lags. Bottom line is the app's own count."
                        .format(aero.lastStatus?.let { " ($it)" } ?: ""),
                    "%d × $%.3f = $%.2f"
                        .format(aero.requestCount, AeroStore.PER_QUERY_USD,
                            aero.requestCount * AeroStore.PER_QUERY_USD),
                )
                Section(
                    "What's left",
                    "Two limits. The smaller wins, so the app cannot overspend.",
                    "by count:  %,d − %,d = %,d\n".format(AeroStore.HARD_LIMIT, aero.requestCount, byCount) +
                        "by spend:  ($%.2f − $%.2f) ÷ $%.3f = %,d\n"
                            .format(AeroStore.BUDGET_USD, cost, AeroStore.PER_QUERY_USD, byCost) +
                        "left:      %,d".format(remaining),
                )
                Section(
                    "Daily rate",
                    "What is left, divided by the days left. Quiet days raise the rate. Not a daily limit.",
                    "%,d ÷ %.1f days to %s = %,.0f/day\none every %,.0f min"
                        .format(remaining, daysLeft, monthName, perDay, minsPer),
                )
                Section(
                    "Ready now",
                    if (tokens >= 1)
                        "New flights draw from a bucket of %.0f. It refills at this rate."
                            .format(AeroPace.BURST)
                    else
                        "The bucket is empty. New flights show the estimated time. Real times return after the next refill.",
                    if (tokens >= 1) "%.0f of %.0f ready".format(tokens, AeroPace.BURST)
                    else "0 of %.0f · next in ~%,.0f min".format(AeroPace.BURST, waitMin),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Got it") }
                }
            }
        }
    }
}

/** Paste-the-key dialog; input is masked and never echoed back. */
@Composable
private fun AeroKeyDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp)) {
                Text(
                    "AeroAPI key",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Paste your FlightAware AeroAPI key. It is stored encrypted in this " +
                        "device's Android keystore only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("x-apikey") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onSave(text) }, enabled = text.isNotBlank()) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    state: WidgetState,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRefresh: () -> Unit,
) {
    // Tick once a second so the age readout is precise and live
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val ageSec = if (state.updatedAt > 0) ((now - state.updatedAt) / 1000).toInt() else -1
    fun age(): String = when {
        ageSec < 0 -> "never"
        ageSec < 120 -> "$ageSec s ago"
        else -> "${ageSec / 60} min ago"
    }
    // Schedule-aware staleness — 9-min-old data is HEALTHY on the 10-min plan
    val isStaleNow = state.isStaleAt(now)

    data class StatusUi(val icon: Int, val title: String, val detail: String,
        val container: Color, val content: Color)

    val cs = MaterialTheme.colorScheme
    val ui = when {
        state.refreshing -> StatusUi(
            R.drawable.ic_sync, "Refreshing…",
            // Live stage from the engine: location → nearest aircraft → route/photo
            "${state.refreshStage ?: "Starting…"} Previous update: ${age()}.",
            cs.primaryContainer, cs.onPrimaryContainer)
        state.pausedReason != null -> StatusUi(
            if (state.pausedForBattery) R.drawable.ic_battery_saver else R.drawable.ic_pause,
            "Paused — ${state.pausedReason}",
            (if (state.pausedForBattery)
                "Refreshes resume automatically when battery saver turns off. "
            else
                "Refreshes resume automatically when the network or its setting changes. ") +
                "Last update: ${age()}.",
            cs.tertiaryContainer, cs.onTertiaryContainer)
        state.errorCount > 0 -> StatusUi(
            R.drawable.ic_warning, "Refresh failing (×${state.errorCount})",
            "Last error: ${state.lastError ?: "network error"}. Last successful " +
                "update: ${age()}. Retrying — old data stays on the widget meanwhile.",
            cs.errorContainer, cs.onErrorContainer)
        ageSec < 0 -> StatusUi(
            R.drawable.ic_flight, "Waiting for first refresh",
            "Add the widget to your home screen, or tap it to refresh now.",
            cs.surfaceContainerHigh, cs.onSurfaceVariant)
        isStaleNow -> StatusUi(
            // Keep showing the aircraft we know about; the clock only appears
            // when there is genuinely no plane to draw
            if (state.status == WidgetState.Status.OK)
                com.sam.airblock.util.AircraftIcons.iconFor(state.typeCode, state.category)
            else R.drawable.ic_clock,
            "Data is stale",
            "Last update ${age()} (schedule: ${state.modeLabel ?: "normal"}). " +
                "The widget only refreshes while it is in view.",
            cs.surfaceContainerHigh, cs.onSurfaceVariant)
        else -> StatusUi(
            // The current aircraft's silhouette (ADS-B Radar icon set);
            // iconFor falls back to a generic airliner when the type is unknown
            if (state.status == WidgetState.Status.NO_AIRCRAFT) R.drawable.ic_flight
            else com.sam.airblock.util.AircraftIcons.iconFor(state.typeCode, state.category),
            "Up to date",
            listOfNotNull(
                state.callsign
                    ?: "no aircraft nearby".takeIf {
                        state.status == WidgetState.Status.NO_AIRCRAFT },
                "updated ${age()}",
            ).joinToString(" · "),
            cs.secondaryContainer, cs.onSecondaryContainer)
    }

    // Status flips (ok → refreshing → stale…) glide between container colors
    // on the motion scheme's effect springs instead of snapping
    val motion = MaterialTheme.motionScheme
    val container by animateColorAsState(ui.container, motion.defaultEffectsSpec())
    val content by animateColorAsState(ui.content, motion.defaultEffectsSpec())

    Surface(
        onClick = onToggle, // tap anywhere on the pill → full status detail
        shape = GroupTop,
        color = container,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.animateContentSize(motion.defaultSpatialSpec())) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // While the engine works, the icon hands over to the expressive
            // shape-morphing loading indicator
            AnimatedContent(
                targetState = state.refreshing,
                transitionSpec = {
                    (fadeIn(motion.defaultEffectsSpec()) +
                        scaleIn(motion.defaultSpatialSpec()))
                        .togetherWith(fadeOut(motion.defaultEffectsSpec()) +
                            scaleOut(motion.defaultSpatialSpec()))
                },
                label = "status icon",
            ) { refreshing ->
                if (refreshing) {
                    LoadingIndicator(
                        color = content,
                        modifier = Modifier.size(32.dp),
                    )
                } else {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(ui.icon), null,
                            tint = content,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(ui.title, style = MaterialTheme.typography.titleMediumEmphasized,
                    color = content)
                Text(ui.detail, style = MaterialTheme.typography.bodySmall,
                    color = content)
            }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onRefresh,
                enabled = !state.refreshing,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    painterResource(R.drawable.ic_sync), "refresh now",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        // The checklist appears live while refreshing, and ON TAP at any
        // time — showing the last refresh's per-stage outcome plus the
        // schedule and error detail.
        AnimatedVisibility(
            visible = (state.refreshing || expanded) && state.stages.isNotEmpty(),
            enter = fadeIn(motion.defaultEffectsSpec()) +
                expandVertically(motion.defaultSpatialSpec()),
            exit = fadeOut(motion.defaultEffectsSpec()) +
                shrinkVertically(motion.defaultSpatialSpec()),
        ) {
            Column(
                Modifier.padding(start = 22.dp, end = 16.dp, bottom = 16.dp),
                Arrangement.spacedBy(10.dp),
            ) {
                state.stages.forEach { stage -> StageRow(stage, content) }
                if (expanded && !state.refreshing) {
                    state.modeLabel?.let {
                        StatusDetailRow("Schedule", it, content)
                    }
                    state.photoCredit?.let {
                        StatusDetailRow("Photo", "© $it / Planespotters", content)
                    }
                    state.lastError?.takeIf { state.errorCount > 0 }?.let {
                        StatusDetailRow("Last error", it, content)
                    }
                    StatusDetailRow(
                        "Fresh until",
                        if (state.staleAfterMs > 0)
                            java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
                                .format(java.util.Date(state.staleAfterMs))
                        else "—",
                        content,
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun StatusDetailRow(label: String, value: String, content: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = content.copy(alpha = 0.7f),
            modifier = Modifier.width(86.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = content,
        )
    }
}

/** Last-resort fix for a wedged widget: rebuild render sessions + engine. */
@Composable
private fun RestartRow(onRestart: () -> Unit) {
    Surface(
        onClick = onRestart,
        shape = GroupSingle,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_sync), null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Force full restart",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Rebuild the widget render sessions and engine.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One row of the refresh checklist inside the status card. */
@Composable
private fun StageRow(stage: WidgetState.Stage, content: Color) {
    val pending = stage.state == WidgetState.Stage.PENDING
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (stage.state) {
                WidgetState.Stage.RUNNING -> LoadingIndicator(
                    color = content,
                    modifier = Modifier.size(24.dp),
                )
                WidgetState.Stage.DONE -> Icon(
                    Icons.Filled.Check, "done",
                    tint = content,
                    modifier = Modifier.size(18.dp),
                )
                WidgetState.Stage.FAILED -> Icon(
                    painterResource(R.drawable.ic_warning), "failed",
                    tint = content,
                    modifier = Modifier.size(16.dp),
                )
                else -> Box(
                    Modifier
                        .size(7.dp)
                        .background(content.copy(alpha = 0.35f), CircleShape)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            stage.label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (pending) content.copy(alpha = 0.55f) else content,
        )
        when {
            stage.state == WidgetState.Stage.FAILED -> StageTag("failed", content)
            stage.cached && stage.state == WidgetState.Stage.DONE ->
                StageTag("cached", content)
        }
    }
}

/** Tiny tonal pill after a checklist label ("cached", "failed"). */
@Composable
private fun StageTag(text: String, content: Color) {
    Spacer(Modifier.width(8.dp))
    Surface(
        shape = CircleShape,
        color = content.copy(alpha = 0.14f),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = content.copy(alpha = 0.85f),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/**
 * Live "what is the engine doing right now" stat pair: current network and
 * countdown to the next expected refresh.
 */
@Composable
private fun NetworkCard(
    state: WidgetState,
    intervalSec: Int,
    wifiMode: NetMode,
    dataMode: NetMode,
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var transport by remember { mutableStateOf<String?>(null) }
    var dataSaver by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val gates = Gates(context)
                transport = gates.networkTransport()
                dataSaver = gates.dataSaverOn()
            }
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val mode = when {
        transport == null || dataSaver -> NetMode.OFF
        transport == "wifi" -> wifiMode
        transport == "cell" -> dataMode
        else -> maxOf(wifiMode, dataMode)
    }
    val netLabel = when (transport) {
        "wifi" -> "Wi-Fi"
        "cell" -> "Mobile data"
        null -> "Offline"
        else -> "Other"
    }
    val netIcon = if (transport == "cell") R.drawable.ic_cell else R.drawable.ic_wifi
    val intervalMs = when (mode) {
        NetMode.SLOW -> 10L * 60 * 1000
        NetMode.OFF -> null
        NetMode.NORMAL -> intervalSec * 1000L
    }
    val nextLabel = when {
        dataSaver -> "Data Saver"
        intervalMs == null -> "Off"
        state.updatedAt == 0L -> "—"
        else -> {
            val secs = ((state.updatedAt + intervalMs - now) / 1000).coerceAtLeast(0)
            if (secs >= 90) "${(secs + 30) / 60} min" else "${secs}s"
        }
    }
    val progress = if (intervalMs != null && state.updatedAt > 0)
        ((now - state.updatedAt).toFloat() / intervalMs).coerceIn(0f, 1f) else null

    Surface(
        shape = GroupBottom,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 14.dp)) {
            Row {
                StatCell(netIcon, netLabel, "Network", Modifier.weight(1f))
                StatCell(R.drawable.ic_clock, nextLabel, "Next refresh", Modifier.weight(1f))
            }
            progress?.let {
                Spacer(Modifier.height(12.dp))
                // Wavy countdown to the next refresh; the wave swells as the
                // refresh gets closer, then flattens again
                LinearWavyProgressIndicator(
                    progress = { it },
                    amplitude = { p -> p },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                )
            }
        }
    }
}

@Composable
private fun StatCell(icon: Int, value: String, label: String, modifier: Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(icon), null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                value,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NetModeRow(
    icon: Int,
    label: String,
    mode: NetMode,
    normalLabel: String,
    onChange: (NetMode) -> Unit,
) {
    // Header indented under "Default refresh" — visually a sub-option of it.
    // The button group itself stays full-width so its segments are exactly
    // as wide as the Default refresh row's (and the long label fits).
    Column(Modifier, Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(icon), null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ConnectedToggleRow(
            options = listOf(
                NetMode.NORMAL to normalLabel,
                NetMode.SLOW to "10 min",
                NetMode.OFF to "Off",
            ),
            selected = mode,
            onSelect = onChange,
        )
    }
}

/** The activity-log console as its own pushed page. */
@Composable
private fun LogScreen(
    logEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        run {
            Column(
                Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "back")
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Activity log",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = logEnabled, onCheckedChange = onToggle)
                }
                Text(
                    "What the engine did and when. Turning the log off deletes all records.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                )
                if (logEnabled) {
                    var events by remember { mutableStateOf(listOf<String>()) }
                    LaunchedEffect(Unit) {
                        while (true) {
                            events = kotlinx.coroutines.withContext(
                                kotlinx.coroutines.Dispatchers.IO) {
                                EventLog.read(context, limit = 200)
                            }
                            delay(2000)
                        }
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        events.forEach { e ->
                            Text(
                                e,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace),
                                color = if ("FAILED" in e) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (events.isEmpty()) {
                            Text("No activity yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                } else {
                    Text(
                        "Log is off.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    rationale: String,
    granted: Boolean,
    shape: Shape,
    onClick: () -> Unit,
) {
    // Ungranted rows are RED — a missing permission means the widget cannot
    // work at all, so it must read as "action required", not as a neutral card.
    val motion = MaterialTheme.motionScheme
    val containerColor by animateColorAsState(
        if (granted) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.errorContainer,
        motion.defaultEffectsSpec(),
    )
    Surface(
        onClick = onClick,
        enabled = !granted,
        shape = shape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            // Granted permissions wear the M3 Expressive "verified"-style
            // scalloped badge; pending ones stay a plain alert circle
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        if (granted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                        if (granted) MaterialShapes.Cookie9Sided.toShape()
                        else MaterialShapes.Circle.toShape(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon, null,
                    tint = if (granted) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onError,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = if (granted) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    rationale,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (granted) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Icon(
                    Icons.Filled.Check, "granted",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward, "grant",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

/**
 * Optional setup row: battery → "Unrestricted". Unlike the rows above, this is
 * NOT required — Airblock works without it — but aggressive OEM battery
 * managers (see dontkillmyapp.com) can still kill the engine; unrestricted
 * makes the widget reliable on those phones. Neutral colors, never red.
 */
@Composable
private fun BatteryRow(granted: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    Surface(
        onClick = onClick,
        enabled = !granted,
        shape = GroupBottom,
        color = if (granted) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val onColor = if (granted) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurface
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        if (granted) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        if (granted) MaterialShapes.Cookie9Sided.toShape()
                        else MaterialShapes.Circle.toShape(),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_battery_saver), null,
                    tint = if (granted) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Unrestricted battery",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = onColor,
                    )
                    StageTag("optional", onColor)
                }
                Text(
                    "Background apps often get paused and prevent the widget updating — " +
                        "this allows the app to continue operating.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (granted) onColor
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Why? dontkillmyapp.com",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com/"))
                            )
                        },
                )
            }
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Icon(
                    Icons.Filled.Check, "granted",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward, "grant",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
