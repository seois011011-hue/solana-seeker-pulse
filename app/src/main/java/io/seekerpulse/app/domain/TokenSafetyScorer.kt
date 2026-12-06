package io.seekerpulse.app.domain

data class SafetyAssessment(
    val grade: SafetyGrade,
    val score: Int,
    val reasons: List<String>,
)

object TokenSafetyScorer {
    fun evaluate(
        mintAuthorityActive: Boolean?,
        freezeAuthorityActive: Boolean?,
        liquidityUsd: Double,
        volume24hUsd: Double,
        top10HolderPct: Double?,
        buys24h: Int,
        sells24h: Int,
    ): SafetyAssessment {
        var score = 100
        val reasons = mutableListOf<String>()

        if (mintAuthorityActive == true) {
            score -= 35
            reasons.add("Mint authority is still active (supply can be inflated)")
        } else if (mintAuthorityActive == false) {
            reasons.add("Mint authority revoked on-chain")
        }

        if (freezeAuthorityActive == true) {
            score -= 30
            reasons.add("Freeze authority is active (holder accounts can be frozen)")
        } else if (freezeAuthorityActive == false) {
            reasons.add("Freeze authority revoked on-chain")
        }

        if (liquidityUsd > 0.0 && liquidityUsd < 25_000.0) {
            score -= 30
            reasons.add("Low DEX pool liquidity (<$25k USD)")
        } else if (liquidityUsd in 25_000.0..99_999.0) {
            score -= 10
            reasons.add("Moderate DEX pool liquidity (<$100k USD)")
        } else if (liquidityUsd >= 100_000.0) {
            reasons.add("Deep DEX pool liquidity (>= $100k USD)")
        }

        if (volume24hUsd in 0.01..9_999.99) {
            score -= 10
            reasons.add("Thin 24h trading volume (<$10k USD)")
        }

        if (top10HolderPct != null) {
            if (top10HolderPct >= 75.0) {
                score -= 25
                reasons.add("High top-10 holder concentration (${"%.1f".format(top10HolderPct)}%)")
            } else if (top10HolderPct >= 45.0) {
                score -= 10
                reasons.add("Moderate top-10 holder share (${"%.1f".format(top10HolderPct)}%)")
            } else {
                reasons.add("Distributed top-10 supply (${"%.1f".format(top10HolderPct)}%)")
            }
        }

        val totalTx = buys24h + sells24h
        if (totalTx >= 25 && sells24h > buys24h * 2) {
            score -= 10
            reasons.add("Heavy 24h sell pressure ($sells24h sells vs $buys24h buys)")
        }

        val bounded = score.coerceIn(0, 100)
        val grade = when {
            bounded >= 75 && mintAuthorityActive != true && freezeAuthorityActive != true -> SafetyGrade.SAFE
            bounded >= 45 -> SafetyGrade.CAUTION
            else -> SafetyGrade.DANGER
        }
        return SafetyAssessment(grade = grade, score = bounded, reasons = reasons)
    }

    fun isTriggered(rule: PriceAlertRule, currentPriceUsd: Double, currentTvlUsd: Double): Boolean {
        if (!rule.enabled) return false
        return when (rule.condition) {
            AlertCondition.PRICE_ABOVE -> currentPriceUsd >= rule.threshold && currentPriceUsd > 0.0
            AlertCondition.PRICE_BELOW -> currentPriceUsd in 0.0000000001..rule.threshold
            AlertCondition.TVL_BELOW -> currentTvlUsd in 0.0000000001..rule.threshold
        }
    }

    fun buildAttestationMessage(inspection: TokenInspection, walletAddress: String): String {
        return buildString {
            appendLine("SeekerPulse Safety Attestation")
            appendLine("Wallet: $walletAddress")
            appendLine("Token: ${inspection.symbol} (${inspection.mint})")
            appendLine("CoinGecko Spot: $${"%.6f".format(inspection.priceUsd)}")
            appendLine("Pool Liquidity: $${"%.0f".format(inspection.totalLiquidityUsd)}")
            appendLine("Grade: ${inspection.safetyGrade.name} (${inspection.safetyScore}/100)")
            append("Timestamp: ${inspection.fetchedAtUtc} | Data by CoinGecko API")
        }
    }
}
