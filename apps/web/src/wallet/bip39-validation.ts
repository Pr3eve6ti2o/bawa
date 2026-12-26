// apps/web/src/wallet/bip39-validation.ts
/**
 * BIP-39 helpers. Read the roles before reusing an export — this file
 * is NOT one thing (L-46: the old header claimed the whole file was
 * validation / test-vector / docs use only, which was wrong):
 *
 * - PRODUCTION: splitMnemonicAndPassphrase — the import field's
 *   splitter (screens/import-wallet.tsx). It validates candidate
 *   prefixes with validateBip39Mnemonic, so that helper is on the
 *   production path too, through this function only.
 * - HELPERS (validation / test-vector / docs use): validateBip39Mnemonic,
 *   bip39SeedHex, generateBip39Mnemonic. No production screen calls
 *   them directly; production mnemonic handling — seed derivation,
 *   the vault — is Trust Wallet Core WASM (@trustwallet/wallet-core
 *   4.11.1), never this file.
 *
 * Never log a mnemonic or seed.
 */
import {
  entropyToMnemonic,
  generateMnemonic,
  mnemonicToSeedSync,
  validateMnemonic,
} from '@scure/bip39';
import { wordlist } from '@scure/bip39/wordlists/english.js';
import { normalizeMnemonic, normalizePassphrase } from './passphrase';

// BIP-39 compatibility requires 2048 PBKDF2 rounds; this is not a setting.
// @scure/bip39 applies this fixed iteration count internally.
export const BIP39_PBKDF2_ROUNDS = 2048;

export function validateBip39Mnemonic(mnemonic: string): boolean {
  try {
    return validateMnemonic(normalizeMnemonic(mnemonic), wordlist);
  } catch {
    return false;
  }
}

export function bip39SeedHex(mnemonic: string, passphrase = ''): string {
  if (!validateBip39Mnemonic(mnemonic)) {
    throw new Error('Invalid mnemonic.');
  }

  const seed = mnemonicToSeedSync(normalizeMnemonic(mnemonic), normalizePassphrase(passphrase));
  return Array.from(seed, (byte) => byte.toString(16).padStart(2, '0')).join('');
}

export function generateBip39Mnemonic(
  strength: 128 | 256 = 256,
  entropy?: Uint8Array,
): string {
  if (entropy !== undefined) {
    const expectedLength = strength / 8;
    if (entropy.length !== expectedLength) {
      throw new Error(
        `Expected ${expectedLength} bytes of entropy for ${strength}-bit strength.`,
      );
    }
    return entropyToMnemonic(entropy, wordlist);
  }

  return generateMnemonic(wordlist, strength);
}

// Lane C, item 5: one import field takes every recovery-phrase form.
// A 12/15/18/21/24-word phrase is read as-is; anything longer splits at
// the single valid BIP-39 prefix — and the rest is the passphrase, so
// a 25-word paste (24 words + an extra word) works in the same field
// as a 24-word paste, with no second section. When more than one
// prefix validates the input is ambiguous and is refused (Phase 4,
// 3A F11): the old shortest-first rule silently restored the wrong
// wallet in ~11% of 24-word + passphrase pastes.
//
// Splitting rule, chosen so a mistyped phrase can never silently restore
// a DIFFERENT wallet: when the total word count is itself a valid
// BIP-39 count (12/15/18/21/24), the whole input must validate as that
// mnemonic — shorter prefixes are never tried. Only a total that is not
// a valid count splits at the longest valid prefix (a 12-word prefix
// passes its 4-bit checksum one time in sixteen, so trying it inside an
// exact-count input could restore the wrong wallet).
interface SplitMnemonic {
  mnemonic: string;
  passphrase: string;
}

const MNEMONIC_WORD_COUNTS = [24, 21, 18, 15, 12] as const;

export const IMPORT_PHRASE_HINT =
  'Enter a 12-, 15-, 18-, 21- or 24-word recovery phrase, with an extra word if your wallet uses one.';

export function splitMnemonicAndPassphrase(input: string): SplitMnemonic {
  const words = input.trim().split(/\s+/u).filter((word) => word.length > 0);

  if (words.length < 12) {
    throw new Error(
      'Enter a 12-, 15-, 18-, 21- or 24-word recovery phrase.',
    );
  }

  // An exact-count input is a plain mnemonic: it must validate whole.
  // Mnemonic words are case-normalised: mobile keyboards
  // autocapitalise the first word, and a capitalised or ALL-CAPS
  // paste of a valid phrase must restore, not refuse. Only the
  // mnemonic is normalised — a passphrase (below) stays case-exact.
  if (
    (MNEMONIC_WORD_COUNTS as readonly number[]).includes(words.length)
  ) {
    const candidate = normalizeMnemonic(
      words.map((word) => word.toLowerCase()).join(' '),
    );
    if (validateBip39Mnemonic(candidate)) {
      return { mnemonic: candidate, passphrase: '' };
    }
    const detection = detectImportSchemes(input);
    const hint = detection.candidates.length > 0
      ? ' This could be: ' + detection.candidates.join(', ') +
        '. If it uses a passphrase, put the passphrase in its own field below and enter the exact phrase here.'
      : '';
    throw new Error(
      'That is not a valid recovery phrase (BIP-39). Check every word and try again.' + hint,
    );
  }

  // A longer input is a mnemonic plus a passphrase. Every plausible
  // prefix is checked and the split is accepted only when exactly one
  // prefix validates: when two validate the input is ambiguous (a
  // 24-word mnemonic whose first 12 words also pass their checksum,
  // or a 12-word mnemonic whose 24-word prefix passes) and either
  // order would silently restore the wrong wallet for one shape, so
  // the input is refused instead of guessed.
  const counts =
    words.length > 24
      ? ([12, 15, 18, 21, 24] as const)
      : MNEMONIC_WORD_COUNTS;
  const valid: { count: number; mnemonic: string }[] = [];
  for (const count of counts) {
    if (words.length < count) continue;
    const candidate = normalizeMnemonic(
      words
        .slice(0, count)
        .map((word) => word.toLowerCase())
        .join(' '),
    );
    if (validateBip39Mnemonic(candidate)) {
      valid.push({ count, mnemonic: candidate });
    }
  }
  if (valid.length === 1) {
    const only = valid[0]!;
    return {
      mnemonic: only.mnemonic,
      passphrase: words.slice(only.count).join(' '),
    };
  }
  if (valid.length > 1) {
    throw new Error(
      'This phrase could be split more than one way into a recovery phrase and extra words. Enter the exact 12-, 15-, 18-, 21- or 24-word recovery phrase on its own.',
    );
  }

  throw new Error(
    'That is not a valid recovery phrase. Check every word and try again.',
  );
}

/**
 * B11: which recovery schemes a paste could belong to. Several schemes
 * share word counts and wordlists, so a paste is never silently
 * assigned to one: the import screen shows these candidates and the
 * user confirms BIP-39 before anything is derived or saved.
 */
export interface ImportSchemeDetection {
  wordCount: number;
  bip39Valid: boolean;
  candidates: string[];
}

export function detectImportSchemes(input: string): ImportSchemeDetection {
  const words = input.trim().split(/\s+/u).filter((w) => w.length > 0)
    .map((w) => w.toLowerCase());
  const wordSet = new Set(wordlist);
  const allInList = words.length > 0 && words.every((w) => wordSet.has(w));
  const bip39Valid =
    (MNEMONIC_WORD_COUNTS as readonly number[]).includes(words.length) &&
    validateBip39Mnemonic(words.join(' '));
  const candidates: string[] = [];
  if (bip39Valid) candidates.push('BIP-39');
  if (allInList && words.length === 24) {
    candidates.push('TON native (24 words)', 'Cardano (24 words)');
  }
  if (allInList && words.length === 15) candidates.push('Cardano (15 words)');
  if (words.length === 25) {
    candidates.push('Monero (25 words)', 'BIP-39 phrase plus passphrase');
  }
  if (words.length === 13) {
    candidates.push('Electrum (13 words)', 'Monero legacy (13 words)');
  }
  if (allInList && words.length === 12 && !bip39Valid) {
    candidates.push('Electrum (12 words)');
  }
  if (!bip39Valid && allInList &&
      (MNEMONIC_WORD_COUNTS as readonly number[]).includes(words.length) &&
      candidates.length === 0) {
    candidates.push('A non-BIP-39 scheme using the same wordlist');
  }
  return { wordCount: words.length, bip39Valid, candidates };
}

/**
 * B03: parse the import form. When the separate passphrase field is
 * used, its value is byte-exact — leading, trailing and repeated
 * spaces are kept exactly as typed, matching how the passphrase was
 * set at creation — and the phrase field must hold the exact
 * recovery phrase on its own. With the field empty, the legacy
 * single-field split still accepts a pasted extra word.
 */
export function parseImportPhrase(
  phraseInput: string,
  separatePassphrase: string,
): SplitMnemonic {
  if (separatePassphrase.length === 0) {
    return splitMnemonicAndPassphrase(phraseInput);
  }
  const words = phraseInput.trim().split(/\s+/u).filter((w) => w.length > 0);
  if (!(MNEMONIC_WORD_COUNTS as readonly number[]).includes(words.length)) {
    throw new Error(
      'With a passphrase in its own field, enter the exact 12-, 15-, 18-, 21- or 24-word recovery phrase on its own.',
    );
  }
  const candidate = normalizeMnemonic(
    words.map((w) => w.toLowerCase()).join(' '),
  );
  if (!validateBip39Mnemonic(candidate)) {
    const detection = detectImportSchemes(phraseInput);
    const hint = detection.candidates.length > 0
      ? ' This could be: ' + detection.candidates.join(', ') + '.'
      : '';
    throw new Error(
      'That is not a valid recovery phrase (BIP-39). Check every word and try again.' + hint,
    );
  }
  return { mnemonic: candidate, passphrase: separatePassphrase };
}
