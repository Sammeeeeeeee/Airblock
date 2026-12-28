package com.sam.airblock

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import androidx.core.os.bundleOf
import androidx.test.core.app.ApplicationProvider
import com.sam.airblock.data.EventLog
import com.sam.airblock.data.NetMode
import com.sam.airblock.data.Settings
import com.sam.airblock.data.SettingsStore
import com.sam.airblock.engine.UpdateService
import com.sam.airblock.widget.AirblockWidgetReceiver
import com.sam.airblock.widget.FlightStripReceiver
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * The real engine, told by the launcher whether its widgets are in view.
 * Refreshes are off on every network, so "off (" in the log means the engine
 * got past the gates, without a request going out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EngineInViewTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val manager get() = AppWidgetManager.getInstance(ctx)
    private val placed = mapOf(7 to FlightStripReceiver::class.java, 8 to AirblockWidgetReceiver::class.java)
    private var engine: ServiceController<UpdateService>? = null

    @Before fun place() {
        for ((id, receiver) in placed) shadowOf(manager).bindAppWidgetId(id, ComponentName(ctx, receiver))
        shadowOf(ctx.getSystemService(PowerManager::class.java)).turnScreenOn(true)
        runBlocking { SettingsStore.write(ctx, Settings(logEnabled = true, wifiMode = NetMode.OFF, dataMode = NetMode.OFF)) }
        EventLog.clear(ctx)
        process(RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE)
    }

    @After fun stop() { engine?.destroy() }

    private fun process(importance: Int) = shadowOf(ctx.getSystemService(ActivityManager::class.java)).setProcesses(
        listOf(RunningAppProcessInfo(ctx.packageName, Process.myPid(), arrayOf(ctx.packageName)).apply { this.importance = importance }))

    /** As Android passes on a launcher's updateAppWidgetOptions. */
    private fun say(id: Int, seen: Boolean) {
        manager.updateAppWidgetOptions(id, bundleOf("app.cautley.SEEN" to seen))
        ctx.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED)
            .setComponent(ComponentName(ctx, placed.getValue(id)))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, manager.getAppWidgetOptions(id)))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun start() { engine = Robolectric.buildService(UpdateService::class.java).create() }

    private fun log() = EventLog.read(ctx).joinToString("\n")

    private fun until(says: String) {
        val end = System.currentTimeMillis() + 10_000
        while (says !in log()) {
            assertTrue("never \"$says\":\n${log()}", System.currentTimeMillis() < end)
            Thread.sleep(20)
        }
    }

    @Test fun restsUntilOneIsInView() {
        placed.keys.forEach { say(it, false) }
        start()
        until("not in view")
        Thread.sleep(3_000) // longer than any poll
        assertTrue(log(), "off (" !in log())
        say(8, true)
        until("off (")
    }

    @Test fun runsWhenTheLauncherDoesNotSay() {
        start()
        until("off (")
        assertTrue(log(), "not in view" !in log())
    }

    @Test fun runsForItsOwnScreen() {
        placed.keys.forEach { say(it, false) }
        process(RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
        start()
        until("off (")
    }
}
