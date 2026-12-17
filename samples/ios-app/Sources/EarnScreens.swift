import DynamicSDK
import DynamicSdkEarn
import SwiftUI

// Earn (yield vaults) for one EVM or Solana wallet. Top to bottom: the vaults
// where this wallet already holds funds, then every vault on the wallet's
// chain. Tapping a vault opens its position, rewards and deposit / withdraw /
// claim directly beneath it, with live step progress from the SDK's
// onStepChange / onTransactionStepChange callbacks. A Solana action can be
// several transactions, each signed and confirmed in turn.
struct EarnView: View {
    @EnvironmentObject var store: Store
    let wallet: Wallet

    @State private var vaults: [YieldVaultSummary]?
    @State private var holdings: [Store.EarnHolding]?
    @State private var holdingFailures: [String] = []
    /// Vaults acted on in this session. Indexed earnings can lag a fresh
    /// deposit, so these are always checked live for the positions list.
    @State private var touched: Set<String> = []
    /// The open vault, and which list it was opened from: the panel renders
    /// directly under that row, so the same vault in the other list stays closed.
    private struct Selection: Equatable {
        enum Source { case positions, vaults }
        let vaultId: String
        let source: Source
    }

    @State private var selection: Selection?
    @State private var vaultState: Store.EarnVaultState?
    @State private var amount = ""
    @State private var busy = false
    @State private var progress: String?
    @State private var txHash: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    Button("← Back") { store.screen = .walletDetails(wallet: wallet) }
                        .buttonStyle(AppTextButtonStyle())
                    Text("Earn").appSectionHeading()
                }
                Text("\(wallet.chain) · \(wallet.address)").appBodySmall()
                positionsSection
                vaultsSection
                Spacer()
            }
            .padding(24)
        }
        .background(AppColors.bgGrey)
        .task(id: wallet.address) { await loadAll() }
    }

    // ─── Your positions ──────────────────────────────────────────────────

    @ViewBuilder
    private var positionsSection: some View {
        Text("Your positions").appListItemTitle()
        if let holdings {
            if holdings.isEmpty && holdingFailures.isEmpty {
                Text("You have no funds in any \(wallet.chain) vault.").appBodySmall()
            }
            ForEach(holdings) { holding in
                let current = Selection(vaultId: holding.vault.vaultId, source: .positions)
                VStack(alignment: .leading, spacing: 12) {
                    Button {
                        select(current, seed: holding)
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(holding.vault.assetSymbol) · \(holding.vault.curator)").appBodyMedium()
                            Text("\(chainName(holding.vault.chainId)) · Deposited \(units(holding.position.assets, decimals: holding.details.assetDecimals)) \(holding.vault.assetSymbol) · APY \(percent(holding.vault.netApy))")
                                .appBodySmall()
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(AppColors.bgWhite)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10).stroke(
                                selection == current ? AppColors.txtLink : AppColors.bgBase4,
                                lineWidth: 1
                            )
                        )
                        .cornerRadius(10)
                    }
                    .buttonStyle(.plain)
                    if selection == current {
                        positionCard(holding.vault)
                        actionCard(holding.vault)
                    }
                }
            }
            if !holdingFailures.isEmpty {
                Text("Couldn't check \(holdingFailures.count) vault(s), so this list may be incomplete:")
                    .appBodySmall()
                ForEach(holdingFailures, id: \.self) { failure in
                    Text(failure).appBodySmall()
                }
                Button("Retry") {
                    guard let vaults else { return }
                    self.holdings = nil
                    Task { await loadHoldings(vaults) }
                }
                .buttonStyle(AppOutlinedButtonStyle())
            }
        } else {
            ProgressView()
        }
    }

    // ─── All vaults ──────────────────────────────────────────────────────

    @ViewBuilder
    private var vaultsSection: some View {
        Text("Vaults").appListItemTitle()
        if let vaults {
            if vaults.isEmpty {
                Text("No \(wallet.chain) vaults are enabled for this environment.").appBodySmall()
            }
            ForEach(vaults, id: \.vaultId) { vault in
                let current = Selection(vaultId: vault.vaultId, source: .vaults)
                VStack(alignment: .leading, spacing: 12) {
                    vaultRow(vault, isOpen: selection == current)
                    if selection == current {
                        positionCard(vault)
                        actionCard(vault)
                    }
                }
            }
        } else {
            ProgressView()
        }
    }

    private func vaultRow(_ vault: YieldVaultSummary, isOpen: Bool) -> some View {
        Button {
            select(Selection(vaultId: vault.vaultId, source: .vaults))
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text("\(vault.assetSymbol) · \(vault.curator)").appBodyMedium()
                Text("\(chainName(vault.chainId)) · APY \(percent(vault.netApy)) · TVL \(usd(vault.tvlUsd))").appBodySmall()
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(AppColors.bgWhite)
            .overlay(
                RoundedRectangle(cornerRadius: 10).stroke(
                    isOpen ? AppColors.txtLink : AppColors.bgBase4,
                    lineWidth: 1
                )
            )
            .cornerRadius(10)
        }
        .buttonStyle(.plain)
    }

    // ─── Selected vault: position, then actions ──────────────────────────

    private func positionCard(_ vault: YieldVaultSummary) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Your position").appListItemTitle()
            Text("Chain: \(chainName(vault.chainId)) (id \(vault.chainId)). Deposits need the asset on this chain.")
                .appBodySmall()
            if let state = vaultState {
                if let details = state.details, let position = state.position {
                    Text("Deposited: \(units(position.assets, decimals: details.assetDecimals)) \(vault.assetSymbol)")
                        .appBodyMedium()
                    Text("Shares: \(position.shares)").appBodySmall()
                    Text("APY excl. rewards: \(percent(details.netApyExcludingRewards))").appBodySmall()
                    Text("Vault: \(details.contractAddress)").appBodySmall()
                    if !state.rewardsSupported {
                        Text("Rewards aren't supported for \(providerLabel(vault.provider ?? details.provider)) vaults yet, so this doesn't mean you have none.")
                            .appBodySmall()
                    } else if state.rewards.isEmpty {
                        Text("No accrued rewards").appBodySmall()
                    }
                    ForEach(state.rewards.indices, id: \.self) { index in
                        let reward = state.rewards[index]
                        Text("Reward: \(units(reward.accrued ?? "0", decimals: reward.tokenDecimals)) \(reward.tokenSymbol ?? "")")
                            .appBodySmall()
                    }
                }
                if let error = state.error {
                    Text(error).appBodySmall()
                    Button("Retry") { load(vault.vaultId) }
                        .buttonStyle(AppOutlinedButtonStyle())
                }
            } else {
                ProgressView()
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(AppColors.bgWhite)
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(AppColors.bgBase4, lineWidth: 1))
        .cornerRadius(10)
    }

    @ViewBuilder
    private func actionCard(_ vault: YieldVaultSummary) -> some View {
        Text("Amount (\(vault.assetSymbol))").appBodySmall()
        TextField("0.01", text: $amount)
            .textFieldStyle(.roundedBorder)
            .keyboardType(.decimalPad)
        HStack(spacing: 8) {
            actionButton(.deposit, vault)
            actionButton(.withdraw, vault)
        }
        actionButton(.claim, vault)
        if vaultState?.rewardsSupported == false {
            Text("Claiming rewards isn't supported for this vault type yet.").appBodySmall()
        }
        if let progress {
            Text(progress).appBodySmall()
        }
        if let txHash {
            VStack(alignment: .leading, spacing: 8) {
                Text((vault.chainName ?? "EVM").uppercased() == "SOL" ? "Confirmed" : "Transaction sent").appListItemTitle()
                Text("Tx: \(txHash)").appBodySmall()
                Button("Copy tx hash") {
                    UIPasteboard.general.string = txHash
                    store.toast = "Tx hash copied"
                }
                .buttonStyle(AppOutlinedButtonStyle())
            }
            .padding(12)
            .background(AppColors.bgWhite)
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(AppColors.bgBase4, lineWidth: 1))
            .cornerRadius(10)
        }
    }

    private func actionButton(_ action: Store.EarnAction, _ vault: YieldVaultSummary) -> some View {
        Button(action.rawValue) {
            busy = true
            txHash = nil
            progress = "Preparing \(action.rawValue.lowercased())…"
            Task {
                txHash = await store.earn(
                    action,
                    vaultId: vault.vaultId,
                    owner: wallet.address,
                    amount: amount.trimmingCharacters(in: .whitespaces)
                ) { step in
                    Task { @MainActor in progress = step }
                }
                progress = nil
                busy = false
                if txHash != nil { await refreshAfterAction(on: vault) }
            }
        }
        .buttonStyle(action == .claim ? AnyButtonStyle(AppOutlinedButtonStyle()) : AnyButtonStyle(AppPrimaryButtonStyle()))
        .frame(maxWidth: .infinity)
        .disabled(busy || (action == .claim && vaultState?.rewardsSupported == false))
    }


    private func vaultProvider(for vaultId: String) -> String? {
        vaults?.first { $0.vaultId == vaultId }?.provider
    }

    private func providerLabel(_ provider: String?) -> String {
        switch provider?.uppercased() {
        case "AAVE": return "Aave"
        case "KAMINO": return "Kamino"
        case "MORPHO": return "Morpho"
        default: return provider ?? "this provider"
        }
    }

    // ─── Loading ─────────────────────────────────────────────────────────

    private func loadAll() async {
        let loaded = await store.earnVaults(chain: wallet.chain)
        vaults = loaded
        await loadHoldings(loaded)
    }

    private func loadHoldings(_ list: [YieldVaultSummary]) async {
        let result = await store.earnHoldings(vaults: list, owner: wallet.address, alsoCheck: touched)
        holdings = result.held
        holdingFailures = result.failures
    }

    /// Tapping the open row again closes it. A row from the positions list
    /// passes its `seed`, so only the rewards still need fetching.
    private func select(_ next: Selection, seed: Store.EarnHolding? = nil) {
        if selection == next {
            selection = nil
            return
        }
        selection = next
        amount = ""
        txHash = nil
        progress = nil
        load(next.vaultId, provider: vaultProvider(for: next.vaultId), seed: seed)
    }

    private func load(_ vaultId: String, provider: String? = nil, seed: Store.EarnHolding? = nil) {
        vaultState = nil
        Task {
            let state = await store.earnVaultState(
                vaultId: vaultId,
                owner: wallet.address,
                provider: provider,
                details: seed?.details,
                position: seed?.position
            )
            guard selection?.vaultId == vaultId else { return }
            vaultState = state
        }
    }

    /// After a deposit / withdraw / claim only this vault changed: re-read its
    /// live position and rewards (the vault details are cached) and patch the
    /// positions list in place, instead of re-scanning every chain and vault.
    private func refreshAfterAction(on vault: YieldVaultSummary) async {
        touched.insert(vault.vaultId)
        let state = await store.earnVaultState(vaultId: vault.vaultId, owner: wallet.address, provider: vault.provider)
        if selection?.vaultId == vault.vaultId { vaultState = state }
        guard let details = state.details, let position = state.position else { return }
        var list = (holdings ?? []).filter { $0.vault.vaultId != vault.vaultId }
        if let amount = Decimal(string: position.assets), amount > 0 {
            list.append(Store.EarnHolding(vault: vault, details: details, position: position))
            list.sort { ($0.vault.assetSymbol, $0.vault.curator) < ($1.vault.assetSymbol, $1.vault.curator) }
        }
        holdings = list
        if selection == Selection(vaultId: vault.vaultId, source: .positions),
           !list.contains(where: { $0.vault.vaultId == vault.vaultId }) {
            selection = Selection(vaultId: vault.vaultId, source: .vaults)
        }
    }

    // ─── Formatting ──────────────────────────────────────────────────────

    /// Network name for a vault's chain id, falling back to the raw id.
    private func chainName(_ chainId: Int64) -> String {
        let known: [Int64: String] = [
            1: "Ethereum", 10: "Optimism", 56: "BNB Chain", 100: "Gnosis",
            101: "Solana Mainnet Beta", 102: "Solana Testnet", 103: "Solana Devnet", 137: "Polygon",
            143: "Monad", 988: "Stable", 8453: "Base", 42161: "Arbitrum", 43114: "Avalanche",
            59144: "Linea", 84532: "Base Sepolia", 11155111: "Sepolia",
        ]
        return known[chainId] ?? "Chain \(chainId)"
    }

    private func percent(_ value: Double?) -> String {
        value.map { String(format: "%.2f%%", $0 * 100) } ?? "—"
    }

    /// Compact dollars: $512.30, $12.40K, $3.21M, $1.05B.
    private func usd(_ value: Double?) -> String {
        guard let value else { return "—" }
        let magnitude = abs(value)
        let scaled: Double
        let suffix: String
        if magnitude >= 1e9 {
            scaled = value / 1e9
            suffix = "B"
        } else if magnitude >= 1e6 {
            scaled = value / 1e6
            suffix = "M"
        } else if magnitude >= 1e3 {
            scaled = value / 1e3
            suffix = "K"
        } else {
            scaled = value
            suffix = ""
        }
        return "$" + String(format: "%.2f", scaled) + suffix
    }

    /// Raw integer units → display units for `decimals`, without float rounding.
    private func units(_ raw: String, decimals: Int) -> String {
        guard let value = Decimal(string: raw) else { return raw }
        var scaled = value / pow(Decimal(10), decimals)
        var rounded = Decimal()
        NSDecimalRound(&rounded, &scaled, 6, .down)
        return NSDecimalNumber(decimal: rounded).stringValue
    }
}

/// Type-erases a ButtonStyle so one button can pick its style at runtime.
private struct AnyButtonStyle: ButtonStyle {
    private let make: (Configuration) -> AnyView

    init<S: ButtonStyle>(_ style: S) {
        make = { AnyView(style.makeBody(configuration: $0)) }
    }

    func makeBody(configuration: Configuration) -> some View {
        make(configuration)
    }
}
