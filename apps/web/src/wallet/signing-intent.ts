/**
 * Signing-intent model (split from wallet/core.ts, marketing-fix Lane 2).
 *
 * Pure, secret-free value model: intent construction/validation and
 * the PartialSigner capability interface and its structural checks.
 * Nothing here touches a mnemonic, a private key, or the WASM core
 * handle — the key-touching operations (createPartialSigner,
 * withSigningKey) stay in wallet/core.ts and import the helpers they
 * need from here.
 * send.ts depends on this module, not on core. (Fix-all Lane H,
 * item 9: evm-typed-data.ts used to depend on it too; the module was
 * deleted — it had no consumer and no dApp-connect feature to serve.)
 */

import { hashMessage, hexToBytes, sha256 } from 'viem';
import type { ChainId } from '../engine/boundary';
import { isEvmTxChain } from '../engine/watch-only-families';

/** Sign-only capability; credentials and raw keys are never exposed. */
export interface PartialSigner {
  readonly chain: ChainId;
  readonly address: string;

  /**
   * Exactly 32 bytes; returns raw 65-byte secp256k1 or
   * 64-byte ed25519 signatures. B27 wave 2: the reviewed
   * intent is required — a bare digest with no intent, or
   * an intent for another chain, refuses. The digest must
   * be one this wallet computed from that intent (the EVM
   * signing tail constructs the intent from the unsigned
   * transaction it serialises); caller-supplied bytes with
   * no reviewed transaction behind them have no path here.
   */
  signDigest(digest: Uint8Array, intent: SigningIntent): Promise<Uint8Array>;

  /**
   * ETH uses EIP-191; other chains use a chain-domain-
   * separated SHA-256 (B27) before signing. Internal
   * callers only: no dApp/WalletConnect surface may reach
   * this capability, and signDigest is for digests this
   * wallet computed from a reviewed transaction intent.
   */
  signMessage(message: Uint8Array): Promise<Uint8Array>;
}


export type SigningIntent =
  | {
      readonly kind: 'transaction';
      readonly chain: ChainId;
      readonly to: string;
      readonly amountBaseUnits: string;
      /** ETH nonce, TON seqno, TRX block number; empty string for BTC. */
      readonly sequence: string;
      /**
       * Token-transfer recipient (EVM-token: the transfer(recipient)
       * inside the calldata; SPL: the owner of the destination token
       * account). Absent for native sends, where `to` already is the
       * recipient. A review-time intent carries it so signing binds
       * to the recipient the user reviewed, not just the contract.
       */
      readonly recipient?: string;
    }
  | {
      readonly kind: 'message';
      readonly chain: ChainId;
      readonly messageHash: string;
    };

/** Build a secret-free transaction intent; preserve the exact strings for approval. */
export function createTransactionIntent(
  chain: ChainId,
  to: string,
  amountBaseUnits: string,
  sequence: string,
  recipient?: string,
): SigningIntent {
  if (typeof to !== 'string' || to.trim().length === 0) {
    throw new Error('Invalid signing intent field "to": expected a non-empty string.');
  }

  if (
    typeof amountBaseUnits !== 'string' ||
    !/^[0-9]+$/.test(amountBaseUnits)
  ) {
    throw new Error(
      'Invalid signing intent field "amountBaseUnits": expected an unsigned decimal string.',
    );
  }

  if (
    typeof sequence !== 'string' ||
    (sequence !== '' && !/^[0-9]+$/.test(sequence))
  ) {
    throw new Error(
      'Invalid signing intent field "sequence": expected an unsigned decimal string or an empty string.',
    );
  }

  if (
    recipient !== undefined &&
    (typeof recipient !== 'string' || recipient.trim().length === 0)
  ) {
    throw new Error(
      'Invalid signing intent field "recipient": expected a non-empty string.',
    );
  }

  return Object.freeze({
    kind: 'transaction' as const,
    chain,
    to,
    amountBaseUnits,
    sequence,
    ...(recipient === undefined ? {} : { recipient }),
  });
}


/** Call before PartialSigner signing; sign only when the approved intent matches. */
export function assertIntentMatchesTransaction(
  intent: SigningIntent,
  tx: {
    readonly chain: ChainId;
    readonly to: string;
    readonly amountBaseUnits: string;
    readonly sequence: string;
    readonly recipient?: string;
  },
): void {
  if (intent.kind !== 'transaction') {
    throw new Error('Signing intent mismatch: kind (expected "transaction").');
  }

  const fields = ['chain', 'to', 'amountBaseUnits'] as const;
  for (const field of fields) {
    if (intent[field] !== tx[field]) {
      throw new Error(`Signing intent mismatch: ${field}.`);
    }
  }
  // A-7: the sequence (ETH nonce, TON seqno, TRX block number; empty
  // for BTC and SOL) is fetched live at signing and is not part of
  // what the user reviewed — a review-time intent carries '' here and
  // does not pin it. An intent created with a non-empty sequence
  // still pins it exactly, so a stale or swapped nonce/seqno still
  // refuses.
  if (intent.sequence !== '' && intent.sequence !== tx.sequence) {
    throw new Error('Signing intent mismatch: sequence.');
  }
  // A pinned recipient binds the transfer's real payee. The check
  // only runs when the intent carries one, so native sends (whose
  // `to` already is the recipient) are unaffected.
  if (intent.recipient !== undefined && intent.recipient !== tx.recipient) {
    throw new Error('Signing intent mismatch: recipient.');
  }
}

/**
 * Chains the PartialSigner facade can sign for: BTC, TRX, TON, and every
 * EVM-transaction chain (Lane 80-APP, 2026-11-24: the generalised EVM
 * signer covers all sixty-five — the 64 0x chains plus Ronin — with the
 * chain's own key; the 60'-path chains share the ETH key, the four
 * non-60'-path EVM chains use their own coin path). Filecoin, SOL, LTC,
 * DOGE and the non-EVM expanded chains have no signer here.
 */
export function isPartialSignerChain(value: unknown): value is ChainId {
  return (
    value === 'btc' ||
    value === 'trx' ||
    value === 'ton' ||
    (typeof value === 'string' && isEvmTxChain(value as ChainId))
  );
}

export function assertPartialSignerDigest(digest: Uint8Array): void {
  if (!(digest instanceof Uint8Array) || digest.byteLength !== 32) {
    throw new Error('signDigest requires exactly 32 bytes');
  }
  // B18: an EIP-7702 authorisation hash is
  // keccak256(0x05 || rlp([chainId, address, nonce])) — the
  // digest itself carries no magic byte, so this guard
  // cannot detect one. The refusal lives at construction:
  // no code path here builds a type-4 transaction or an
  // authorisation list, and provider requests carrying
  // either are refused in swap-execution. This comment is
  // the contract for future callers: signDigest must only
  // ever receive a digest computed inside this wallet from
  // a reviewed SigningIntent, never caller-supplied bytes.
}

/**
 * B27 wave 2: a PartialSigner digest must carry a reviewed
 * intent for the signer's own chain. Transaction intents
 * are the production shape; a message intent is accepted
 * only through signMessage's domain-separated hashing,
 * never as a raw-digest shortcut, so it refuses here.
 */
export function assertPartialSignerIntent(
  chain: ChainId,
  intent: SigningIntent,
): void {
  if (!intent || intent.kind !== 'transaction') {
    throw new Error(
      'signDigest requires a reviewed transaction intent.',
    );
  }
  if (intent.chain !== chain) {
    throw new Error('signDigest intent chain does not match the signer.');
  }
}

export function partialSignerSignatureLength(chain: ChainId): 64 | 65 {
  return chain === 'ton' ? 64 : 65;
}

export function hashPartialSignerMessage(
  chain: ChainId,
  message: Uint8Array,
): Uint8Array {
  if (!(message instanceof Uint8Array)) {
    throw new Error('signMessage requires a Uint8Array');
  }

  const bytes = Uint8Array.from(message);
  // EIP-191 personal_sign is chain-agnostic: every EVM chain hashes a
  // message the same way.
  if (isEvmTxChain(chain)) {
    return hexToBytes(hashMessage({ raw: bytes }));
  }
  // B27 (2026-12-26): BTC/TRX/TON message signing is domain
  // separated per chain — a length-prefixed, chain-named
  // prefix means a signature made for one chain (or for a
  // raw SHA-256 digest elsewhere) can never be replayed as
  // another chain's message signature. Plain SHA-256 of
  // the bare message is no longer signed anywhere.
  const prefix = new TextEncoder().encode(
    `Bawa signed message (${chain}):\n${bytes.length}\n`,
  );
  const framed = new Uint8Array(prefix.length + bytes.length);
  framed.set(prefix, 0);
  framed.set(bytes, prefix.length);
  return hexToBytes(sha256(framed));
}



