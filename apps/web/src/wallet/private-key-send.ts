/**
 * Sending from an imported private key (Batch 3, 2026-12-13, owner
 * order: wire private-key send). The imported key is EVM-only
 * (wallet/private-key-import.ts), so these signers cover the native
 * coin and ERC-20 tokens on every EVM chain in the registry — the
 * same shapes the phrase wallet signs (signEvmOffline /
 * signEvmTokenOffline in wallet/send.ts), with the digest signed by
 * the imported secp256k1 key instead of a phrase-derived key.
 *
 * Handling rules, same as import:
 * - The sealed envelope is opened only inside
 *   withImportedPrivateKey, for one signing operation, and the
 *   plaintext bytes are zeroed immediately afterwards. Nothing here
 *   logs, stores or returns key material; errors never echo it.
 * - Signing is offline: no network call in this module. The caller
 *   fetches the nonce and fee quote, shows the review, then
 *   broadcasts the signed transaction through the existing guarded
 *   broadcast paths (broadcastSigned / broadcastSignedDevnet).
 * - Transparency before signing: the review-time SigningIntent,
 *   when passed, is asserted against the transaction before the
 *   envelope is opened — a recipient or amount swapped between
 *   review and signing refuses before any key is used (A-7, the
 *   same binding as the phrase signers).
 * - Post-sign verification: the signed transaction is re-decoded
 *   and asserted against the intent (from/to/value or calldata,
 *   nonce, chain id, gas limit, fee fields, recovered sender)
 *   before it is returned — verifyEthSignedTx /
 *   verifyEvmTokenSignedTx, the phrase path's own verifiers.
 * - The `from` address is the sealed envelope's address, and the
 *   recovered sender must match it: a sealed envelope whose key
 *   does not control its stated address refuses at verification
 *   instead of returning a transaction from somewhere else.
 * - Devnet: Ethereum Sepolia only, exactly like the phrase EVM
 *   signers. Any other chain in devnet mode is refused.
 * - The kill switch (VITE_BAWA_PRIVATE_KEY_IMPORT=0) refuses here
 *   too, via withImportedPrivateKey.
 *
 * Tests use disposable keys only. No real key or funds were used to
 * build or verify this module; the live proof is a devnet send from
 * a disposable key.
 */
import { secp256k1 } from '@noble/curves/secp256k1.js';
import type { ChainId } from '../engine/boundary';
import { normalizeEvmAddress } from './adapters/evm';
import { chainConfig } from './chains';
import {
  evmAddressForPrivateKey,
  withImportedPrivateKey,
  type SealedPrivateKey,
} from './private-key-import';
import {
  ERC20_GAS_LIMIT,
  EVM_NATIVE_GAS_LIMIT,
  buildErc20TransferData,
  evmFeeFields,
  signEvmUnsignedTxWithDigest,
  verifyEthSignedTx,
  verifyEvmTokenSignedTx,
  type EthSignedTx,
} from './send';
import {
  assertIntentMatchesTransaction,
  createTransactionIntent,
  type SigningIntent,
} from './signing-intent';

export type ImportedKeySendOptions = {
  /** Devnet (Ethereum Sepolia) instead of the chain's mainnet id. */
  devnet?: boolean;
  /** The review-time intent; asserted before the key is opened. */
  intent?: SigningIntent;
  /** EIP-1559 priority fee (wei, decimal string); see evmFeeFields. */
  maxPriorityFeePerGasWei?: string;
  /** Gas limit (decimal string) from the fee preview's estimate. */
  gasLimitBaseUnits?: string;
};

type Prepared =
  | {
      ok: true;
      chainId: number;
      fee: ReturnType<typeof evmFeeFields>;
      gasLimit: bigint;
    }
  | { ok: false; code: 'invalid-input'; reason: string };

/**
 * Shared input validation for both imported-key signers: chain id
 * (Sepolia in devnet, registry id otherwise), unsigned decimal
 * amount/nonce/gas price, gas-limit band, fee fields. Runs before
 * the sealed envelope is opened, so bad input never touches the key.
 */
function prepareImportedKeySend(
  chain: ChainId,
  amountBaseUnits: string,
  nonce: string,
  gasPriceBaseUnits: string,
  fallbackGasLimit: bigint,
  options?: ImportedKeySendOptions,
): Prepared {
  let chainId: number;
  if (options?.devnet === true) {
    if (chain !== 'eth') {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} has no devnet network in this wallet.`,
      };
    }
    chainId = 11155111;
  } else {
    const evmChainId = chainConfig(chain).evmChainId;
    if (evmChainId === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: `${chainConfig(chain).displayName} is not an EVM chain. An imported key controls an EVM address only.`,
      };
    }
    chainId = evmChainId;
  }
  if (
    ![amountBaseUnits, nonce, gasPriceBaseUnits].every(
      (value) => typeof value === 'string' && /^[0-9]+$/.test(value),
    )
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount, nonce and gas price must be unsigned decimal integer strings.',
    };
  }
  if (
    options?.gasLimitBaseUnits !== undefined &&
    (!/^[0-9]+$/.test(options.gasLimitBaseUnits) ||
      BigInt(options.gasLimitBaseUnits) <= 0n)
  ) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit must be a positive decimal integer string.',
    };
  }
  const gasLimit =
    options?.gasLimitBaseUnits !== undefined
      ? BigInt(options.gasLimitBaseUnits)
      : fallbackGasLimit;
  if (gasLimit < 21_000n || gasLimit > 10_000_000n) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit is outside the sane band (21,000–10,000,000).',
    };
  }
  return {
    ok: true,
    chainId,
    fee: evmFeeFields(chain, gasPriceBaseUnits, options?.maxPriorityFeePerGasWei),
    gasLimit,
  };
}

/**
 * Sign one unsigned EVM transaction with the imported key: open the
 * envelope for this one operation, check the key really controls
 * the envelope's stated address, sign the digest (low-s, recovery
 * bit carried), zero the key bytes. A wrong password refuses with
 * the import module's plain reason; nothing is signed.
 */
async function signWithImportedKey(
  sealed: SealedPrivateKey,
  password: string,
  unsigned: Parameters<typeof signEvmUnsignedTxWithDigest>[0],
  feeKind: 'eip1559' | 'legacy',
  chainId: number,
): Promise<
  | { ok: true; signedTxHex: `0x${string}`; txHash: string }
  | { ok: false; code: 'invalid-input' | 'unknown'; reason: string }
> {
  try {
    const signed = await withImportedPrivateKey(sealed, password, async (keyBytes) => {
      if (
        evmAddressForPrivateKey(keyBytes).toLowerCase() !==
        sealed.address.toLowerCase()
      ) {
        throw new Error(
          'That imported key does not control its stated address. Nothing was signed.',
        );
      }
      return signEvmUnsignedTxWithDigest(
        unsigned,
        feeKind,
        chainId,
        async (digest) => {
          // B51 (noble-curves 2.x): sign returns bytes; the
          // 'recovered' format is recovery || r || s, and prehash
          // must stay off — the input is already the tx digest, and
          // 2.x hashes by default, which would change every
          // signature.
          const signature = secp256k1.sign(digest, keyBytes, {
            lowS: true,
            prehash: false,
            format: 'recovered',
          });
          if (signature.length !== 65) {
            throw new Error('Unexpected signature length.');
          }
          const out = new Uint8Array(65);
          out.set(signature.slice(1), 0);
          out[64] = signature[0] as number;
          return out;
        },
      );
    });
    if (signed === null) {
      return {
        ok: false,
        code: 'invalid-input',
        reason: 'Invalid transaction input. Nothing was signed.',
      };
    }
    return signed;
  } catch (error: unknown) {
    return {
      ok: false,
      code: 'unknown',
      reason:
        error instanceof Error
          ? error.message
          : 'Signing with the imported key failed. Nothing was signed.',
    };
  }
}

/**
 * Offline native-coin send from an imported key. Same contract as
 * signEvmOffline: returns the signed transaction and its hash, or a
 * SendFailure; never broadcasts, never throws for bad input.
 */
export async function signEvmOfflineWithImportedKey(
  chain: ChainId,
  sealed: SealedPrivateKey,
  password: string,
  to: string,
  amountBaseUnits: string,
  nonce: string,
  gasPriceBaseUnits: string,
  options?: ImportedKeySendOptions,
): Promise<EthSignedTx> {
  const prepared = prepareImportedKeySend(
    chain,
    amountBaseUnits,
    nonce,
    gasPriceBaseUnits,
    EVM_NATIVE_GAS_LIMIT,
    options,
  );
  if (!prepared.ok) return prepared;
  const { chainId, fee, gasLimit } = prepared;
  const toAddress = normalizeEvmAddress(to);
  const from = sealed.address;

  // A-7: the reviewed recipient and amount must match the
  // transaction being signed, asserted before the envelope opens.
  try {
    if (options?.intent !== undefined) {
      assertIntentMatchesTransaction(options.intent, {
        chain,
        to: toAddress,
        amountBaseUnits,
        sequence: nonce,
      });
    }
    assertIntentMatchesTransaction(
      createTransactionIntent(chain, toAddress, amountBaseUnits, nonce),
      { chain, to: toAddress, amountBaseUnits, sequence: nonce },
    );
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }

  const unsigned =
    fee.kind === 'eip1559'
      ? {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          type: 'eip1559' as const,
          maxFeePerGas: fee.maxFeePerGas,
          maxPriorityFeePerGas: fee.maxPriorityFeePerGas,
          gas: gasLimit,
          to: toAddress as `0x${string}`,
          value: BigInt(amountBaseUnits),
          data: '0x' as const,
        }
      : {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          gasPrice: fee.gasPrice,
          gas: gasLimit,
          to: toAddress as `0x${string}`,
          value: BigInt(amountBaseUnits),
          data: '0x' as const,
        };
  const signed = await signWithImportedKey(
    sealed,
    password,
    unsigned,
    fee.kind,
    chainId,
  );
  if (!signed.ok) return signed;
  const verified = await verifyEthSignedTx(signed.signedTxHex, {
    from: normalizeEvmAddress(from),
    to: toAddress,
    amountBaseUnits,
    nonce,
    chainId,
    gasLimitBaseUnits: gasLimit.toString(),
    ...(fee.kind === 'eip1559'
      ? {
          maxFeePerGasWei: fee.maxFeePerGas.toString(),
          maxPriorityFeePerGasWei: fee.maxPriorityFeePerGas.toString(),
        }
      : { gasPriceWei: fee.gasPrice.toString() }),
  });
  if (!verified.ok) {
    return { ok: false, code: 'verification-failed', reason: verified.reason };
  }
  return { ok: true, signedTxHex: signed.signedTxHex, txHash: signed.txHash, from };
}

/**
 * Offline ERC-20 token send from an imported key. Same contract as
 * signEvmTokenOffline; the recipient lives in the transfer calldata
 * and the intent binds it from the calldata actually signed.
 */
export async function signEvmTokenOfflineWithImportedKey(
  chain: ChainId,
  sealed: SealedPrivateKey,
  password: string,
  tokenContract: string,
  to: string,
  amountBaseUnits: string,
  nonce: string,
  gasPriceBaseUnits: string,
  options?: ImportedKeySendOptions,
): Promise<EthSignedTx> {
  const prepared = prepareImportedKeySend(
    chain,
    amountBaseUnits,
    nonce,
    gasPriceBaseUnits,
    ERC20_GAS_LIMIT,
    options,
  );
  if (!prepared.ok) return prepared;
  const { chainId, fee, gasLimit } = prepared;
  if (!/^0x[0-9a-fA-F]{40}$/.test(tokenContract)) {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'The token contract must be an EVM address.',
    };
  }
  let calldata: string;
  try {
    calldata = buildErc20TransferData(normalizeEvmAddress(to), amountBaseUnits);
  } catch {
    return {
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid ERC-20 transfer recipient or amount.',
    };
  }
  const recipient = normalizeEvmAddress(to).toLowerCase();
  const from = sealed.address;
  try {
    const calldataWord = calldata.slice(10, 74);
    const calldataRecipient = `0x${calldataWord.slice(-40)}`.toLowerCase();
    if (options?.intent !== undefined) {
      assertIntentMatchesTransaction(options.intent, {
        chain,
        to: tokenContract,
        amountBaseUnits,
        sequence: nonce,
        recipient: calldataRecipient,
      });
    }
    assertIntentMatchesTransaction(
      createTransactionIntent(chain, tokenContract, amountBaseUnits, nonce, recipient),
      {
        chain,
        to: tokenContract,
        amountBaseUnits,
        sequence: nonce,
        recipient: calldataRecipient,
      },
    );
  } catch {
    return {
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    };
  }

  const unsigned =
    fee.kind === 'eip1559'
      ? {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          type: 'eip1559' as const,
          maxFeePerGas: fee.maxFeePerGas,
          maxPriorityFeePerGas: fee.maxPriorityFeePerGas,
          gas: gasLimit,
          to: tokenContract as `0x${string}`,
          value: 0n,
          data: calldata as `0x${string}`,
        }
      : {
          chainId,
          nonce: BigInt(nonce) as unknown as number,
          gasPrice: fee.gasPrice,
          gas: gasLimit,
          to: tokenContract as `0x${string}`,
          value: 0n,
          data: calldata as `0x${string}`,
        };
  const signed = await signWithImportedKey(
    sealed,
    password,
    unsigned,
    fee.kind,
    chainId,
  );
  if (!signed.ok) return signed;
  const verified = await verifyEvmTokenSignedTx(signed.signedTxHex, {
    from: normalizeEvmAddress(from),
    contract: tokenContract,
    to: recipient,
    amountBaseUnits,
    nonce,
    chainId,
    gasLimitBaseUnits: gasLimit.toString(),
    ...(fee.kind === 'eip1559'
      ? {
          maxFeePerGasWei: fee.maxFeePerGas.toString(),
          maxPriorityFeePerGasWei: fee.maxPriorityFeePerGas.toString(),
        }
      : { gasPriceWei: fee.gasPrice.toString() }),
  });
  if (!verified.ok) {
    return { ok: false, code: 'verification-failed', reason: verified.reason };
  }
  return { ok: true, signedTxHex: signed.signedTxHex, txHash: signed.txHash, from };
}
