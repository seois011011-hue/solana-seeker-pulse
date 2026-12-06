# SeekerPulse — Native Seeker Mobile Token Safety, Widget & Alerts

**Native Android (Kotlin + Jetpack Compose + Seeker Connect MWA)** token safety scanner, **4x2 home-screen ticker widget**, and **15-minute CoinGecko push alert companion** built specifically for **Solana Seeker** (`io.seekerpulse.app`).

Scaffolded directly from Solana Mobile's official template (`solana-mobile/templates/mobile/kotlin-compose-minimal` at `44efac78`) starting **December 7, 2026** for the **Superteam x CoinGecko: Long Tail Hackathon** (**Seeker Mobile Apps** track).

- **Signed Release APK (Sideload-Ready):** [`SeekerPulse-v1.0.0-release.apk`](https://github.com/seois011011-hue/solana-seeker-pulse/releases/download/v1.0.0/SeekerPulse-v1.0.0-release.apk)
- **HD Walkthrough Video (1080p):** https://youtu.be/YRHhuf7wei8 (source: [`demo/seekerpulse-demo.mp4`](./demo/seekerpulse-demo.mp4))
- **Companion Site & Digital Asset Links:** https://seois011011-hue.github.io/solana-seeker-pulse/
- **dApp Store Publishing Manifest:** [`dapp-store/config.yaml`](./dapp-store/config.yaml)

> **Data by CoinGecko API** — Every price quote, pool metric, home-screen widget card, push alert, and signed attestation explicitly attributes [CoinGecko API](https://www.coingecko.com/en/api).

---

## Screenshots

![SeekerPulse MWA Connect & Live Pulse](./docs/screenshots/01-pulse-mwa.png)
![SeekerPulse CoinGecko Pool & RPC Safety Scan](./docs/screenshots/02-scan-safety.png)
![SeekerPulse 4x2 Home Widget & Push Alerts](./docs/screenshots/03-widget-alerts.png)

---

## How CoinGecko API is Used

- **Live Watchlist & Home-Screen Ticker Widget (`CoinGeckoClient.kt`):** Queries `api.coingecko.com/api/v3/simple/price` (for `SOL`, `JUP`, `BONK`, `WIF`, `RAY` USD price, 24h `%` change, and 24h volume) to populate both the in-app **Pulse** tab and the native Android **4x2 AppWidget** (`SeekerPulseWidgetProvider.kt`).
- **Pre-Buy DEX Pool & Orderflow Inspection (`CoinGeckoClient.kt`):** Queries `api.geckoterminal.com/api/v2/networks/solana/tokens/{mint}` and `/pools` to pull live USD price, FDV, total reserve TVL, top DEX pool identity, and 24h buy/sell transaction counts.
- **Zero Bundled Keys Architecture:** No CoinGecko API key ships inside the `.apk` or repository. By default, calls target public CoinGecko / GeckoTerminal endpoints; users can configure their own optional HTTPS relay endpoint inside **Settings** (`SharedPreferences`).
- **Attribution:** `"Data by CoinGecko API"` is displayed in the app header, scan cards, push notifications, signed MWA attestation payload, and home-screen widget footer.

---

## How Solana is Used

- **Mobile Wallet Adapter / Seeker Connect (`MainViewModel.kt`, `MainActivity.kt`):** Integrates `com.solanamobile:seeker-connect:0.2.0` (`SeekerConnect`, `MwaSeekerLink`, `SharedPreferencesAuthorizationCache`, `SeekerConnectDialogState`) with 1-tap switching between **`solana:devnet`** (for Fake Wallet verification) and **`solana:mainnet`** (Seed Vault / Phantom on Seeker).
- **Cryptographic Safety Attestations (`signMessages`):** After running a live CoinGecko + RPC safety scan, users sign a structured attestation containing the wallet address, SPL mint, CoinGecko spot price, pool liquidity, safety grade (`SAFE` / `CAUTION` / `DANGER`), and UTC timestamp.
- **Live On-Chain SPL Authority & Holder Inspection (`SolanaRpcClient.kt`):** Calls Solana Mainnet JSON-RPC (`getAccountInfo` `jsonParsed`, `getTokenSupply`, `getTokenLargestAccounts`) to detect active `mintAuthority` / `freezeAuthority` and Top-10 holder concentration `%`. Also inspects `getBalance` and `getTokenAccountsByOwner` (across SPL Token & Token-2022) to detect **Seeker Genesis Token (`SGT`) / `SKR`** holdings.
- **Phone-Native Capabilities:** Deep links (`seekerpulse://token?mint=...` and `solana:` URI launch), Android **AppWidgetProvider** home-screen widget, and periodic **JobScheduler** push alerts (`AlertNotificationHelper.kt`, `PriceAlertJobService.kt`).

---

## Judge Quick Test & Build Steps

1. **Install APK:** Download [`SeekerPulse-v1.0.0-release.apk`](https://github.com/seois011011-hue/solana-seeker-pulse/releases/download/v1.0.0/SeekerPulse-v1.0.0-release.apk) on Seeker / Android emulator (with Solana Mobile Fake Wallet installed on Devnet).
2. **Connect & Sign:** Tap **Connect** (`Devnet` chip selected by default for Fake Wallet, or toggle to `Mainnet`), switch to **Scan**, run a scan on `JUP` or any SPL mint, and tap **Sign Safety Attestation**.
3. **Test Alerts & Widget:** Open **Alerts** -> tap **Trigger Live Alert Notification Now** and tap the Android notification to deep-link back into the inspected mint. Long-press launcher -> **Widgets** -> add **SeekerPulse Live Ticker**.
4. **Build Locally (JDK 17 + Android SDK):**
   ```bash
   cp .env.example .env
   ./gradlew testDebugUnitTest assembleRelease
   ```

MIT License.
