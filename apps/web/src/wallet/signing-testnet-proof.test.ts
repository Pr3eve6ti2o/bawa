// Disposable testnet/devnet signing proof (partial-b, 2026-12-25).
//
// What this proves, offline and with the network stubbed to throw:
// a freshly generated disposable phrase signs (1) a Sepolia
// transaction whose parsed chain id is 11155111 and whose sender
// verifies, (2) a Bitcoin testnet4 (tb1q) spend against a
// SYNTHETIC UTXO, and (3) a TRON Nile-shaped transfer. TON devnet
// signing stays off by default (unverified path) and Solana
// devnet signing is refused by design; both refusals are asserted
// so the boundary cannot drift silently.
//
// What this does NOT prove: funded broadcast on any network.
// No faucet funds were obtained, nothing was broadcast, and
// mainnet funded proof is NOT-RUN (no real funds). A synthetic
// UTXO proves signing arithmetic, never that coins exist.
// Live read-only check recorded 2026-12-25: Sepolia public RPC
// answered eth_chainId 0xaa36a7 (11155111) at block 12409583.
import { createHash } from 'node:crypto';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { parseTransaction } from 'viem';
import {
  signBtcOffline,
  signEthOffline,
  signSolOffline,
  signTonOffline,
  signTrxOffline,
  verifyEthSignedTx,
} from './send';
import {
  createWallet,
  deriveAddresses,
  deriveDevnetAddressesAt,
} from './core';
import {
  EVM_TX_CHAINS,
  EVM_WATCH_CHAINS,
  SIGNING_CHAINS,
} from '../engine/watch-only-families';

const ETH_TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
const TB1Q_DEST = 'tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx';

beforeEach(() => {
  // Signing proof must be offline: any fetch fails the test.
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => {
      throw new Error('network disabled in signing proof');
    }),
  );
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});

describe('testnet/devnet signing proof (disposable, offline, unfunded)', () => {
  it('counts: 64 watch / 65 EVM-transaction / 69 signing chains', () => {
    expect(EVM_WATCH_CHAINS).toHaveLength(64);
    expect(EVM_TX_CHAINS).toHaveLength(65);
    expect(SIGNING_CHAINS).toHaveLength(69);
  });

  it('Sepolia: disposable phrase signs chain 11155111, sender verifies', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).eth;
    const signed = await signEthOffline(
      mnemonic,
      '',
      ETH_TO,
      '10000000000000000',
      '0',
      '20000000000',
      { devnet: true },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(parseTransaction(signed.signedTxHex).chainId).toBe(11155111);
    expect(
      await verifyEthSignedTx(signed.signedTxHex, {
        from,
        to: ETH_TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 11155111,
      }),
    ).toEqual({ ok: true });
    // The same bytes must not verify as a mainnet transaction.
    expect(
      (
        await verifyEthSignedTx(signed.signedTxHex, {
          from,
          to: ETH_TO,
          amountBaseUnits: '10000000000000000',
          nonce: '0',
          chainId: 1,
        })
      ).ok,
    ).toBe(false);
  });

  it('Bitcoin testnet4: tb1q spend signs against a synthetic UTXO', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveDevnetAddressesAt(mnemonic, '', 0, 0)).btc;
    expect(from.startsWith('tb1q')).toBe(true);
    const syntheticTxid = createHash('sha256')
      .update('partial-b-synthetic-testnet4-utxo')
      .digest('hex');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      TB1Q_DEST,
      '50000',
      [{ txid: syntheticTxid, vout: 0, valueBaseUnits: '100000' }],
      '10',
      from,
      { devnet: true },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.txHash).toMatch(/^[0-9a-f]{64}$/);
  });

  it('TRON Nile shape signs; TON devnet and Solana devnet refuse by default', async () => {
    const mnemonic = await createWallet();
    const trxFrom = (await deriveDevnetAddressesAt(mnemonic, '', 0, 0)).trx;
    const trx = await signTrxOffline(
      mnemonic,
      '',
      'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
      '1000000',
      {
        timestamp: 1_700_000_000_000,
        number: 72_938_490,
        txTrieRoot: '00'.repeat(32),
        parentHash: '00'.repeat(32),
        witnessAddress: trxFrom,
      },
      { devnet: true },
    );
    expect(trx.ok).toBe(true);

    // TON devnet: unverified path, off unless the build opts in.
    const ton = await signTonOffline(
      mnemonic,
      '',
      '0QAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACkT',
      '1000000000',
      0,
      { devnet: true },
    );
    expect(ton.ok).toBe(false);
    if (!ton.ok) expect(ton.reason).toContain('switched off');

    // Solana: no devnet signing network in this wallet.
    const sol = await signSolOffline(
      mnemonic,
      '',
      '11111111111111111111111111111111',
      '1000',
      '11111111111111111111111111111111',
      { devnet: true },
    );
    expect(sol.ok).toBe(false);
    if (!sol.ok) expect(sol.reason).toContain('no devnet');
  });
});
