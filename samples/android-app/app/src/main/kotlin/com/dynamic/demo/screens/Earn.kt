package com.dynamic.demo.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dynamic.demo.AppColors
import com.dynamic.demo.AppTextStyles
import com.dynamic.demo.Sdk
import com.dynamic.demo.StepUpHost
import com.dynamic.demo.rememberStepUpGate
import com.dynamic.sdk.Wallet
import com.dynamic.sdk.YieldExecutionStep
import com.dynamic.sdk.YieldVaultDetails
import com.dynamic.sdk.YieldVaultPosition
import com.dynamic.sdk.YieldVaultReward
import com.dynamic.sdk.YieldVaultSummary
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Earn (yield vaults) for one EVM or Solana wallet. Top to bottom: the vaults
// where this wallet already holds funds, then every vault on the wallet's
// chain. Tapping a vault opens its position, rewards and deposit / withdraw /
// claim beneath it, with live step progress from onStepChange /
// onTransactionStepChange. A Solana action can be several transactions, each
// signed and confirmed in turn.

private data class EarnHolding(
    val vault: YieldVaultSummary,
    val details: YieldVaultDetails,
    val position: YieldVaultPosition,
)

private data class EarnVaultState(
    val details: YieldVaultDetails? = null,
    val position: YieldVaultPosition? = null,
    val rewards: List<YieldVaultReward> = emptyList(),
    val rewardsSupported: Boolean = true,
    val error: String? = null,
)

// Matches the JavaScript demo: these providers' rewards endpoints reject,
// which is different from having no rewards.
private val providersWithoutRewards = setOf("AAVE", "KAMINO")

// Vault lists and details are the same for every wallet and move slowly, so
// they're fetched once per few minutes however many times the screen opens.
private const val EARN_CACHE_MS = 300_000L
private var vaultListCache: Pair<Long, List<YieldVaultSummary>>? = null
private val detailsCache = mutableMapOf<String, Pair<Long, YieldVaultDetails>>()

private suspend fun vaultDetails(vaultId: String): YieldVaultDetails {
    detailsCache[vaultId]?.let { (at, details) ->
        if (System.currentTimeMillis() - at < EARN_CACHE_MS) return details
    }
    val details = Sdk.client.earn.getDetails(vaultId)
    detailsCache[vaultId] = System.currentTimeMillis() to details
    return details
}

private suspend fun earnVaults(chain: String): List<YieldVaultSummary> {
    val now = System.currentTimeMillis()
    val all = vaultListCache?.let { (at, list) -> if (now - at < EARN_CACHE_MS) list else null }
        ?: Sdk.client.earn.listVaults().also { vaultListCache = now to it }
    // A vault the API sends without a chainName predates Solana vaults, so it
    // is an EVM one.
    return all.filter { (it.chainName ?: "EVM").uppercase() == chain }
}

private suspend fun earnVaultState(
    vault: YieldVaultSummary,
    owner: String,
    knownDetails: YieldVaultDetails? = null,
    knownPosition: YieldVaultPosition? = null,
): EarnVaultState {
    var error: String? = null
    val details = knownDetails ?: try {
        vaultDetails(vault.vaultId)
    } catch (e: Exception) {
        error = "Couldn't load the vault: ${e.message}"
        null
    }
    val position = knownPosition ?: try {
        Sdk.client.earn.getPosition(vault.vaultId, owner)
    } catch (e: Exception) {
        if (error == null) error = "Couldn't load your position: ${e.message}"
        null
    }
    val provider = vault.provider ?: details?.provider
    val rewardsSupported = (provider ?: "").uppercase() !in providersWithoutRewards
    val rewards = if (!rewardsSupported) {
        emptyList()
    } else {
        try {
            Sdk.client.earn.getRewards(vault.vaultId, owner)
        } catch (_: Exception) {
            emptyList()
        }
    }
    return EarnVaultState(details, position, rewards, rewardsSupported, error)
}

// The vaults where `owner` holds funds. Asking per vault is a burst Dynamic's
// gateway can reject, so this asks once per chain for indexed earnings, then
// confirms each named vault with a live getPosition, one at a time. Indexed
// data can lag a fresh deposit, so `alsoCheck` forces vaults just acted on.
private suspend fun earnHoldings(
    vaults: List<YieldVaultSummary>,
    owner: String,
    alsoCheck: Set<String>,
): Pair<List<EarnHolding>, List<String>> {
    val failed = mutableListOf<Pair<String, String>>()
    val candidates = alsoCheck.toMutableSet()
    for (chainId in vaults.map { it.chainId }.toSortedSet()) {
        try {
            Sdk.client.earn.getEarnings(owner, chainId.toString()).vaults.forEach { entry ->
                entry.vaultId?.let { candidates.add(it) }
            }
        } catch (e: Exception) {
            failed.add("Earnings on chain $chainId" to (e.message ?: "unknown error"))
            vaults.filter { it.chainId == chainId }.forEach { candidates.add(it.vaultId) }
        }
    }
    val held = mutableListOf<EarnHolding>()
    for (vault in vaults.filter { candidates.contains(it.vaultId) }) {
        try {
            val position = Sdk.client.earn.getPosition(vault.vaultId, owner)
            if (position.assets.toBigDecimalOrNull()?.signum() == 1) {
                held.add(EarnHolding(vault, vaultDetails(vault.vaultId), position))
            }
        } catch (e: Exception) {
            failed.add("${vault.assetSymbol} · ${vault.curator}" to (e.message ?: "unknown error"))
        }
        delay(150)
    }
    held.sortWith(compareBy({ it.vault.assetSymbol }, { it.vault.curator }))
    val failures = failed.groupBy({ it.second }, { it.first })
        .map { (reason, names) -> "${names.sorted().joinToString(", ")}: $reason" }
        .sorted()
    return held to failures
}


private fun providerLabel(provider: String?): String = when (provider?.uppercase()) {
    "AAVE" -> "Aave"
    "KAMINO" -> "Kamino"
    "MORPHO" -> "Morpho"
    else -> provider ?: "this provider"
}

private fun chainName(chainId: Long): String =
    mapOf(
        1L to "Ethereum", 10L to "Optimism", 56L to "BNB Chain", 100L to "Gnosis",
        101L to "Solana Mainnet Beta", 102L to "Solana Testnet", 103L to "Solana Devnet",
        137L to "Polygon", 143L to "Monad", 988L to "Stable", 8453L to "Base",
        42161L to "Arbitrum", 43114L to "Avalanche", 59144L to "Linea",
        84532L to "Base Sepolia", 11155111L to "Sepolia",
    )[chainId] ?: "Chain $chainId"

private fun percent(value: Double?): String =
    value?.let { "%.2f%%".format(it * 100) } ?: "—"

private fun usd(value: Double?): String {
    if (value == null) return "—"
    val m = kotlin.math.abs(value)
    val (scaled, suffix) = when {
        m >= 1e9 -> value / 1e9 to "B"
        m >= 1e6 -> value / 1e6 to "M"
        m >= 1e3 -> value / 1e3 to "K"
        else -> value to ""
    }
    return "$%.2f$suffix".format(scaled)
}

private fun units(raw: String, decimals: Int): String =
    raw.toBigDecimalOrNull()
        ?.movePointLeft(decimals)
        ?.setScale(6, RoundingMode.DOWN)
        ?.stripTrailingZeros()
        ?.toPlainString()
        ?: raw

private enum class EarnAction(val label: String) {
    DEPOSIT("Deposit"), WITHDRAW("Withdraw"), CLAIM("Claim rewards")
}

@Composable
fun EarnView(
    wallet: Wallet,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val stepUp = rememberStepUpGate()

    var vaults by remember { mutableStateOf<List<YieldVaultSummary>?>(null) }
    var holdings by remember { mutableStateOf<List<EarnHolding>?>(null) }
    var holdingFailures by remember { mutableStateOf<List<String>>(emptyList()) }
    // Vaults acted on this session: indexed earnings lag a fresh deposit, so
    // these are always checked live for the positions list.
    val touched = remember { mutableStateOf(setOf<String>()) }
    var selectedVaultId by remember { mutableStateOf<String?>(null) }
    var vaultState by remember { mutableStateOf<EarnVaultState?>(null) }
    var amount by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var txHash by remember { mutableStateOf<String?>(null) }

    suspend fun loadHoldings(list: List<YieldVaultSummary>) {
        val (held, failures) = earnHoldings(list, wallet.address, touched.value)
        holdings = held
        holdingFailures = failures
    }

    fun select(vault: YieldVaultSummary, seed: EarnHolding? = null) {
        if (selectedVaultId == vault.vaultId) {
            selectedVaultId = null
            return
        }
        selectedVaultId = vault.vaultId
        amount = ""
        txHash = null
        progress = null
        vaultState = null
        scope.launch {
            val state = earnVaultState(
                vault,
                wallet.address,
                knownDetails = seed?.details,
                knownPosition = seed?.position,
            )
            if (selectedVaultId == vault.vaultId) vaultState = state
        }
    }

    suspend fun refreshAfterAction(vault: YieldVaultSummary) {
        touched.value = touched.value + vault.vaultId
        val state = earnVaultState(vault, wallet.address)
        if (selectedVaultId == vault.vaultId) vaultState = state
        val details = state.details ?: return
        val position = state.position ?: return
        val list = (holdings ?: emptyList()).filter { it.vault.vaultId != vault.vaultId }.toMutableList()
        if (position.assets.toBigDecimalOrNull()?.signum() == 1) {
            list.add(EarnHolding(vault, details, position))
            list.sortWith(compareBy({ it.vault.assetSymbol }, { it.vault.curator }))
        }
        holdings = list
    }

    fun run(action: EarnAction, vault: YieldVaultSummary) {
        busy = true
        txHash = null
        progress = "Preparing ${action.label.lowercase()}…"
        scope.launch {
            try {
                if (!stepUp.ensure("wallet:sign")) return@launch
                val onStepChange: (YieldExecutionStep) -> Unit = { step ->
                    scope.launch {
                        progress = if (step == YieldExecutionStep.Approval) {
                            "Approving token spend…"
                        } else {
                            "Sending transaction…"
                        }
                    }
                }
                val earn = Sdk.client.earn
                val result = when (action) {
                    EarnAction.DEPOSIT -> earn.deposit(
                        vaultId = vault.vaultId,
                        ownerAddress = wallet.address,
                        amount = amount.trim(),
                        onStepChange = onStepChange,
                        onTransactionStepChange = { p ->
                            scope.launch {
                                progress = "Transaction ${p.ordinal + 1} of ${p.total}" +
                                    (p.label?.let { " ($it)" } ?: "") + "…"
                            }
                        },
                    )
                    EarnAction.WITHDRAW -> earn.withdraw(
                        vaultId = vault.vaultId,
                        ownerAddress = wallet.address,
                        amount = amount.trim(),
                        onStepChange = onStepChange,
                        onTransactionStepChange = { p ->
                            scope.launch {
                                progress = "Transaction ${p.ordinal + 1} of ${p.total}" +
                                    (p.label?.let { " ($it)" } ?: "") + "…"
                            }
                        },
                    )
                    EarnAction.CLAIM -> earn.claimRewards(
                        vaultId = vault.vaultId,
                        ownerAddress = wallet.address,
                        onStepChange = onStepChange,
                        onTransactionStepChange = { p ->
                            scope.launch {
                                progress = "Transaction ${p.ordinal + 1} of ${p.total}" +
                                    (p.label?.let { " ($it)" } ?: "") + "…"
                            }
                        },
                    )
                }
                txHash = result.transactionHash
                refreshAfterAction(vault)
            } catch (e: Exception) {
                snackbar.showSnackbar(e.message ?: "${action.label} failed")
            } finally {
                progress = null
                busy = false
            }
        }
    }

    LaunchedEffect(wallet.address) {
        try {
            val list = earnVaults(wallet.chain)
            vaults = list
            loadHoldings(list)
        } catch (e: Exception) {
            snackbar.showSnackbar(e.message ?: "Couldn't load vaults")
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text("Earn", style = AppTextStyles.SectionHeading)
        }
        Text("${wallet.chain} · ${wallet.address}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))

        Text("Your positions", style = AppTextStyles.ListItemTitle)
        Spacer(Modifier.height(8.dp))
        val held = holdings
        when {
            held == null -> CircularProgressIndicator()
            else -> {
                if (held.isEmpty() && holdingFailures.isEmpty()) {
                    Text("You have no funds in any ${wallet.chain} vault.", style = MaterialTheme.typography.bodySmall)
                }
                held.forEach { holding ->
                    Spacer(Modifier.height(8.dp))
                    OutlinedCard(onClick = { select(holding.vault, seed = holding) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("${holding.vault.assetSymbol} · ${holding.vault.curator}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${chainName(holding.vault.chainId)} · Deposited " +
                                    "${units(holding.position.assets, holding.details.assetDecimals)} ${holding.vault.assetSymbol} · " +
                                    "APY ${percent(holding.vault.netApy)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (selectedVaultId == holding.vault.vaultId) {
                        EarnVaultPanel(holding.vault, vaultState, amount, { amount = it }, busy, progress, txHash, ::run, snackbar)
                    }
                }
                if (holdingFailures.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Couldn't check ${holdingFailures.size} vault(s), so this list may be incomplete:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    holdingFailures.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    OutlinedButton(onClick = {
                        vaults?.let { list ->
                            holdings = null
                            scope.launch { loadHoldings(list) }
                        }
                    }) { Text("Retry") }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Vaults", style = AppTextStyles.ListItemTitle)
        Spacer(Modifier.height(8.dp))
        val list = vaults
        when {
            list == null -> CircularProgressIndicator()
            list.isEmpty() -> Text(
                "No ${wallet.chain} vaults are enabled for this environment.",
                style = MaterialTheme.typography.bodySmall,
            )
            else -> list.forEach { vault ->
                Spacer(Modifier.height(8.dp))
                OutlinedCard(onClick = { select(vault) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${vault.assetSymbol} · ${vault.curator}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${chainName(vault.chainId)} · APY ${percent(vault.netApy)} · TVL ${usd(vault.tvlUsd)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (selectedVaultId == vault.vaultId) {
                    EarnVaultPanel(vault, vaultState, amount, { amount = it }, busy, progress, txHash, ::run, snackbar)
                }
            }
        }
    }
    StepUpHost(stepUp)
}

@Composable
private fun EarnVaultPanel(
    vault: YieldVaultSummary,
    vaultState: EarnVaultState?,
    amount: String,
    onAmountChange: (String) -> Unit,
    busy: Boolean,
    progress: String?,
    txHash: String?,
    run: (EarnAction, YieldVaultSummary) -> Unit,
    snackbar: SnackbarHostState,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    Spacer(Modifier.height(8.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Your position", style = AppTextStyles.ListItemTitle)
            Text(
                "Chain: ${chainName(vault.chainId)} (id ${vault.chainId}). Deposits need the asset on this chain.",
                style = MaterialTheme.typography.bodySmall,
            )
            val state = vaultState
            if (state == null) {
                CircularProgressIndicator()
            } else {
                val details = state.details
                val position = state.position
                if (details != null && position != null) {
                    Text(
                        "Deposited: ${units(position.assets, details.assetDecimals)} ${vault.assetSymbol}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text("Shares: ${position.shares}", style = MaterialTheme.typography.bodySmall)
                    Text("APY excl. rewards: ${percent(details.netApyExcludingRewards)}", style = MaterialTheme.typography.bodySmall)
                    Text("Vault: ${details.contractAddress}", style = MaterialTheme.typography.bodySmall)
                    if (!state.rewardsSupported) {
                        Text(
                            "Rewards aren't supported for ${providerLabel(vault.provider ?: details.provider)} vaults yet, so this doesn't mean you have none.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (state.rewards.isEmpty()) {
                        Text("No accrued rewards", style = MaterialTheme.typography.bodySmall)
                    }
                    state.rewards.forEach { reward ->
                        Text(
                            "Reward: ${units(reward.accrued ?: "0", reward.tokenDecimals)} ${reward.tokenSymbol ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("Amount (${vault.assetSymbol})", style = MaterialTheme.typography.bodySmall)
    TextField(value = amount, onValueChange = onAmountChange, placeholder = { Text("0.01") })
    Spacer(Modifier.height(8.dp))
    Row {
        Button(
            onClick = { run(EarnAction.DEPOSIT, vault) },
            enabled = !busy,
            modifier = Modifier.weight(1f),
        ) { Text("Deposit") }
        Spacer(Modifier.padding(4.dp))
        Button(
            onClick = { run(EarnAction.WITHDRAW, vault) },
            enabled = !busy,
            modifier = Modifier.weight(1f),
        ) { Text("Withdraw") }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = { run(EarnAction.CLAIM, vault) },
        enabled = !busy && vaultState?.rewardsSupported != false,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Claim rewards") }
    if (vaultState?.rewardsSupported == false) {
        Text("Claiming rewards isn't supported for this vault type yet.", style = MaterialTheme.typography.bodySmall)
    }
    progress?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = AppColors.TxtSecondary)
    }
    txHash?.let { hash ->
        Spacer(Modifier.height(8.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(if ((vault.chainName ?: "EVM").uppercase() == "SOL") "Confirmed" else "Transaction sent", style = AppTextStyles.ListItemTitle)
                Text("Tx: $hash", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("txHash", hash))
                    scope.launch { snackbar.showSnackbar("Tx hash copied") }
                }) { Text("Copy tx hash") }
            }
        }
    }
}
