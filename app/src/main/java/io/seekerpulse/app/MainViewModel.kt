package io.seekerpulse.app

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import io.seekerpulse.app.alerts.AlertNotificationHelper
import io.seekerpulse.app.alerts.AlertRepository
import io.seekerpulse.app.alerts.PriceAlertJobService
import io.seekerpulse.app.data.CoinGeckoClient
import io.seekerpulse.app.data.SolanaRpcClient
import io.seekerpulse.app.domain.AlertCondition
import io.seekerpulse.app.domain.PriceAlertRule
import io.seekerpulse.app.domain.TokenInspection
import io.seekerpulse.app.domain.TokenSafetyScorer
import io.seekerpulse.app.domain.WalletPortfolioSummary
import io.seekerpulse.app.domain.WatchToken
import io.seekerpulse.app.widget.SeekerPulseWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class SeekerPulseUiState(
    val selectedTab: Int = 0,
    val cluster: String = "solana:devnet",
    val walletAddress: String? = null,
    val walletSummary: WalletPortfolioSummary? = null,
    val isWalletBusy: Boolean = false,
    val walletMessage: String? = null,
    val lastSignature: String? = null,
    val watchlist: List<WatchToken> = emptyList(),
    val watchlistSource: String = "Loading live CoinGecko data...",
    val isWatchlistLoading: Boolean = false,
    val queryMint: String = CoinGeckoClient.PRESETS[1].mint,
    val inspection: TokenInspection? = null,
    val isInspecting: Boolean = false,
    val alertRules: List<PriceAlertRule> = emptyList(),
    val alertStatus: String? = null,
    val proxyBaseUrl: String = "",
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val dialogs = SeekerConnectDialogState()

    private val appContext = application.applicationContext
    private val cache = SharedPreferencesAuthorizationCache(application)
    private var devnetAddress: String? = null
    private var mainnetAddress: String? = null

    private val devnetClient = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("SeekerPulse", "https://seois011011-hue.github.io/solana-seeker-pulse", "favicon.ico"),
            chain = "solana:devnet",
        ),
        MwaSeekerLink(application),
        cache,
        dialogs,
    )

    private val mainnetClient = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("SeekerPulse", "https://seois011011-hue.github.io/solana-seeker-pulse", "favicon.ico"),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(application),
        cache,
        dialogs,
    )

    private val _uiState = MutableStateFlow(
        SeekerPulseUiState(
            alertRules = AlertRepository.loadRules(appContext),
            proxyBaseUrl = AlertRepository.loadProxyUrl(appContext),
        ),
    )
    val uiState: StateFlow<SeekerPulseUiState> = _uiState.asStateFlow()

    init {
        devnetClient.authorization.onEach { auth ->
            val addr = auth?.accounts?.firstOrNull()?.address
            devnetAddress = addr
            if (_uiState.value.cluster == "solana:devnet") {
                onAuthorizationChanged(addr)
            }
        }.launchIn(viewModelScope)

        mainnetClient.authorization.onEach { auth ->
            val addr = auth?.accounts?.firstOrNull()?.address
            mainnetAddress = addr
            if (_uiState.value.cluster == "solana:mainnet") {
                onAuthorizationChanged(addr)
            }
        }.launchIn(viewModelScope)

        viewModelScope.launch {
            runCatching { devnetClient.restore() }
            runCatching { mainnetClient.restore() }
        }
        AlertNotificationHelper.ensureChannel(appContext)
        PriceAlertJobService.schedulePeriodic(appContext)
        refreshWatchlist()
        inspectToken(_uiState.value.queryMint)
    }

    private fun activeClient(): SeekerConnect =
        if (_uiState.value.cluster == "solana:mainnet") mainnetClient else devnetClient

    private fun onAuthorizationChanged(address: String?) {
        _uiState.update { it.copy(walletAddress = address, walletSummary = null) }
        if (!address.isNullOrBlank()) {
            refreshWalletSummary(address)
        }
    }

    fun selectTab(tab: Int) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setCluster(cluster: String) {
        if (cluster == _uiState.value.cluster) return
        _uiState.update { it.copy(cluster = cluster, walletAddress = null, walletSummary = null, walletMessage = "Switched MWA cluster to $cluster") }
        val addr = if (cluster == "solana:mainnet") mainnetAddress else devnetAddress
        if (!addr.isNullOrBlank()) {
            onAuthorizationChanged(addr)
        }
    }

    fun updateQueryMint(mint: String) {
        _uiState.update { it.copy(queryMint = mint) }
    }

    fun inspectFromDeepLink(mint: String) {
        val cleaned = mint.trim()
        if (cleaned.isNotEmpty()) {
            _uiState.update { it.copy(selectedTab = 1, queryMint = cleaned) }
            inspectToken(cleaned)
        }
    }

    fun refreshWatchlist() {
        viewModelScope.launch {
            _uiState.update { it.copy(isWatchlistLoading = true) }
            val proxy = _uiState.value.proxyBaseUrl
            val (tokens, sourceNote) = withContext(Dispatchers.IO) {
                CoinGeckoClient.fetchWatchlist(proxy)
            }
            _uiState.update {
                it.copy(
                    watchlist = tokens,
                    watchlistSource = sourceNote,
                    isWatchlistLoading = false,
                )
            }
            refreshWidgetBroadcast()
        }
    }

    fun inspectToken(mintInput: String = _uiState.value.queryMint) {
        val mint = mintInput.trim()
        if (mint.length < 20) {
            _uiState.update { it.copy(walletMessage = "Enter a valid Solana SPL token mint address") }
            return
        }
        _uiState.update { it.copy(queryMint = mint, isInspecting = true) }
        viewModelScope.launch {
            val proxy = _uiState.value.proxyBaseUrl
            val result = withContext(Dispatchers.IO) {
                val market = CoinGeckoClient.fetchTokenMarket(mint, proxy)
                val rpc = SolanaRpcClient.inspectMintOnMainnet(mint)
                val assessment = TokenSafetyScorer.evaluate(
                    mintAuthorityActive = rpc.mintAuthorityActive,
                    freezeAuthorityActive = rpc.freezeAuthorityActive,
                    liquidityUsd = market.totalLiquidityUsd,
                    volume24hUsd = market.volume24hUsd,
                    top10HolderPct = rpc.top10HolderPct,
                    buys24h = market.topPool?.buys24h ?: 0,
                    sells24h = market.topPool?.sells24h ?: 0,
                )
                TokenInspection(
                    mint = mint,
                    symbol = market.symbol,
                    name = market.name,
                    priceUsd = market.priceUsd,
                    change24hPct = market.change24hPct,
                    fdvUsd = market.fdvUsd,
                    volume24hUsd = market.volume24hUsd,
                    totalLiquidityUsd = market.totalLiquidityUsd,
                    topPool = market.topPool,
                    mintAuthorityActive = rpc.mintAuthorityActive,
                    freezeAuthorityActive = rpc.freezeAuthorityActive,
                    top10HolderPct = rpc.top10HolderPct,
                    safetyGrade = assessment.grade,
                    safetyScore = assessment.score,
                    reasons = assessment.reasons,
                    sourceUrl = market.sourceUrl,
                    fetchedAtUtc = market.fetchedAtUtc,
                    isFallback = market.isFallback,
                )
            }
            _uiState.update { it.copy(inspection = result, isInspecting = false) }
        }
    }

    private fun refreshWalletSummary(address: String) {
        val cluster = _uiState.value.cluster
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                val state = SolanaRpcClient.fetchWalletState(address, cluster)
                WalletPortfolioSummary(
                    cluster = cluster,
                    address = address,
                    solBalance = state.solBalance,
                    tokenAccountCount = state.tokenAccountCount,
                    hasSeekerGenesisOrSkr = state.hasSeekerGenesisOrSkr,
                    statusNote = "Verified via ${SolanaRpcClient.rpcUrlForCluster(cluster)}",
                )
            }
            _uiState.update { it.copy(walletSummary = summary) }
        }
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        performWallet {
            activeClient().connect(host)
            "Connected on ${_uiState.value.cluster}"
        }
    }

    fun signCurrentAttestation(host: ComponentActivity) = host.lifecycleScope.launch {
        val address = _uiState.value.walletAddress ?: return@launch
        val inspection = _uiState.value.inspection ?: return@launch
        val payload = TokenSafetyScorer.buildAttestationMessage(inspection, address)
        performWallet {
            val sig = activeClient().signMessages(host, listOf(address), listOf(payload.encodeToByteArray())).single()
            val encoded = Base58.encodeToString(sig)
            _uiState.update { it.copy(lastSignature = encoded) }
            "Attestation signed (${encoded.take(12)}...)"
        }
    }

    fun disconnect() = viewModelScope.launch {
        performWallet {
            activeClient().disconnect()
            _uiState.update { it.copy(lastSignature = null, walletSummary = null) }
            "Disconnected wallet"
        }
    }

    private suspend fun performWallet(action: suspend () -> String?) {
        _uiState.update { it.copy(isWalletBusy = true, walletMessage = null) }
        try {
            val msg = action()
            _uiState.update { it.copy(walletMessage = msg) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(walletMessage = "MWA error: ${e.code}") }
        } catch (e: Exception) {
            _uiState.update { it.copy(walletMessage = "Wallet error: ${e.message ?: "unknown"}") }
        } finally {
            _uiState.update { it.copy(isWalletBusy = false) }
        }
    }

    fun addAlertRule(symbol: String, mint: String, condition: AlertCondition, threshold: Double) {
        val updated = _uiState.value.alertRules + PriceAlertRule(
            id = UUID.randomUUID().toString(),
            symbol = symbol.ifBlank { mint.take(4).uppercase() },
            mint = mint.trim(),
            condition = condition,
            threshold = threshold,
            enabled = true,
        )
        AlertRepository.saveRules(appContext, updated)
        _uiState.update { it.copy(alertRules = updated, alertStatus = "Added rule for $symbol") }
    }

    fun toggleAlertRule(id: String) {
        val updated = _uiState.value.alertRules.map {
            if (it.id == id) it.copy(enabled = !it.enabled) else it
        }
        AlertRepository.saveRules(appContext, updated)
        _uiState.update { it.copy(alertRules = updated) }
    }

    fun removeAlertRule(id: String) {
        val updated = _uiState.value.alertRules.filterNot { it.id == id }
        AlertRepository.saveRules(appContext, updated)
        _uiState.update { it.copy(alertRules = updated) }
    }

    fun triggerTestNotification() {
        val insp = _uiState.value.inspection
        val sym = insp?.symbol ?: "SOL"
        val mint = insp?.mint ?: CoinGeckoClient.PRESETS[0].mint
        val price = insp?.priceUsd ?: 60.61
        val tvl = insp?.totalLiquidityUsd ?: 0.0
        val ok = AlertNotificationHelper.sendAlertNotification(
            context = appContext,
            notificationId = 4001,
            title = "SeekerPulse Alert: $sym",
            body = "Spot $${"%.6f".format(price)} | Pool TVL $${"%.0f".format(tvl)}",
            mint = mint,
        )
        _uiState.update {
            it.copy(
                alertStatus = if (ok) {
                    "Notification posted! Tap it to deep-link into $sym"
                } else {
                    "Grant notification permission in Android prompt to post system alert"
                },
            )
        }
    }

    fun saveProxyUrl(url: String) {
        AlertRepository.saveProxyUrl(appContext, url)
        _uiState.update { it.copy(proxyBaseUrl = url.trim(), walletMessage = "Saved custom CoinGecko proxy endpoint") }
        refreshWatchlist()
    }

    fun refreshWidgetBroadcast() {
        val intent = Intent(appContext, SeekerPulseWidgetProvider::class.java).apply {
            action = SeekerPulseWidgetProvider.ACTION_REFRESH
        }
        appContext.sendBroadcast(intent)
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = mgr.getAppWidgetIds(ComponentName(appContext, SeekerPulseWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            val updateIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                component = ComponentName(appContext, SeekerPulseWidgetProvider::class.java)
            }
            appContext.sendBroadcast(updateIntent)
        }
    }
}
