# Custody

> **Scope:** how Bawa holds the user's keys, what the app guarantees, and what it does not. This is the home for custody facts; the vault implementation is `apps/web/src/wallet/vault.ts`, its design is [`docs/vault-design.md`](vault-design.md), and the signing boundary is `apps/web/src/wallet/core.ts` / `apps/web/src/wallet/send.ts`. If this page and the code disagree, the code is authoritative and the disagreement is a bug in this page — report it rather than guessing.
>
> **What you will be able to do after reading this page:** explain where the recovery phrase lives and in what form, name the four guarantees the app makes and the four it does not, and describe exactly what happens on unlock and on lock.
>
> **Terms used here.** *Self-custodial* means the user, and only the user, holds the keys: no server, no account, and no other party holds a copy. The *recovery phrase* (also called the mnemonic) is the 24-word phrase from which all keys are derived. The *vault* is the encrypted envelope that stores the phrase in the browser. *AES-GCM-256* is the authenticated encryption used for that envelope; *PBKDF2* is the password-based key derivation that turns the user's password into the encryption key.

## Contents

- [What custody means here](#what-custody-means-here)
- [What the app guarantees](#what-the-app-guarantees)
- [What the app does not guarantee](#what-the-app-does-not-guarantee)
- [Unlock behaviour](#unlock-behaviour)
- [Test-only identities](#test-only-identities)

## What custody means here

Bawa is a self-custodial wallet: the recovery phrase is generated in the browser or imported, encrypted under the user's password (if one is set), and stored only in this browser's `localStorage`. No server, no account, and no other party holds a copy. Losing both the password and the words means losing the wallet — there is no recovery path the app can offer, and anyone who learns the words can spend from the wallet.

There is no password reset, no support desk that can restore access, and no backup on a server. That is not a missing feature; it is what self-custody means. The recovery words can restore the wallet without the password. The password only unlocks the copy stored in this browser. If that copy is lost, you need the words. If you lose both the words and access to the stored copy, nobody can recover the funds, including the developers.

## What the app guarantees

- **Encrypted at rest.** The mnemonic is stored only as an AES-GCM-256 ciphertext inside the versioned vault envelope ([`docs/vault-design.md`](vault-design.md)). The envelope never contains a mnemonic, seed, key, or password in plaintext. "Versioned" means the envelope carries a format version, so a future format change can migrate old vaults instead of breaking them.
- **Transient plaintext.** The decrypted mnemonic lives only in the vault module's closure while unlocked, and `lock()` drops every reference. It is never held in React state, component refs, `localStorage`, or logs. JavaScript strings cannot be overwritten, so "dropped" is the guarantee — not byte-level erasure. The app is honest about that limit: dropping a reference lets the garbage collector reclaim the memory, but it cannot promise the bytes are gone from memory at a specific instant.
- **No inter-screen secret handoff.** Secrets are not passed between screens: the backup screen reads the mnemonic from the vault module's closure via `withMnemonic` while the vault is unlocked (`apps/web/src/screens/backup.tsx`), and the phrase never enters navigation state, `localStorage`, or logs. (An earlier draft of this document described a single-use handoff module at apps/web/src/wallet/secret-handoff.ts; no such file exists at token-gaps `ceade79` — the module is gone, so the bullet was rewritten 2026-11-28.)
- **Gated reveal.** The recovery phrase is shown only on the mnemonic backup screen, and only after a password re-prompt (password-only reveal — the safety quiz was removed, S3-A; `apps/web/src/screens/backup.tsx`). The password is verified first without changing lock state; only a correct password unlocks the vault, which the reveal needs — so revealing does leave the vault unlocked, and the screen offers "Hide recovery phrase and lock vault" to lock it again. The phrase is cleared from screen state when hidden or when the screen unmounts. The failure mode this guards against is a shoulder-surfer or a shared screen: the phrase is never shown without the password being typed first, and it does not linger on screen after the user is done.
- **Test identities are marked, not enforced, here.** A vault created with test provenance carries `isTesting: true` in its envelope, and `isTestVault()` reports it. The flag alone does not block anything: the send boundary must refuse to broadcast from a test-marked account, and that enforcement lives in the send path, not in the vault. A test that only checks the flag proves marking, not safety — the safety claim needs a test that attempts a broadcast from a test-marked account and watches it refuse.

## What the app does not guarantee

- **No protection while unlocked against page code.** Any script running in the page (including a compromised dependency or extension with page access) can read the mnemonic while the vault is unlocked. Keep the vault locked when not signing, and keep the unlock lifetime short (auto-lock is configured in Security settings). This is the single most important limitation on this page: the vault protects the phrase at rest, not against code that runs in the same page while the vault is open.
- **No hardware custody.** There is no Ledger, Trezor, or other hardware-signer support. The signing key is derived in the page by the Wallet Core WASM engine. A hardware signer would keep the key off the page entirely; without one, the key is in page memory while unlocked, which is why the previous bullet matters.
- **No backup against whole-profile loss.** The vault backup is a second copy of the same encrypted envelope in the same browser. It recovers a damaged primary envelope; it does not survive losing the browser profile, the device, or the password. The 24 words on paper, stored offline in two places, are the only whole-loss backup.
- **No broadcast safety from the vault alone.** The vault knows nothing about transactions. Simulation, confirmation, and the test-account broadcast block are send-path responsibilities. Do not look to the vault for a guarantee about what gets broadcast — that guarantee lives in [`docs/wallet-lifecycle.md`](wallet-lifecycle.md) and the send path.

## Unlock behaviour

- Unlocking requires the vault password, when one was set at creation, the password is optional (owner order 2026-11-28; a passwordless vault unlocks without one), and the BIP-39 passphrase, if one was used at creation. A wrong password and a tampered ciphertext produce the same single fixed message by design. (Corrected by fix-audit-3 Lane F, 2026-12-02, audit-redo finding 1F-F17.) The single fixed message is deliberate: distinguishing "wrong password" from "tampered ciphertext" would tell an attacker which of the two they got wrong, so the wallet refuses to say.
- Locking is explicit (lock action, auto-lock timer) and drops the mnemonic. It also hides derived addresses and clears balances and history from app state until the vault is unlocked again.
- The password re-prompt on the backup screen verifies the password before unlocking: a wrong password never unlocks anything. A correct password unlocks the vault for the reveal, and hiding the phrase locks it again.

## Test-only identities

Test wallets in this codebase are disposable by construction: public BIP-39 test vectors (for example the abandon-vector phrase) and freshly generated test mnemonics, never funded with real mainnet funds, never production keys. A vault created with `TEST_PROVENANCE` is marked `{ source: 'test', isTesting: true }`. Test fixtures live beside the code they exercise (`vault.test.ts`), and no test data is production data.

The rule is absolute: a test mnemonic that ever held real funds stops being a test mnemonic. Freshly generated test mnemonics are created for testing only, and public test vectors are public — anyone in the world knows the abandon-vector phrase, so anything funded with it is already compromised.

## Next step

For the vault envelope's design, format, versioning, and key derivation, see [vault design](vault-design.md). For the order of operations the vault participates in (create, unlock, sign, broadcast), see [wallet lifecycle](wallet-lifecycle.md). For the signing boundary itself, see `apps/web/src/wallet/core.ts` and `apps/web/src/wallet/send.ts`.
