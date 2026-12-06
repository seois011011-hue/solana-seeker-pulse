package io.seekerpulse.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class OnChainMintSafety(
    val mintAuthorityActive: Boolean?,
    val freezeAuthorityActive: Boolean?,
    val top10HolderPct: Double?,
)

data class WalletOnChainState(
    val solBalance: Double?,
    val tokenAccountCount: Int,
    val hasSeekerGenesisOrSkr: Boolean,
)

object SolanaRpcClient {
    const val MAINNET_RPC = "https://api.mainnet-beta.solana.com"
    const val DEVNET_RPC = "https://api.devnet.solana.com"

    // Official SKR & Seeker Genesis Token program/mint markers checked read-only
    private val SEEKER_RELATED_MINTS = setOf(
        "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
        "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4",
    )

    fun rpcUrlForCluster(cluster: String): String =
        if (cluster == "solana:devnet") DEVNET_RPC else MAINNET_RPC

    fun inspectMintOnMainnet(mint: String): OnChainMintSafety {
        var mintActive: Boolean? = null
        var freezeActive: Boolean? = null
        var top10Pct: Double? = null

        runCatching {
            val accResp = rpcCall(
                MAINNET_RPC,
                "getAccountInfo",
                JSONArray().put(mint).put(JSONObject().put("encoding", "jsonParsed")),
            )
            val parsed = parseMintAuthority(accResp)
            mintActive = parsed.first
            freezeActive = parsed.second
        }

        runCatching {
            val supplyResp = rpcCall(MAINNET_RPC, "getTokenSupply", JSONArray().put(mint))
            val holdersResp = rpcCall(MAINNET_RPC, "getTokenLargestAccounts", JSONArray().put(mint))
            top10Pct = parseTop10Concentration(supplyResp, holdersResp)
        }

        return OnChainMintSafety(
            mintAuthorityActive = mintActive,
            freezeAuthorityActive = freezeActive,
            top10HolderPct = top10Pct,
        )
    }

    fun fetchWalletState(address: String, cluster: String): WalletOnChainState {
        val rpcUrl = rpcUrlForCluster(cluster)
        var solBalance: Double? = null
        var splCount = 0
        var hasSeekerBadge = false

        runCatching {
            val balResp = rpcCall(rpcUrl, "getBalance", JSONArray().put(address))
            val lamports = JSONObject(balResp).optJSONObject("result")?.optLong("value", -1L) ?: -1L
            if (lamports >= 0L) solBalance = lamports / 1_000_000_000.0
        }

        val programs = listOf(
            "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
            "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
        )
        for (prog in programs) {
            runCatching {
                val tokResp = rpcCall(
                    rpcUrl,
                    "getTokenAccountsByOwner",
                    JSONArray()
                        .put(address)
                        .put(JSONObject().put("programId", prog))
                        .put(JSONObject().put("encoding", "jsonParsed")),
                )
                val list = JSONObject(tokResp).optJSONObject("result")?.optJSONArray("value")
                if (list != null) {
                    splCount += list.length()
                    for (i in 0 until list.length()) {
                        val mintStr = list.optJSONObject(i)
                            ?.optJSONObject("account")
                            ?.optJSONObject("data")
                            ?.optJSONObject("parsed")
                            ?.optJSONObject("info")
                            ?.optString("mint", "")
                            ?: ""
                        if (mintStr in SEEKER_RELATED_MINTS) {
                            hasSeekerBadge = true
                        }
                    }
                }
            }
        }

        return WalletOnChainState(
            solBalance = solBalance,
            tokenAccountCount = splCount,
            hasSeekerGenesisOrSkr = hasSeekerBadge,
        )
    }

    fun parseMintAuthority(rawRpcJson: String): Pair<Boolean?, Boolean?> {
        val info = JSONObject(rawRpcJson)
            .optJSONObject("result")
            ?.optJSONObject("value")
            ?.optJSONObject("data")
            ?.optJSONObject("parsed")
            ?.optJSONObject("info")
            ?: return null to null

        val mintAuth = info.opt("mintAuthority")
        val freezeAuth = info.opt("freezeAuthority")
        val mintActive = mintAuth != null && mintAuth != JSONObject.NULL && mintAuth.toString().isNotBlank()
        val freezeActive = freezeAuth != null && freezeAuth != JSONObject.NULL && freezeAuth.toString().isNotBlank()
        return mintActive to freezeActive
    }

    fun parseTop10Concentration(supplyRpcJson: String, largestRpcJson: String): Double? {
        val total = JSONObject(supplyRpcJson)
            .optJSONObject("result")
            ?.optJSONObject("value")
            ?.optString("uiAmountString", "0")
            ?.toDoubleOrNull()
            ?: return null
        if (total <= 0.0) return null

        val list = JSONObject(largestRpcJson)
            .optJSONObject("result")
            ?.optJSONArray("value")
            ?: return null
        var sum = 0.0
        val cap = minOf(10, list.length())
        for (i in 0 until cap) {
            val item = list.optJSONObject(i) ?: continue
            val ui = item.optString("uiAmountString", "0").toDoubleOrNull() ?: item.optDouble("uiAmount", 0.0)
            sum += ui
        }
        return ((sum / total) * 100.0).coerceIn(0.0, 100.0)
    }

    private fun rpcCall(rpcUrl: String, method: String, params: JSONArray): String {
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 1)
            .put("method", method)
            .put("params", params)
            .toString()

        val conn = (URL(rpcUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 9000
            readTimeout = 9000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("RPC HTTP ${conn.responseCode}")
            }
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
