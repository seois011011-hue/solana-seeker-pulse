package io.seekerpulse.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import io.seekerpulse.app.data.CoinGeckoClient
import io.seekerpulse.app.domain.AlertCondition
import io.seekerpulse.app.domain.SafetyGrade
import io.seekerpulse.app.ui.theme.CautionAmber
import io.seekerpulse.app.ui.theme.DangerRed
import io.seekerpulse.app.ui.theme.SafeGreen
import io.seekerpulse.app.ui.theme.SeekerPulseTheme
import io.seekerpulse.app.ui.theme.SolanaMint

class MainActivity : ComponentActivity() {
    private var deepLinkHandler: ((String) -> Unit)? = null

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Permission result handled dynamically in AlertNotificationHelper */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            SeekerPulseTheme {
                val vm: MainViewModel = viewModel()
                deepLinkHandler = { mint -> vm.inspectFromDeepLink(mint) }
                handleDeepLinkIntent(intent)
                val state by vm.uiState.collectAsStateWithLifecycle()

                SeekerPulseApp(
                    state = state,
                    onSelectTab = vm::selectTab,
                    onSwitchCluster = vm::setCluster,
                    onConnect = { vm.connect(this) },
                    onDisconnect = vm::disconnect,
                    onSignAttestation = { vm.signCurrentAttestation(this) },
                    onRefreshWatchlist = vm::refreshWatchlist,
                    onQueryChange = vm::updateQueryMint,
                    onInspectToken = { mint ->
                        vm.selectTab(1)
                        vm.inspectToken(mint)
                    },
                    onAddAlert = vm::addAlertRule,
                    onToggleAlert = vm::toggleAlertRule,
                    onRemoveAlert = vm::removeAlertRule,
                    onTriggerTestAlert = vm::triggerTestNotification,
                    onSaveProxy = vm::saveProxyUrl,
                    onRefreshWidget = vm::refreshWidgetBroadcast,
                )
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val mint = data.getQueryParameter("mint") ?: data.lastPathSegment
        if (!mint.isNullOrBlank() && mint.length >= 20) {
            deepLinkHandler?.invoke(mint)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeekerPulseApp(
    state: SeekerPulseUiState,
    onSelectTab: (Int) -> Unit,
    onSwitchCluster: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSignAttestation: () -> Unit,
    onRefreshWatchlist: () -> Unit,
    onQueryChange: (String) -> Unit,
    onInspectToken: (String) -> Unit,
    onAddAlert: (String, String, AlertCondition, Double) -> Unit,
    onToggleAlert: (String) -> Unit,
    onRemoveAlert: (String) -> Unit,
    onTriggerTestAlert: () -> Unit,
    onSaveProxy: (String) -> Unit,
    onRefreshWidget: () -> Unit,
) {
    val tabs = listOf("Pulse", "Scan", "Alerts", "Seeker")
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("SeekerPulse", fontWeight = FontWeight.Bold)
                        Text(
                            "Data by CoinGecko API • Solana Native",
                            style = MaterialTheme.typography.labelSmall,
                            color = SolanaMint,
                        )
                    }
                },
                actions = {
                    FilterChip(
                        selected = state.cluster == "solana:mainnet",
                        onClick = {
                            onSwitchCluster(
                                if (state.cluster == "solana:devnet") "solana:mainnet" else "solana:devnet",
                            )
                        },
                        label = {
                            Text(if (state.cluster == "solana:devnet") "Devnet" else "Mainnet")
                        },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { idx, label ->
                    NavigationBarItem(
                        selected = state.selectedTab == idx,
                        onClick = { onSelectTab(idx) },
                        icon = { Text(label.take(1), fontWeight = FontWeight.Bold) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            WalletHeaderCard(
                state = state,
                onConnect = onConnect,
                onDisconnect = onDisconnect,
            )
            Spacer(modifier = Modifier.height(10.dp))
            when (state.selectedTab) {
                0 -> PulseTab(state, onRefreshWatchlist, onInspectToken)
                1 -> ScanTab(state, onQueryChange, onInspectToken, onSignAttestation)
                2 -> AlertsTab(state, onAddAlert, onToggleAlert, onRemoveAlert, onTriggerTestAlert)
                else -> SeekerSettingsTab(state, onSaveProxy, onRefreshWidget)
            }
        }
    }
}

@Composable
private fun WalletHeaderCard(
    state: SeekerPulseUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.walletAddress == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mobile Wallet Adapter / Seeker Connect", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Connect Fake Wallet (Devnet) or Seed Vault (Mainnet)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SeekerConnectButton(onClick = onConnect, enabled = !state.isWalletBusy)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Wallet: ${state.walletAddress.take(6)}...${state.walletAddress.takeLast(6)}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = SolanaMint,
                        )
                        val sum = state.walletSummary
                        if (sum != null) {
                            val balStr = sum.solBalance?.let { "${"%.4f".format(it)} SOL" } ?: "-- SOL"
                            val seekerTag = if (sum.hasSeekerGenesisOrSkr) " | SGT/SKR Verified" else ""
                            Text(
                                "$balStr • ${sum.tokenAccountCount} SPL accounts$seekerTag",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    OutlinedButton(onClick = onDisconnect, enabled = !state.isWalletBusy) {
                        Text("Disconnect")
                    }
                }
            }
            state.walletMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PulseTab(
    state: SeekerPulseUiState,
    onRefresh: () -> Unit,
    onInspectToken: (String) -> Unit,
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Solana Live Pulse", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(state.watchlistSource, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onRefresh, enabled = !state.isWatchlistLoading) {
                    Text(if (state.isWatchlistLoading) "..." else "Refresh")
                }
            }
        }
        items(state.watchlist) { token ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onInspectToken(token.mint) },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${token.symbol} — ${token.name}", fontWeight = FontWeight.Bold)
                        Text(
                            token.mint.take(8) + "..." + token.mint.takeLast(6),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val priceFormatted = if (token.priceUsd < 0.01) "$${"%.6f".format(token.priceUsd)}" else "$${"%.3f".format(token.priceUsd)}"
                        Text(priceFormatted, fontWeight = FontWeight.Bold)
                        val deltaColor = if (token.change24hPct >= 0) SafeGreen else DangerRed
                        val sign = if (token.change24hPct >= 0) "+" else ""
                        Text("${sign}${"%.2f".format(token.change24hPct)}% 24h", color = deltaColor, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Text(
                "Tap any token to run live CoinGecko pool + Solana RPC safety checks. Data by CoinGecko API.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun ScanTab(
    state: SeekerPulseUiState,
    onQueryChange: (String) -> Unit,
    onInspect: (String) -> Unit,
    onSignAttestation: () -> Unit,
) {
    val ctx = LocalContext.current
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Scan & Check Before You Buy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = state.queryMint,
                onValueChange = onQueryChange,
                label = { Text("Solana SPL Mint Address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CoinGeckoClient.PRESETS) { p ->
                    FilterChip(
                        selected = state.queryMint == p.mint,
                        onClick = { onInspect(p.mint) },
                        label = { Text(p.symbol) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = { onInspect(state.queryMint) },
                enabled = !state.isInspecting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.isInspecting) "Querying CoinGecko + Solana RPC..." else "Run Live CoinGecko + RPC Audit")
            }
        }

        if (state.isInspecting) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        state.inspection?.let { insp ->
            item {
                val badgeColor = when (insp.safetyGrade) {
                    SafetyGrade.SAFE -> SafeGreen
                    SafetyGrade.CAUTION -> CautionAmber
                    SafetyGrade.DANGER -> DangerRed
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${insp.symbol} (${insp.name})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${insp.safetyGrade.name} ${insp.safetyScore}/100",
                                color = badgeColor,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text("Spot Price: $${"%.6f".format(insp.priceUsd)} (${"%.2f".format(insp.change24hPct)}% 24h)")
                        Text("Pool TVL: $${"%.0f".format(insp.totalLiquidityUsd)} | 24h Vol: $${"%.0f".format(insp.volume24hUsd)}")
                        insp.topPool?.let { pool ->
                            Text("Top Pool: ${pool.pairName} on ${pool.dexName} (${pool.buys24h} buys / ${pool.sells24h} sells)")
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            "Mint Auth: ${fmtBool(insp.mintAuthorityActive)} | Freeze Auth: ${fmtBool(insp.freezeAuthorityActive)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        insp.top10HolderPct?.let {
                            Text("Top-10 Holders Share: ${"%.2f".format(it)}%", style = MaterialTheme.typography.bodySmall)
                        }
                        insp.reasons.forEach { r ->
                            Text("• $r", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Source: ${insp.sourceUrl} | Data by CoinGecko API",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onSignAttestation,
                                enabled = state.walletAddress != null && !state.isWalletBusy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(if (state.walletAddress != null) "Sign Safety Attestation" else "Connect Wallet to Sign")
                            }
                            OutlinedButton(
                                onClick = {
                                    val payUri = Uri.parse("solana:${insp.mint}")
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, payUri)) }
                                },
                            ) {
                                Text("Solana URI")
                            }
                        }
                        state.lastSignature?.let { sig ->
                            Text(
                                "Signed MWA Attestation: ${sig.take(28)}...",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                color = SolanaMint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsTab(
    state: SeekerPulseUiState,
    onAddAlert: (String, String, AlertCondition, Double) -> Unit,
    onToggleAlert: (String) -> Unit,
    onRemoveAlert: (String) -> Unit,
    onTriggerTestAlert: () -> Unit,
) {
    var symbolInput by remember { mutableStateOf("SOL") }
    var thresholdInput by remember { mutableStateOf("65.0") }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("On-Device CoinGecko Price & TVL Alerts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Runs background JobScheduler checks every 15 min & posts Android push notifications with deep-link into token audit.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onTriggerTestAlert, modifier = Modifier.fillMaxWidth()) {
                Text("Trigger Live Alert Notification Now")
            }
            state.alertStatus?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = SolanaMint)
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add Price-Above Alert Rule", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = symbolInput,
                            onValueChange = { symbolInput = it },
                            label = { Text("Symbol") },
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = thresholdInput,
                            onValueChange = { thresholdInput = it },
                            label = { Text("Target USD") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val thresh = thresholdInput.toDoubleOrNull() ?: 65.0
                            val mint = CoinGeckoClient.PRESETS.find { it.symbol.equals(symbolInput.trim(), true) }?.mint
                                ?: state.queryMint
                            onAddAlert(symbolInput.trim().uppercase(), mint, AlertCondition.PRICE_ABOVE, thresh)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Alert Rule")
                    }
                }
            }
        }

        items(state.alertRules, key = { it.id }) { rule ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${rule.symbol} — ${rule.condition.label}", fontWeight = FontWeight.Bold)
                        Text("Threshold: $${rule.threshold}", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = rule.enabled, onCheckedChange = { onToggleAlert(rule.id) })
                    OutlinedButton(onClick = { onRemoveAlert(rule.id) }, modifier = Modifier.padding(start = 6.dp)) {
                        Text("Del")
                    }
                }
            }
        }
    }
}

@Composable
private fun SeekerSettingsTab(
    state: SeekerPulseUiState,
    onSaveProxy: (String) -> Unit,
    onRefreshWidget: () -> Unit,
) {
    var proxyInput by remember(state.proxyBaseUrl) { mutableStateOf(state.proxyBaseUrl) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Seeker Home-Screen Widget", fontWeight = FontWeight.Bold)
                    Text(
                        "Long-press Seeker Home Screen -> Widgets -> SeekerPulse Live Ticker (4x2) for live SOL/JUP/BONK quotes & 1-tap refresh.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = onRefreshWidget) {
                        Text("Force Refresh Home Widget")
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zero-Key Security Model", fontWeight = FontWeight.Bold)
                    Text(
                        "No CoinGecko API key is ever bundled inside this APK. By default, SeekerPulse uses public CoinGecko / GeckoTerminal endpoints, or you can route via your own HTTPS relay below:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = proxyInput,
                        onValueChange = { proxyInput = it },
                        label = { Text("Optional HTTPS CoinGecko Proxy Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = { onSaveProxy(proxyInput) }) {
                        Text("Save Proxy Settings")
                    }
                }
            }
        }
        item {
            Text(
                "Data by CoinGecko API • Scaffolded from solana-mobile/templates/mobile/kotlin-compose-minimal • Built for Solana Seeker dApp Store.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun fmtBool(flag: Boolean?): String = when (flag) {
    true -> "ACTIVE (Risk)"
    false -> "Revoked"
    null -> "Unknown"
}
