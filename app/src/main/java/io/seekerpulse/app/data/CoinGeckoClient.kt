package io.seekerpulse.app.data

import io.seekerpulse.app.domain.PoolMetrics
import io.seekerpulse.app.domain.WatchToken
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class PresetAsset(
    val coingeckoId: String,
    val symbol: String,
    val name: String,
    val mint: String,
)

data class TokenMarketResult(
    val symbol: String,
    val name: String,
    val priceUsd: Double,
    val change24hPct: Double,
    val fdvUsd: Double,
    val volume24hUsd: Double,
    val totalLiquidityUsd: Double,
    val topPool: PoolMetrics?,
    val sourceUrl: String,
    val fetchedAtUtc: String,
    val isFallback: Boolean,
)

object CoinGeckoClient {
    const val DEFAULT_COINGECKO_BASE = "https://api.coingecko.com/api/v3"
    const val DEFAULT_GECKOTERMINAL_BASE = "https://api.geckoterminal.com/api/v2"

    val PRESETS = listOf(
        PresetAsset("solana", "SOL", "Wrapped SOL", "So11111111111111111111111111111111111111112"),
        PresetAsset("jupiter-exchange-solana", "JUP", "Jupiter", "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"),
        PresetAsset("bonk", "BONK", "Bonk", "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"),
        PresetAsset("dogwifcoin", "WIF", "dogwifhat", "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"),
        PresetAsset("raydium", "RAY", "Raydium", "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R"),
    )

    fun fetchWatchlist(proxyBaseUrl: String = ""): Pair<List<WatchToken>, String> {
        val base = sanitizeProxy(proxyBaseUrl) ?: DEFAULT_COINGECKO_BASE
        val ids = PRESETS.joinToString(",") { it.coingeckoId }
        val url = "$base/simple/price?ids=$ids&vs_currencies=usd&include_24hr_change=true&include_24hr_vol=true"
        return try {
            val raw = httpGet(url)
            parseWatchlistJson(raw) to "Live CoinGecko API (${Instant.now()})"
        } catch (_: Exception) {
            fallbackWatchlist() to "Offline Snapshot (Fallback)"
        }
    }

    fun parseWatchlistJson(rawJson: String): List<WatchToken> {
        val root = JSONObject(rawJson)
        return PRESETS.mapNotNull { preset ->
            val obj = root.optJSONObject(preset.coingeckoId) ?: return@mapNotNull null
            WatchToken(
                id = preset.coingeckoId,
                symbol = preset.symbol,
                name = preset.name,
                mint = preset.mint,
                priceUsd = obj.optDouble("usd", 0.0),
                change24hPct = obj.optDouble("usd_24h_change", 0.0),
                volume24hUsd = obj.optDouble("usd_24h_vol", 0.0),
            )
        }
    }

    fun fetchTokenMarket(mint: String, proxyBaseUrl: String = ""): TokenMarketResult {
        val trimmed = mint.trim()
        val now = Instant.now().toString()
        val gtBase = DEFAULT_GECKOTERMINAL_BASE
        val tokenUrl = "$gtBase/networks/solana/tokens/$trimmed"
        val poolsUrl = "$gtBase/networks/solana/tokens/$trimmed/pools?page=1"
        val preset = PRESETS.find { it.mint == trimmed }

        return try {
            val tokenRaw = httpGet(tokenUrl)
            val poolsRaw = runCatching { httpGet(poolsUrl) }.getOrNull()
            parseGeckoTerminalToken(trimmed, tokenRaw, poolsRaw, tokenUrl, now)
        } catch (_: Exception) {
            // Fallback to CoinGecko simple/price when known preset or labeled fallback
            if (preset != null) {
                val base = sanitizeProxy(proxyBaseUrl) ?: DEFAULT_COINGECKO_BASE
                val cgUrl = "$base/simple/price?ids=${preset.coingeckoId}&vs_currencies=usd&include_24hr_change=true&include_24hr_vol=true"
                runCatching {
                    val cgRaw = httpGet(cgUrl)
                    val obj = JSONObject(cgRaw).optJSONObject(preset.coingeckoId)
                    if (obj != null) {
                        return TokenMarketResult(
                            symbol = preset.symbol,
                            name = preset.name,
                            priceUsd = obj.optDouble("usd", 0.0),
                            change24hPct = obj.optDouble("usd_24h_change", 0.0),
                            fdvUsd = 0.0,
                            volume24hUsd = obj.optDouble("usd_24h_vol", 0.0),
                            totalLiquidityUsd = 0.0,
                            topPool = null,
                            sourceUrl = cgUrl,
                            fetchedAtUtc = now,
                            isFallback = false,
                        )
                    }
                }
            }
            TokenMarketResult(
                symbol = preset?.symbol ?: trimmed.take(4).uppercase(),
                name = preset?.name ?: "Solana SPL Token",
                priceUsd = if (preset?.symbol == "SOL") 60.61 else 0.0,
                change24hPct = 0.0,
                fdvUsd = 0.0,
                volume24hUsd = 0.0,
                totalLiquidityUsd = 0.0,
                topPool = null,
                sourceUrl = "Offline fallback snapshot",
                fetchedAtUtc = now,
                isFallback = true,
            )
        }
    }

    fun parseGeckoTerminalToken(
        mint: String,
        tokenRaw: String,
        poolsRaw: String?,
        sourceUrl: String,
        fetchedAtUtc: String,
    ): TokenMarketResult {
        val attr = JSONObject(tokenRaw)
            .optJSONObject("data")
            ?.optJSONObject("attributes")
            ?: JSONObject()
        val volObj = attr.optJSONObject("volume_usd")
        val priceUsd = attr.optString("price_usd", "0").toDoubleOrNull() ?: 0.0
        val reserveUsd = attr.optString("total_reserve_in_usd", "0").toDoubleOrNull() ?: 0.0
        val fdvUsd = attr.optString("fdv_usd", "0").toDoubleOrNull() ?: 0.0
        val vol24 = volObj?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0

        var change24 = 0.0
        var topPool: PoolMetrics? = null
        if (!poolsRaw.isNullOrBlank()) {
            val arr = JSONObject(poolsRaw).optJSONArray("data")
            if (arr != null && arr.length() > 0) {
                val p0 = arr.getJSONObject(0)
                val pAttr = p0.optJSONObject("attributes") ?: JSONObject()
                val dexId = p0.optJSONObject("relationships")
                    ?.optJSONObject("dex")
                    ?.optJSONObject("data")
                    ?.optString("id", "solana-dex")
                    ?: "solana-dex"
                val tx24 = pAttr.optJSONObject("transactions")?.optJSONObject("h24")
                val buys = tx24?.optInt("buys", 0) ?: 0
                val sells = tx24?.optInt("sells", 0) ?: 0
                val pVol24 = pAttr.optJSONObject("volume_usd")?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0
                val pLiq = pAttr.optString("reserve_in_usd", "0").toDoubleOrNull() ?: 0.0
                change24 = pAttr.optJSONObject("price_change_percentage")
                    ?.optString("h24", "0")?.toDoubleOrNull() ?: 0.0
                topPool = PoolMetrics(
                    poolAddress = pAttr.optString("address", p0.optString("id", "")),
                    dexName = dexId,
                    pairName = pAttr.optString("name", "POOL"),
                    liquidityUsd = pLiq,
                    volume24hUsd = pVol24,
                    buys24h = buys,
                    sells24h = sells,
                )
            }
        }

        return TokenMarketResult(
            symbol = attr.optString("symbol", mint.take(4)).ifBlank { mint.take(4) },
            name = attr.optString("name", "Solana Token").ifBlank { "Solana Token" },
            priceUsd = priceUsd,
            change24hPct = change24,
            fdvUsd = fdvUsd,
            volume24hUsd = if (vol24 > 0.0) vol24 else (topPool?.volume24hUsd ?: 0.0),
            totalLiquidityUsd = if (reserveUsd > 0.0) reserveUsd else (topPool?.liquidityUsd ?: 0.0),
            topPool = topPool,
            sourceUrl = sourceUrl,
            fetchedAtUtc = fetchedAtUtc,
            isFallback = false,
        )
    }

    private fun sanitizeProxy(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("https://")) return null
        return trimmed
    }

    private fun fallbackWatchlist(): List<WatchToken> = listOf(
        WatchToken("solana", "SOL", "Wrapped SOL", PRESETS[0].mint, 60.61, 0.0, 0.0),
        WatchToken("jupiter-exchange-solana", "JUP", "Jupiter", PRESETS[1].mint, 0.145, 0.0, 0.0),
        WatchToken("bonk", "BONK", "Bonk", PRESETS[2].mint, 0.0000059, 0.0, 0.0),
        WatchToken("dogwifcoin", "WIF", "dogwifhat", PRESETS[3].mint, 0.24, 0.0, 0.0),
        WatchToken("raydium", "RAY", "Raydium", PRESETS[4].mint, 0.62, 0.0, 0.0),
    )

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 9000
            readTimeout = 9000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SeekerPulse-Android/1.0")
        }
        return conn.useInputStream()
    }

    private fun HttpURLConnection.useInputStream(): String {
        return try {
            if (responseCode !in 200..299) {
                throw IllegalStateException("HTTP $responseCode")
            }
            BufferedReader(InputStreamReader(inputStream)).use { it.readText() }
        } finally {
            disconnect()
        }
    }
}
