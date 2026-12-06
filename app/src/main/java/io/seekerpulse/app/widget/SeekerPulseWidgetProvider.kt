package io.seekerpulse.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.seekerpulse.app.MainActivity
import io.seekerpulse.app.R
import io.seekerpulse.app.alerts.AlertRepository
import io.seekerpulse.app.data.CoinGeckoClient
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

class SeekerPulseWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllAsync(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SeekerPulseWidgetProvider::class.java))
            updateAllAsync(context, mgr, ids)
        }
    }

    private fun updateAllAsync(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val pending = goAsync()
        executor.execute {
            try {
                val proxy = AlertRepository.loadProxyUrl(context)
                val (tokens, _) = CoinGeckoClient.fetchWatchlist(proxy)
                val body = tokens.take(3).joinToString("\n") { t ->
                    val sign = if (t.change24hPct >= 0) "+" else ""
                    val priceStr = if (t.priceUsd < 0.01) "${"%.6f".format(t.priceUsd)}" else "${"%.3f".format(t.priceUsd)}"
                    "${t.symbol.padEnd(5)} $$priceStr  ($sign${"%.1f".format(t.change24hPct)}%)"
                }
                val timeStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

                val openIntent = Intent(context, MainActivity::class.java)
                val openPi = PendingIntent.getActivity(
                    context,
                    0,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val refreshIntent = Intent(context, SeekerPulseWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH
                }
                val refreshPi = PendingIntent.getBroadcast(
                    context,
                    1,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                for (id in ids) {
                    val rv = RemoteViews(context.packageName, R.layout.widget_seeker_pulse).apply {
                        setTextViewText(R.id.widget_prices, body)
                        setTextViewText(R.id.widget_footer, "Updated $timeStr • Data by CoinGecko API")
                        setOnClickPendingIntent(R.id.widget_root, openPi)
                        setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)
                    }
                    manager.updateAppWidget(id, rv)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "io.seekerpulse.app.ACTION_WIDGET_REFRESH"
        private val executor = Executors.newSingleThreadExecutor()
    }
}
