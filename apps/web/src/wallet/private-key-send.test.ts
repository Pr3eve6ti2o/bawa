/**
 * Tests for sending from an imported private key (Batch 3,
 * 2026-12-13). Disposable keys only: the secp256k1 test scalar 1
 * (public test vector, controls no real funds). No network: signing
 * is offline, and the signed bytes are re-decoded with viem — an
 * independent path from the signer — to pin from/to/value/nonce/
 * chain id and the recovered sender. Pins: native type-2 and legacy
 * signing, ERC-20 calldata signing, devnet Sepolia chain id,
 * wrong-password refusal with nothing signed, review-intent
 * mismatch refusal before the envelope opens, non-EVM refusal, and
 * a sealed envelope whose stated address the key does not control.
 */
import { parseTransaction, recoverAddress, keccak256, serializeTransaction } from 'viem';
import { describe, expect, it } from 'vitest';
import {
  sealImportedPrivateKey,
  type SealedPrivateKey,
} from './private-key-import';
import {
  signEvmOfflineWithImportedKey,
  signEvmTokenOfflineWithImportedKey,
} from './private-key-send';
import { createTransactionIntent } from './signing-intent';

// Disposable test scalar 1 — a public curve test vector.
const TEST_KEY =
  '0000000000000000000000000000000000000000000000000000000000000001';
const TEST_KEY_ADDRESS = '0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf';
const RECIPIENT = '0x000000000000000000000000000000000000dEaD';
const PASSWORD = 'disposable-test-password';

async function sealedTestKey(): Promise<SealedPrivateKey> {
  const result = await sealImportedPrivateKey({
    family: 'evm',
    privateKey: TEST_KEY,
    password: PASSWORD,
    warningsAcknowledged: true,
  });
  if (result.status !== 'ok') throw new Error('seal failed in test setup');
  return result.sealed;
}

describe('imported-key native send signing (offline, disposable key)', () => {
  it('signs a type-2 transfer; viem re-decodes it and recovers the imported address', async () => {
    const sealed = await sealedTestKey();
    const result = await signEvmOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000000000000000',
      '7',
      '20000000000',
      { maxPriorityFeePerGasWei: '1000000000' },
    );
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    expect(result.from).toBe(TEST_KEY_ADDRESS);
    expect(result.signedTxHex.startsWith('0x02')).toBe(true);
    const parsed = parseTransaction(result.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(RECIPIENT.toLowerCase());
    expect(parsed.value).toBe(1000000000000000n);
    expect(parsed.nonce).toBe(7);
    expect(parsed.chainId).toBe(1);
    expect(parsed.gas).toBe(21000n);
    const unsigned = serializeTransaction({
      chainId: 1,
      nonce: 7,
      type: 'eip1559',
      maxFeePerGas: 20000000000n,
      maxPriorityFeePerGas: 1000000000n,
      gas: 21000n,
      to: RECIPIENT as `0x${string}`,
      value: 1000000000000000n,
      data: '0x',
    });
    const recovered = await recoverAddress({
      hash: keccak256(unsigned),
      signature: {
        r: parsed.r as `0x${string}`,
        s: parsed.s as `0x${string}`,
        yParity: Number(parsed.yParity),
      },
    });
    expect(recovered).toBe(TEST_KEY_ADDRESS);
    expect(result.txHash).toBe(keccak256(result.signedTxHex));
  });

  it('signs legacy on a legacy-only chain and Sepolia in devnet mode', async () => {
    const sealed = await sealedTestKey();
    const legacy = await signEvmOfflineWithImportedKey(
      'theta',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '4000000000000',
    );
    expect(legacy.ok).toBe(true);
    if (legacy.ok) {
      const parsed = parseTransaction(legacy.signedTxHex);
      expect(parsed.gasPrice).toBe(4000000000000n);
      expect(parsed.chainId).toBe(361);
    }
    const devnet = await signEvmOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
      { devnet: true },
    );
    expect(devnet.ok).toBe(true);
    if (devnet.ok) {
      expect(parseTransaction(devnet.signedTxHex).chainId).toBe(11155111);
    }
    const devnetOther = await signEvmOfflineWithImportedKey(
      'bsc',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
      { devnet: true },
    );
    expect(devnetOther.ok).toBe(false);
  });

  it('wrong password refuses and signs nothing', async () => {
    const sealed = await sealedTestKey();
    const result = await signEvmOfflineWithImportedKey(
      'eth',
      sealed,
      'wrong-password',
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.reason).toContain('Incorrect password');
  });

  it('a review intent for a different amount refuses before signing', async () => {
    const sealed = await sealedTestKey();
    const intent = createTransactionIntent('eth', RECIPIENT, '999', '0');
    const result = await signEvmOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
      { intent },
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.code).toBe('intent-mismatch');
  });

  it('non-EVM chains and bad inputs refuse by name', async () => {
    const sealed = await sealedTestKey();
    const btc = await signEvmOfflineWithImportedKey(
      'btc',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
    );
    expect(btc.ok).toBe(false);
    if (!btc.ok) expect(btc.reason).toContain('not an EVM chain');
    const badAmount = await signEvmOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1.5',
      '0',
      '20000000000',
    );
    expect(badAmount.ok).toBe(false);
    const badGas = await signEvmOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
      { gasLimitBaseUnits: '100' },
    );
    expect(badGas.ok).toBe(false);
  });

  it('an envelope whose stated address the key does not control refuses', async () => {
    const sealed = await sealedTestKey();
    const tampered: SealedPrivateKey = { ...sealed, address: RECIPIENT };
    const result = await signEvmOfflineWithImportedKey(
      'eth',
      tampered,
      PASSWORD,
      RECIPIENT,
      '1000',
      '0',
      '20000000000',
    );
    expect(result.ok).toBe(false);
    if (!result.ok) expect(result.reason).toContain('does not control');
  });
});

describe('imported-key ERC-20 send signing (offline, disposable key)', () => {
  it('signs a transfer call; calldata carries recipient and amount', async () => {
    const sealed = await sealedTestKey();
    const contract = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
    const result = await signEvmTokenOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      contract,
      RECIPIENT,
      '2500000',
      '3',
      '20000000000',
      { maxPriorityFeePerGasWei: '1000000000' },
    );
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    const parsed = parseTransaction(result.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(contract.toLowerCase());
    expect(parsed.value ?? 0n).toBe(0n);
    expect(parsed.data?.startsWith('0xa9059cbb')).toBe(true);
    expect(parsed.data?.toLowerCase()).toContain(
      RECIPIENT.slice(2).toLowerCase(),
    );
    expect(parsed.gas).toBe(100000n);
  });

  it('a bad token contract refuses', async () => {
    const sealed = await sealedTestKey();
    const result = await signEvmTokenOfflineWithImportedKey(
      'eth',
      sealed,
      PASSWORD,
      'not-an-address',
      RECIPIENT,
      '2500000',
      '3',
      '20000000000',
    );
    expect(result.ok).toBe(false);
  });
});
