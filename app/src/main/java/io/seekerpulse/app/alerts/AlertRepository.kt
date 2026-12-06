package io.seekerpulse.app.alerts

import android.content.Context
import io.seekerpulse.app.data.CoinGeckoClient
import io.seekerpulse.app.domain.AlertCondition
import io.seekerpulse.app.domain.PriceAlertRule
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object AlertRepository {
    private const val PREFS_NAME = "seeker_pulse_prefs"
    private const val KEY_RULES = "alert_rules_json"
    private const val KEY_PROXY = "coingecko_proxy_url"

    fun loadRules(context: Context): List<PriceAlertRule> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RULES, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultRules()
            saveRules(context, defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        PriceAlertRule(
                            id = o.getString("id"),
                            symbol = o.getString("symbol"),
                            mint = o.getString("mint"),
                            condition = AlertCondition.valueOf(o.getString("condition")),
                            threshold = o.getDouble("threshold"),
                            enabled = o.optBoolean("enabled", true),
                        ),
                    )
                }
            }
        }.getOrElse { defaultRules() }
    }

    fun saveRules(context: Context, rules: List<PriceAlertRule>) {
        val arr = JSONArray()
        for (r in rules) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("symbol", r.symbol)
                    .put("mint", r.mint)
                    .put("condition", r.condition.name)
                    .put("threshold", r.threshold)
                    .put("enabled", r.enabled),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RULES, arr.toString())
            .apply()
    }

    fun loadProxyUrl(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROXY, "") ?: ""

    fun saveProxyUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROXY, url.trim())
            .apply()
    }

    private fun defaultRules(): List<PriceAlertRule> = listOf(
        PriceAlertRule(
            id = UUID.randomUUID().toString(),
            symbol = "SOL",
            mint = CoinGeckoClient.PRESETS[0].mint,
            condition = AlertCondition.PRICE_ABOVE,
            threshold = 65.0,
            enabled = true,
        ),
        PriceAlertRule(
            id = UUID.randomUUID().toString(),
            symbol = "JUP",
            mint = CoinGeckoClient.PRESETS[1].mint,
            condition = AlertCondition.TVL_BELOW,
            threshold = 500_000.0,
            enabled = true,
        ),
    )
}
