# Changelog

## 2.0.0-beta.8

### Features

- **mobile-sdks:** add wallet ownership verification ([#4537](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4537))
- **ton:** add signMessage to the native mobile SDKs ([#4565](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4565))
- **business-accounts:** request ownership repair from the mobile SDKs ([#4586](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4586))
- **mobile-sdks:** add getActiveNetworkId for wallets ([#4588](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4588))

### Fixes

- **mobile-sdks:** isolate the chain network readers to the main actor ([#4603](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4603))


## 2.0.0-beta.7

### Features

- **native-mobile-sdks:** execute Solana yield vault transactions ([#4353](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4353))
- **business-accounts:** accept a lifetime value when resuming a signing proposal on mobile ([#4391](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4391))
- **business-accounts:** resume Solana transaction groups on mobile ([#4480](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4480))

### Fixes

- **mobile:** support standard Bitcoin recipients and base64 Solana signatures ([#4530](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4530))


## 2.0.0-beta.6

### Features

- **business-accounts:** accept unsatisfiable approval rules on mobile ([#4312](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4312))
- **yield:** add Sentora queued withdrawals to mobile SDKs ([#4375](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4375))

### Fixes

- **release:** resolve Flutter packages before native SDK analysis ([#4317](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4317))
- **sdks:** resume every signing proposal action on mobile ([#4330](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4330))
- **native-mobile-sdks:** stabilize Flutter wallet and client recovery ([#4333](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4333))
- **business-accounts:** gate mobile unsatisfiable refusals on 400 ([#4364](https://github.com/dynamic-labs/dynamic-js-sdk/pull/4364))

## 2.0.0-beta.5

### Fixes

- **release:** run the public release workflow on ubuntu-latest ([#383](https://github.com/dynamic-labs/mobile-sdks/pull/383))
- **deps:** override cross-spawn to \>=7.1.0 \<8.0.0 (GHSA-ghv9-86vm-4v8m) ([#384](https://github.com/dynamic-labs/mobile-sdks/pull/384))

## 2.0.0-beta.4

### Features

- **solana:** add block height and blockhash validity reads ([#328](https://github.com/dynamic-labs/mobile-sdks/pull/328))
- **solana:** sign and send a pre-built serialized transaction ([#329](https://github.com/dynamic-labs/mobile-sdks/pull/329))
- **sdk:** identify native clients by SDK name ([#375](https://github.com/dynamic-labs/mobile-sdks/pull/375))
- **waas:** add export screen controls and engine logging ([#378](https://github.com/dynamic-labs/mobile-sdks/pull/378))

### Fixes

- **waas:** correct unlock results and validate host origins ([#377](https://github.com/dynamic-labs/mobile-sdks/pull/377))
- **waas:** surface elevated access token requirements ([#379](https://github.com/dynamic-labs/mobile-sdks/pull/379))
- **release:** prepare Flutter sources and verify Android resources ([#380](https://github.com/dynamic-labs/mobile-sdks/pull/380))

## 2.0.0-beta.3

### Features

- **policy-engine:** add governed policy layer update ([#310](https://github.com/dynamic-labs/mobile-sdks/pull/310))
- **earn:** add Solana transaction steps and vault chain to Earn models ([#325](https://github.com/dynamic-labs/mobile-sdks/pull/325))
- **earn:** report step progress on deposit, withdraw and claim ([#327](https://github.com/dynamic-labs/mobile-sdks/pull/327))

### Fixes

- **release:** install Flutter/Android SDKs, allow manual dispatch, create release on OSS ([#309](https://github.com/dynamic-labs/mobile-sdks/pull/309))
- **auth:** expose verified credential public identifier ([#311](https://github.com/dynamic-labs/mobile-sdks/pull/311))
- **waas:** normalize SVM hex before signing ([#312](https://github.com/dynamic-labs/mobile-sdks/pull/312))
- **waas:** derive SVM public key from created wallet address ([#313](https://github.com/dynamic-labs/mobile-sdks/pull/313))
- **auth:** refresh active sessions before expiry ([#314](https://github.com/dynamic-labs/mobile-sdks/pull/314))
- **waas:** clear unauthorized sessions across platform adapters ([#315](https://github.com/dynamic-labs/mobile-sdks/pull/315))
- **android:** map malformed passkey response JSON to DynamicPasskeyException.Failed ([#318](https://github.com/dynamic-labs/mobile-sdks/pull/318))
- **ios:** reject overlapping passkey ceremonies and a missing rpId ([#319](https://github.com/dynamic-labs/mobile-sdks/pull/319))
- **ios:** enforce allowCredentials on passkey assertions below iOS 17.4 ([#320](https://github.com/dynamic-labs/mobile-sdks/pull/320))
- **android:** keep passkey provider on runtime classpath ([#322](https://github.com/dynamic-labs/mobile-sdks/pull/322))
- preserve native SDK errors and signing payloads ([#337](https://github.com/dynamic-labs/mobile-sdks/pull/337))

## 2.0.0-beta.2

### Features

- Add business account signing proposal support ([#252](https://github.com/dynamic-labs/mobile-sdks/pull/252))
- Add standalone policy engine packages ([#253](https://github.com/dynamic-labs/mobile-sdks/pull/253))
- Migrate Sui mobile SDKs to gRPC ([#254](https://github.com/dynamic-labs/mobile-sdks/pull/254))
- align mobile instrumentation with the JS SDK ([#258](https://github.com/dynamic-labs/mobile-sdks/pull/258))
- align policy engine and business accounts with the JS SDK ([#261](https://github.com/dynamic-labs/mobile-sdks/pull/261))
- add customRole to business-account members ([#263](https://github.com/dynamic-labs/mobile-sdks/pull/263))
- **business-account:** accept initialSignerRules on addBusinessAccountSigner ([#267](https://github.com/dynamic-labs/mobile-sdks/pull/267))
- **business-account:** throw typed named errors from resumeSigningProposal ([#275](https://github.com/dynamic-labs/mobile-sdks/pull/275))
- **business-account:** validate SVM signing intents and stricter intent checks ([#276](https://github.com/dynamic-labs/mobile-sdks/pull/276))
- **waas:** add resume7702AuthorizationProposal ([#278](https://github.com/dynamic-labs/mobile-sdks/pull/278))
- **waas:** add prepareSigningIntent and prepareExportIntent to WaasEngine ([#279](https://github.com/dynamic-labs/mobile-sdks/pull/279))
- **auth:** log and rethrow ProjectSettings parse failures in initialize ([#280](https://github.com/dynamic-labs/mobile-sdks/pull/280))
- **btc:** add a public buildPsbt generated from the spec ([#287](https://github.com/dynamic-labs/mobile-sdks/pull/287))
- **waas:** add signRawMessage for raw 32-byte digests, as dynamic-js-sdk does ([#289](https://github.com/dynamic-labs/mobile-sdks/pull/289))
- **evm:** add calculateEvmTransactionFee, as dynamic-js-sdk does ([#290](https://github.com/dynamic-labs/mobile-sdks/pull/290))
- **auth:** add getDeviceRegistrationTokenFromUrl and detectDeviceRegistrationRedirect, as dynamic-js-sdk does ([#292](https://github.com/dynamic-labs/mobile-sdks/pull/292))
- **waas:** add rawSign and password to signRawMessage, as dynamic-js-sdk does ([#293](https://github.com/dynamic-labs/mobile-sdks/pull/293))
- **evm:** add humanReadableAmount and usdAmount to calculateEvmTransactionFee, as dynamic-js-sdk does ([#294](https://github.com/dynamic-labs/mobile-sdks/pull/294))

### Fixes

- **auth:** tear down the WaaS engine on sign-out ([#255](https://github.com/dynamic-labs/mobile-sdks/pull/255))
- **dart:** add policy engine package license ([#256](https://github.com/dynamic-labs/mobile-sdks/pull/256))
- **release:** add DynamicSdkPolicyEngine to the Swift dependency map ([#260](https://github.com/dynamic-labs/mobile-sdks/pull/260))
- model policy layer deletion markers and import launch in Kotlin ([#262](https://github.com/dynamic-labs/mobile-sdks/pull/262))
- **deps:** bump brace-expansion to 5.0.12 via pnpm override ([#265](https://github.com/dynamic-labs/mobile-sdks/pull/265))
- **deps:** bump turbo to 2.11.7 + override esbuild \>=0.25.0 (medium severity alerts) ([#266](https://github.com/dynamic-labs/mobile-sdks/pull/266))
- **business-account:** default thresholdSignatureScheme to TWO\_OF\_TWO when creating a wallet ([#268](https://github.com/dynamic-labs/mobile-sdks/pull/268))
- **business-account:** resume message and raw signing proposals on any chain ([#269](https://github.com/dynamic-labs/mobile-sdks/pull/269))
- **generator:** make generated Dart clean under flutter\_lints ([#277](https://github.com/dynamic-labs/mobile-sdks/pull/277))
- **swift:** align Swift manifests and declare the dependencies each package uses ([#283](https://github.com/dynamic-labs/mobile-sdks/pull/283))
- **swift:** build each XCFramework from its own package so Core is shared ([#284](https://github.com/dynamic-labs/mobile-sdks/pull/284))
- **swift:** keep Sui gRPC types and imports out of the public interface ([#285](https://github.com/dynamic-labs/mobile-sdks/pull/285))
- **swift:** give each framework its own Sodium module name ([#286](https://github.com/dynamic-labs/mobile-sdks/pull/286))
- **flutter:** make the Flutter demo analyze cleanly against the split packages ([#288](https://github.com/dynamic-labs/mobile-sdks/pull/288))
- **swift:** stop Evm embedding swift-nio and swift-log by repinning web3.swift ([#291](https://github.com/dynamic-labs/mobile-sdks/pull/291))
- **ci:** repair release workflow and Kotlin/.NET package builds ([#297](https://github.com/dynamic-labs/mobile-sdks/pull/297))
- **deps:** bump swift-nio to 2.103.0 + tsx to 4.23.15 (Dependabot highs) ([#298](https://github.com/dynamic-labs/mobile-sdks/pull/298))
- **dotnet:** commit the MAUI targets file and resolve Android bridge plugins in CI ([#300](https://github.com/dynamic-labs/mobile-sdks/pull/300))

## 2.0.0-beta.1

- Add generated Dynamic SDKs for Dart, Kotlin, Swift, and .NET.
- Add authentication, MFA, and Business Account APIs.
- Add opt-in EVM, Solana, TON, Bitcoin, Stellar, Sui, Earn, and ZeroDev modules.
- Add external wallet, embedded wallet, and private key export modules.
- Add SDK instrumentation and platform request metadata.
- Add OpenAPI drift checks and cross-platform release tests.
