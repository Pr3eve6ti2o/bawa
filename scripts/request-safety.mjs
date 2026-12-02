// scripts/request-safety.mjs — request-boundary safety for the
// one-prompt builder (1E-F03). Re-lands the PR1 fix documented in
// NOV18-TRUTH-REPRODUCIBILITY-EVIDENCE.md §5–§6, which never landed:
// scripts/build-wallet.mjs wrote the raw user request verbatim into
// every JSON report, so a request carrying a private key, seed phrase
// or mnemonic was persisted to disk in the report.
// Pure module, no I/O; exported for unit testing.

// Assignment language: a secret named, then a value — "my private key
// is …", "seed phrase: …", "mnemonic = …". Mere mention of a concept
// ("what is a private key?") is NOT a refusal: there must be an
// assignment marker and a non-empty value after it.
const SECRET_ASSIGNMENT =
  /\b(private\s+key|seed\s+phrase|mnemonic|recovery\s+phrase|secret\s+key|extended\s+private\s+key)\b[^.;\n]{0,120}?\s*(is|:|=|—|–)\s*\S+/i;

// Extended private-key shapes: xprv/tprv/zprv/yprv/vprv followed by at
// least 20 base58 characters. A bare word ("what is an xprv?") is not
// a refusal — the length floor is what makes it a key shape.
const EXTENDED_PRIVATE_KEY =
  /\b(?:xprv|tprv|zprv|yprv|vprv)[1-9A-HJ-NP-Za-km-z]{20,}\b/;

// A bare 64-hex token is the raw-private-key shape (32 bytes hex).
const HEX_64 = /\b[0-9a-fA-F]{64}\b/;

export function containsSecretInput(request) {
  if (typeof request !== 'string') return false;
  return (
    SECRET_ASSIGNMENT.test(request) ||
    EXTENDED_PRIVATE_KEY.test(request) ||
    HEX_64.test(request)
  );
}

// Fixed sentence written into the report when secret-bearing input is
// refused. Fixed, so the report never echoes any part of the request.
export const SECRET_INPUT_REFUSAL =
  'build-wallet refuses requests that contain secret material (a private key, seed phrase, mnemonic or extended private key). Re-run without any secret material.';

// Maps a classifier failure reason to the value written into the
// report's classificationFailure field. The non-ETH reason names the
// rejected chain as written in the request, so it becomes the fixed
// code `non-eth-evm-chain`. The generic `cannot classify request` is
// kept verbatim so existing report consumers hold (clean-checkout
// asserts it). Any other reason passes through unchanged: the
// chain-unsupported reason names normalised registry chain ids (a
// closed vocabulary, not user text) and the Solana/Cosmos build-wallet
// tests assert the chain is named there.
// Limitation: a bare mnemonic with no assignment language ("abandon
// ability able …" with no "my seed phrase is") is not detected —
// there is no reliable shape for it without the BIP-39 wordlist, and
// a word-count heuristic would refuse ordinary prose. The assignment,
// extended-key and 64-hex shapes above are the detectable ones.
export function classificationFailureCode(reason) {
  if (typeof reason !== 'string') return 'cannot classify request';
  if (reason.startsWith('non-ETH EVM chain requested:')) {
    return 'non-eth-evm-chain';
  }
  return reason;
}
