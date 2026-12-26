// STON.fi Omniston TON order signing — Lane B (2026-11-27).
//
// The gap this closes: Bawa already signs TON transfers offline
// (signTonOffline in wallet/send.ts, V4R2) — but that signs a SINGLE
// transfer only (to + amount + seqno). Omniston orders need TON
// Connect-style signing of the order's messages
// (orderTx.messages from tonBuildSwap() / tonBuildEscrowTransfer()):
// an ordered list of { targetAddress, sendAmount, payload, stateInit? },
// each carrying an arbitrary contract-call body. The SDK builds the
// unsigned transaction; the wallet signs it.
//
// Engine choice: the existing Trust Wallet Core engine — NOT a new
// signer. Wallet Core's TON SigningInput takes a REPEATED list of
// Transfer messages, and each Transfer carries exactly the fields an
// order message needs:
//
//   dest          <- TonMessage.targetAddress
//   amount        <- TonMessage.sendAmount (minimal big-endian, as in
//                    signTonOffline)
//   mode 3        <- pay-fees-separately + ignore-action-phase-errors,
//                    the same mode signTonOffline uses, and the mode
//                    TON Connect wallets send with by default
//   customPayload <- TonMessage.payload, a raw one-cell BoC encoded in
//                    Base64 (Wallet Core's documented encoding; the
//                    SDK gives the same BoC as hex, so this is a
//                    byte-preserving hex -> base64 conversion)
//   stateInit     <- TonMessage.jettonWalletStateInit, same encoding
//
// So no @ton/core is needed to SIGN — it is a devDependency only, used
// by the tests to parse the signed BoC and verify the signature.
// The signed BoC is returned only by the signing function. The
// broadcast leg lives below (`broadcastStonfiOrderTon`,
// swap-execution lane, 2026-11-29): it sends the signed BoC to
// TonCenter's sendBocReturnHash and returns the network's hash.
// QuoteId / HTLC secrets are the caller's concern — the signing
// function signs exactly the messages it is handed, in order, with
// nothing added or dropped.
//
// Limits, enforced loudly rather than silently worked around:
// - V4R2 wallets carry at most 4 outbound messages per external
//   message (the same limit TON Connect enforces per request). An
//   order with more messages fails instead of being split: the
//   Omniston TON wallet guide forbids dropping messages or splitting
//   the transaction silently.
// - The live order shape this was verified against (2026-11-27, real
//   RFQ 1 USDT on TON -> USDC on Base, quoteId
//   7fc458a6d46d6c9e1a19116cead9e8e546ee5083349c63cde89aa041175bc59e):
//   one message, 0.4 TON attached, a 3,162-byte payload BoC, no
//   stateInit. That exact message is the fixture in
//   stonfi-signing.test.ts.
import { TW } from '@trustwallet/wallet-core';
import { Cell } from '@ton/core';
import type { TonTransaction } from '@ston-fi/omniston-sdk';
import { loadCore } from '../engine/boundary';
import { deriveAddressesAt, requireWalletCore } from './core';
import { normalizeMnemonic, normalizePassphrase } from './passphrase';
import { pathFor } from './chains';
import { bytesToHex } from 'viem';
import { isRecord, ownValue, readBoundedBodyJson } from './guards';
import {
  assertIntentMatchesTransaction,
  type SigningIntent,
} from './signing-intent';
import {
  isValidMainnetTonAddress,
  readDevnetEnabled,
  tonAccountIdentity,
} from './devnet';
import { isTestVault } from './vault';
import {
  unverifiedPathDisabledReason,
  unverifiedPathsEnabled,
} from './unverified-paths';
import type { SendFailure } from './send';

/** V4R2 wallet limit: at most 4 outbound messages per external message. */
export const STONFI_TON_MAX_MESSAGES = 4;

/** Send mode used for every order message (same as signTonOffline). */
const STONFI_TON_SEND_MODE = 3;

/** Default validity window, seconds (same as signTonOffline). */
const STONFI_TON_DEFAULT_VALIDITY_SECONDS = 600;

/**
 * Gas allowance for the attached-TON bound (Phase 9, 9B-1): 1 TON in
 * nanotons. A Jetton swap attaches gas only (0.4 TON in the live RFQ
 * fixture); a native-TON swap attaches the swap amount plus gas. The
 * allowance is deliberately generous — 2.5x the observed gas — so a
 * legitimate order never trips it, while an inflated attached amount
 * still refuses.
 */
export const STONFI_TON_GAS_ALLOWANCE_NANO = '1000000000';

type StonfiTonSignedOrder =
  | {
      ok: true;
      /** Signed external-message BoC, standard base64. Sign only — never sent. */
      signedBocBase64: string;
      /** 0x-prefixed 32-byte hash of the signed message. */
      messageHash: string;
      /** The TON address that signed (the wallet's from address). */
      from: string;
      /** Number of order messages signed, in order. */
      messageCount: number;
      /** Unix timestamp (seconds) the signed transaction expires at. */
      validUntil: number;
    }
  | SendFailure;

/**
 * Minimal big-endian byte encoding of a decimal integer string.
 * Zero is an empty byte array (protobuf omission). Mirrors the
 * helper in wallet/send.ts.
 */
function minimalBigEndian(decimal: string): Uint8Array {
  let value = BigInt(decimal);
  const bytes: number[] = [];
  while (value > 0n) {
    bytes.push(Number(value & 0xffn));
    value >>= 8n;
  }
  return Uint8Array.from(bytes.reverse());
}

/** Hex string (with or without 0x) to bytes. Throws on odd/invalid hex. */
function hexToBytes(hex: string): Uint8Array {
  const clean = hex.startsWith('0x') ? hex.slice(2) : hex;
  if (clean.length % 2 !== 0 || !/^[0-9a-fA-F]*$/.test(clean)) {
    throw new Error('Invalid hex string.');
  }
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i += 1) {
    out[i] = Number.parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

/**
 * Standard base64 for a byte array. `Buffer` is not a browser global,
 * so this is chunked btoa like wallet/send.ts.
 */
function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const CHUNK = 0x8000;
  for (let i = 0; i < bytes.length; i += CHUNK) {
    binary += String.fromCharCode(...bytes.subarray(i, i + CHUNK));
  }
  return btoa(binary);
}

/** Hex-encoded BoC bytes as standard base64 (byte-preserving). */
function hexBocToBase64(hex: string): string {
  return bytesToBase64(hexToBytes(hex));
}

function isValidOrderMessage(value: unknown): value is {
  targetAddress: string;
  sendAmount: string;
  payload: string;
  jettonWalletStateInit?: string;
} {
  if (typeof value !== 'object' || value === null) return false;
  const message = value as Record<string, unknown>;
  if (typeof message.targetAddress !== 'string' || message.targetAddress === '') {
    return false;
  }
  if (typeof message.sendAmount !== 'string' || !/^[0-9]+$/.test(message.sendAmount)) {
    return false;
  }
  if (typeof message.payload !== 'string') return false;
  try {
    if (message.payload !== '') hexToBytes(message.payload);
  } catch {
    return false;
  }
  if (
    message.jettonWalletStateInit !== undefined &&
    typeof message.jettonWalletStateInit !== 'string'
  ) {
    return false;
  }
  try {
    if (
      typeof message.jettonWalletStateInit === 'string' &&
      message.jettonWalletStateInit !== ''
    ) {
      hexToBytes(message.jettonWalletStateInit);
    }
  } catch {
    return false;
  }
  return true;
}


/** Jetton transfer opcode (TEP-74). */
export const STONFI_JETTON_TRANSFER_OPCODE = 0x0f8a7ea5;

export interface DecodedStonfiPayload {
  opcode: number;
  /** Jetton amount in base units (jetton transfer only). */
  jettonAmountBaseUnits?: string;
  /** Jetton destination address (jetton transfer only). */
  jettonDestination?: string;
  /** TEP-74 response destination (excess-gas refund), when present. */
  jettonResponseDestination?: string;
  /** TEP-74 forward TON amount, nanotons, when present. */
  jettonForwardTonNano?: string;
}

/**
 * A033 decode-before-sign: parse an order message payload
 * cell and report its opcode, decoding the jetton amount
 * and destination for a TEP-74 jetton transfer. Returns
 * null for an unparseable payload. Signing refuses any
 * payload this cannot decode to the jetton-transfer shape
 * (the path stays gated off by default; enabling it for
 * other order shapes means extending this decode first).
 */
export function decodeStonfiOrderPayload(
  payloadHex: string,
): DecodedStonfiPayload | null {
  if (payloadHex === '') return { opcode: 0 };
  try {
    const cell = Cell.fromHex(
      payloadHex.startsWith('0x') ? payloadHex.slice(2) : payloadHex,
    );
    const slice = cell.beginParse();
    if (slice.remainingBits < 32) return null;
    const opcode = slice.loadUint(32);
    if (opcode !== STONFI_JETTON_TRANSFER_OPCODE) {
      return { opcode };
    }
    slice.loadUintBig(64); // query_id
    const amount = slice.loadCoins();
    const destination = slice.loadAddress();
    // A033 wave 2: decode the rest of the TEP-74 head —
    // response destination, custom payload presence and
    // the forward TON amount — so the review can name
    // where excess gas returns and how much TON forwards.
    // The forward payload itself (swap parameters) stays
    // provider-shaped; that is why the path remains gated.
    let responseDestination: string | undefined;
    let forwardTonNano: string | undefined;
    try {
      const response = slice.loadMaybeAddress();
      responseDestination = response?.toString();
      slice.loadMaybeRef(); // custom_payload
      forwardTonNano = slice.loadCoins().toString();
    } catch {
      // A truncated tail keeps the amount/destination decode;
      // the fields above stay undefined rather than guessed.
    }
    return {
      opcode,
      jettonAmountBaseUnits: amount.toString(),
      jettonDestination: destination.toString(),
      jettonResponseDestination: responseDestination,
      jettonForwardTonNano: forwardTonNano,
    };
  } catch {
    return null;
  }
}

/**
 * Sign an Omniston TON order transaction offline with the vault key
 * (m/44'/607', V4R2, same derivation as signTonOffline) and return
 * the signed BoC only. The caller supplies the orderTx exactly as
 * the SDK built it (tonBuildSwap / tonBuildEscrowTransfer) plus the
 * wallet seqno; validUntil defaults to now + 600s. No broadcast, no
 * send, no registration — execution is a separate, owner-authorised
 * step. Lane P2 library gating: the attached-TON bound, the review
 * intent and the expected mainnet signer are REQUIRED (type- and
 * runtime-enforced), and signing refuses outright in devnet mode —
 * an unbound or devnet-identity order can no longer be signed by
 * calling this library directly, bypassing the screen.
 */
export async function signStonfiOrderTonOffline(
  mnemonic: string,
  passphrase: string,
  orderTx: TonTransaction,
  seqno: number,
  options: {
    /** Vault account to sign from (default 0). Key and from address follow it. */
    account?: number;
    /** Unix timestamp (seconds) the transaction expires at. Must be in the future. */
    validUntil?: number;
    walletVersion?: 'v4r2';
    /**
     * Phase 9 (9B-1): the most the built order may attach in total,
     * nanotons, across all messages. The caller binds it to the
     * reviewed swap — the from amount when the from token is native
     * TON, plus the gas allowance, or the gas allowance alone for a
     * Jetton swap, where the value moves in the payload rather than
     * in the attached TON. A provider response that inflates the
     * attached amount past the reviewed swap refuses here, before
     * any key is used. This bounds the loss to the reviewed amount
     * plus gas; it does NOT pin the message target to a known-good
     * address — that needs STON.fi to publish stable router/escrow
     * addresses (Phase 9 report, open item 9B-1b). The intent below
     * pins the target the order was built with, so a swapped order
     * refuses, but the built target itself is still provider-chosen.
     */
    maxTotalSendNano: string;
    /**
     * C-M04: the intent created at review time (swap.tsx
     * handleSignStonfiOrder): `to` = the first message's target,
     * `amountBaseUnits` = the total attached TON across the order,
     * `sequence` = the wallet seqno, `recipient` = the destination
     * recipient the user reviewed. Asserted before any key is used;
     * a mismatch refuses with `intent-mismatch`.
     */
    intent: SigningIntent;
    /**
     * C-M04: the destination recipient the user reviewed, carried
     * into the intent as its `recipient` field.
     */
    recipient?: string;
    /**
     * Lane P2 (TON devnet identity): the mainnet TON address the
     * user reviewed as the signer. Required — the derived signer
     * must be this exact account, and a testnet-flagged (devnet)
     * form refuses even though its account hash is identical,
     * because this order signs and broadcasts on mainnet only.
     */
    expectedFromAddress: string;
    /**
     * A033: every message target, in order, as reviewed.
     * Required (wave 2): messages 2-4 must be bound, not
     * merely bindable when a caller remembers.
     */
    expectedTargets: string[];
    /**
     * A033: largest total jetton amount (base units) the
     * decoded jetton-transfer payloads may move across ALL
     * messages — the reviewed swap amount for a jetton
     * source token. Required (wave 2); the bound is on the
     * sum, so four messages cannot move four times it.
     */
    maxJettonAmountBaseUnits: string;
  },
): Promise<StonfiTonSignedOrder> {
  // P2.4: the order's message target is provider-chosen and
  // cannot be pinned yet (9B-1b), so STON.fi signing is an
  // unverified path: off by default at the library level, before
  // any key material is touched.
  if (!unverifiedPathsEnabled()) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: unverifiedPathDisabledReason('STON.fi swaps'),
    };
  }
  const walletVersion = options?.walletVersion ?? 'v4r2';
  if (walletVersion !== 'v4r2') {
    return {
      ok: false,
      code: 'unsupported-version',
      reason: `Unsupported TON wallet version "${walletVersion}": address derivation supports v4r2 only.`,
    };
  }
  // Lane P2: runtime mirror of the required options — a plain-JS
  // caller omitting the bound, intent or expected signer refuses
  // here, before any key material is touched.
  if (
    !options ||
    typeof options.maxTotalSendNano !== 'string' ||
    !options.intent ||
    typeof options.expectedFromAddress !== 'string' ||
    options.expectedFromAddress === '' ||
    !Array.isArray(options.expectedTargets) ||
    options.expectedTargets.length === 0 ||
    typeof options.maxJettonAmountBaseUnits !== 'string' ||
    !/^[0-9]+$/.test(options.maxJettonAmountBaseUnits)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Invalid STON.fi order: signing requires the reviewed amount bound, intent and signer address.',
    };
  }
  // Lane P2 (TON devnet identity): this is a mainnet order. In
  // devnet mode the screen's TON address/seqno are testnet ones
  // while this signer derives the mainnet account — refuse rather
  // than sign a mainnet order under a devnet identity.
  if (readDevnetEnabled()) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'STON.fi orders are mainnet only. Switch off devnet test mode to sign this order.',
    };
  }
  // A033: sign-time test-provenance check, fail-closed — a
  // test account must not sign a mainnet order, and an
  // unreadable provenance refuses rather than passing.
  let signTesting = true;
  try {
    signTesting = isTestVault();
  } catch {
    signTesting = true;
  }
  if (signTesting) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Signing blocked: account has test provenance.',
    };
  }
  if (!isValidMainnetTonAddress(options.expectedFromAddress)) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Invalid STON.fi order: the signer address is not a mainnet TON address.',
    };
  }
  const messages = (orderTx as TonTransaction | null)?.messages;
  if (!Array.isArray(messages) || messages.length === 0) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid STON.fi order: no messages to sign.',
    };
  }
  if (messages.length > STONFI_TON_MAX_MESSAGES) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        `Invalid STON.fi order: ${messages.length} messages exceeds the ` +
        `V4R2 wallet limit of ${STONFI_TON_MAX_MESSAGES} per transaction. ` +
        'The order must not be split silently.',
    };
  }
  if (!messages.every(isValidOrderMessage)) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Invalid STON.fi order message: each message needs a target ' +
        'address, a decimal nanotons amount, and a hex-encoded payload BoC.',
    };
  }
  // A033 decode-before-sign: every payload must decode to
  // the jetton-transfer shape (or be empty), and the SUM
  // of decoded jetton amounts must not exceed the reviewed
  // bound (wave 2: per-message bounds let four messages
  // move four times the reviewed amount).
  let totalJettonAmount = 0n;
  for (const message of messages) {
    const decoded = decodeStonfiOrderPayload(message.payload);
    if (
      decoded === null ||
      (message.payload !== '' &&
        decoded.opcode !== STONFI_JETTON_TRANSFER_OPCODE)
    ) {
      return {
        ok: false,
        code: 'invalid-input',
        reason:
          'Invalid STON.fi order: a message payload could not be decoded before signing.',
      };
    }
    if (decoded.jettonAmountBaseUnits !== undefined) {
      totalJettonAmount += BigInt(decoded.jettonAmountBaseUnits);
    }
  }
  if (totalJettonAmount > BigInt(options.maxJettonAmountBaseUnits)) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Invalid STON.fi order: the decoded jetton amount exceeds the reviewed swap.',
    };
  }
  {
    const targets = messages.map((message) => message.targetAddress);
    if (
      targets.length !== options.expectedTargets.length ||
      targets.some((target, i) => target !== options.expectedTargets[i])
    ) {
      return {
        ok: false,
        code: 'intent-mismatch',
        reason: 'Transaction does not match the approved intent.',
      };
    }
  }
  if (!Number.isSafeInteger(seqno) || seqno < 0) {
    return { ok: false, code: 'invalid-input', reason: 'Invalid TON signing seqno.' };
  }
  const account = options.account ?? 0;
  if (!Number.isSafeInteger(account) || account < 0) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid TON signing account.',
    };
  }
  const nowSeconds = Math.floor(Date.now() / 1000);
  const validUntil =
    options.validUntil ?? nowSeconds + STONFI_TON_DEFAULT_VALIDITY_SECONDS;
  if (
    !Number.isSafeInteger(validUntil) ||
    validUntil <= nowSeconds ||
    validUntil > nowSeconds + STONFI_TON_DEFAULT_VALIDITY_SECONDS + 60
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid TON signing validUntil: it must be in the future.',
    };
  }
  // A033: library-level expiry cap — an order signature is
  // never valid for more than one hour, whatever the caller
  // asks for.
  if (validUntil > nowSeconds + 3600) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Invalid TON signing validUntil: expiry is capped at one hour.',
    };
  }
  // Phase 9 (9B-1): bind the built order to the reviewed swap. Every
  // sendAmount is a validated decimal string by this point, so the
  // sum cannot throw.
  let totalSendNano = 0n;
  for (const message of messages) {
    totalSendNano += BigInt(message.sendAmount);
  }
  if (!/^[0-9]+$/.test(options.maxTotalSendNano)) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid STON.fi order: bad expected attached-amount bound.',
    };
  }
  if (totalSendNano > BigInt(options.maxTotalSendNano)) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Invalid STON.fi order: the order attaches more TON than the reviewed swap.',
    };
  }
  // C-M04: bind the signed order to the reviewed swap — the first
  // message's target, the total attached TON, the seqno and the
  // destination recipient the user reviewed. A swapped orderTx
  // between build and sign, or a tampered recipient, refuses here
  // before any key is used. (The target pinned here is the one the
  // order was built with; pinning it to a known-good STON.fi address
  // is the open 9B-1b item — STON.fi has not published stable
  // router/escrow addresses.)
  // The empty-messages case refused above, so a first message
  // exists; the guard is for the type checker, not a new path.
  const firstMessage = messages[0];
  if (firstMessage === undefined) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid STON.fi order: no messages to sign.',
    };
  }
  try {
    assertIntentMatchesTransaction(options.intent, {
      chain: 'ton',
      to: firstMessage.targetAddress,
      amountBaseUnits: totalSendNano.toString(),
      sequence: String(seqno),
      recipient: options.recipient,
    });
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }
  // Wallet Core signs the first transaction (seqno 0 — the wallet
  // deploy) with valid_until = UINT32_MAX, ignoring the requested
  // expiry: observed first-hand in stonfi-signing.test.ts (the
  // seqno-0 case reads back 4294967295 while seqno 3 and 7 round-trip
  // exactly). The returned validUntil is the effective one, so the
  // caller is never told a tighter expiry than the signed cell has.

  let from: string;
  try {
    from = (await deriveAddressesAt(mnemonic, passphrase, account, 0)).ton;
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign STON.fi order offline.',
    };
  }
  // Lane P2: the derived signer must be the reviewed mainnet
  // account (bounceable/non-bounceable forms of it are the same
  // identity; a different account refuses before signing).
  if (
    tonAccountIdentity(from) === null ||
    tonAccountIdentity(from) !==
      tonAccountIdentity(options.expectedFromAddress)
  ) {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason:
        'The signing account does not match the reviewed TON address.',
    };
  }

  const core = await loadCore();
  let wallet: ReturnType<typeof core.HDWallet.createWithMnemonic> | null = null;
  try {
    wallet = core.HDWallet.createWithMnemonic(normalizeMnemonic(mnemonic), normalizePassphrase(passphrase));
    if (!wallet) throw new Error('Unable to restore wallet.');
    const key = requireWalletCore(wallet.getKey(core.CoinType.ton, pathFor('ton', account, 0)), 'derived key');
    try {
      const seed = key.data();
      const pubkeyObj = key.getPublicKeyEd25519();
      let pub: Uint8Array;
      try {
        pub = new Uint8Array(pubkeyObj.data());
      } finally {
        pubkeyObj.delete();
      }
      const input = TW.TheOpenNetwork.Proto.SigningInput.create({
        privateKey: seed,
        publicKey: pub,
        messages: messages.map((message) => ({
          dest: message.targetAddress,
          amount: minimalBigEndian(message.sendAmount),
          mode: STONFI_TON_SEND_MODE,
          // Wallet Core takes the message body as a raw one-cell BoC
          // in Base64; the SDK gives the same BoC as hex.
          customPayload:
            message.payload === '' ? undefined : hexBocToBase64(message.payload),
          stateInit:
            message.jettonWalletStateInit === undefined ||
            message.jettonWalletStateInit === ''
              ? undefined
              : hexBocToBase64(message.jettonWalletStateInit),
        })),
        sequenceNumber: seqno,
        expireAt: validUntil,
        walletVersion: TW.TheOpenNetwork.Proto.WalletVersion.WALLET_V4_R2,
      });
      const encoded = TW.TheOpenNetwork.Proto.SigningInput.encode(input).finish();
      try {
        const output = TW.TheOpenNetwork.Proto.SigningOutput.decode(
          core.AnySigner.sign(encoded, core.CoinType.ton),
        );
        if (output.error !== TW.Common.Proto.SigningError.OK) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: output.errorMessage || 'Signing failed.',
            signingErrorCode: output.error,
          };
        }
        if (!output.encoded || output.hash.length !== 32) {
          return {
            ok: false,
            code: 'signing-failed',
            reason: 'Signer returned an empty transaction.',
          };
        }
        return {
          ok: true,
          signedBocBase64: output.encoded,
          messageHash: bytesToHex(output.hash),
          from,
          messageCount: messages.length,
          // Effective expiry: UINT32_MAX for the seqno-0 deploy
          // transaction (see above), the requested value otherwise.
          validUntil: seqno === 0 ? 4294967295 : validUntil,
        };
      } finally {
        encoded.fill(0);
        seed.fill(0);
      }
    } finally {
      key.delete();
    }
  } catch (error: unknown) {
    return {
      ok: false,
      code:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'invalid-mnemonic'
          : 'unknown',
      reason:
        error instanceof Error && error.message === 'Invalid mnemonic.'
          ? 'Invalid mnemonic.'
          : 'Failed to sign STON.fi order offline.',
    };
  } finally {
    wallet?.delete();
  }
}

/**
 * Broadcast a signed STON.fi TON order — swap-execution lane,
 * 2026-11-29. The TON adapter's mainnet broadcast stays disabled
 * (its broadcast always throws), so this corridor broadcasts
 * directly: the signed BoC goes to TonCenter's `sendBocReturnHash`
 * JSON-RPC method — the same TonCenter host the TON adapter reads
 * from (`toncenter.com/api/v2/jsonRPC`), no key. A broadcast that
 * lands returns the network's message hash and a TonViewer link;
 * a refusal surfaces TonCenter's own error, never a guessed hash.
 * Verified live 2026-11-29: an invalid BoC is rejected with
 * `INVALID_BAG_OF_CELLS` and nothing is broadcast.
 */
export const STONFI_TONCENTER_JSONRPC_URL =
  'https://toncenter.com/api/v2/jsonRPC';
/** One broadcast attempt gets 30 s; a hung endpoint must not hang the screen. */
const STONFI_BROADCAST_TIMEOUT_MS = 30_000;

export type StonfiTonBroadcastResult =
  | {
      status: 'submitted';
      /** 0x-prefixed hash of the broadcast message. */
      messageHash: string;
      /** TonViewer link for the message. */
      explorerUrl: string;
    }
  | { status: 'error'; reason: string };

interface StonfiTonBroadcastDeps {
  /** Fetch override (tests); otherwise the global fetch. */
  fetchFn?: typeof fetch;
}

export async function broadcastStonfiOrderTon(
  signedBocBase64: string,
  deps: StonfiTonBroadcastDeps = {},
): Promise<StonfiTonBroadcastResult> {
  // P2.4: broadcast is gated with signing — a BoC signed while
  // the flag was on must not broadcast after it is turned off.
  if (!unverifiedPathsEnabled()) {
    return {
      status: 'error',
      reason: unverifiedPathDisabledReason('STON.fi swaps'),
    };
  }
  // Lane P2 library gating, mirroring broadcastSigned in send.ts:
  // a test-provenance account never broadcasts on mainnet, and a
  // devnet-mode session never broadcasts this mainnet order —
  // enforced here, not only by the screen hiding the button.
  // A033: fail-closed — unreadable provenance blocks.
  let testing = true;
  try {
    testing = isTestVault();
  } catch {
    testing = true;
  }
  if (testing) {
    return {
      status: 'error',
      reason: 'Broadcast blocked: account has test provenance.',
    };
  }
  if (readDevnetEnabled()) {
    return {
      status: 'error',
      reason:
        'STON.fi orders are mainnet only. Switch off devnet test mode to broadcast this order.',
    };
  }
  if (
    typeof signedBocBase64 !== 'string' ||
    signedBocBase64.length === 0 ||
    !/^[A-Za-z0-9+/]+={0,2}$/.test(signedBocBase64)
  ) {
    return {
      status: 'error',
      reason: 'The signed order is not a valid BoC, so it cannot be broadcast.',
    };
  }
  const fetchFn = deps.fetchFn ?? (typeof fetch === 'function' ? fetch : () => { throw new Error('fetch is not available in this runtime.'); });
  let response: Response;
  try {
    response = await fetchFn(STONFI_TONCENTER_JSONRPC_URL, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        id: 1,
        jsonrpc: '2.0',
        method: 'sendBocReturnHash',
        params: { boc: signedBocBase64 },
      }),
      signal: AbortSignal.timeout(STONFI_BROADCAST_TIMEOUT_MS),
    });
  } catch {
    return {
      status: 'error',
      reason:
        'The TON network did not answer the broadcast, so it is unknown whether the order was sent — check the order status in the explorer before retrying.',
    };
  }
  let raw: unknown = null;
  try {
    // Iter50: a broadcast reply is small; cap the body.
    // Oversized keeps the unknown-outcome handling below.
    raw = await readBoundedBodyJson(response, 1_000_000);
  } catch {
    raw = null;
  }
  if (isRecord(raw)) {
    const errorValue = ownValue(raw, 'error');
    if (isRecord(errorValue)) {
      const message = ownValue(errorValue, 'message');
      return {
        status: 'error',
        reason:
          typeof message === 'string' && message.length > 0
            ? `The TON network refused the broadcast: ${message}`
            : 'The TON network refused the broadcast.',
      };
    }
  }
  const result = isRecord(raw) ? ownValue(raw, 'result') : null;
  const hash =
    isRecord(result) && typeof ownValue(result, 'hash') === 'string'
      ? (ownValue(result, 'hash') as string)
      : typeof result === 'string'
        ? result
        : null;
  if (hash === null || !/^0x[0-9a-fA-F]{64}$/.test(hash)) {
    return {
      status: 'error',
      reason:
        'The TON network did not return a message hash for the broadcast — check the explorer before trying again.',
    };
  }
  return {
    status: 'submitted',
    messageHash: hash,
    explorerUrl: `https://tonviewer.com/transaction/${encodeURIComponent(hash)}`,
  };
}

