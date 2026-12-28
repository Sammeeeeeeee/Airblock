package com.sam.airblock.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.sam.airblock.engine.KeepAliveWorker
import com.sam.airblock.engine.UpdateService

class AirblockWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = AirblockWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        UpdateService.start(context, tickNow = true)
        KeepAliveWorker.schedule(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle,
    ) {
        if (Widgets.onSeenChanged(context, appWidgetId, newOptions)) return
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // The service notices the last widget is gone and stops itself;
        // also drop the keep-alive job so nothing runs at all — unless a
        // Flight strip is still placed and needs it
        if (!Widgets.anyPlaced(context)) KeepAliveWorker.unschedule(context)
        UpdateService.recheck(context)
    }
}
