package io.seekerpulse.app.domain

data class WatchToken(
    val id: String,
    val symbol: String,
    val name: String,
    val mint: String,
    val priceUsd: Double,
    val change24hPct: Double,
    val volume24hUsd: Double,
)

data class PoolMetrics(
    val poolAddress: String,
    val dexName: String,
    val pairName: String,
    val liquidityUsd: Double,
    val volume24hUsd: Double,
    val buys24h: Int,
    val sells24h: Int,
)

data class TokenInspection(
    val mint: String,
    val symbol: String,
    val name: String,
    val priceUsd: Double,
    val change24hPct: Double,
    val fdvUsd: Double,
    val volume24hUsd: Double,
    val totalLiquidityUsd: Double,
    val topPool: PoolMetrics?,
    val mintAuthorityActive: Boolean?,
    val freezeAuthorityActive: Boolean?,
    val top10HolderPct: Double?,
    val safetyGrade: SafetyGrade,
    val safetyScore: Int,
    val reasons: List<String>,
    val sourceUrl: String,
    val fetchedAtUtc: String,
    val isFallback: Boolean = false,
)

enum class SafetyGrade {
    SAFE,
    CAUTION,
    DANGER,
}

enum class AlertCondition(val label: String) {
    PRICE_ABOVE("Price Above USD"),
    PRICE_BELOW("Price Below USD"),
    TVL_BELOW("Pool TVL Below USD"),
}

data class PriceAlertRule(
    val id: String,
    val symbol: String,
    val mint: String,
    val condition: AlertCondition,
    val threshold: Double,
    val enabled: Boolean = true,
)

data class WalletPortfolioSummary(
    val cluster: String,
    val address: String,
    val solBalance: Double?,
    val tokenAccountCount: Int,
    val hasSeekerGenesisOrSkr: Boolean,
    val statusNote: String,
)
