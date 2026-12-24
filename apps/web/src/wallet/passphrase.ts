// BIP-39 passphrase flag (Fix Lane 1 open item (a), Sol p13a, landed
// 2026-11-19 in 149.9s). Non-secret metadata only: records that a
// passphrase was used, so unlock can require it. The passphrase itself is
// never persisted here — it lives only in the vault's unlocked session.
const PASSPHRASE_USED_KEY = 'bawa-vault-passphrase-used';

export function isPassphraseUsed(): boolean {
  try {
    return localStorage.getItem(PASSPHRASE_USED_KEY) === '1';
  } catch {
    // Storage may be unavailable (SecurityError): fail open — the
    // unlock flow treats an unreadable flag as "no passphrase used",
    // matching the sibling modules (auto-lock, backup-state).
    return false;
  }
}

export function setPassphraseUsed(used: boolean): void {
  try {
    localStorage.setItem(PASSPHRASE_USED_KEY, used ? '1' : '0');
  } catch {
    // Storage may be unavailable: the flag is best-effort metadata,
    // never on the unlock path — ignore the write.
  }
}

/**
 * BIP-39 requires the passphrase to be NFKD-normalised before seed
 * derivation (P1.4). Without this, the same passphrase typed in
 * composed form (café with a single é) and decomposed form (e plus
 * a combining accent) derives two different wallets in Wallet Core,
 * while @scure/bip39 (the API-key path) normalises and derives the
 * standard one — so addresses and the API key disagreed, and a
 * compliant restore elsewhere showed a different, empty wallet.
 * Every derivation site and the vault session boundary run the
 * passphrase through here. Idempotent: normalising twice is a no-op.
 * The mnemonic itself is normalised by normalizeMnemonic below.
 */
export function normalizePassphrase(passphrase: string): string {
  return passphrase.normalize('NFKD');
}
/**
 * BIP-39 seed derivation takes the mnemonic sentence NFKD-normalised,
 * and Wallet Core aborts (WASM assertion, not a catchable error) on
 * any other spacing: ideographic space (U+3000, the Japanese
 * separator), non-breaking space and double spaces all abort, as
 * does a Japanese-wordlist phrase in either spacing (probed
 * 2026-12-24 against wallet-core 4.11.1). So every derivation site
 * and the vault session boundary run the mnemonic through here:
 * NFKD (which folds U+3000 and fullwidth letters to plain ASCII),
 * then single-space joining. A stored or imported English phrase is
 * already in this form, so this is a no-op for existing wallets; it
 * only rescues pastes and older stored forms that would otherwise
 * abort or derive a different seed in the @scure/bip39 paths.
 * Case is not folded here: the import splitter lowercases English
 * words, and a phrase that reaches derivation is already canonical.
 * Non-English wordlists stay unsupported because the engine cannot
 * derive from them; import validation remains English-only and
 * refuses them instead of accepting a phrase it cannot restore.
 */
export function normalizeMnemonic(mnemonic: string): string {
  return mnemonic.normalize('NFKD').trim().split(/\s+/u).join(' ');
}

/**
 * Migration warning (owner decision D7), shown where a passphrase is
 * entered. It must name the composed form: that is the form whose
 * derived addresses change under NFKD normalisation.
 */
export const PASSPHRASE_NFKD_MIGRATION_WARNING =
  'Passphrases are normalised (NFKD) before use, as BIP-39 requires. ' +
  'If you created a wallet in an older Bawa with a composed-form ' +
  'passphrase (for example café typed with a single é character) and ' +
  'it now looks empty, stop and check before sending anything to the ' +
  'addresses shown: the older version derived different addresses ' +
  'from that composed form. Your phrase and passphrase are unchanged ' +
  'and your funds are not lost — they sit on the addresses the older ' +
  'version showed.';
