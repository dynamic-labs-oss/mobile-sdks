using Dynamic.Sdk;

namespace DynamicMauiDemo;

/// <summary>Verify that the user controls a wallet through
/// client.WalletOwnership: one call, or step by step to see the message before
/// the wallet signs it (mirrors the React demo's ownership panel).</summary>
public class VerifyOwnershipPage : ContentPage
{
    private readonly DynamicClient _client;
    private readonly Wallet _wallet;
    private readonly Entry _externalId = new() { Placeholder = "External ID (optional)" };
    private readonly Entry _statement = new() { Placeholder = "Statement (optional)" };
    private readonly Button _verify = new() { Text = "Verify" };
    private readonly Button _start = new() { Text = "Start step by step" };
    private readonly Button _complete = new() { Text = "Sign and complete", IsVisible = false };
    private readonly Button _discard = new() { Text = "Discard and edit", IsVisible = false };
    private readonly Label _unsupported = new() { LineBreakMode = LineBreakMode.WordWrap, TextColor = Colors.Red, IsVisible = false };
    private readonly ActivityIndicator _busy = new();
    private readonly Label _message = new() { LineBreakMode = LineBreakMode.CharacterWrap };
    private readonly Label _result = new() { LineBreakMode = LineBreakMode.CharacterWrap };
    private StartWalletOwnershipVerificationResult? _started;

    public VerifyOwnershipPage(DynamicClient client, Wallet wallet)
    {
        _client = client;
        _wallet = wallet;
        Title = "Verify ownership";

        _verify.Clicked += async (_, _) => await RunAsync(VerifyAsync);
        _start.Clicked += async (_, _) => await RunAsync(StartAsync);
        _complete.Clicked += async (_, _) => await RunAsync(CompleteAsync);
        _discard.Clicked += (_, _) => SetPending(null);
        Content = new ScrollView
        {
            Content = new VerticalStackLayout
            {
                Padding = 16,
                Spacing = 16,
                Children =
                {
                    new Label { Text = $"{_wallet.Chain} · {_wallet.Address}", LineBreakMode = LineBreakMode.CharacterWrap },
                    _unsupported, _externalId, _statement, _verify, _start, _busy,
                    new Label { Text = "Message to sign", FontAttributes = FontAttributes.Bold },
                    _message, _complete, _discard,
                    new Label { Text = "Verification", FontAttributes = FontAttributes.Bold },
                    _result,
                },
            },
        };
    }

    // Both verification modes need the wallet's network, and some connections
    // (a Phantom deep link, for one) can't report one, so ask before offering them.
    protected override async void OnAppearing()
    {
        base.OnAppearing();
        try
        {
            await _client.Wallets.GetActiveNetworkIdAsync(_wallet);
        }
        catch (Exception ex)
        {
            _unsupported.Text = $"Ownership can't be verified for this wallet: {ex.Message}";
            _unsupported.IsVisible = true;
            _verify.IsEnabled = _start.IsEnabled = false;
        }
    }

    // Completion signs the challenge as started, so the inputs are read-only
    // while one is pending; discarding it unlocks them for a fresh start.
    private void SetPending(StartWalletOwnershipVerificationResult? started)
    {
        _started = started;
        _externalId.IsReadOnly = _statement.IsReadOnly = started is not null;
        _complete.IsVisible = _discard.IsVisible = started is not null;
        _start.IsEnabled = started is null && !_unsupported.IsVisible;
        if (started is null) _message.Text = string.Empty;
    }

    // Empty inputs are sent as absent, not as empty strings.
    private static string? Optional(Entry entry) => string.IsNullOrEmpty(entry.Text) ? null : entry.Text;

    private async Task RunAsync(Func<Task> action)
    {
        _busy.IsRunning = true;
        _verify.IsEnabled = _start.IsEnabled = _complete.IsEnabled = _discard.IsEnabled = false;
        try
        {
            await action();
        }
        catch (DynamicApiException ex)
        {
            // The backend code (invalid_signature, verification_expired, ...) tells the failure apart.
            await this.DisplayAlertAsync("Error", $"{ex.Code}: {ex.Reason}", "OK");
        }
        catch (DynamicException ex)
        {
            await this.DisplayAlertAsync("Error", ex.Message, "OK");
        }
        finally
        {
            _busy.IsRunning = false;
            var supported = !_unsupported.IsVisible;
            _verify.IsEnabled = supported;
            _start.IsEnabled = supported && _started is null;
            _complete.IsEnabled = _discard.IsEnabled = true;
        }
    }

    private void ShowResult(WalletOwnershipVerificationResult result) =>
        _result.Text = $"Status: {result.Verification.Status}\nAddress: {result.Verification.Address}\n"
            + $"Chain ID: {result.Verification.ChainId}\nReceipt: {result.Receipt}";

    // Embedded wallets need the wallet:sign step-up before they sign; external wallets sign in their own app.
    private async Task<bool> AllowedToSignAsync() =>
        !_wallet.IsEmbedded || await StepUpHelper.EnsureAsync(this, _client, "wallet:sign");

    private async Task VerifyAsync()
    {
        _result.Text = string.Empty;
        if (!await AllowedToSignAsync()) return;
        var result = await _client.WalletOwnership.VerifyWalletOwnershipAsync(
            _wallet, externalId: Optional(_externalId), statement: Optional(_statement));
        ShowResult(result);
    }

    private async Task StartAsync()
    {
        _result.Text = string.Empty;
        // Step by step has no wallet to read the network from, so ask for it:
        // the same lookup VerifyWalletOwnershipAsync uses.
        var networkId = await _client.Wallets.GetActiveNetworkIdAsync(_wallet);
        var started = await _client.WalletOwnership.StartWalletOwnershipVerificationAsync(
            _wallet.Chain, _wallet.Address, networkId,
            externalId: Optional(_externalId), statement: Optional(_statement));
        SetPending(started);
        _message.Text = $"{started.Message}\n\nExpires {started.ExpiresAt}";
    }

    private async Task CompleteAsync()
    {
        if (_started is null) return;
        if (!await AllowedToSignAsync()) return;
        var signature = await _wallet.SignMessageAsync(_started.Message);
        var result = await _client.WalletOwnership.CompleteWalletOwnershipVerificationAsync(_started.VerificationId, signature);
        ShowResult(result);
    }
}
