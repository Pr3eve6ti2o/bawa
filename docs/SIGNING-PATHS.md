# Signing-path inventory (audit A029/A027, regenerated 2026-12-26)

Every exported signing entry point in the web wallet, what it
signs, and how the signed result leaves the device. This table is
gated by `tests/signing-paths-inventory.test.mjs`: a new exported
`sign*` function in `apps/web/src/wallet/` that is missing here
fails the root suite, so the inventory regenerates with the code
instead of drifting behind it.

Broadcast split, stated the same way in README and SECURITY: Send
broadcast runs on EVM chains behind the user's explicit Send tap.
Non-EVM Send adapters sign offline and do not broadcast. Swap
execution (LI.FI, Velora, and the STON.fi TON route behind the
opt-in unverified-paths build flag, off by default) broadcasts the
signed swap transaction the user reviewed.

| Entry point | File | Signs | Broadcast |
| --- | --- | --- | --- |
| `signEvmOffline` | `apps/web/src/wallet/send.ts` | EVM native transfer | Send tap, EVM |
| `signEthOffline` | `apps/web/src/wallet/send.ts` | Ethereum native transfer | Send tap, EVM |
| `signEvmTokenOffline` | `apps/web/src/wallet/send.ts` | ERC-20 transfer | Send tap, EVM |
| `signEvmCallOffline` | `apps/web/src/wallet/send.ts` | EVM contract call (swap/approval) | Reviewed swap tap |
| `signEvmCalldataOffline` | `apps/web/src/wallet/send.ts` | EVM calldata transaction | Reviewed swap tap |
| `signEvmUnsignedTxWithDigest` | `apps/web/src/wallet/send.ts` | Pre-built unsigned EVM transaction | Caller-reviewed |
| `signBtcOffline` | `apps/web/src/wallet/send.ts` | Bitcoin transfer | Offline only |
| `signTrxOffline` | `apps/web/src/wallet/send.ts` | TRON native transfer | Offline only |
| `signTrc20Offline` | `apps/web/src/wallet/send.ts` | TRC-20 transfer | Offline only |
| `signTonOffline` | `apps/web/src/wallet/send.ts` | TON native transfer | Offline only |
| `signJettonOffline` | `apps/web/src/wallet/send.ts` | TON jetton transfer | Offline only |
| `signSolOffline` | `apps/web/src/wallet/send.ts` | Solana native transfer | Offline only |
| `signSplOffline` | `apps/web/src/wallet/send.ts` | SPL token transfer | Offline only |
| `signStonfiOrderTonOffline` | `apps/web/src/wallet/stonfi-signing.ts` | STON.fi swap order (TON) | Opt-in unverified-paths flag, off by default |
| `signEvmOfflineWithImportedKey` | `apps/web/src/wallet/private-key-send.ts` | EVM native transfer, imported key | Send tap, EVM |
| `signEvmTokenOfflineWithImportedKey` | `apps/web/src/wallet/private-key-send.ts` | ERC-20 transfer, imported key | Send tap, EVM |
| `signPaymentLink` | `apps/web/src/wallet/payment-link-signing.ts` | Payment-link parameters (Ed25519) | Link itself |
| `signPaymentLinkForVault` | `apps/web/src/wallet/payment-link-signing.ts` | Payment-link parameters from the vault key | Link itself |
| `signWebhook` | `apps/web/src/wallet/payment-webhook.ts` | Webhook payload (HMAC hint) | Merchant endpoint |

Simulation coverage: the Send review simulates EVM (`eth_call` of
the exact call) and Solana native transfers; other chains state
plainly that simulation is unavailable rather than faking a result.
Swap review decodes the reviewed transaction before the signing
tap. A builder adding a path adds its row here in the same change;
the gate test enforces it.
