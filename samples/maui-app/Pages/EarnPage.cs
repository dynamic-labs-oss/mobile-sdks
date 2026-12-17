using System.Globalization;
using System.Numerics;
using Dynamic.Sdk;

namespace DynamicMauiDemo;

/// <summary>Earn (yield vaults) for one EVM or Solana wallet: the vaults where
/// the wallet already holds funds, then every vault on its chain. Selecting a
/// vault opens its position, rewards and deposit / withdraw / claim beneath
/// it, with live step progress from onStepChange / onTransactionStepChange.
/// A Solana action can be several transactions, each signed and confirmed in
/// turn. Mirrors earn_screen.dart / EarnScreens.swift.</summary>
public class EarnPage : ContentPage
{
    private sealed record Holding(YieldVaultSummary Vault, YieldVaultDetails Details, YieldVaultPosition Position);

    // Vault lists and details are the same for every wallet and move slowly,
    // so they're fetched once per few minutes however many times the page opens.
    private static readonly TimeSpan CacheTtl = TimeSpan.FromMinutes(5);
    private static (DateTime At, List<YieldVaultSummary> All)? _vaultListCache;
    private static readonly Dictionary<string, (DateTime At, YieldVaultDetails Details)> DetailsCache = new();
    // Matches the JavaScript demo: these providers' rewards endpoints reject,
    // which is different from having no rewards.
    private static readonly HashSet<string> ProvidersWithoutRewards = new() { "AAVE", "KAMINO" };

    private readonly DynamicClient _client;
    private readonly Wallet _wallet;
    private readonly VerticalStackLayout _positions = new() { Spacing = 8 };
    private readonly VerticalStackLayout _vaults = new() { Spacing = 8 };
    private readonly VerticalStackLayout _panel = new() { Spacing = 8 };
    private readonly Entry _amount = new() { Placeholder = "0.01", Keyboard = Keyboard.Numeric };
    private readonly Label _progress = new() { IsVisible = false, LineBreakMode = LineBreakMode.WordWrap };
    private readonly Label _txHash = new() { IsVisible = false, LineBreakMode = LineBreakMode.CharacterWrap };

    private List<YieldVaultSummary> _vaultList = new();
    private List<Holding> _holdings = new();
    // Vaults acted on this session: indexed earnings lag a fresh deposit, so
    // these are always checked live for the positions list.
    private readonly HashSet<string> _touched = new();
    private YieldVaultSummary? _selected;
    private bool _busy;

    public EarnPage(DynamicClient client, Wallet wallet)
    {
        _client = client;
        _wallet = wallet;
        Title = "Earn";
        Content = new ScrollView
        {
            Content = new VerticalStackLayout
            {
                Padding = 16,
                Spacing = 16,
                Children =
                {
                    new Label { Text = $"{wallet.Chain} · {wallet.Address}", LineBreakMode = LineBreakMode.CharacterWrap },
                    new Label { Text = "Your positions", FontAttributes = FontAttributes.Bold },
                    _positions,
                    new Label { Text = "Vaults", FontAttributes = FontAttributes.Bold },
                    _vaults,
                    _panel,
                },
            },
        };
    }

    protected override async void OnAppearing()
    {
        base.OnAppearing();
        try
        {
            _vaultList = await EarnVaultsAsync();
            await LoadHoldingsAsync();
            RenderLists();
        }
        catch (Exception ex)
        {
            _positions.Children.Clear();
            _positions.Children.Add(new Label { Text = $"Couldn't load vaults: {ex.Message}" });
        }
    }

    private async Task<List<YieldVaultSummary>> EarnVaultsAsync()
    {
        var all = _vaultListCache is { } cached && DateTime.UtcNow - cached.At < CacheTtl
            ? cached.All
            : (_vaultListCache = (DateTime.UtcNow, await _client.Earn().ListVaultsAsync())).Value.All;
        // A vault the API sends without a chainName predates Solana vaults, so
        // it is an EVM one.
        return all.Where(v => (v.ChainName ?? "EVM").ToUpperInvariant() == _wallet.Chain).ToList();
    }

    private async Task<YieldVaultDetails> DetailsAsync(string vaultId)
    {
        if (DetailsCache.TryGetValue(vaultId, out var cached) && DateTime.UtcNow - cached.At < CacheTtl)
            return cached.Details;
        var details = await _client.Earn().GetDetailsAsync(vaultId);
        DetailsCache[vaultId] = (DateTime.UtcNow, details);
        return details;
    }

    /// Asking the API about every vault is a burst Dynamic's gateway can
    /// reject, so this asks once per chain for the wallet's indexed earnings,
    /// then confirms each named vault with a live GetPosition, one at a time.
    /// `_touched` forces vaults just acted on. Failures render as notes, never
    /// as "no funds".
    private async Task LoadHoldingsAsync()
    {
        var failed = new List<(string Name, string Reason)>();
        var candidates = new HashSet<string>(_touched);
        foreach (var chainId in _vaultList.Select(v => v.ChainId).Distinct().OrderBy(id => id))
        {
            try
            {
                var earnings = await _client.Earn().GetEarningsAsync(_wallet.Address, chainId.ToString());
                foreach (var entry in earnings.Vaults)
                {
                    if (entry.VaultId is { } id) candidates.Add(id);
                }
            }
            catch (Exception ex)
            {
                failed.Add(($"Earnings on chain {chainId}", ex.Message));
                foreach (var vault in _vaultList.Where(v => v.ChainId == chainId))
                    candidates.Add(vault.VaultId);
            }
        }
        var held = new List<Holding>();
        foreach (var vault in _vaultList.Where(v => candidates.Contains(v.VaultId)))
        {
            try
            {
                var position = await _client.Earn().GetPositionAsync(vault.VaultId, _wallet.Address);
                if (BigInteger.TryParse(position.Assets, out var assets) && assets > BigInteger.Zero)
                    held.Add(new Holding(vault, await DetailsAsync(vault.VaultId), position));
            }
            catch (Exception ex)
            {
                failed.Add(($"{vault.AssetSymbol} · {vault.Curator}", ex.Message));
            }
            await Task.Delay(150);
        }
        _holdings = held
            .OrderBy(h => h.Vault.AssetSymbol, StringComparer.Ordinal)
            .ThenBy(h => h.Vault.Curator, StringComparer.Ordinal)
            .ToList();
        _holdingFailures = failed
            .GroupBy(f => f.Reason)
            .Select(g => $"{string.Join(", ", g.Select(f => f.Name).OrderBy(n => n))}: {g.Key}")
            .OrderBy(s => s, StringComparer.Ordinal)
            .ToList();
    }

    private List<string> _holdingFailures = new();

    private void RenderLists()
    {
        _positions.Children.Clear();
        _vaults.Children.Clear();

        if (_holdings.Count == 0 && _holdingFailures.Count == 0)
            _positions.Children.Add(new Label { Text = $"You have no funds in any {_wallet.Chain} vault." });
        foreach (var holding in _holdings)
        {
            var row = VaultRow(
                $"{holding.Vault.AssetSymbol} · {holding.Vault.Curator}",
                $"{ChainName(holding.Vault.ChainId)} · Deposited {Units(holding.Position.Assets, holding.Details.AssetDecimals)} {holding.Vault.AssetSymbol} · APY {Percent(holding.Vault.NetApy)}",
                () => Select(holding.Vault, holding));
            _positions.Children.Add(row);
        }
        foreach (var failure in _holdingFailures)
            _positions.Children.Add(new Label { Text = failure });

        if (_vaultList.Count == 0)
            _vaults.Children.Add(new Label { Text = $"No {_wallet.Chain} vaults are enabled for this environment." });
        foreach (var vault in _vaultList)
        {
            _vaults.Children.Add(VaultRow(
                $"{vault.AssetSymbol} · {vault.Curator}",
                $"{ChainName(vault.ChainId)} · APY {Percent(vault.NetApy)} · TVL {Usd(vault.TvlUsd)}",
                () => Select(vault, null)));
        }
    }

    private static Button VaultRow(string title, string subtitle, Action onTap)
    {
        var button = new Button { Text = $"{title}\n{subtitle}", HorizontalOptions = LayoutOptions.Fill };
        button.Clicked += (_, _) => onTap();
        return button;
    }

    private async void Select(YieldVaultSummary vault, Holding? seed)
    {
        if (_selected?.VaultId == vault.VaultId)
        {
            _selected = null;
            _panel.Children.Clear();
            RenderLists();
            return;
        }
        _selected = vault;
        _amount.Text = "";
        _txHash.IsVisible = false;
        RenderLists();
        await LoadPanelAsync(vault, seed);
    }

    private async Task LoadPanelAsync(YieldVaultSummary vault, Holding? seed = null)
    {
        _panel.Children.Clear();
        _panel.Children.Add(new ActivityIndicator { IsRunning = true });
        try
        {
            var details = seed?.Details ?? await DetailsAsync(vault.VaultId);
            var position = seed?.Position ?? await _client.Earn().GetPositionAsync(vault.VaultId, _wallet.Address);
            var provider = vault.Provider ?? details?.Provider;
            var rewardsSupported = RewardsSupported(provider);
            List<YieldVaultReward> rewards = new();
            if (rewardsSupported)
            {
                try
                {
                    rewards = await _client.Earn().GetRewardsAsync(vault.VaultId, _wallet.Address);
                }
                catch
                {
                    rewards = new List<YieldVaultReward>();
                }
            }
            if (_selected?.VaultId != vault.VaultId) return;
            _panel.Children.Clear();
            RenderPanel(vault, details, position, rewards, rewardsSupported, null);
        }
        catch (Exception ex)
        {
            if (_selected?.VaultId != vault.VaultId) return;
            _panel.Children.Clear();
            RenderPanel(vault, seed?.Details, seed?.Position, new List<YieldVaultReward>(), RewardsSupported(vault.Provider), ex.Message);
        }
    }

    private void RenderPanel(YieldVaultSummary vault, YieldVaultDetails? details, YieldVaultPosition? position, List<YieldVaultReward> rewards, bool rewardsSupported, string? error)
    {
        _panel.Children.Clear();
        _panel.Children.Add(new Label { Text = "Your position", FontAttributes = FontAttributes.Bold });
        _panel.Children.Add(new Label
        {
            Text = $"Chain: {ChainName(vault.ChainId)} (id {vault.ChainId}). Deposits need the asset on this chain.",
        });
        if (details != null && position != null)
        {
            _panel.Children.Add(new Label { Text = $"Deposited: {Units(position.Assets, details.AssetDecimals)} {vault.AssetSymbol}" });
            _panel.Children.Add(new Label { Text = $"Shares: {position.Shares}" });
            _panel.Children.Add(new Label { Text = $"APY excl. rewards: {Percent(details.NetApyExcludingRewards)}" });
            _panel.Children.Add(new Label { Text = $"Vault: {details.ContractAddress}", LineBreakMode = LineBreakMode.CharacterWrap });
            if (!rewardsSupported)
            {
                _panel.Children.Add(new Label
                {
                    Text = $"Rewards aren't supported for {ProviderLabel(vault.Provider ?? details.Provider)} vaults yet, so this doesn't mean you have none.",
                });
            }
            else if (rewards.Count == 0)
            {
                _panel.Children.Add(new Label { Text = "No accrued rewards" });
            }
            else
            {
                foreach (var reward in rewards)
                    _panel.Children.Add(new Label { Text = $"Reward: {Units(reward.Accrued ?? "0", reward.TokenDecimals)} {reward.TokenSymbol ?? ""}" });
            }
        }
        if (error != null)
            _panel.Children.Add(new Label { Text = error });

        _panel.Children.Add(new Label { Text = $"Amount ({vault.AssetSymbol})" });
        _panel.Children.Add(_amount);

        var row = new HorizontalStackLayout { Spacing = 8 };
        var deposit = new Button { Text = "Deposit", HorizontalOptions = LayoutOptions.Fill };
        var withdraw = new Button { Text = "Withdraw", HorizontalOptions = LayoutOptions.Fill };
        var claim = new Button { Text = "Claim rewards", HorizontalOptions = LayoutOptions.Fill, IsEnabled = rewardsSupported };
        deposit.Clicked += async (_, _) => await RunAsync("deposit", vault);
        withdraw.Clicked += async (_, _) => await RunAsync("withdraw", vault);
        claim.Clicked += async (_, _) => await RunAsync("claim", vault);
        row.Children.Add(deposit);
        row.Children.Add(withdraw);
        _panel.Children.Add(row);
        _panel.Children.Add(claim);
        if (!rewardsSupported)
            _panel.Children.Add(new Label { Text = "Claiming rewards isn't supported for this vault type yet." });
        _panel.Children.Add(_progress);
        _panel.Children.Add(_txHash);
    }

    private async Task RunAsync(string action, YieldVaultSummary vault)
    {
        if (_busy) return;
        _busy = true;
        _txHash.IsVisible = false;
        _progress.IsVisible = true;
        _progress.Text = $"Preparing {action}…";
        try
        {
            if (!await StepUpHelper.EnsureAsync(this, _client, "wallet:sign")) return;
            void OnStepChange(YieldExecutionStep step) =>
                MainThread.BeginInvokeOnMainThread(() =>
                    _progress.Text = step == YieldExecutionStep.Approval ? "Approving token spend…" : "Sending transaction…");
            void OnTransactionStepChange(YieldTransactionProgress p) =>
                MainThread.BeginInvokeOnMainThread(() =>
                    _progress.Text = $"Transaction {p.Ordinal + 1} of {p.Total}{(p.Label is null ? "" : $" ({p.Label})")}…");

            var earn = _client.Earn();
            var result = action switch
            {
                "deposit" => await earn.DepositAsync(
                    vault.VaultId, _wallet.Address, _amount.Text?.Trim() ?? "",
                    onStepChange: OnStepChange, onTransactionStepChange: OnTransactionStepChange),
                "withdraw" => await earn.WithdrawAsync(
                    vault.VaultId, _wallet.Address, _amount.Text?.Trim() ?? "",
                    onStepChange: OnStepChange, onTransactionStepChange: OnTransactionStepChange),
                _ => await earn.ClaimRewardsAsync(
                    vault.VaultId, _wallet.Address,
                    onStepChange: OnStepChange, onTransactionStepChange: OnTransactionStepChange),
            };
            _progress.IsVisible = false;
            var resultState = (vault.ChainName ?? "EVM").ToUpperInvariant() == "SOL" ? "Confirmed" : "Transaction sent";
            _txHash.Text = $"{resultState} — tx: {result.TransactionHash}";
            _txHash.IsVisible = true;
            _touched.Add(vault.VaultId);
            await LoadHoldingsAsync();
            await LoadPanelAsync(vault);
            RenderLists();
        }
        catch (Exception ex)
        {
            _progress.Text = ex.Message;
        }
        finally
        {
            _busy = false;
        }
    }



    private static bool RewardsSupported(string? provider) =>
        !ProvidersWithoutRewards.Contains((provider ?? "").ToUpperInvariant());

    private static string ProviderLabel(string? provider) => provider?.ToUpperInvariant() switch
    {
        "AAVE" => "Aave",
        "KAMINO" => "Kamino",
        "MORPHO" => "Morpho",
        _ => provider ?? "this provider",
    };

    private static string ChainName(long chainId) => chainId switch
    {
        1 => "Ethereum", 10 => "Optimism", 56 => "BNB Chain", 100 => "Gnosis",
        101 => "Solana Mainnet Beta", 102 => "Solana Testnet", 103 => "Solana Devnet",
        137 => "Polygon", 143 => "Monad", 988 => "Stable", 8453 => "Base",
        42161 => "Arbitrum", 43114 => "Avalanche", 59144 => "Linea",
        84532 => "Base Sepolia", 11155111 => "Sepolia",
        _ => $"Chain {chainId}",
    };

    private static string Percent(double? value) =>
        value is { } v ? $"{(v * 100).ToString("F2", CultureInfo.InvariantCulture)}%" : "—";

    private static string Usd(double? value)
    {
        if (value is not { } v) return "—";
        var m = Math.Abs(v);
        var (scaled, suffix) = m >= 1e9 ? (v / 1e9, "B") : m >= 1e6 ? (v / 1e6, "M") : m >= 1e3 ? (v / 1e3, "K") : (v, "");
        return $"${scaled.ToString("F2", CultureInfo.InvariantCulture)}{suffix}";
    }

    /// Raw integer units → display units for `decimals`, without float rounding.
    private static string Units(string raw, int decimals)
    {
        if (!BigInteger.TryParse(raw, NumberStyles.Integer, CultureInfo.InvariantCulture, out var value)) return raw;
        var negative = value < 0;
        var digits = BigInteger.Abs(value).ToString().PadLeft(decimals + 1, '0');
        var whole = digits[..^decimals];
        var frac = digits[^decimals..].TrimEnd('0');
        var text = frac.Length == 0 ? whole : $"{whole}.{frac}";
        return negative ? $"-{text}" : text;
    }
}
