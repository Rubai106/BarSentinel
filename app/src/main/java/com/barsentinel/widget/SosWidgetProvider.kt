package com.barsentinel.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.barsentinel.MainActivity
import com.barsentinel.R

/**
 * Home-screen SOS widget (Direction A): one red SOS tile, 1x1 or 2x1.
 * A tap only opens the app on the SOS screen — nothing is sent from
 * the widget. The device-auth gate and the cancel window in the app
 * still decide whether an SOS fires, so a pocket tap on the widget
 * can never text anyone.
 *
 * Deep link contract for the coordinator: the tap intent targets
 * [MainActivity] with boolean extra [EXTRA_OPEN_SOS] = true.
 * MainActivity/NavGraph should read it (onCreate + onNewIntent) and
 * navigate to the SOS destination, then clear the extra.
 */
class SosWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(
                appWidgetId, buildRemoteViews(context)
            )
        }
    }

    private fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_sos)
        val openSosIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_SOS, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_SOS,
            openSosIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_sos_root, pendingIntent)
        return views
    }

    companion object {
        /** Boolean intent extra: open the app on the SOS screen. */
        const val EXTRA_OPEN_SOS = "open_sos"

        private const val REQUEST_OPEN_SOS = 4101
    }
}
