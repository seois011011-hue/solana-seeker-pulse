package io.seekerpulse.app

import io.seekerpulse.app.data.CoinGeckoClient
import io.seekerpulse.app.data.SolanaRpcClient
import io.seekerpulse.app.domain.AlertCondition
import io.seekerpulse.app.domain.PriceAlertRule
import io.seekerpulse.app.domain.SafetyGrade
import io.seekerpulse.app.domain.TokenInspection
import io.seekerpulse.app.domain.TokenSafetyScorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekerPulseUnitTest {

    @Test
    fun parseWatchlistJson_extractsLivePricesAndDeltas() {
        val sample = """
            {
              "solana": {"usd": 60.61, "usd_24h_change": 3.45, "usd_24h_vol": 1200000000},
              "jupiter-exchange-solana": {"usd": 0.145, "usd_24h_change": -1.2, "usd_24h_vol": 45000000}
            }
        """.trimIndent()
        val parsed = CoinGeckoClient.parseWatchlistJson(sample)
        assertEquals(2, parsed.size)
        assertEquals("SOL", parsed[0].symbol)
        assertEquals(60.61, parsed[0].priceUsd, 0.0001)
        assertEquals("JUP", parsed[1].symbol)
        assertEquals(-1.2, parsed[1].change24hPct, 0.0001)
    }

    @Test
    fun parseGeckoTerminalToken_parsesPoolMetrics() {
        val tokenJson = """
            {"data":{"attributes":{"symbol":"JUP","name":"Jupiter","price_usd":"0.145","total_reserve_in_usd":"5200000","fdv_usd":"1450000000","volume_usd":{"h24":"9800000"}}}}
        """.trimIndent()
        val poolsJson = """
            {"data":[{"id":"solana_pool1","attributes":{"address":"Pool111","name":"JUP / USDC","reserve_in_usd":"3100000","price_change_percentage":{"h24":"4.2"},"volume_usd":{"h24":"6400000"},"transactions":{"h24":{"buys":1200,"sells":850}}},"relationships":{"dex":{"data":{"id":"orca"}}}}]}
        """.trimIndent()
        val res = CoinGeckoClient.parseGeckoTerminalToken("JUPyiwrY", tokenJson, poolsJson, "https://api.geckoterminal.com", "2026-12-07T00:00:00Z")
        assertEquals("JUP", res.symbol)
        assertEquals(5_200_000.0, res.totalLiquidityUsd, 1.0)
        assertNotNull(res.topPool)
        assertEquals("orca", res.topPool?.dexName)
        assertEquals(1200, res.topPool?.buys24h)
    }

    @Test
    fun parseMintAuthorityAndTopHolders_detectsRevokedAndConcentration() {
        val mintJson = """
            {"result":{"value":{"data":{"parsed":{"info":{"mintAuthority":null,"freezeAuthority":"FreezeKey111"}}}}}}
        """.trimIndent()
        val (mintActive, freezeActive) = SolanaRpcClient.parseMintAuthority(mintJson)
        assertEquals(false, mintActive)
        assertEquals(true, freezeActive)

        val supplyJson = """{"result":{"value":{"uiAmountString":"1000.0"}}}"""
        val largestJson = """{"result":{"value":[{"uiAmountString":"500.0"},{"uiAmountString":"200.0"}]}}"""
        val pct = SolanaRpcClient.parseTop10Concentration(supplyJson, largestJson)
        assertNotNull(pct)
        assertEquals(70.0, pct!!, 0.01)
    }

    @Test
    fun safetyScorer_gradesSafeVsDangerAndChecksAlerts() {
        val safe = TokenSafetyScorer.evaluate(
            mintAuthorityActive = false,
            freezeAuthorityActive = false,
            liquidityUsd = 1_500_000.0,
            volume24hUsd = 800_000.0,
            top10HolderPct = 22.0,
            buys24h = 500,
            sells24h = 400,
        )
        assertEquals(SafetyGrade.SAFE, safe.grade)
        assertTrue(safe.score >= 90)

        val danger = TokenSafetyScorer.evaluate(
            mintAuthorityActive = true,
            freezeAuthorityActive = true,
            liquidityUsd = 4_000.0,
            volume24hUsd = 500.0,
            top10HolderPct = 88.0,
            buys24h = 10,
            sells24h = 60,
        )
        assertEquals(SafetyGrade.DANGER, danger.grade)
        assertTrue(danger.score < 35)

        val rule = PriceAlertRule("1", "SOL", "So11", AlertCondition.PRICE_ABOVE, 60.0, true)
        assertTrue(TokenSafetyScorer.isTriggered(rule, 60.61, 100_000.0))
        assertFalse(TokenSafetyScorer.isTriggered(rule, 55.0, 100_000.0))
    }

    @Test
    fun attestationMessage_containsAttributionAndCoinGeckoPrice() {
        val insp = TokenInspection(
            mint = "So11111111111111111111111111111111111111112",
            symbol = "SOL",
            name = "Wrapped SOL",
            priceUsd = 60.61,
            change24hPct = 1.5,
            fdvUsd = 0.0,
            volume24hUsd = 1000000.0,
            totalLiquidityUsd = 5000000.0,
            topPool = null,
            mintAuthorityActive = false,
            freezeAuthorityActive = false,
            top10HolderPct = 18.0,
            safetyGrade = SafetyGrade.SAFE,
            safetyScore = 100,
            reasons = emptyList(),
            sourceUrl = "https://api.geckoterminal.com",
            fetchedAtUtc = "2026-12-07T00:00:00Z",
        )
        val msg = TokenSafetyScorer.buildAttestationMessage(insp, "Wallet123")
        assertTrue(msg.contains("Data by CoinGecko API"))
        assertTrue(msg.contains("SOL"))
        assertTrue(msg.contains("SAFE (100/100)"))
    }
}
