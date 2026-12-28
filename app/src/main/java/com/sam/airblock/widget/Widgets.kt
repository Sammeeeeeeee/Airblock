package com.sam.airblock.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.glance.appwidget.updateAll
import com.sam.airblock.engine.UpdateService
import java.util.concurrent.ConcurrentHashMap

/**
 * Both home-screen widgets — the Airblock card and the Flight strip — as one
 * thing for the engine: what is placed, and redraw everything placed. The
 * engine never needs to know which kinds the user chose.
 */
object Widgets {

    /** Ids of the placed Airblock cards. */
    fun cardIds(context: Context): IntArray = ids(context, AirblockWidgetReceiver::class.java)

    /** Ids of the placed Flight strips. */
    fun stripIds(context: Context): IntArray = ids(context, FlightStripReceiver::class.java)

    /** True while at least one widget of either kind is on a home screen. */
    fun anyPlaced(context: Context): Boolean =
        cardIds(context).isNotEmpty() || stripIds(context).isNotEmpty()

    /** The launcher that says whether a widget is in view, and the widget option it says it in. */
    const val CAUTLEY = "app.cautley"
    private const val SEEN = "$CAUTLEY.SEEN"

    /** For each placed widget: in view, out of view, or null when its launcher doesn't say. */
    fun seen(context: Context): List<Boolean?> {
        val manager = AppWidgetManager.getInstance(context)
        return (cardIds(context) + stripIds(context)).map { seen(manager.getAppWidgetOptions(it)) }
    }

    private fun seen(options: Bundle): Boolean? =
        if (options.containsKey(SEEN)) options.getBoolean(SEEN) else null

    /**
     * False only when nothing can be in view. A widget on another launcher
     * never says, so it counts unless Cautley is the one in front.
     */
    fun inView(seen: List<Boolean?>, cautleyInFront: Boolean): Boolean =
        true in seen || false !in seen || (null in seen && !cautleyInFront)

    private val lastSeen = ConcurrentHashMap<Int, Boolean>()

    /**
     * Wakes the engine when [options] bring news of widget [id] coming into
     * view or leaving it. True when that is all they bring: no redraw needed.
     */
    fun onSeenChanged(context: Context, id: Int, options: Bundle): Boolean {
        val now = seen(options) ?: return false
        val before = lastSeen.put(id, now)
        if (now == before) return false
        UpdateService.recheck(context, revive = now)
        return before != null
    }

    /** Redraw every placed widget from the stored state. */
    suspend fun updateAll(context: Context) {
        if (cardIds(context).isNotEmpty()) AirblockWidget().updateAll(context)
        FlightStrip.updateAll(context)
    }

    /** Drop every cached render bitmap of both widgets (Force full restart). */
    fun resetRenderCaches() {
        AirblockWidget.resetRenderCaches()
        FlightStrip.resetRenderCaches()
    }

    private fun ids(context: Context, receiver: Class<*>): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver))
}
