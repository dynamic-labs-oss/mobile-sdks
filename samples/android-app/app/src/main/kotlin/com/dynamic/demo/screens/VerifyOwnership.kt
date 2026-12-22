// Verify Ownership — proves the user controls a wallet through
// client.walletOwnership: one call, or step by step to see the message before
// the wallet signs it (mirrors the React demo's ownership panel).
package com.dynamic.demo.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.dynamic.demo.AppButton
import com.dynamic.demo.AppTextStyles
import com.dynamic.demo.Sdk
import com.dynamic.demo.StepUpHost
import com.dynamic.demo.rememberStepUpGate
import com.dynamic.sdk.DynamicException
import com.dynamic.sdk.StartWalletOwnershipVerificationResult
import com.dynamic.sdk.Wallet
import com.dynamic.sdk.WalletOwnershipVerificationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun VerifyOwnershipView(
    wallet: Wallet,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var externalId by remember { mutableStateOf("") }
    var statement by remember { mutableStateOf("") }
    var started by remember { mutableStateOf<StartWalletOwnershipVerificationResult?>(null) }
    var result by remember { mutableStateOf<WalletOwnershipVerificationResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var unsupportedReason by remember { mutableStateOf<String?>(null) }
    val stepUp = rememberStepUpGate()

    // Both verification modes need the wallet's network, and some connections
    // (a Phantom deep link, for one) can't report one, so ask before offering them.
    LaunchedEffect(wallet) {
        unsupportedReason = try {
            Sdk.client.wallets.getActiveNetworkId(wallet)
            null
        } catch (e: CancellationException) {
            // Leaving the screen cancels the lookup; that is not a verdict on the wallet.
            throw e
        } catch (e: Exception) {
            e.message ?: "this wallet can't report its network"
        }
    }

    // Runs one action, showing the backend code (invalid_signature,
    // verification_expired, ...) with the reason when the API refuses.
    fun runAction(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                action()
            } catch (e: DynamicException.Api) {
                snackbar.showSnackbar("${e.code}: ${e.reason}")
            } catch (e: DynamicException) {
                snackbar.showSnackbar(e.message ?: "Verification failed")
            } catch (e: Exception) {
                snackbar.showSnackbar("native: ${e.message}")
            } finally {
                busy = false
            }
        }
    }

    // Empty inputs are sent as absent, not as empty strings.
    fun optional(text: String): String? = text.ifEmpty { null }

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text("Verify Ownership", style = AppTextStyles.SectionHeading)
        }
        Spacer(Modifier.height(16.dp))
        unsupportedReason?.let {
            Text(
                "Ownership can't be verified for this wallet: $it",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
        }
        // Read-only while a challenge is pending: completion signs the challenge
        // as started, so an edit would not apply.
        OutlinedTextField(
            value = externalId,
            onValueChange = { externalId = it },
            readOnly = started != null,
            label = { Text("External ID (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = statement,
            onValueChange = { statement = it },
            readOnly = started != null,
            label = { Text("Statement (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        AppButton(
            onClick = {
                result = null
                runAction {
                    // Embedded wallets need the wallet:sign step-up; external wallets sign in their own app.
                    if (wallet.isEmbedded && !stepUp.ensure("wallet:sign")) return@runAction
                    result = Sdk.client.walletOwnership.verifyWalletOwnership(
                        wallet,
                        externalId = optional(externalId),
                        statement = optional(statement),
                    )
                }
            },
            enabled = !busy && unsupportedReason == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "Working…" else "Verify", style = AppTextStyles.ButtonLabel) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                started = null
                result = null
                runAction {
                    // Step by step has no wallet to read the network from, so ask for it:
                    // the same lookup verifyWalletOwnership uses.
                    val networkId = Sdk.client.wallets.getActiveNetworkId(wallet)
                    started = Sdk.client.walletOwnership.startWalletOwnershipVerification(
                        wallet.chain,
                        wallet.address,
                        networkId,
                        externalId = optional(externalId),
                        statement = optional(statement),
                    )
                }
            },
            enabled = !busy && unsupportedReason == null && started == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Start step by step") }
        started?.let { pending ->
            Spacer(Modifier.height(16.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Message to sign", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer { Text(pending.message, style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(8.dp))
                    Text("Expires ${pending.expiresAt}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            runAction {
                                if (wallet.isEmbedded && !stepUp.ensure("wallet:sign")) return@runAction
                                val signature = wallet.signMessage(pending.message)
                                result = Sdk.client.walletOwnership.completeWalletOwnershipVerification(
                                    pending.verificationId,
                                    signature,
                                )
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Sign and complete") }
                    TextButton(
                        onClick = { started = null },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Discard and edit") }
                }
            }
        }
        result?.let { done ->
            Spacer(Modifier.height(16.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Verification", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("Status: ${done.verification.status}", style = MaterialTheme.typography.bodyMedium)
                    Text("Address: ${done.verification.address}", style = MaterialTheme.typography.bodyMedium)
                    Text("Chain ID: ${done.verification.chainId}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("Receipt", style = MaterialTheme.typography.bodyLarge)
                    SelectionContainer { Text(done.receipt, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
    StepUpHost(stepUp)
}
