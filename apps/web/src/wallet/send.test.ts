import { createHash } from 'node:crypto';
// B15: prevout verification is pinned in btc-prevout.test.ts;
// here it passes so the fee-planning cases stay focused.
vi.mock('./btc-prevout', () => ({
  verifyBtcPrevouts: vi.fn(async () => ({ status: 'ok' as const })),
}));
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  bytesToHex,
  keccak256,
  parseTransaction,
  recoverAddress,
  serializeTransaction,
} from 'viem';
import {
  ASSOCIATED_TOKEN_PROGRAM_ID,
  TOKEN_PROGRAM_ID,
  createAssociatedTokenAccountInstruction,
  createTransferCheckedInstruction,
  decodeTransferCheckedInstruction,
} from '@solana/spl-token';
import {
  Keypair,
  PublicKey,
  SystemInstruction,
  SystemProgram,
  Transaction,
} from '@solana/web3.js';
import {
  validateRecipient,
  previewSendAmount,
  signEthOffline,
  signEvmCalldataOffline,
  signEvmOffline,
  signBtcOffline,
  signTrxOffline,
  signTonOffline,
  tronAddressToBytes,
  broadcastSigned,
  broadcastSignedDevnet,
  verifyEthSignedTx,
  markBroadcastUnknown,
  simulateSend,
  signingFailure,
  planFailure,
  buildErc20TransferData,
  previewTokenSendAmount,
  signEvmTokenOffline,
  signEvmCallOffline,
  signJettonOffline,
  signSolOffline,
  signSplOffline,
  signTrc20Offline,
  simulateTokenSend,
  estimateTrc20TransferEnergy,
  TRC20_ENERGY_UPPER_BOUND,
  verifyEvmTokenSignedTx,
  verifyEvmCallSignedTx,
  verifyTrxSignedTx,
  verifyTrc20SignedTx,
  verifyBtcSignedOutputs,
  evmFeeFields,
  estimateEvmSendGas,
} from './send';
import { createTransactionIntent } from './signing-intent';
import { chainConfig } from './chains';
import { DEFAULT_TOKENS, EVM_TOKEN_CHAINS, tronAddressToHex, type TokenRecord } from './tokens';
import type { ChainId } from '../engine/boundary';
import { decodeBase58 } from '../engine/address-codecs';
import {
  SOL_ASSOCIATED_TOKEN_PROGRAM_ID,
  SOL_SYSTEM_PROGRAM_ID,
  SOL_TOKEN_PROGRAM_ID,
  SolPublicKey,
  SolTransaction,
  solKeypairPublicKey,
  solSystemTransferInstruction,
} from './solana-tx';
import { deriveAssociatedTokenAddress } from './adapters/token-balances';
import {
  createWallet,
  deriveAddresses,
  deriveAddressesAt,
  deriveDevnetAddressesAt,
} from './core';
import { createVault, deleteVault, TEST_PROVENANCE } from './vault';
import { BURN_ADDRESS_REASON } from './address-detection';
import { loadCore } from '../engine/boundary';
import { registerAdapter, registerDevnetAdapter } from './adapters';
import { decodeBtcBech32 } from './devnet';
import type {
  AdapterBalance,
  AdapterResult,
  ChainAdapter,
  FeeEstimate,
  TxInput,
} from './adapters/types';
import { BROADCAST_DISABLED_MESSAGE } from './adapters/types';

describe('validateRecipient (Sol p1, assembled hands-on)', () => {
  it('accepts the published ETH vector address', async () => {
    expect(
      await validateRecipient(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
      ),
    ).toEqual({ ok: true });
  });

  it('rejects a non-address', async () => {
    expect(await validateRecipient('eth', 'not-an-address')).toEqual({
      ok: false,
      reason: 'Invalid Ethereum address.',
    });
  });

  it('refuses burn addresses on every covered chain (audit W-12)', async () => {
    // Wallet Core would happily validate these as well-formed, so
    // the refusal has to live here — and the reason must be the
    // burn reason, not a generic "invalid address".
    for (const [chain, address] of [
      ['eth', '0x0000000000000000000000000000000000000000'],
      ['eth', '0x000000000000000000000000000000000000dEaD'],
      ['trx', 'T9yD14Nj9j7xAB4dbGeiX9h8unkKHxuWwb'],
      ['ton', 'EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c'],
      ['sol', '1nc1nerator11111111111111111111111111111111'],
    ] as const) {
      expect(await validateRecipient(chain, address)).toEqual({
        ok: false,
        reason: BURN_ADDRESS_REASON,
      });
    }
  });

  it('rejects empty input', async () => {
    expect(await validateRecipient('eth', '   ')).toEqual({
      ok: false,
      reason: 'Recipient address is required.',
    });
  });

  it('accepts a real mainnet BTC bech32 address', async () => {
    expect(
      await validateRecipient(
        'btc',
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
      ),
    ).toEqual({ ok: true });
  });

  it('accepts a real mainnet TRX address', async () => {
    expect(
      await validateRecipient('trx', 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c'),
    ).toEqual({ ok: true });
  });

  it('accepts a real mainnet TON UQ address', async () => {
    expect(
      await validateRecipient(
        'ton',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
      ),
    ).toEqual({ ok: true });
  });

  it('rejects a TON address whose third character is outside A-D', async () => {
    // Same payload with the workchain-0 proof character replaced.
    expect(
      await validateRecipient(
        'ton',
        'UQE7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
      ),
    ).toEqual({ ok: false, reason: 'Invalid TON address.' });
  });

  it('rejects an ETH address on the BTC chain', async () => {
    expect(
      await validateRecipient(
        'btc',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
      ),
    ).toEqual({ ok: false, reason: 'Invalid Bitcoin address.' });
  });

  it('accepts a valid Kaspa address (no Wallet Core coin — in-app validator)', async () => {
    // The OKX SDK's own test vector (kaspa-address.test.ts pins it).
    // Before the fix this returned "Invalid Kaspa address." for ANY
    // input, so a valid address never reached the honest
    // "sending isn't available yet" message.
    expect(
      await validateRecipient(
        'kaspa',
        'kaspa:qqpet37fwqlql7q4jczr7zj7qp5ylps2r2c0ynz6jjf368sdjnztufeghvc9x',
      ),
    ).toEqual({ ok: true });
  });

  it('rejects a Kaspa address with a broken checksum', async () => {
    expect(
      await validateRecipient(
        'kaspa',
        'kaspa:qqpet37fwqlql7q4jczr7zj7qp5ylps2r2c0ynz6jjf368sdjnztufeghvc9y',
      ),
    ).toEqual({ ok: false, reason: 'Invalid Kaspa address.' });
  });

  it('accepts a valid Starknet address (no Wallet Core coin — in-app validator)', async () => {
    // The OKX SDK's own test vector (starknet-derive.test.ts pins it):
    // the counterfactual Argent account for the SDK's first vector.
    expect(
      await validateRecipient(
        'starknet',
        '0x027854ed5aa9f534c7aa0165c89b3915bc461f70e64ce9d64f4e2549037ebcf2',
      ),
    ).toEqual({ ok: true });
  });

  it('rejects a short Starknet address', async () => {
    expect(await validateRecipient('starknet', '0x1234')).toEqual({
      ok: false,
      reason: 'Invalid Starknet address.',
    });
  });
});

describe('previewSendAmount (Sol p2, corrected hands-on)', () => {
  function stubAdapter(
    chain: 'eth' | 'ton',
    balanceBaseUnits: string,
    fee: AdapterResult<FeeEstimate>,
  ): ChainAdapter {
    return {
      chain,
      networkId: 'test',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain,
          address: 'stub',
          networkId: 'test',
          valueBaseUnits: balanceBaseUnits,
          decimals: 18,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => fee,
      getTxInputs: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      broadcast: async (): Promise<never> => {
        throw new Error('disabled');
      },
    };
  }

  beforeAll(() => {
    registerAdapter(
      stubAdapter('eth', '1000000000000000000', {
        status: 'ok',
        data: {
          chain: 'eth',
          networkId: 'test',
          feeBaseUnits: '420000000000000',
          unit: 'wei',
          note: 'stub fee',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
    );
    registerAdapter(
      stubAdapter('ton', '1000000000', {
        status: 'unavailable',
        reason:
          'TON fee-quote needs the unsigned message (Phase 4); no fee is invented.',
      }),
    );
    registerAdapter({
      chain: 'btc',
      networkId: 'test',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain: 'btc',
          address: 'stub',
          networkId: 'test',
          valueBaseUnits: '100000',
          decimals: 8,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'ok',
        data: {
          chain: 'btc',
          networkId: 'test',
          feeBaseUnits: '10',
          unit: 'sat/vB',
          note: 'stub rate',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getTxInputs: async () => ({
        status: 'ok',
        data: {
          kind: 'utxo',
          utxos: [
            {
              txid: createHash('sha256')
                .update('lane3-btc-test-utxo')
                .digest('hex'),
              vout: 0,
              valueBaseUnits: '100000',
            },
          ],
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      broadcast: async (): Promise<never> => {
        throw new Error('disabled');
      },
    });
  });

  it('previews 0.5 ETH with fee and total', async () => {
    expect(
      await previewSendAmount(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0.5',
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '500000000000000000',
      feeBaseUnits: '420000000000000',
      totalBaseUnits: '500420000000000000',
      // W-02: the stub adapter has no estimator, so the preview
      // falls back to the standard 21,000 limit and says so in the
      // note (it no longer repeats the adapter's 'stub fee' note).
      feeNote:
        'Native-transfer estimate at current gas price, 21000 gas (gas estimate unavailable, standard 21,000 gas limit); not a final fee',
      gasLimitBaseUnits: '21000',
      maxFeePerGasWei: '20000000000',
    });
  });

  // P2-A, M2: a picked fee tier replaces the flat quote — the tier's
  // max fee x 21000 gas, so the reviewed fee is the fee that signs.
  it('previews 0.5 ETH with the Fast tier fee (40 gwei x 21000 gas)', async () => {
    expect(
      await previewSendAmount(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0.5',
        {
          feeTier: {
            id: 'fast',
            label: 'Fast',
            maxFeePerGasWei: '40000000000',
            maxPriorityFeePerGasWei: '2000000000',
          },
        },
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '500000000000000000',
      feeBaseUnits: '840000000000000',
      totalBaseUnits: '500840000000000000',
      // W-02: no estimator on the stub adapter — the fallback limit
      // and the note saying so.
      feeNote:
        'Fast tier at 40 Gwei max fee, 21000 gas (gas estimate unavailable, standard 21,000 gas limit); not a final fee',
      gasLimitBaseUnits: '21000',
      maxFeePerGasWei: '40000000000',
      maxPriorityFeePerGasWei: '2000000000',
    });
  });

  // Send-fix (gas): when the tier carries its own total fee
  // (feeBaseUnits — max fee x gas plus the L1 data fee on OP-stack
  // chains), the preview quotes that total instead of recomputing
  // an L2-only total from the max fee. Without this the Review fee
  // on OP Mainnet dropped the L1 fee the details step had shown.
  it('previews 0.5 ETH with the tier total fee when the tier carries one', async () => {
    expect(
      await previewSendAmount(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0.5',
        {
          feeTier: {
            id: 'fast',
            label: 'Fast',
            maxFeePerGasWei: '40000000000',
            maxPriorityFeePerGasWei: '2000000000',
            feeBaseUnits: '840000601445581',
            l1FeeWei: '601445581',
          },
        },
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '500000000000000000',
      feeBaseUnits: '840000601445581',
      totalBaseUnits: '500840000601445581',
      // W-02: the total is recomputed from the max fee x the
      // (fallback) limit plus the tier's L1 fee, so it still matches
      // the tier's carried total exactly.
      feeNote:
        'Fast tier at 40 Gwei max fee, 21000 gas (gas estimate unavailable, standard 21,000 gas limit); not a final fee',
      gasLimitBaseUnits: '21000',
      maxFeePerGasWei: '40000000000',
      maxPriorityFeePerGasWei: '2000000000',
    });
  });

  it('previews 0.0005 BTC with the real planned fee, not the sat/vB rate', async () => {
    expect(
      await previewSendAmount(
        'btc',
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
        'bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq',
        '0.0005',
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '50000',
      feeBaseUnits: '1410',
      totalBaseUnits: '51410',
      feeNote: 'Planned fee at 10 sat/vB from the live UTXO set.',
    });
  });

  // L-35: the picked tier's rate plans the fee — the Slow tier's
  // 4 sat/vB on the same 141-vbyte transaction costs 564 sats,
  // not the 1,410 the flat fastest rate plans. An absent or
  // malformed override falls back to the flat rate, never to a
  // guessed one.
  it('previews 0.0005 BTC at the picked tier rate, not the fastest rate', async () => {
    expect(
      await previewSendAmount(
        'btc',
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
        'bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq',
        '0.0005',
        { feeRateSatPerVB: '4' },
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '50000',
      feeBaseUnits: '564',
      totalBaseUnits: '50564',
      feeNote: 'Planned fee at 4 sat/vB from the live UTXO set.',
    });
  });

  it('falls back to the flat fastest rate for a malformed tier rate', async () => {
    for (const feeRateSatPerVB of ['0', 'abc', '4.5']) {
      expect(
        await previewSendAmount(
          'btc',
          'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
          'bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq',
          '0.0005',
          { feeRateSatPerVB },
        ),
      ).toEqual({
        ok: true,
        amountBaseUnits: '50000',
        feeBaseUnits: '1410',
        totalBaseUnits: '51410',
        feeNote: 'Planned fee at 10 sat/vB from the live UTXO set.',
      });
    }
  });

  it('rejects an amount above the balance', async () => {
    expect(
      await previewSendAmount(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '2',
      ),
    ).toEqual({ ok: false, code: 'insufficient-funds', reason: 'Amount exceeds available balance.' });
  });

  it('rejects an amount whose fee does not fit the balance (A-1)', async () => {
    // 1 ETH balance, 0.00042 ETH fee: sending the full balance leaves
    // nothing for the fee, so the preview must fail before Review.
    expect(
      await previewSendAmount(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '1',
      ),
    ).toEqual({
      ok: false,
      code: 'insufficient-gas',
      reason: 'Amount plus the estimated fee exceeds available balance.',
    });
  });

  it('previews an amount that exactly fits amount + fee (A-1)', async () => {
    expect(
      await previewSendAmount(
        'eth',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0.99958',
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '999580000000000000',
      feeBaseUnits: '420000000000000',
      totalBaseUnits: '1000000000000000000',
      // W-02: fallback limit + note, as the 0.5 ETH preview above.
      feeNote:
        'Native-transfer estimate at current gas price, 21000 gas (gas estimate unavailable, standard 21,000 gas limit); not a final fee',
      gasLimitBaseUnits: '21000',
      maxFeePerGasWei: '20000000000',
    });
  });

  it('rejects invalid and zero amounts', async () => {
    for (const bad of ['abc', '0', '0.0000000000000000001', '']) {
      expect(
        await previewSendAmount(
          'eth',
          '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
          '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
          bad,
        ),
      ).toEqual({ ok: false, code: 'invalid-input', reason: 'Enter a valid amount.' });
    }
  });

  it('previews a TON send with the fee marked unknown instead of blocking on the fee quote (Lane D, 2026-11-22)', async () => {
    // The TON adapter honestly reports no fee quote (no read-only fee
    // endpoint exists). Gating the preview on it made TON sends
    // impossible — the review step could never be reached (found live
    // in devnet: the Amount step always failed with the fee-quote
    // reason). The preview now proceeds with the fee marked unknown;
    // no fee number is invented (feeBaseUnits '0' is a placeholder,
    // never displayed — the review screen shows unknown-fee copy).
    expect(
      await previewSendAmount(
        'ton',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        '1',
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '1000000000',
      feeBaseUnits: '0',
      totalBaseUnits: '1000000000',
      feeNote:
        'TON fee is charged by the network when the transaction is broadcast; it is not known in advance and comes out of your balance on top of this amount.',
      feeUnknown: true,
    });
  });

  it('previews a TON send with the adapter fee when one is available', async () => {
    registerAdapter(
      stubAdapter('ton', '1000000000', {
        status: 'ok',
        data: {
          chain: 'ton',
          networkId: 'test',
          feeBaseUnits: '1000000',
          unit: 'nanoton',
          note: 'stub fee',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
    );
    expect(
      await previewSendAmount(
        'ton',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        '0.5',
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '500000000',
      feeBaseUnits: '1000000',
      totalBaseUnits: '501000000',
      feeNote: 'stub fee',
    });
  });

  it('rejects a TON amount whose known fee does not fit the balance (A-1)', async () => {
    registerAdapter(
      stubAdapter('ton', '1000000000', {
        status: 'ok',
        data: {
          chain: 'ton',
          networkId: 'test',
          feeBaseUnits: '1000000',
          unit: 'nanoton',
          note: 'stub fee',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
    );
    expect(
      await previewSendAmount(
        'ton',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        '0.999999999',
      ),
    ).toEqual({
      ok: false,
      code: 'insufficient-gas',
      reason: 'Amount plus the estimated fee exceeds available balance.',
    });
  });

  it('reports no adapter for an unregistered chain', async () => {
    expect(
      await previewSendAmount(
        'trx',
        'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
        'TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B',
        '1',
      ),
    ).toEqual({ ok: false, code: 'adapter-unavailable', reason: 'No adapter available for this chain.' });
  });

  // Lane B L7: the TRX estimateFee is the per-unit energy rate (SUN
  // per unit of energy), not the fee for this transfer — rendering it
  // as the fee understates the real cost by the energy the transfer
  // burns. The preview proceeds with the fee marked unknown, like
  // TON; the token path prices energy per transfer.
  it('previews a TRX send with the fee marked unknown instead of rendering the per-unit energy rate', async () => {
    const trxStub: ChainAdapter = {
      chain: 'trx',
      networkId: 'test',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain: 'trx',
          address: 'stub',
          networkId: 'test',
          valueBaseUnits: '100000000',
          decimals: 6,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'ok',
        data: {
          chain: 'trx',
          networkId: 'test',
          feeBaseUnits: '420',
          unit: 'sun',
          note: 'energy rate',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getTxInputs: async () => ({ status: 'unavailable', reason: 'stub' }),
      broadcast: async (): Promise<never> => {
        throw new Error('disabled');
      },
    };
    registerAdapter(trxStub);
    expect(
      await previewSendAmount(
        'trx',
        'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
        'TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B',
        '1',
      ),
    ).toEqual({
      ok: true,
      amountBaseUnits: '1000000',
      feeBaseUnits: '0',
      totalBaseUnits: '1000000',
      feeNote:
        'TRON fee is charged by the network when the transaction is broadcast; it is not known in advance and comes out of your balance on top of this amount.',
      feeUnknown: true,
    });
  });
});

describe('signEthOffline (Sol p4, corrected hands-on)', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';

  it('signs 0.01 ETH offline; decoded fields match and the signature recovers the sender', async () => {
    // Fresh disposable mnemonic, generated in-test, never printed.
    const mnemonic = await createWallet();
    const signed = await signEthOffline(
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.signedTxHex.startsWith('0x')).toBe(true);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(TO.toLowerCase());
    expect(parsed.value).toBe(10000000000000000n);
    expect(parsed.nonce).toBe(0);
    expect(parsed.chainId).toBe(1);
    expect(parsed.gas).toBe(21000n);
    // W-01: EIP-1559 by default — the signed bytes are type 2, the
    // max fee is the gas price passed in, and no priority fee was
    // supplied so the tip is zero.
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(20000000000n);
    expect(parsed.maxPriorityFeePerGas ?? 0n).toBe(0n); // viem parses a zero tip as undefined
    expect(parsed.gasPrice).toBeUndefined();
    // viem parseTransaction leaves `from` undefined in 2.58; recover it
    // from the signature over the unsigned serialization (EIP-1559).
    const payload = serializeTransaction({
      chainId: 1,
      nonce: parsed.nonce,
      type: 'eip1559',
      maxFeePerGas: parsed.maxFeePerGas,
      maxPriorityFeePerGas: parsed.maxPriorityFeePerGas,
      gas: parsed.gas,
      to: parsed.to,
      value: parsed.value,
      data: parsed.data ?? '0x',
    });
    const recovered = await recoverAddress({
      hash: keccak256(payload),
      signature: {
        r: parsed.r as `0x${string}`,
        s: parsed.s as `0x${string}`,
        yParity: Number(parsed.yParity),
      },
    });
    expect(recovered.toLowerCase()).toBe(signed.from.toLowerCase());
  });

  it('rejects an invalid mnemonic', async () => {
    expect(
      await signEthOffline('abandon abandon', '', TO, '1000', '0', '1'),
    ).toEqual({ ok: false, code: 'invalid-mnemonic', reason: 'Invalid mnemonic.' });
  });

  it('rejects non-integer inputs', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEthOffline(mnemonic, '', TO, '0.5', '0', '1'),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount, nonce and gas price must be unsigned decimal integer strings.',
    });
  });
});

describe('signEvmOffline BSC (native BNB, chain id 56)', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';

  it('signs 0.01 BNB offline; chain id is 56 and the sender is the BSC address (same as ETH)', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmOffline(
      'bsc',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    // BSC shares m/44'/60' with ETH: the BSC address IS the ETH address.
    expect(signed.from).toBe(addresses.bsc);
    expect(signed.from).toBe(addresses.eth);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(TO.toLowerCase());
    expect(parsed.value).toBe(10000000000000000n);
    expect(parsed.nonce).toBe(0);
    expect(parsed.chainId).toBe(56);
    expect(parsed.gas).toBe(21000n);
    // W-01: BSC signs type 2 like ETH (max fee 20 Gwei, zero tip).
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(20000000000n);
    expect(parsed.maxPriorityFeePerGas ?? 0n).toBe(0n); // viem parses a zero tip as undefined
    // The in-module verifier accepts the signed tx against its intent (chain 56).
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 56,
      }),
    ).resolves.toEqual({ ok: true });
    // And it rejects the same tx against the ETH chain id.
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 1,
      }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction chain id does not match the signing intent.',
    });
  });

  it('verifyEthSignedTx refuses a gas-limit or fee tamper (L-01)', async () => {
    // Signs 0.01 BNB at 20 Gwei max fee, zero tip, 21,000 gas (type 2).
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'bsc',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const intent = {
      from: signed.from,
      to: TO,
      amountBaseUnits: '10000000000000000',
      nonce: '0',
      chainId: 56,
      gasLimitBaseUnits: '21000',
      maxFeePerGasWei: '20000000000',
      maxPriorityFeePerGasWei: '0',
    };
    await expect(
      verifyEthSignedTx(signed.signedTxHex, intent),
    ).resolves.toEqual({ ok: true });
    await expect(
      verifyEthSignedTx(signed.signedTxHex, { ...intent, gasLimitBaseUnits: '22000' }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction gas limit does not match the signing intent.',
    });
    await expect(
      verifyEthSignedTx(signed.signedTxHex, { ...intent, maxFeePerGasWei: '21000000000' }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction fee does not match the signing intent.',
    });
    await expect(
      verifyEthSignedTx(signed.signedTxHex, { ...intent, maxPriorityFeePerGasWei: '1000000000' }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction fee does not match the signing intent.',
    });
  });

  it('refuses a non-EVM chain', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmOffline('sol', mnemonic, '', TO, '1000', '0', '1'),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Solana is not an EVM chain.',
    });
  });

  it('refuses BSC in devnet mode (no BSC test network)', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmOffline('bsc', mnemonic, '', TO, '1000', '0', '1', {
        devnet: true,
      }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'BNB Smart Chain has no devnet network in this wallet.',
    });
  });
});

describe('DA-012 post-sign verification wired into the send flow', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
  const OTHER = '0x1111111111111111111111111111111111111111';

  it('signEvmOffline returns only a verified payload; the gate refuses a tampered intent', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'bsc',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    // The signer itself ran verifyEthSignedTx before returning: ok:true
    // here proves the wiring accepts a good live-flow signature.
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 56,
      }),
    ).resolves.toEqual({ ok: true });
    // The same payload against a tampered amount is refused — this is
    // the gate that now stands between signing and broadcast.
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '20000000000000000',
        nonce: '0',
        chainId: 56,
      }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction value does not match the signing intent.',
    });
  });

  it('signEvmTokenOffline returns only a verified payload; the gate refuses a tampered recipient', async () => {
    const usdc = DEFAULT_TOKENS.find(
      (token) => token.chain === 'eth' && token.symbol === 'USDC',
    )!;
    const mnemonic = await createWallet();
    const signed = await signEvmTokenOffline(
      'eth',
      mnemonic,
      '',
      usdc.contract,
      TO,
      '25000000',
      '3',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
      }),
    ).resolves.toEqual({ ok: true });
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: OTHER,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
      }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed token transaction calldata does not match the signing intent.',
    });
  });
});

describe('signEvmOffline new EVM chains (Lane 80-APP, 2026-11-24)', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';

  it('signs 0.01 on ZKsync Era offline; chain id is 324 and the sender is the ETH address (60\' path)', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmOffline(
      'zksync',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    // ZKsync Era shares m/44'/60' with ETH: the sender IS the ETH address.
    expect(signed.from).toBe(addresses.zksync);
    expect(signed.from).toBe(addresses.eth);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(TO.toLowerCase());
    expect(parsed.value).toBe(10000000000000000n);
    expect(parsed.nonce).toBe(0);
    expect(parsed.chainId).toBe(324);
    expect(parsed.gas).toBe(21000n);
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 324,
      }),
    ).resolves.toEqual({ ok: true });
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 1,
      }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction chain id does not match the signing intent.',
    });
  });

  it('signs 0.01 RBTC on Rootstock offline; chain id is 30 and the sender is the 137\' key, not the ETH address', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmOffline(
      'rootstock',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    // Rootstock derives on m/44'/137' (its own coin path), so its
    // address differs from the ETH address on the same mnemonic.
    expect(signed.from).toBe(addresses.rootstock);
    expect(signed.from).not.toBe(addresses.eth);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(TO.toLowerCase());
    expect(parsed.value).toBe(10000000000000000n);
    expect(parsed.nonce).toBe(0);
    expect(parsed.chainId).toBe(30);
    expect(parsed.gas).toBe(21000n);
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 30,
      }),
    ).resolves.toEqual({ ok: true });
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 1,
      }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed ETH transaction chain id does not match the signing intent.',
    });
  });

  it('signs 0.01 RON on Ronin offline; chain id is 2020 and the sender keeps the ronin: prefix', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmOffline(
      'ronin',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    // Ronin shares the 60' key with ETH but its wallet address carries
    // the ronin: prefix INSTEAD of the 0x (ronin:9858… is the ETH
    // address 0x9858… with the prefix swapped in).
    expect(signed.from).toBe(addresses.ronin);
    expect(signed.from.startsWith('ronin:')).toBe(true);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(TO.toLowerCase());
    expect(parsed.value).toBe(10000000000000000n);
    expect(parsed.nonce).toBe(0);
    expect(parsed.chainId).toBe(2020);
    expect(parsed.gas).toBe(21000n);
    // The verifier compares against the recovered 0x sender, so the
    // intent names the 0x form (the prefix replaces the 0x, it is not
    // prepended to it — strip it and restore the 0x).
    const from0x = '0x' + signed.from.slice('ronin:'.length);
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: from0x,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 2020,
      }),
    ).resolves.toEqual({ ok: true });
  });

  // Lane B (token-verify, 2026-11-24): the recipient may arrive in
  // the wallet's own `ronin:` form — validateRecipient accepts it,
  // so signing must too. Before this fix the sign failed after the
  // user approved ("Invalid Ronin transaction input."): viem only
  // serialises 0x. The wire `to` is the 0x form; the sender keeps
  // its ronin: prefix.
  it('signs 0.01 RON on Ronin offline to a ronin: recipient; the wire to is the 0x form', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmOffline(
      'ronin',
      mnemonic,
      '',
      addresses.ronin,
      '10000000000000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(addresses.ronin);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(
      ('0x' + addresses.ronin.slice('ronin:'.length)).toLowerCase(),
    );
    expect(parsed.value).toBe(10000000000000000n);
    expect(parsed.chainId).toBe(2020);
    const from0x = '0x' + signed.from.slice('ronin:'.length);
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: from0x,
        to: '0x' + addresses.ronin.slice('ronin:'.length),
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 2020,
      }),
    ).resolves.toEqual({ ok: true });
  });

  it('refuses a derive-only chain (Cosmos) for EVM signing', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmOffline('cosmos', mnemonic, '', TO, '1000', '0', '1'),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Cosmos Hub is not an EVM chain.',
    });
  });
});

describe('broadcastSigned / markBroadcastUnknown (Sol p5)', () => {
  // Send-fix Lane D: broadcastSigned submits through the chain's
  // mainnet adapter. These stubs stand in for real adapters; the
  // chains used here ('op', 'arb', 'celo') have no adapter registered
  // anywhere else in this file, so first-registration-wins keeps
  // these stubs. The eth/btc stubs from the top-level beforeAll keep
  // their 'disabled' broadcast, so they are not reused here.
  function broadcastStub(
    chain: ChainAdapter['chain'],
    networkId: string,
    broadcast: ChainAdapter['broadcast'],
  ): ChainAdapter {
    return {
      chain,
      networkId,
      getBalance: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getTxInputs: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      broadcast,
    };
  }

  it('submits through the mainnet adapter and returns the hash and explorer link', async () => {
    registerAdapter(
      broadcastStub('op', 'eip155:10', async () => ({
        txHash: '0xabc',
        explorerUrl: 'https://explorer.optimism.io/tx/0xabc',
      })),
    );
    await expect(broadcastSigned('op', '0x02f801')).resolves.toEqual({
      status: 'submitted',
      txHash: '0xabc',
      explorerUrl: 'https://explorer.optimism.io/tx/0xabc',
    });
  });

  it('reports unsupported when the adapter broadcast is still disabled', async () => {
    registerAdapter(
      broadcastStub('arb', 'eip155:42161', async (): Promise<never> => {
        throw new Error(BROADCAST_DISABLED_MESSAGE);
      }),
    );
    await expect(broadcastSigned('arb', '0x02f801')).resolves.toEqual({
      status: 'unsupported',
      reason:
        'Broadcast is not available for Arbitrum One yet — this wallet can sign for it, but cannot send it. The signed transaction below stays valid.',
    });
  });

  it('refuses a devnet network id without calling broadcast', async () => {
    const broadcast = vi.fn(async () => ({
      txHash: '0xabc',
      explorerUrl: 'https://example.invalid/tx/0xabc',
    }));
    registerAdapter(broadcastStub('celo', 'eip155:11155111', broadcast));
    await expect(broadcastSigned('celo', '0x02f801')).rejects.toThrow(
      'not a mainnet network',
    );
    expect(broadcast).not.toHaveBeenCalled();
  });

  it('reports no adapter when none is registered', async () => {
    await expect(broadcastSigned('base', '0x02f801')).rejects.toThrow(
      'Broadcast unavailable for base.',
    );
  });

  it('throws a node rejection through instead of masking it', async () => {
    registerAdapter(
      broadcastStub('scroll', 'eip155:534352', async (): Promise<never> => {
        throw new Error('insufficient funds for gas * price + value');
      }),
    );
    await expect(broadcastSigned('scroll', '0x02f801')).rejects.toThrow(
      'insufficient funds for gas * price + value',
    );
  });

  it('marks an unknown outcome unresolved without resend permission', () => {
    const result = markBroadcastUnknown('0xabc');
    expect(result).toEqual({
      txHash: '0xabc',
      status: 'unknown',
      message:
        'It is unclear whether the transaction was sent — it stays unresolved. Do not resend it and do not create a replacement without checking the network first.',
    });
  });
});

/** Minimal raw segwit-transaction parser (test-only): outputs + txid. */
function parseBtcRawTx(hex: string): {
  txid: string;
  outputs: { value: bigint; scriptHex: string }[];
} {
  const raw = Buffer.from(hex.startsWith('0x') ? hex.slice(2) : hex, 'hex');
  let pos = 0;
  const readVarint = (): number => {
    const first = raw[pos] as number;
    if (first < 0xfd) {
      pos += 1;
      return first;
    }
    if (first === 0xfd) {
      const value = (raw[pos + 1] as number) | ((raw[pos + 2] as number) << 8);
      pos += 3;
      return value;
    }
    throw new Error('unsupported varint');
  };
  const version = raw.subarray(pos, pos + 4);
  pos += 4;
  const segwit = raw[pos] === 0 && raw[pos + 1] === 1;
  if (segwit) pos += 2;
  const stripped: Buffer[] = [Buffer.from(version)];
  const countStart = pos;
  const inputCount = readVarint();
  stripped.push(Buffer.from(raw.subarray(countStart, pos)));
  for (let i = 0; i < inputCount; i += 1) {
    const prevHash = raw.subarray(pos, pos + 32);
    pos += 32;
    const vout = raw.subarray(pos, pos + 4);
    pos += 4;
    const scriptLen = readVarint();
    pos += scriptLen;
    const sequence = raw.subarray(pos, pos + 4);
    pos += 4;
    stripped.push(
      Buffer.concat([Buffer.from(prevHash), Buffer.from(vout), Buffer.from([0]), Buffer.from(sequence)]),
    );
  }
  const outputCountStart = pos;
  const outputCount = readVarint();
  stripped.push(Buffer.from(raw.subarray(outputCountStart, pos)));
  const outputs: { value: bigint; scriptHex: string }[] = [];
  const outputsRaw: Buffer[] = [];
  for (let i = 0; i < outputCount; i += 1) {
    const valueStart = pos;
    const value = raw.subarray(pos, pos + 8).reduce((acc, byte, index) => acc | (BigInt(byte) << BigInt(8 * index)), 0n);
    pos += 8;
    const scriptLen = readVarint();
    const script = raw.subarray(pos, pos + scriptLen);
    pos += scriptLen;
    outputs.push({ value, scriptHex: Buffer.from(script).toString('hex') });
    outputsRaw.push(Buffer.from(raw.subarray(valueStart, pos)));
  }
  stripped.push(Buffer.concat(outputsRaw));
  if (segwit) {
    for (let i = 0; i < inputCount; i += 1) {
      const stack = readVarint();
      for (let j = 0; j < stack; j += 1) {
        const itemLen = readVarint();
        pos += itemLen;
      }
    }
  }
  const locktime = raw.subarray(pos, pos + 4);
  stripped.push(Buffer.from(locktime));
  const txid = createHash('sha256')
    .update(
      createHash('sha256').update(Buffer.concat(stripped)).digest(),
    )
    .digest()
    .reverse()
    .toString('hex');
  return { txid, outputs };
}

describe('signBtcOffline (hands-on, probe-proven)', () => {
  it('signs offline; plan fee, outputs and txid verify', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).btc;
    const dest = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-test-utxo')
      .digest('hex');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      dest,
      '50000',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '10',
      from,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.feeBaseUnits).toBe('1410');
    const parsed = parseBtcRawTx(signed.signedTxHex);
    expect(parsed.txid).toBe(signed.txHash);
    const core = await loadCore();
    const scriptHex = (address: string): string =>
      Buffer.from(
        core.BitcoinScript.lockScriptForAddress(
          address,
          core.CoinType.bitcoin,
        ).data(),
      ).toString('hex');
    expect(parsed.outputs).toContainEqual({
      value: 50000n,
      scriptHex: scriptHex(dest),
    });
    expect(parsed.outputs).toContainEqual({
      value: 48590n,
      scriptHex: scriptHex(from),
    });
  });

  it('signs an exact spend with no change output (A-3)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).btc;
    const dest = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-test-utxo')
      .digest('hex');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      dest,
      '99859',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '1',
      from,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const parsed = parseBtcRawTx(signed.signedTxHex);
    expect(parsed.txid).toBe(signed.txHash);
    expect(parsed.outputs).toHaveLength(1);
    const core = await loadCore();
    const scriptHex = (address: string): string =>
      Buffer.from(
        core.BitcoinScript.lockScriptForAddress(
          address,
          core.CoinType.bitcoin,
        ).data(),
      ).toString('hex');
    expect(parsed.outputs).toContainEqual({
      value: 99859n,
      scriptHex: scriptHex(dest),
    });
    // The fee actually paid is inputs minus the signed outputs.
    const actualFee =
      100000 - parsed.outputs.reduce((sum, o) => sum + Number(o.value), 0);
    expect(signed.feeBaseUnits).toBe(String(actualFee));
  });

  it('signs a dust-change spend with no change output (A-3)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).btc;
    const dest = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-test-utxo')
      .digest('hex');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      dest,
      '99800',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '1',
      from,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const parsed = parseBtcRawTx(signed.signedTxHex);
    expect(parsed.txid).toBe(signed.txHash);
    // 59 sats of change is dust: Trust Wallet Core folds it into the
    // fee instead of emitting a change output.
    expect(parsed.outputs).toHaveLength(1);
    const core = await loadCore();
    const scriptHex = (address: string): string =>
      Buffer.from(
        core.BitcoinScript.lockScriptForAddress(
          address,
          core.CoinType.bitcoin,
        ).data(),
      ).toString('hex');
    expect(parsed.outputs).toContainEqual({
      value: 99800n,
      scriptHex: scriptHex(dest),
    });
    const actualFee =
      100000 - parsed.outputs.reduce((sum, o) => sum + Number(o.value), 0);
    expect(signed.feeBaseUnits).toBe(String(actualFee));
  });

  it('rejects an invalid mnemonic', async () => {
    expect(
      await signBtcOffline('abandon abandon', '', 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd', '50000', [{ txid: '00'.repeat(32), vout: 0, valueBaseUnits: '100000' }], '10', 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd'),
    ).toEqual({ ok: false, code: 'invalid-mnemonic', reason: 'Invalid mnemonic.' });
  });
  it('refuses a transaction that does not match the approved intent (3B F36)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).btc;
    const dest = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-test-utxo')
      .digest('hex');
    const intent = createTransactionIntent('btc', dest, '50001', '');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      dest,
      '50000',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '10',
      from,
      { intent },
    );
    expect(signed).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
  });

  it('signs when the transaction matches the approved intent (3B F36)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).btc;
    const dest = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-test-utxo')
      .digest('hex');
    const intent = createTransactionIntent('btc', dest, '50000', '');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      dest,
      '50000',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '10',
      from,
      { intent },
    );
    expect(signed.ok).toBe(true);
  });

});

describe('signTrxOffline (hands-on, probe-proven)', () => {
  it('signs offline; contract, txid and signature recovery verify', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const dest = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
    const signed = await signTrxOffline(mnemonic, '', dest, '1000000', {
      timestamp: Date.now(),
      number: 1,
      txTrieRoot: '00'.repeat(32),
      parentHash: '00'.repeat(32),
      witnessAddress: from,
    });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const json = JSON.parse(signed.signedTxJson) as {
      raw_data: {
        contract: { type: string; parameter: { value: { owner_address: string; to_address: string; amount: number } } }[];
      };
      raw_data_hex: string;
      signature: string[];
    };
    const contract = json.raw_data.contract[0] as {
      type: string;
      parameter: {
        value: { owner_address: string; to_address: string; amount: number };
      };
    };
    const param = contract.parameter.value;
    expect(contract.type).toBe('TransferContract');
    expect(param.amount).toBe(1000000);
    expect(param.to_address).toBe(
      bytesToHex(tronAddressToBytes(dest)).slice(2),
    );
    expect(param.owner_address).toBe(
      bytesToHex(tronAddressToBytes(from)).slice(2),
    );
    const txid = createHash('sha256')
      .update(Buffer.from(json.raw_data_hex, 'hex'))
      .digest('hex');
    expect(txid).toBe(signed.txId);
    const sigHex = json.signature[0] as string;
    expect(sigHex).toBeDefined();
    const sig = Buffer.from(sigHex, 'hex');
    expect(sig.length).toBe(65);
    const lastByte = sig[64] as number;
    const yParity = lastByte >= 27 ? lastByte - 27 : lastByte;
    const recovered = await recoverAddress({
      hash: ('0x' + txid) as `0x${string}`,
      signature: {
        r: ('0x' + sig.subarray(0, 32).toString('hex')) as `0x${string}`,
        s: ('0x' + sig.subarray(32, 64).toString('hex')) as `0x${string}`,
        yParity,
      },
    });
    expect('41' + recovered.slice(2).toLowerCase()).toBe(
      bytesToHex(tronAddressToBytes(from)).slice(2),
    );
  });
  it('refuses a transaction that does not match the approved intent (3B F36)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const dest = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
    const intent = createTransactionIntent('trx', dest, '999999', '');
    const signed = await signTrxOffline(
      mnemonic,
      '',
      dest,
      '1000000',
      {
        timestamp: Date.now(),
        number: 1,
        txTrieRoot: '00'.repeat(32),
        parentHash: '00'.repeat(32),
        witnessAddress: from,
      },
      { intent },
    );
    expect(signed).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
  });

});

describe('signTonOffline (hands-on, probe-proven)', () => {
  it('signs offline; BOC envelope and message hash verify', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).ton;
    const signed = await signTonOffline(
      mnemonic,
      '',
      'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
      '1000000000',
      0,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.messageHash).toMatch(/^0x[0-9a-f]{64}$/);
    const boc = Buffer.from(signed.signedBocBase64, 'base64');
    expect(boc.subarray(0, 4).toString('hex')).toBe('b5ee9c72');
    expect(boc.length).toBeGreaterThan(100);
  });
  it('refuses a transaction that does not match the approved intent (3B F36)', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'ton',
      'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
      '999999999',
      '',
    );
    const signed = await signTonOffline(
      mnemonic,
      '',
      'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
      '1000000000',
      0,
      { intent },
    );
    expect(signed).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
  });

});

describe('tronAddressToBytes', () => {
  it('decodes a mainnet TRON address to 21 bytes', () => {
    expect(bytesToHex(tronAddressToBytes('TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c'))).toBe(
      '0x4159b2f14f54513afa5b324aabd5c70362e7aa0836',
    );
  });

  it('rejects non-TRON input', () => {
    expect(() =>
      tronAddressToBytes('0x27Ef5cDBe01777D62438AfFeb695e33fC2335979'),
    ).toThrow('Invalid TRON address.');
  });

  it('rejects an address whose base58check checksum fails (1A-F33)', () => {
    // Last character changed: same length and 0x41 prefix, but the
    // checksum no longer matches — the old length/prefix-only check
    // accepted this and produced wrong witness bytes.
    expect(() =>
      tronAddressToBytes('TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9d'),
    ).toThrow('Invalid TRON address.');
  });
});


describe('item 36 broadcast guard with real vaults (S6b-2)', () => {
  it('blocks test provenance and keeps default provenance disabled', async () => {
    // send.test.ts runs in the node environment (no localStorage), so
    // install a minimal in-memory Storage for this test only. vault.ts
    // reads storage at call time, so a test-time shim works.
    const holder = globalThis as Record<string, unknown>;
    const previousStorage = holder.localStorage;
    const store = new Map<string, string>();
    const shim = {
      get length() {
        return store.size;
      },
      clear: () => {
        store.clear();
      },
      getItem: (key: string) => store.get(key) ?? null,
      key: (index: number) => [...store.keys()][index] ?? null,
      removeItem: (key: string) => {
        store.delete(key);
      },
      setItem: (key: string, value: string) => {
        store.set(key, value);
      },
    } as Storage;
    holder.localStorage = shim;

    try {
      const mnemonic = await createWallet();
      const password = 'test-only-password';

      await createVault(
        mnemonic,
        password,
        ['bawa-evm-bip44-v1'],
        '',
        TEST_PROVENANCE,
      );

      await expect(broadcastSigned('eth', '0x1234')).rejects.toThrow(
        'Broadcast blocked: account has test provenance.',
      );

      // createVault refuses when a vault already exists.
      deleteVault();
      await createVault(mnemonic, password, ['bawa-evm-bip44-v1'], '');

      // Send-fix Lane D: a non-test vault passes the guard and reaches
      // the adapter — the top-level eth stub's broadcast throws plain
      // 'disabled', and broadcastSigned throws that through (it only
      // converts the real BROADCAST_DISABLED_MESSAGE to 'unsupported').
      await expect(broadcastSigned('eth', '0x1234')).rejects.toThrow(
        'disabled',
      );
    } finally {
      if (previousStorage === undefined) {
        delete holder.localStorage;
      } else {
        holder.localStorage = previousStorage;
      }
    }
  });
});

describe('simulateSend BTC', () => {
  function simStub(chain: 'btc', balance: string, fee: AdapterResult<FeeEstimate>, inputs: AdapterResult<TxInput>): ChainAdapter { return { chain, networkId: 'test', getBalance: async () => ({ status: 'ok', data: { chain, address: 'stub', networkId: 'test', valueBaseUnits: balance, decimals: 8, source: 'stub', fetchedAt: 0 }, source: 'stub', fetchedAt: 0 }), getHistory: async () => ({ status: 'ok', data: [], source: 'stub', fetchedAt: 0 }), estimateFee: async () => fee, getTxInputs: async () => inputs, broadcast: async () => { throw new Error('disabled'); } }; }

  const from = 'bc1qv5rmq0kt9yz3pm36wvzct7p3x6mtgehjul0feu';
  const to = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';

  const fee: AdapterResult<FeeEstimate> = {
    status: 'ok',
    data: {
      chain: 'btc',
      networkId: 'test',
      feeBaseUnits: '10',
      unit: 'sat/vB',
      note: 'stub fee rate',
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  };

  const utxos = [
    {
      txid: createHash('sha256')
        .update('lane3-btc-test-utxo')
        .digest('hex'),
      vout: 0,
      valueBaseUnits: '100000',
    },
  ];

  const inputs: AdapterResult<TxInput> = {
    status: 'ok',
    data: { kind: 'utxo', utxos },
    source: 'stub',
    fetchedAt: 0,
  };

  it('returns the amount and calculated BTC fee in base units', async () => {
    registerAdapter(simStub('btc', '100000', fee, inputs));

    expect(await simulateSend('btc', from, to, '0.0005')).toMatchObject({
      ok: true,
      amountBaseUnits: '50000',
      feeBaseUnits: '1410',
    });
  });

  // 1A-F29: the preview plans the fee at the rate it sees (10
  // sat/vB → 1410, total 51410); the simulation re-plans at the
  // live rate. When the rate moves between the two calls, the
  // returned total must be amount + re-planned fee, not the stale
  // preview total. (The type does not expose totalBaseUnits, but
  // the runtime object carries it.)
  it('A037: refuses when the re-planned fee materially exceeds the preview fee', async () => {
    let estimateCalls = 0;
    const changingFee: ChainAdapter = {
      ...simStub('btc', '100000', fee, inputs),
      estimateFee: async () => {
        estimateCalls += 1;
        // First call (preview) sees 10 sat/vB; the simulation's
        // re-plan sees 20 sat/vB, doubling the planned fee.
        const rate = estimateCalls === 1 ? '10' : '20';
        return {
          status: 'ok',
          data: {
            chain: 'btc',
            networkId: 'test',
            feeBaseUnits: rate,
            unit: 'sat/vB',
            note: 'stub fee rate',
            source: 'stub',
            fetchedAt: 0,
          },
          source: 'stub',
          fetchedAt: 0,
        };
      },
    };
    registerAdapter(changingFee);

    // A037: a doubled fee is a material rise — the send is
    // refused for a fresh review instead of signing at the
    // higher figure the user never saw.
    const result = await simulateSend('btc', from, to, '0.0005');
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.reason).toContain('fee rose since review');
    }
  });

  it('returns fee-unavailable when getTxInputs is unavailable', async () => {
    registerAdapter(
      simStub('btc', '100000', fee, {
        status: 'unavailable',
        reason: 'down',
      }),
    );

    expect(await simulateSend('btc', from, to, '0.0005')).toMatchObject({
      ok: false,
      error: { code: 'adapter-unavailable' },
      code: 'adapter-unavailable',
    });
  });

  it('returns fee-unavailable when estimateFee is unavailable', async () => {
    registerAdapter(
      simStub(
        'btc',
        '100000',
        { status: 'unavailable', reason: 'down' },
        inputs,
      ),
    );

    expect(await simulateSend('btc', from, to, '0.0005')).toMatchObject({
      ok: false,
      error: { code: 'adapter-unavailable' },
      code: 'adapter-unavailable',
    });
  });
});

describe('simulateSend failures and failure helpers', () => {
  function simStub(chain: 'btc' | 'trx', balance: string, decimals: number, fee: AdapterResult<FeeEstimate>, inputs: AdapterResult<TxInput>): ChainAdapter { return { chain, networkId: 'test', getBalance: async () => ({ status: 'ok', data: { chain, address: 'stub', networkId: 'test', valueBaseUnits: balance, decimals, source: 'stub', fetchedAt: 0 }, source: 'stub', fetchedAt: 0 }), getHistory: async () => ({ status: 'ok', data: [], source: 'stub', fetchedAt: 0 }), estimateFee: async () => fee, getTxInputs: async () => inputs, broadcast: async () => { throw new Error('disabled'); } }; }

  it('returns inner and outer insufficient-funds codes for BTC', async () => {
    const from = 'bc1qv5rmq0kt9yz3pm36wvzct7p3x6mtgehjul0feu';
    const to = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';

    registerAdapter(
      simStub(
        'btc',
        '100000',
        8,
        {
          status: 'ok',
          data: {
            chain: 'btc',
            networkId: 'test',
            feeBaseUnits: '10',
            unit: 'sat/vB',
            note: 'stub',
            source: 'stub',
            fetchedAt: 0,
          },
          source: 'stub',
          fetchedAt: 0,
        },
        {
          status: 'ok',
          data: {
            kind: 'utxo',
            utxos: [
              {
                txid: createHash('sha256')
                  .update('lane3-btc-test-utxo')
                  .digest('hex'),
                vout: 0,
                valueBaseUnits: '100000',
              },
            ],
          },
          source: 'stub',
          fetchedAt: 0,
        },
      ),
    );

    const result = await simulateSend('btc', from, to, '0.00101');

    expect(result).toMatchObject({
      ok: false,
      error: { code: 'insufficient-funds' },
      code: 'insufficient-funds',
    });
  });

  it('returns inner and outer adapter-unavailable codes for TRX with seqno inputs', async () => {
    const from = 'TAyDUYP5rcf56xFwrg8cU1qQwvnWpkeapM';
    const to = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';

    registerAdapter(
      simStub(
        'trx',
        '10000000',
        6,
        {
          status: 'ok',
          data: {
            chain: 'trx',
            networkId: 'test',
            feeBaseUnits: '100000',
            unit: 'sun',
            note: 'stub',
            source: 'stub',
            fetchedAt: 0,
          },
          source: 'stub',
          fetchedAt: 0,
        },
        {
          status: 'ok',
          data: { kind: 'seqno', seqno: 1 },
          source: 'stub',
          fetchedAt: 0,
        },
      ),
    );

    const result = await simulateSend('trx', from, to, '1');

    expect(result).toMatchObject({
      ok: false,
      error: { code: 'adapter-unavailable' },
      code: 'adapter-unavailable',
    });
  });

  it('constructs signing and plan failure results', () => {
    expect(signingFailure('Signing failed.', 7)).toEqual({
      ok: false,
      code: 'signing-failed',
      reason: 'Signing failed.',
      signingErrorCode: 7,
    });

    expect(planFailure(7, 'plan boom')).toEqual({
      ok: false,
      code: 'plan-failed',
      reason: 'Transaction plan failed (SigningError 7): plan boom',
      signingErrorCode: 7,
    });
  });
});

describe('simulateSend ETH and TON', () => {
  const ethFrom = '0x7ef5cdbe01777d62438affeb695e33fc233597987';
  const ethTo = '0x1111111111111111111111111111111111111111';
  const tonAddress = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
  const ethBalance = '1000000000000000000';
  const tonBalance = '1000000000';

  const ethFee: AdapterResult<FeeEstimate> = {
    status: 'ok',
    data: {
      chain: 'eth',
      networkId: 'test',
      feeBaseUnits: '420000000000000',
      unit: 'wei',
      note: 'stub',
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  };

  const tonFee: AdapterResult<FeeEstimate> = {
    status: 'ok',
    data: {
      chain: 'ton',
      networkId: 'test',
      feeBaseUnits: '1000000',
      unit: 'nanoton',
      note: 'stub',
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  };

  function simStub(chain: 'eth' | 'ton', balance: string, decimals: number, fee: AdapterResult<FeeEstimate>, inputs: AdapterResult<TxInput>): ChainAdapter { return { chain, networkId: 'test', getBalance: async () => ({ status: 'ok', data: { chain, address: 'stub', networkId: 'test', valueBaseUnits: balance, decimals, source: 'stub', fetchedAt: 0 }, source: 'stub', fetchedAt: 0 }), getHistory: async () => ({ status: 'ok', data: [], source: 'stub', fetchedAt: 0 }), estimateFee: async () => fee, getTxInputs: async () => inputs, broadcast: async () => { throw new Error('disabled'); } }; }

  function okInputs(data: TxInput): AdapterResult<TxInput> {
    return { status: 'ok', data, source: 'stub', fetchedAt: 0 };
  }

  it('simulates an ETH send with nonce inputs', async () => {
    registerAdapter(
      simStub('eth', ethBalance, 18, ethFee, okInputs({ kind: 'nonce', nonce: 5 })),
    );

    expect(await simulateSend('eth', ethFrom, ethTo, '0.5')).toMatchObject({
      ok: true,
      amountBaseUnits: '500000000000000000',
      feeBaseUnits: '420000000000000',
    });
  });

  it('rejects a native send whose amount plus fee exceeds the balance (A-1)', async () => {
    registerAdapter(
      simStub('eth', ethBalance, 18, ethFee, okInputs({ kind: 'nonce', nonce: 5 })),
    );

    expect(await simulateSend('eth', ethFrom, ethTo, '1')).toMatchObject({
      ok: false,
      code: 'insufficient-gas',
      error: { code: 'insufficient-gas', chain: 'eth' },
    });
  });

  it('rejects unavailable ETH nonce inputs', async () => {
    registerAdapter(
      simStub('eth', ethBalance, 18, ethFee, {
        status: 'unavailable',
        reason: 'stub unavailable',
      }),
    );

    expect(await simulateSend('eth', ethFrom, ethTo, '0.5')).toMatchObject({
      ok: false,
      error: { code: 'stale-nonce', chain: 'eth' },
      code: 'bad-nonce',
    });
  });

  it('rejects seqno inputs for ETH', async () => {
    registerAdapter(
      simStub('eth', ethBalance, 18, ethFee, okInputs({ kind: 'seqno', seqno: 1 })),
    );

    expect(await simulateSend('eth', ethFrom, ethTo, '0.5')).toMatchObject({
      ok: false,
      error: { code: 'stale-nonce', chain: 'eth' },
      code: 'bad-nonce',
    });
  });

  it('simulates a TON send with seqno inputs', async () => {
    registerAdapter(
      simStub('ton', tonBalance, 9, tonFee, okInputs({ kind: 'seqno', seqno: 3 })),
    );

    expect(await simulateSend('ton', tonAddress, tonAddress, '0.5')).toMatchObject({
      ok: true,
      amountBaseUnits: '500000000',
      feeBaseUnits: '1000000',
    });
  });

  it('rejects unavailable TON seqno inputs', async () => {
    registerAdapter(
      simStub('ton', tonBalance, 9, tonFee, {
        status: 'unavailable',
        reason: 'stub unavailable',
      }),
    );

    expect(await simulateSend('ton', tonAddress, tonAddress, '0.5')).toMatchObject({
      ok: false,
      error: { code: 'stale-seqno', chain: 'ton' },
      code: 'bad-seqno',
    });
  });

  it('rejects nonce inputs for TON', async () => {
    registerAdapter(
      simStub('ton', tonBalance, 9, tonFee, okInputs({ kind: 'nonce', nonce: 1 })),
    );

    expect(await simulateSend('ton', tonAddress, tonAddress, '0.5')).toMatchObject({
      ok: false,
      error: { code: 'stale-seqno', chain: 'ton' },
      code: 'bad-seqno',
    });
  });
});

describe('simulateSend SOL and LTC freshness (A-2)', () => {
  const solAddress = 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK';
  const ltcFrom = 'ltc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq';
  const ltcTo = 'ltc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';

  function simStub(
    chain: 'sol' | 'ltc',
    balance: string,
    decimals: number,
    fee: AdapterResult<FeeEstimate>,
    inputs: AdapterResult<TxInput>,
  ): ChainAdapter {
    return {
      chain,
      networkId: 'test',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain,
          address: 'stub',
          networkId: 'test',
          valueBaseUnits: balance,
          decimals,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => fee,
      getTxInputs: async () => inputs,
      broadcast: async (): Promise<never> => {
        throw new Error('disabled');
      },
    };
  }

  function okInputs(data: TxInput): AdapterResult<TxInput> {
    return { status: 'ok', data, source: 'stub', fetchedAt: 0 };
  }

  const solFee: AdapterResult<FeeEstimate> = {
    status: 'ok',
    data: {
      chain: 'sol',
      networkId: 'test',
      feeBaseUnits: '5000',
      unit: 'lamports',
      note: 'stub',
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  };

  const ltcFee: AdapterResult<FeeEstimate> = {
    status: 'ok',
    data: {
      chain: 'ltc',
      networkId: 'test',
      feeBaseUnits: '1000',
      unit: 'litoshi',
      note: 'stub',
      source: 'stub',
      fetchedAt: 0,
    },
    source: 'stub',
    fetchedAt: 0,
  };

  const ltcUtxos: AdapterResult<TxInput> = okInputs({
    kind: 'utxo',
    utxos: [
      {
        txid: createHash('sha256').update('lane-a-ltc-test-utxo').digest('hex'),
        vout: 0,
        valueBaseUnits: '100000',
      },
    ],
  });

  it('simulates a SOL send with a live blockhash', async () => {
    registerAdapter(
      simStub(
        'sol',
        '1000000000',
        9,
        solFee,
        okInputs({ kind: 'blockhash', blockhash: '4sGjMW1sUnHzSxGspuhpqLDx6wiyjNtZAMdL4VZHir' }),
      ),
    );

    expect(await simulateSend('sol', solAddress, solAddress, '0.5')).toMatchObject({
      ok: true,
      amountBaseUnits: '500000000',
      feeBaseUnits: '5000',
    });
  });

  it('rejects a SOL send when no live blockhash is returned', async () => {
    registerAdapter(
      simStub('sol', '1000000000', 9, solFee, {
        status: 'unavailable',
        reason: 'stub unavailable',
      }),
    );

    expect(await simulateSend('sol', solAddress, solAddress, '0.5')).toMatchObject({
      ok: false,
      error: { code: 'bad-blockhash', chain: 'sol' },
      code: 'simulation-failed',
    });
  });

  it('simulates an LTC send when the live UTXOs cover the amount', async () => {
    registerAdapter(simStub('ltc', '100000', 8, ltcFee, ltcUtxos));

    expect(await simulateSend('ltc', ltcFrom, ltcTo, '0.0005')).toMatchObject({
      ok: true,
      amountBaseUnits: '50000',
      feeBaseUnits: '1000',
    });
  });

  it('rejects an LTC send when the live UTXOs no longer cover the amount', async () => {
    registerAdapter(
      simStub(
        'ltc',
        '100000',
        8,
        ltcFee,
        okInputs({
          kind: 'utxo',
          utxos: [
            {
              txid: createHash('sha256').update('lane-a-ltc-test-utxo').digest('hex'),
              vout: 0,
              valueBaseUnits: '40000',
            },
          ],
        }),
      ),
    );

    expect(await simulateSend('ltc', ltcFrom, ltcTo, '0.0005')).toMatchObject({
      ok: false,
      error: { code: 'insufficient-funds', chain: 'ltc' },
      code: 'insufficient-funds',
    });
  });
});

describe('offline signing — determinism and TON external signer', () => {
  const mnemonic = 'abandon '.repeat(11) + 'about';
  const passphrase = 'TREZOR';

  const expected = {
    btc: {
      txHash: 'e1fedbc2b7d283348895200e9cffe882728d1934b61e17da6a42d341fc73e2da',
      feeBaseUnits: '1410',
    },
    eth: {
      // W-01: the type-2 hash — the legacy hash was
      // 0x08bbd8cf9baad0ff45e1220c95a205bd47f1506fa91312fde4247b01b551f578.
      txHash: '0x098d48645a9da40be5026a2ceb21997073250c1a6abc7fb18d365bb07ea6334e',
    },
    trx: {
      txId: 'c7c6843bafc655cd226f1fcf0e049bbbddfaf931bb90344ca70c6c7d30550f52',
    },
    ton: {
      messageHash: '0x9b098e9a691c990951e4c0c1b6a453be43790440952307dc91603a69868bacbf',
    },
  } as const;

  const btc = () =>
    signBtcOffline(
      mnemonic,
      passphrase,
      'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
      '50000',
      [{
        txid: createHash('sha256').update('lane3-btc-test-utxo').digest('hex'),
        vout: 0,
        valueBaseUnits: '100000',
      }],
      '10',
      'bc1qv5rmq0kt9yz3pm36wvzct7p3x6mtgehjul0feu',
    );

  const eth = () =>
    signEthOffline(
      mnemonic,
      passphrase,
      '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
      '10000000000000000',
      '0',
      '20000000000',
    );

  const trx = () =>
    signTrxOffline(
      mnemonic,
      passphrase,
      'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
      '1000000',
      {
        timestamp: 1_700_000_000_000,
        number: 1,
        txTrieRoot: '00'.repeat(32),
        parentHash: '00'.repeat(32),
        witnessAddress: 'TAyDUYP5rcf56xFwrg8cU1qQwvnWpkeapM',
      },
    );

  const tonArgs = [
    mnemonic,
    passphrase,
    'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
    '1000000000',
    0,
  ] as const;

  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-01-01T00:00:00.000Z'));
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  // Strict deep equality compares the serialized transaction/BOC strings exactly.
  it('BTC signs the same transfer twice with byte-identical output', async () => {
    const first = await btc();
    const second = await btc();

    expect(second).toStrictEqual(first);
    expect(first).toMatchObject({ ok: true, ...expected.btc });
  });

  it('ETH signs the same transfer twice with byte-identical output', async () => {
    const first = await eth();
    const second = await eth();

    expect(second).toStrictEqual(first);
    expect(first).toMatchObject({ ok: true, ...expected.eth });
  });

  // TRX timestamp comes from Date.now(), so the txId below is pinned only because this suite freezes time; the probe txId was recorded at an unrecorded wall-clock time and is not reproducible.
  it('TRX signs the same transfer twice with byte-identical output', async () => {
    const first = await trx();
    const second = await trx();

    expect(second).toStrictEqual(first);
    expect(first).toMatchObject({ ok: true, ...expected.trx });
  });

  it('TON signs the same transfer twice with byte-identical output when time is frozen', async () => {
    const first = await signTonOffline(...tonArgs);
    const second = await signTonOffline(...tonArgs);

    expect(second).toStrictEqual(first);
    expect(first).toMatchObject({ ok: true, ...expected.ton });
  });

  it('TON accepts the external signer\u2019s local-path BOC and hash verbatim', async () => {
    // Omitting options exercises the default walletVersion, v4r2.
    const local = await signTonOffline(...tonArgs);
    if (!local.ok) {
      throw new Error('Local TON fixture signing failed');
    }

    const signer = vi.fn(async () => ({
      signedBocBase64: local.signedBocBase64,
      messageHash: local.messageHash,
    }));

    const external = await signTonOffline(...tonArgs, {
      walletVersion: 'v4r2',
      signer,
    });

    expect(signer).toHaveBeenCalledTimes(1);
    if (!external.ok) {
      throw new Error('External TON fixture signing failed');
    }

    expect(external.signedBocBase64).toBe(local.signedBocBase64);
    expect(external.messageHash).toBe(local.messageHash);
  });

  it('TON rejects a garbage external-signer BOC with signing-failed', async () => {
    const signer = vi.fn(async () => ({
      signedBocBase64: 'garbage',
      messageHash: expected.ton.messageHash,
    }));

    const result = await signTonOffline(...tonArgs, { signer });

    expect(signer).toHaveBeenCalledTimes(1);
    expect(result).toMatchObject({ ok: false, code: 'signing-failed' });
  });

  it('TON rejects v3r2 without a signer with unsupported-version', async () => {
    const result = await signTonOffline(...tonArgs, {
      // R45 (Lane D2): the signer options accept the adapter's
      // TonWalletVersion, so a non-v4r2 version reaches the runtime
      // guard directly (no cast) and refuses loudly.
      walletVersion: 'v3r2',
    });

    expect(result).toMatchObject({ ok: false, code: 'unsupported-version' });
  });

  it('BTC signedTxHex matches the full expected transaction', async () => {
    const result = await btc();
    expect(result.ok).toBe(true);
    if (!result.ok) {
      throw new Error('BTC offline signing failed');
    }

    expect(result.signedTxHex).toBe(
      '0x0100000000010160ef5293b6ab415f141e54745288c9c494e7db842f7a3962b042e168f22435f90000000000000000000250c30000000000001600140c03e507f38033aca9ac5c32b32dce56051d097bcebd0000000000001600146507b03ecb290510ee3a730585f83136b6b466f2024730440220527995e5eb1e623f25929299fd8a24824c5cfff74f077cac98a77854140a36f9022071bddaa1feb9b46461ac03ad785e48398eaa7ac5f1183e07bdbf82253d42be06012102a0f073d11f80811fb4e6d2b0299695c866a0988c1acf9f82a96ebb925524f32800000000',
    );
  });

  it('ETH signedTxHex matches the full expected transaction', async () => {
    const result = await eth();
    expect(result.ok).toBe(true);
    if (!result.ok) {
      throw new Error('ETH offline signing failed');
    }

    // W-01: the signed bytes are type 2 now (0x02f86e…) — the legacy
    // form was 0xf86b808504a817c8008252089427ef5cdbe01777d62438affeb69
    // 5e33fc2335979872386f26fc100008026a02424e6dfd3460ce80faa99dd7ddc7
    // a263ea1746fe5597cebe4bae8d16b86b47ca02a997cb91efe84498f836566ae0
    // cf000a50903353672940ffc3142dbc4903dc9. Same key, amount, nonce
    // and gas price; only the wire type and fee fields changed.
    expect(result.signedTxHex).toBe(
      '0x02f86e0180808504a817c8008252089427ef5cdbe01777d62438affeb695e33fc2335979872386f26fc1000080c080a09a8ca669984a69b0cc668de8f4f944e6ed67e9e5c32ce366e218893f08dd851ea01864aad2066d9b3a844b23296fdbc5c28f85036d42b5f5a7f511135f8585a846',
    );
  });

  it('pins the frozen-time TON signed BOC hash', async () => {
    const result = await signTonOffline(...tonArgs);

    expect(result.ok).toBe(true);
    if (!result.ok) {
      throw new Error('Expected TON offline signing to succeed');
    }

    const decoded = Buffer.from(result.signedBocBase64, 'base64');
    expect(decoded.subarray(0, 4).toString('hex')).toBe('b5ee9c72');
    expect(createHash('sha256').update(decoded).digest('hex')).toBe(
      '63f00fb7de318a1bd06644760ea3dca504af953457345e37787885d0a754dab7',
    );
  });

  it('signs TON from account 1 with the account-1 key (Lane A)', async () => {
    const result = await signTonOffline(...tonArgs, { account: 1 });

    expect(result.ok).toBe(true);
    if (!result.ok) {
      throw new Error('Expected TON offline signing to succeed');
    }
    // bip_utils 2.13.0 oracle: abandon mnemonic + TREZOR passphrase,
    // m/44'/607'/1' — distinct from the account-0 address.
    expect(result.from).toBe(
      'UQDyAtYEkrFti_NE7wQb-7rJS_W9w7VwQcqYdmIRQepWr56T',
    );
    const decoded = Buffer.from(result.signedBocBase64, 'base64');
    expect(decoded.subarray(0, 4).toString('hex')).toBe('b5ee9c72');
  });

  it('rejects a negative TON signing account (Lane A)', async () => {
    const result = await signTonOffline(...tonArgs, { account: -1 });
    expect(result.ok).toBe(false);
  });
});

// Evidence-presence gate, shared by the skipped manual qualification
// below and the active validation test after it: a receipt record is
// valid only with a non-empty txid and an https explorer URL. The
// skipped block applies it to the real (still empty) records; the active
// test applies the same gate to synthetic records, so the gate logic
// itself is covered without a mainnet broadcast.
function assertReceiptRecord(record: {
  explorerUrl: string;
  txid: string;
}): void {
  expect(
    record.txid.trim(),
    'Paste the actual manually confirmed mainnet txid',
  ).not.toBe('');
  expect(
    record.explorerUrl.trim(),
    'Paste the actual explorer URL',
  ).not.toBe('');
  expect(new URL(record.explorerUrl.trim()).protocol).toBe('https:');
}

describe.skip('mainnet qualification (item 23) — manual step, never in routine runs', () => {
  /*
   * Item 23 is a SEPARATE manual qualification, not proved by offline tests.
   *
   * Procedure, entirely outside Vitest:
   * 1. Generate disposable one-time keys; never use a funded key or the public
   *    regression-fixture key. Never print a mnemonic or put one in evidence.
   * 2. Record the intended chain inputs and sign those recorded inputs offline
   *    using the disposable keys. Keep secret material out of the record.
   * 3. Broadcast once per chain by hand, only if a valid mainnet transaction
   *    can be constructed without violating those constraints.
   * 4. Verify the real receipt manually, paste its explorer URL and txid below,
   *    then replace describe.skip with describe.
   *
   * Leave this skipped if the constraints cannot be met or no receipt exists.
   * No test broadcasts, including after un-skipping.
   *
   * expectedOffline contains the preceding suite's golden expected values,
   * NOT mainnet receipt IDs for different disposable keys/network inputs.
   * Never broadcast golden-vector payloads: the BTC outpoint is synthetic,
   * the TON expiry is frozen, and the fixture mnemonic is public.
   * TON messageHash is not a mainnet transaction ID.
   * Do not copy a reference hash into a receipt slot as fabricated evidence.
   */
  const records = [
    {
      chain: 'BTC',
      expectedOffline: {
        txHash: 'e1fedbc2b7d283348895200e9cffe882728d1934b61e17da6a42d341fc73e2da',
        feeBaseUnits: '1410',
      },
      explorerUrl: '',
      txid: '',
    },
    {
      chain: 'ETH',
      expectedOffline: {
        txHash: '0x08bbd8cf9baad0ff45e1220c95a205bd47f1506fa91312fde4247b01b551f578',
      },
      explorerUrl: '',
      txid: '',
    },
    {
      chain: 'TRX',
      expectedOffline: {
        txId: 'c7c6843bafc655cd226f1fcf0e049bbbddfaf931bb90344ca70c6c7d30550f52',
      },
      explorerUrl: '',
      txid: '',
    },
    {
      chain: 'TON',
      expectedOffline: {
        messageHash: '0x9b098e9a691c990951e4c0c1b6a453be43790440952307dc91603a69868bacbf',
      },
      explorerUrl: '',
      txid: '',
    },
  ];

  // Evidence-presence gate only; authenticity/inclusion verification is manual.
  it.each(records)('$chain — manually verified receipt is recorded', assertReceiptRecord);
});

describe('mainnet qualification receipt gate (validation)', () => {
  // Lane A: the gate logic is covered with synthetic records — the real
  // records above stay empty (and skipped) because filling them needs a
  // real mainnet broadcast, which the programme forbids.
  it('accepts a well-formed receipt record', () => {
    assertReceiptRecord({
      explorerUrl: `https://example.com/tx/${'a'.repeat(64)}`,
      txid: 'a'.repeat(64),
    });
  });

  it('rejects empty txids, empty URLs and non-https URLs', () => {
    expect(() =>
      assertReceiptRecord({
        explorerUrl: 'https://example.com/tx/abc',
        txid: '  ',
      }),
    ).toThrow();
    expect(() =>
      assertReceiptRecord({ explorerUrl: '  ', txid: 'abc' }),
    ).toThrow();
    expect(() =>
      assertReceiptRecord({
        explorerUrl: 'http://example.com/tx/abc',
        txid: 'abc',
      }),
    ).toThrow();
  });
});

describe('devnet send (temporary devnet mode)', () => {
  const TB1Q_DEST = 'tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx';
  const TON_TESTNET_ZERO = '0QAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACkT';
  const ETH_TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';

  it('validateRecipient accepts tb1q and testnet base58 only in devnet mode', async () => {
    expect(
      await validateRecipient('btc', TB1Q_DEST, { devnet: true }),
    ).toEqual({ ok: true });
    expect(
      await validateRecipient(
        'btc',
        'mipcBbFg9gMiCh81Kj8tqqdgoZub1ZJRfn',
        { devnet: true },
      ),
    ).toEqual({ ok: true });
    // Mainnet mode still rejects testnet forms.
    expect(await validateRecipient('btc', TB1Q_DEST)).toEqual({
      ok: false,
      reason: 'Invalid Bitcoin address.',
    });
    // Devnet mode rejects mainnet forms.
    expect(
      await validateRecipient(
        'btc',
        'bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4',
        { devnet: true },
      ),
    ).toEqual({ ok: false, reason: 'Invalid Bitcoin address.' });
  });

  it('validateRecipient accepts testnet-flagged TON only in devnet mode', async () => {
    expect(
      await validateRecipient('ton', TON_TESTNET_ZERO, { devnet: true }),
    ).toEqual({ ok: true });
    expect(
      await validateRecipient(
        'ton',
        'kQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHTW',
        { devnet: true },
      ),
    ).toEqual({ ok: true });
    // Mainnet mode still rejects testnet-flagged forms.
    expect(await validateRecipient('ton', TON_TESTNET_ZERO)).toEqual({
      ok: false,
      reason: 'Invalid TON address.',
    });
    // Mainnet forms stay valid destinations in devnet mode: the tag is
    // display-only, the on-chain destination (workchain + hash) is the same.
    expect(
      await validateRecipient(
        'ton',
        'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn',
        { devnet: true },
      ),
    ).toEqual({ ok: true });
  });

  it('signEthOffline signs with Sepolia chain id 11155111 in devnet mode', async () => {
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
    expect(signed.from).toBe(from);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.chainId).toBe(11155111);
    expect(parsed.value).toBe(10000000000000000n);
    const verified = await verifyEthSignedTx(signed.signedTxHex, {
      from,
      to: ETH_TO,
      amountBaseUnits: '10000000000000000',
      nonce: '0',
      chainId: 11155111,
    });
    expect(verified).toEqual({ ok: true });
  });

  it('signBtcOffline signs a tb1q spend in devnet mode; outputs verify against the witness programs', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveDevnetAddressesAt(mnemonic, '', 0, 0)).btc;
    expect(from.startsWith('tb1q')).toBe(true);
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-devnet-test-utxo')
      .digest('hex');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      TB1Q_DEST,
      '50000',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '10',
      from,
      { devnet: true },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.feeBaseUnits).toBe('1410');
    const parsed = parseBtcRawTx(signed.signedTxHex);
    expect(parsed.txid).toBe(signed.txHash);
    // P2WPKH script from the witness program — no WASM call, so the
    // verification does not depend on Wallet Core accepting tb1q.
    const scriptHex = (address: string): string => {
      const decoded = decodeBtcBech32(address);
      if (!decoded) throw new Error('test address did not decode');
      return (
        '0014' + Buffer.from(decoded.program).toString('hex')
      );
    };
    expect(parsed.outputs).toContainEqual({
      value: 50000n,
      scriptHex: scriptHex(TB1Q_DEST),
    });
    expect(parsed.outputs).toContainEqual({
      value: 48590n,
      scriptHex: scriptHex(from),
    });
  });

  it('signTrxOffline signs with the devnet from address', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveDevnetAddressesAt(mnemonic, '', 0, 0)).trx;
    const dest = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
    const signed = await signTrxOffline(mnemonic, '', dest, '1000000', {
      timestamp: Date.now(),
      number: 72938490,
      txTrieRoot: '00'.repeat(32),
      parentHash: '00'.repeat(32),
      witnessAddress: from,
    }, { devnet: true });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    const json = JSON.parse(signed.signedTxJson) as {
      raw_data: {
        contract: {
          parameter: { value: { owner_address: string } };
        }[];
      };
    };
    expect(
      json.raw_data.contract[0]?.parameter.value.owner_address,
    ).toBe(bytesToHex(tronAddressToBytes(from)).slice(2));
  });

  it('signTonOffline signs with a 0Q from address in devnet mode', async () => {
    // P2.4: TON devnet signing is off by default; opt in here.
    vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '1');
    const mnemonic = await createWallet();
    const from = (await deriveDevnetAddressesAt(mnemonic, '', 0, 0)).ton;
    expect(from.startsWith('0Q')).toBe(true);
    const signed = await signTonOffline(
      mnemonic,
      '',
      TON_TESTNET_ZERO,
      '1000000000',
      0,
      { devnet: true },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.messageHash).toMatch(/^0x[0-9a-f]{64}$/);
    const boc = Buffer.from(signed.signedBocBase64, 'base64');
    expect(boc.subarray(0, 4).toString('hex')).toBe('b5ee9c72');
    vi.unstubAllEnvs();
  });

  it('previewSendAmount uses the devnet adapter in devnet mode (BTC plan proves the tb1q mapping)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveDevnetAddressesAt(mnemonic, '', 0, 0)).btc;
    const fakeTxid = createHash('sha256')
      .update('lane3-btc-devnet-preview-utxo')
      .digest('hex');
    registerDevnetAdapter({
      chain: 'btc',
      networkId:
        'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain: 'btc',
          address: from,
          networkId:
            'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
          valueBaseUnits: '100000',
          decimals: 8,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'ok',
        data: {
          chain: 'btc',
          networkId:
            'bip122:00000000da84f2bafbbc53dee25a72ae507ff4914b867c565be350b0da8bf043',
          feeBaseUnits: '10',
          unit: 'sat/vB',
          note: 'stub',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getTxInputs: async () => ({
        status: 'ok',
        data: {
          kind: 'utxo',
          utxos: [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      broadcast: async () => {
        throw new Error('disabled');
      },
    });
    const preview = await previewSendAmount(
      'btc',
      from,
      TB1Q_DEST,
      '0.0005',
      { devnet: true },
    );
    expect(preview).toMatchObject({
      ok: true,
      amountBaseUnits: '50000',
      feeBaseUnits: '1410',
      totalBaseUnits: '51410',
    });
  });

  it('previewSendAmount in devnet mode without a devnet adapter is unavailable', async () => {
    const preview = await previewSendAmount(
      'trx',
      'TUEZSdKsoDHQMeZwihtdoBiN46zxhGWYdH',
      'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c',
      '1',
      { devnet: true },
    );
    expect(preview).toMatchObject({
      ok: false,
      code: 'adapter-unavailable',
    });
  });

  it('broadcastSignedDevnet submits through the devnet adapter', async () => {
    registerDevnetAdapter({
      chain: 'eth',
      networkId: 'eip155:11155111',
      getBalance: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getTxInputs: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      broadcast: async () => ({
        txHash: '0xabc',
        explorerUrl: 'https://sepolia.etherscan.io/tx/0xabc',
      }),
    });
    const result = await broadcastSignedDevnet('eth', '0x02f801', {
      devnet: true,
    });
    expect(result).toEqual({
      status: 'submitted',
      txHash: '0xabc',
      explorerUrl: 'https://sepolia.etherscan.io/tx/0xabc',
    });
  });

  it('broadcastSignedDevnet refuses when devnet mode is off', async () => {
    await expect(
      broadcastSignedDevnet('eth', '0x02f801', { devnet: false }),
    ).rejects.toThrow('Devnet broadcast requires devnet mode.');
  });

  it('broadcastSignedDevnet refuses a non-devnet network id without calling broadcast', async () => {
    const broadcast = vi.fn(async () => ({
      txHash: '0xabc',
      explorerUrl: 'https://example.invalid/tx/0xabc',
    }));
    registerDevnetAdapter({
      chain: 'btc',
      networkId: 'bip122:000000000019d6689c085ae165831e93',
      getBalance: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getTxInputs: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      broadcast,
    });
    await expect(
      broadcastSignedDevnet('btc', '0200000001deadbeef', { devnet: true }),
    ).rejects.toThrow('not a devnet network');
    expect(broadcast).not.toHaveBeenCalled();
  });

  it('broadcastSignedDevnet refuses an extension devnet chain without calling broadcast (exception E1)', async () => {
    // 2026-12-08: devnet grew to 56 chains, but exception E1 covers
    // broadcast for the four originals only. A registered devnet
    // adapter on a new testnet (BSC testnet here) must still be
    // refused before its broadcast is ever called.
    const broadcast = vi.fn(async () => ({
      txHash: '0xabc',
      explorerUrl: 'https://testnet.bscscan.com/tx/0xabc',
    }));
    registerDevnetAdapter({
      chain: 'bsc',
      networkId: 'eip155:97',
      getBalance: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      getTxInputs: async () => ({
        status: 'unavailable',
        reason: 'stub',
      }),
      broadcast,
    });
    await expect(
      broadcastSignedDevnet('bsc', '0x02f801', { devnet: true }),
    ).rejects.toThrow('not one of the four devnet broadcast chains');
    expect(broadcast).not.toHaveBeenCalled();
  });

  it('broadcastSignedDevnet reports no adapter when none is registered', async () => {
    // P2.4: TON devnet is off by default; opt in to reach the
    // adapter check this test is about.
    vi.stubEnv('VITE_ENABLE_UNVERIFIED_PATHS', '1');
    try {
      await expect(
        broadcastSignedDevnet('ton', 'te6ccgEBAQEAAgAA', { devnet: true }),
      ).rejects.toThrow('Devnet adapter unavailable for ton.');
    } finally {
      vi.unstubAllEnvs();
    }
  });

  it('broadcastSignedDevnet blocks test provenance', async () => {
    const holder = globalThis as Record<string, unknown>;
    const previousStorage = holder.localStorage;
    const store = new Map<string, string>();
    const shim = {
      get length() {
        return store.size;
      },
      clear: () => {
        store.clear();
      },
      getItem: (key: string) => store.get(key) ?? null,
      key: (index: number) => [...store.keys()][index] ?? null,
      removeItem: (key: string) => {
        store.delete(key);
      },
      setItem: (key: string, value: string) => {
        store.set(key, value);
      },
    } as Storage;
    holder.localStorage = shim;
    try {
      const mnemonic = await createWallet();
      await createVault(
        mnemonic,
        'test-only-password',
        ['bawa-evm-bip44-v1'],
        '',
        TEST_PROVENANCE,
      );
      await expect(
        broadcastSignedDevnet('eth', '0x02f801', { devnet: true }),
      ).rejects.toThrow('Broadcast blocked: account has test provenance.');
    } finally {
      deleteVault();
      if (previousStorage === undefined) {
        delete holder.localStorage;
      } else {
        holder.localStorage = previousStorage;
      }
    }
  });
});

// --- Token sending (Lane 2) ------------------------------------------------

describe('buildErc20TransferData (Lane 2)', () => {
  it('encodes transfer(address,uint256) with the known vector', () => {
    expect(
      buildErc20TransferData(
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '1000000',
      ),
    ).toBe(
      '0xa9059cbb' +
        '00000000000000000000000027ef5cdbe01777d62438affeb695e33fc2335979' +
        '00000000000000000000000000000000000000000000000000000000000f4240',
    );
  });

  it('encodes a zero amount as a zero word', () => {
    expect(
      buildErc20TransferData(
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0',
      ),
    ).toBe(
      '0xa9059cbb' +
        '00000000000000000000000027ef5cdbe01777d62438affeb695e33fc2335979' +
        '0000000000000000000000000000000000000000000000000000000000000000',
    );
  });

  it('rejects a bad recipient and a bad amount', () => {
    expect(() => buildErc20TransferData('not-an-address', '1000')).toThrow(
      'Invalid ERC-20 transfer recipient.',
    );
    expect(() =>
      buildErc20TransferData(
        '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        '0.5',
      ),
    ).toThrow('Invalid ERC-20 transfer amount.');
  });
});

describe('signEvmTokenOffline (Lane 2)', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
  const usdc = DEFAULT_TOKENS.find(
    (token) => token.chain === 'eth' && token.symbol === 'USDC',
  )!;
  const usdtBsc = DEFAULT_TOKENS.find(
    (token) => token.chain === 'bsc' && token.symbol === 'USDT',
  )!;
  const usdcBase = DEFAULT_TOKENS.find(
    (token) => token.chain === 'base' && token.symbol === 'USDC',
  )!;

  it('signs a 25 USDC transfer on ETH; to is the contract, value is 0, calldata is the transfer call, chain id 1, gas 100000', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmTokenOffline(
      'eth',
      mnemonic,
      '',
      usdc.contract,
      TO,
      '25000000',
      '3',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(usdc.contract.toLowerCase());
    expect(parsed.value ?? 0n).toBe(0n);
    expect(parsed.data?.toLowerCase()).toBe(
      buildErc20TransferData(TO, '25000000').toLowerCase(),
    );
    expect(parsed.nonce).toBe(3);
    expect(parsed.chainId).toBe(1);
    expect(parsed.gas).toBe(100000n);
    // W-01: the token signer is type 2 too (max fee 20 Gwei, zero tip).
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(20000000000n);
    expect(parsed.maxPriorityFeePerGas ?? 0n).toBe(0n); // viem parses a zero tip as undefined
    // The in-module verifier accepts the signed tx against its intent.
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
      }),
    ).resolves.toEqual({ ok: true });
    // And it rejects the same tx against the BSC chain id and a wrong amount.
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 56,
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed token transaction chain id does not match the signing intent.',
    });
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: TO,
        amountBaseUnits: '25000001',
        nonce: '3',
        chainId: 1,
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed token transaction calldata does not match the signing intent.',
    });
    // R44 (Lane D2): the verifier asserts the fee fields when the
    // intent carries them, like verifyEthSignedTx — the signed tx
    // carries max fee 20 Gwei, zero tip.
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
        maxFeePerGasWei: '21000000000',
        maxPriorityFeePerGasWei: '0',
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed token transaction fee does not match the signing intent.',
    });
    // And it accepts the same tx when the intent carries the signed
    // fee fields.
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdc.contract,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
        maxFeePerGasWei: '20000000000',
        maxPriorityFeePerGasWei: '0',
      }),
    ).resolves.toEqual({ ok: true });
  });

  it('signs a BSC USDT transfer (18 decimals); chain id 56, sender is the BSC address', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmTokenOffline(
      'bsc',
      mnemonic,
      '',
      usdtBsc.contract,
      TO,
      '1000000000000000000',
      '0',
      '5000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(addresses.bsc);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.chainId).toBe(56);
    expect(parsed.to?.toLowerCase()).toBe(usdtBsc.contract.toLowerCase());
    expect(parsed.value ?? 0n).toBe(0n);
    expect(parsed.gas).toBe(100000n);
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: usdtBsc.contract,
        to: TO,
        amountBaseUnits: '1000000000000000000',
        nonce: '0',
        chainId: 56,
      }),
    ).resolves.toEqual({ ok: true });
  });

  // Lane B (token-verify, 2026-11-24): a `ronin:` recipient is valid
  // input here too — before this fix the ERC-20 calldata build
  // rejected it ("Invalid ERC-20 transfer recipient or amount.")
  // after the user approved. The contract is any well-formed 0x
  // address: offline signing format-checks it, it never touches a
  // chain. The wire calldata names the 0x recipient.
  it('signs a Ronin token transfer to a ronin: recipient; chain id 2020', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const contract = '0x0b7007c13325c48911f73a2dad5fa154cc964a4c';
    const signed = await signEvmTokenOffline(
      'ronin',
      mnemonic,
      '',
      contract,
      addresses.ronin,
      '1000000',
      '0',
      '20000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(addresses.ronin);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.chainId).toBe(2020);
    expect(parsed.to?.toLowerCase()).toBe(contract.toLowerCase());
    expect(parsed.value ?? 0n).toBe(0n);
    expect(parsed.data?.toLowerCase()).toBe(
      buildErc20TransferData(
        '0x' + addresses.ronin.slice('ronin:'.length),
        '1000000',
      ).toLowerCase(),
    );
    // The verifier compares against the recovered 0x sender, so the
    // intent names the 0x form (same as the native Ronin test).
    const from0x = '0x' + signed.from.slice('ronin:'.length);
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: from0x,
        contract,
        to: '0x' + addresses.ronin.slice('ronin:'.length),
        amountBaseUnits: '1000000',
        nonce: '0',
        chainId: 2020,
      }),
    ).resolves.toEqual({ ok: true });
  });

  it('signs a Base USDC transfer; chain id 8453', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmTokenOffline(
      'base',
      mnemonic,
      '',
      usdcBase.contract,
      TO,
      '1000000',
      '0',
      '1000000000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.chainId).toBe(8453);
    expect(parsed.to?.toLowerCase()).toBe(usdcBase.contract.toLowerCase());
  });

  it('signs on every EVM chain with that chain\u2019s id', async () => {
    const mnemonic = await createWallet();
    for (const chain of EVM_TOKEN_CHAINS) {
      const chainId = chainConfig(chain).evmChainId;
      if (chainId === null) throw new Error(`No chain id for ${chain}.`);
      const signed = await signEvmTokenOffline(
        chain,
        mnemonic,
        '',
        usdc.contract,
        TO,
        '1000000',
        '0',
        '1000000000',
      );
      expect(signed.ok).toBe(true);
      if (!signed.ok) continue;
      const parsed = parseTransaction(signed.signedTxHex);
      expect(parsed.chainId).toBe(chainId);
      expect(parsed.to?.toLowerCase()).toBe(usdc.contract.toLowerCase());
      expect(parsed.gas).toBe(100000n);
    }
  }, 60000);

  it('signs on Sepolia in devnet mode (chain id 11155111)', async () => {
    const mnemonic = await createWallet();
    const devnet = await deriveDevnetAddressesAt(mnemonic, '', 0, 0);
    const signed = await signEvmTokenOffline(
      'eth',
      mnemonic,
      '',
      usdc.contract,
      TO,
      '1000000',
      '0',
      '1000000000',
      { devnet: true },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(devnet.eth);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.chainId).toBe(11155111);
  });

  it('rejects an invalid mnemonic', async () => {
    expect(
      await signEvmTokenOffline(
        'eth',
        'abandon abandon',
        '',
        usdc.contract,
        TO,
        '1000',
        '0',
        '1',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-mnemonic',
      reason: 'Invalid mnemonic.',
    });
  });

  it('refuses a non-EVM chain', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmTokenOffline(
        'sol',
        mnemonic,
        '',
        usdc.contract,
        TO,
        '1000',
        '0',
        '1',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Solana is not an EVM chain.',
    });
  });

  it('refuses BSC in devnet mode (no BSC test network)', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmTokenOffline(
        'bsc',
        mnemonic,
        '',
        usdtBsc.contract,
        TO,
        '1000',
        '0',
        '1',
        { devnet: true },
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'BNB Smart Chain has no devnet network in this wallet.',
    });
  });
});

describe('signEvmCalldataOffline (swap-execution lane)', () => {
  const ROUTER = '0x6a000f20005980200259b80c5102003040001068';
  const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
  const DATA = '0x876a02f60000000000000000000000000000000000000000000000000000000000000000';

  it('signs a Velora-shaped swap offline; router, value, calldata, gas and chain id all round-trip', async () => {
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmCalldataOffline(
      'eth',
      mnemonic,
      '',
      ROUTER,
      '100000000000000000',
      DATA,
      '0',
      '215013',
      '100579361',
      { recipient: RECIPIENT },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(addresses.eth);
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(ROUTER.toLowerCase());
    expect(parsed.value).toBe(100000000000000000n);
    expect(parsed.data).toBe(DATA.toLowerCase());
    expect(parsed.nonce).toBe(0);
    expect(parsed.chainId).toBe(1);
    expect(parsed.gas).toBe(215013n);
    // W-01: the swap signer is type 2 too (max fee from the quote,
    // zero tip — no priority fee was supplied).
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(100579361n);
    expect(parsed.maxPriorityFeePerGas ?? 0n).toBe(0n); // viem parses a zero tip as undefined
  });

  it('returns a transaction that passes post-sign verification against the reviewed call (C-M01)', async () => {
    // C-M01: the approval + swap paths used to go sign -> broadcast
    // with no verifyEvmCallSignedTx between. The signer now verifies
    // in-signer; the returned transaction must pass the same check
    // against the reviewed call, and the check must refuse a wrong
    // router — the failure it exists to catch.
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmCalldataOffline(
      'eth',
      mnemonic,
      '',
      ROUTER,
      '100000000000000000',
      DATA,
      '0',
      '215013',
      '100579361',
      { recipient: RECIPIENT },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
      from: addresses.eth,
      to: ROUTER,
      valueBaseUnits: '100000000000000000',
      data: DATA,
      nonce: '0',
      chainId: 1,
      gasLimitBaseUnits: '215013',
    });
    expect(verified).toEqual({ ok: true });
    const wrongRouter = await verifyEvmCallSignedTx(signed.signedTxHex, {
      from: addresses.eth,
      to: RECIPIENT,
      valueBaseUnits: '100000000000000000',
      data: DATA,
      nonce: '0',
      chainId: 1,
      gasLimitBaseUnits: '215013',
    });
    expect(wrongRouter).toEqual({
      ok: false,
      reason: 'Signed contract-call destination does not match the signing intent.',
    });
  });

  it('verifies a Ronin contract call against the raw ronin: sender (R2)', async () => {
    // R2 (Lane B): the production callers (swap.tsx refuel deposit,
    // ERC-20 approval, swap execution) pass the derived `from` RAW
    // (ronin:0x…), while viem recovers a plain 0x sender — without
    // DA-012 normalisation every Ronin contract call failed
    // post-sign verification.
    const mnemonic = await createWallet();
    const addresses = await deriveAddresses(mnemonic, '');
    const signed = await signEvmCalldataOffline(
      'ronin',
      mnemonic,
      '',
      ROUTER,
      '0',
      DATA,
      '0',
      '215013',
      '100579361',
      { recipient: RECIPIENT },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(addresses.ronin);
    expect(signed.from.startsWith('ronin:')).toBe(true);
    expect(parseTransaction(signed.signedTxHex).chainId).toBe(2020);
    const verified = await verifyEvmCallSignedTx(signed.signedTxHex, {
      from: signed.from,
      to: ROUTER,
      valueBaseUnits: '0',
      data: DATA,
      nonce: '0',
      chainId: 2020,
      gasLimitBaseUnits: '215013',
    });
    expect(verified).toEqual({ ok: true });
  });

  it('signs a zero-value token swap on Base (chain id 8453)', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmCalldataOffline(
      'base',
      mnemonic,
      '',
      ROUTER,
      '0',
      DATA,
      '3',
      '300000',
      '50000000',
      { recipient: RECIPIENT },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.chainId).toBe(8453);
    // viem parseTransaction leaves `value` undefined for a zero-value
    // legacy tx (same as the token-signer test); it is 0 either way.
    expect(parsed.value ?? 0n).toBe(0n);
    expect(parsed.nonce).toBe(3);
  });

  it('accepts a review-time intent whose recipient is the same checksummed address (Lane 2 fix, 2026-11-30)', async () => {
    // Browser verification found the approve + swap flows both failed
    // with 'Transaction does not match the approved intent': the UI
    // passes a checksummed recipient in the intent and in options,
    // and signEvmCalldataOffline lowercased only the transaction side
    // before comparing. The same address in different cases must match.
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      ROUTER,
      '100000000000000000',
      '0',
      RECIPIENT,
    );
    const signed = await signEvmCalldataOffline(
      'eth',
      mnemonic,
      '',
      ROUTER,
      '100000000000000000',
      DATA,
      '0',
      '215013',
      '100579361',
      { recipient: RECIPIENT, intent },
    );
    expect(signed.ok).toBe(true);
  });

  it('refuses a review-time intent for a different recipient', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      ROUTER,
      '100000000000000000',
      '',
      '0x0000000000000000000000000000000000000001',
    );
    const result = await signEvmCalldataOffline(
      'eth',
      mnemonic,
      '',
      ROUTER,
      '100000000000000000',
      DATA,
      '0',
      '215013',
      '100579361',
      { recipient: RECIPIENT, intent },
    );
    expect(result).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
  });

  it('refuses a non-EVM chain, bad calldata and a gas limit outside the band', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmCalldataOffline(
        'sol',
        mnemonic,
        '',
        ROUTER,
        '1000',
        DATA,
        '0',
        '215013',
        '1',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Solana is not an EVM chain.',
    });
    expect(
      await signEvmCalldataOffline(
        'eth',
        mnemonic,
        '',
        ROUTER,
        '1000',
        '0xzz',
        '0',
        '215013',
        '1',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'Value, nonce, gas limit and gas price must be unsigned decimal integer strings, the target must be an EVM address, and the calldata must be 0x hex.',
    });
    expect(
      await signEvmCalldataOffline(
        'eth',
        mnemonic,
        '',
        ROUTER,
        '1000',
        DATA,
        '0',
        '20000',
        '1',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit is outside the sane band for a swap transaction.',
    });
  });
});

describe('signTrc20Offline (Lane 2)', () => {
  const USDT = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
  const dest = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';

  it('signs offline; the trigger call carries transfer(recipient, amount), the txid and signature recovery verify', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const signed = await signTrc20Offline(mnemonic, '', USDT, dest, '1000000', {
      timestamp: Date.now(),
      number: 1,
      txTrieRoot: '00'.repeat(32),
      parentHash: '00'.repeat(32),
      witnessAddress: from,
    });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const json = JSON.parse(signed.signedTxJson) as {
      raw_data: {
        contract: {
          type: string;
          parameter: {
            value: {
              contract_address: string;
              owner_address: string;
              data: string;
            };
          };
        }[];
        fee_limit: number;
      };
      raw_data_hex: string;
      signature: string[];
    };
    const contract = json.raw_data.contract[0] as {
      type: string;
      parameter: {
        value: {
          contract_address: string;
          owner_address: string;
          data: string;
        };
      };
    };
    expect(contract.type).toBe('TriggerSmartContract');
    const param = contract.parameter.value;
    expect(param.contract_address).toBe(
      bytesToHex(tronAddressToBytes(USDT)).slice(2),
    );
    expect(param.owner_address).toBe(
      bytesToHex(tronAddressToBytes(from)).slice(2),
    );
    // data = transfer selector + 32-byte recipient + 32-byte amount.
    expect(param.data.startsWith('a9059cbb')).toBe(true);
    // Wallet Core encodes the full 21-byte TRON address (0x41
    // prefix) in the 32-byte word — 11 zero bytes + 21 address bytes.
    expect(param.data.slice(8, 72)).toBe(
      '0000000000000000000000' +
        bytesToHex(tronAddressToBytes(dest)).slice(2),
    );
    expect(param.data.slice(72)).toBe(
      '00000000000000000000000000000000000000000000000000000000000f4240',
    );
    expect(json.raw_data.fee_limit).toBe(100000000);
    const txid = createHash('sha256')
      .update(Buffer.from(json.raw_data_hex, 'hex'))
      .digest('hex');
    expect(txid).toBe(signed.txId);
    const sigHex = json.signature[0] as string;
    expect(sigHex).toBeDefined();
    const sig = Buffer.from(sigHex, 'hex');
    expect(sig.length).toBe(65);
    const lastByte = sig[64] as number;
    const yParity = lastByte >= 27 ? lastByte - 27 : lastByte;
    const recovered = await recoverAddress({
      hash: ('0x' + txid) as `0x${string}`,
      signature: {
        r: ('0x' + sig.subarray(0, 32).toString('hex')) as `0x${string}`,
        s: ('0x' + sig.subarray(32, 64).toString('hex')) as `0x${string}`,
        yParity,
      },
    });
    expect('41' + recovered.slice(2).toLowerCase()).toBe(
      bytesToHex(tronAddressToBytes(from)).slice(2),
    );
  });

  it('asserts the review-time intent before signing (C-M02)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const header = {
      timestamp: Date.now(),
      number: 1,
      txTrieRoot: '00'.repeat(32),
      parentHash: '00'.repeat(32),
      witnessAddress: from,
    };
    // The review intent carries `to` = the TRC-20 contract and
    // `recipient` = the payee (send.tsx buildReviewIntent).
    const intent = createTransactionIntent('trx', USDT, '1000000', '', dest);
    const signed = await signTrc20Offline(mnemonic, '', USDT, dest, '1000000', header, {
      intent,
    });
    expect(signed.ok).toBe(true);
    const wrongRecipient = createTransactionIntent(
      'trx',
      USDT,
      '1000000',
      '',
      'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9d',
    );
    expect(
      await signTrc20Offline(mnemonic, '', USDT, dest, '1000000', header, {
        intent: wrongRecipient,
      }),
    ).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
    const wrongContract = createTransactionIntent(
      'trx',
      'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6u',
      '1000000',
      '',
      dest,
    );
    expect(
      await signTrc20Offline(mnemonic, '', USDT, dest, '1000000', header, {
        intent: wrongContract,
      }),
    ).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
  });

  it('signs from the devnet address in devnet mode', async () => {
    const mnemonic = await createWallet();
    const devnet = await deriveDevnetAddressesAt(mnemonic, '', 0, 0);
    const signed = await signTrc20Offline(
      mnemonic,
      '',
      USDT,
      dest,
      '1000000',
      {
        timestamp: Date.now(),
        number: 1,
        txTrieRoot: '00'.repeat(32),
        parentHash: '00'.repeat(32),
        witnessAddress: devnet.trx,
      },
      { devnet: true },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(devnet.trx);
  });
});

describe('TRX post-sign verification (1A-F32)', () => {
  const USDT = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
  const DEST = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
  const HEADER = (from: string) => ({
    timestamp: Date.now(),
    number: 1,
    txTrieRoot: '00'.repeat(32),
    parentHash: '00'.repeat(32),
    witnessAddress: from,
  });

  it('verifyTrxSignedTx accepts a signed transfer and refuses a tampered amount or recipient', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const signed = await signTrxOffline(mnemonic, '', DEST, '1000000', HEADER(from));
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(
      verifyTrxSignedTx(signed.signedTxJson, {
        from,
        to: DEST,
        amountBaseUnits: '1000000',
        txId: signed.txId,
      }),
    ).toEqual({ ok: true });
    // A tampered amount in the signed JSON fails verification.
    const tamperedAmount = JSON.parse(signed.signedTxJson) as {
      raw_data: { contract: { parameter: { value: { amount: number } } }[] };
    };
    const trxAmountContract = tamperedAmount.raw_data.contract[0] as {
      parameter: { value: { amount: number } };
    };
    trxAmountContract.parameter.value.amount = 2000000;
    expect(
      verifyTrxSignedTx(JSON.stringify(tamperedAmount), {
        from,
        to: DEST,
        amountBaseUnits: '1000000',
        txId: signed.txId,
      }),
    ).toEqual({
      ok: false,
      reason: 'Signed TRX transaction amount does not match the signing intent.',
    });
    // A tampered recipient fails verification too.
    const tamperedTo = JSON.parse(signed.signedTxJson) as {
      raw_data: { contract: { parameter: { value: { to_address: string } } }[] };
    };
    const trxToContract = tamperedTo.raw_data.contract[0] as {
      parameter: { value: { to_address: string } };
    };
    trxToContract.parameter.value.to_address =
      '0000000000000000000000000000000000000000';
    expect(
      verifyTrxSignedTx(JSON.stringify(tamperedTo), {
        from,
        to: DEST,
        amountBaseUnits: '1000000',
        txId: signed.txId,
      }),
    ).toEqual({
      ok: false,
      reason: 'Signed TRX transaction destination does not match the signing intent.',
    });
    // A wrong transaction id fails verification.
    expect(
      verifyTrxSignedTx(signed.signedTxJson, {
        from,
        to: DEST,
        amountBaseUnits: '1000000',
        txId: '00'.repeat(32),
      }),
    ).toEqual({
      ok: false,
      reason: 'Signed TRX transaction id does not match its contents.',
    });
    // Malformed JSON fails closed.
    expect(
      verifyTrxSignedTx('not json', {
        from,
        to: DEST,
        amountBaseUnits: '1000000',
        txId: signed.txId,
      }),
    ).toEqual({
      ok: false,
      reason: 'Signed TRX transaction failed post-sign verification.',
    });
  });

  it('verifyTrc20SignedTx accepts a signed transfer and refuses a tampered amount, recipient or contract', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const signed = await signTrc20Offline(mnemonic, '', USDT, DEST, '1000000', HEADER(from));
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const intent = {
      from,
      to: DEST,
      amountBaseUnits: '1000000',
      tokenContract: USDT,
      txId: signed.txId,
    };
    expect(verifyTrc20SignedTx(signed.signedTxJson, intent)).toEqual({
      ok: true,
    });
    // A tampered amount word in the transfer calldata fails.
    const tamperedAmount = JSON.parse(signed.signedTxJson) as {
      raw_data: { contract: { parameter: { value: { data: string } } }[] };
    };
    const trc20AmountContract = tamperedAmount.raw_data.contract[0] as {
      parameter: { value: { data: string } };
    };
    const data = trc20AmountContract.parameter.value.data;
    trc20AmountContract.parameter.value.data =
      data.slice(0, 72) + '0'.repeat(64 - '1e8480'.length) + '1e8480';
    expect(verifyTrc20SignedTx(JSON.stringify(tamperedAmount), intent)).toEqual({
      ok: false,
      reason: 'Signed TRC-20 transaction amount does not match the signing intent.',
    });
    // A tampered recipient word fails.
    const tamperedTo = JSON.parse(signed.signedTxJson) as {
      raw_data: { contract: { parameter: { value: { data: string } } }[] };
    };
    const trc20ToContract = tamperedTo.raw_data.contract[0] as {
      parameter: { value: { data: string } };
    };
    const data2 = trc20ToContract.parameter.value.data;
    trc20ToContract.parameter.value.data =
      data2.slice(0, 8) + '00'.repeat(32) + data2.slice(72);
    expect(verifyTrc20SignedTx(JSON.stringify(tamperedTo), intent)).toEqual({
      ok: false,
      reason: 'Signed TRC-20 transaction destination does not match the signing intent.',
    });
    // A different token contract fails. The substitute must be a
    // checksum-valid TRON address (DEST, the recipient): tronAddressToBytes
    // validates the Base58Check checksum (Lane C L1), so a one-character
    // tamper throws first and the generic post-sign reason is returned
    // instead of the specific token-contract mismatch below.
    expect(
      verifyTrc20SignedTx(signed.signedTxJson, {
        ...intent,
        tokenContract: DEST,
      }),
    ).toEqual({
      ok: false,
      reason: 'Signed TRC-20 transaction token contract does not match the signing intent.',
    });
  });
});

describe('Solana signing with the minimal wire module (Lane C)', () => {
  // The fix for Lane 2's refusal: Wallet Core 4.9.3's Solana signer
  // returns an `encoded` transaction that does not parse as a Solana
  // wire transaction. These tests prove the replacement path — a legacy
  // transaction built by the minimal ./solana-tx module from the derived
  // ed25519 keypair — by parsing the produced transaction back with
  // web3.js Transaction.from and verifying its signatures, the exact
  // step the old signer failed. @solana/web3.js is the reference
  // implementation here, not a runtime dependency (Lane C).
  // A real recent blockhash (PublicNode, 2026-11-24); signing does not
  // check freshness, only that it is 32 bytes base58.
  const BLOCKHASH = 'FyuXxRoUgru9MrwnmRkfFzZiyZ5WR4JePH98mcqPpgHM';
  const FROM = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';

  function solStubAdapter(): ChainAdapter {
    return {
      chain: 'sol',
      networkId: 'solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain: 'sol',
          address: 'stub',
          networkId: 'solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp',
          valueBaseUnits: '1000000000',
          decimals: 9,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'ok',
        data: {
          chain: 'sol',
          networkId: 'solana:5eykt4UsFv8P8NJdTREpY1vzqKqZKvdp',
          feeBaseUnits: '5000',
          unit: 'lamports',
          note: 'stub fee',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getTxInputs: async () => ({
        status: 'ok',
        data: { kind: 'blockhash', blockhash: BLOCKHASH },
        source: 'stub',
        fetchedAt: 0,
      }),
      broadcast: async (): Promise<never> => {
        throw new Error('disabled');
      },
    };
  }

  beforeAll(() => {
    registerAdapter(solStubAdapter());
  });

  it('signs a native SOL transfer that parses as a valid wire transaction', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const from = (await deriveAddresses(mnemonic, '')).sol;
    const signed = await signSolOffline(mnemonic, '', recipient, '1000000', BLOCKHASH);
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    // The exact failure the old signer had: parse the wire bytes back.
    const parsed = Transaction.from(
      Buffer.from(signed.signedTxBase64, 'base64'),
    );
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.feePayer?.toBase58()).toBe(from);
    expect(parsed.recentBlockhash).toBe(BLOCKHASH);
    expect(parsed.instructions).toHaveLength(1);
    const instruction = parsed.instructions[0]!;
    expect(instruction.programId.toBase58()).toBe(
      SystemProgram.programId.toBase58(),
    );
    const decoded = SystemInstruction.decodeTransfer(instruction);
    expect(decoded.fromPubkey.toBase58()).toBe(from);
    expect(decoded.toPubkey.toBase58()).toBe(recipient);
    expect(BigInt(decoded.lamports)).toBe(1000000n);
    expect(parsed.signature).not.toBeNull();
    expect(decodeBase58(signed.signature)).toEqual(
      Uint8Array.from(parsed.signature!),
    );
  });

  it('refuses invalid SOL signing inputs', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    await expect(
      signSolOffline(mnemonic, '', recipient, '1000', 'not-a-blockhash'),
    ).resolves.toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'Amount must be a positive lamport integer and the blockhash must be a recent Solana blockhash.',
    });
    await expect(
      signSolOffline(mnemonic, '', recipient, '0', BLOCKHASH),
    ).resolves.toMatchObject({ ok: false, code: 'invalid-input' });
    await expect(
      signSolOffline(mnemonic, '', 'not-an-address!!', '1000', BLOCKHASH),
    ).resolves.toMatchObject({ ok: false, code: 'invalid-input' });
    await expect(
      signSolOffline(mnemonic, '', recipient, '1000', BLOCKHASH, {
        devnet: true,
      }),
    ).resolves.toMatchObject({ ok: false, code: 'invalid-input' });
    await expect(
      signSolOffline('abandon abandon', '', recipient, '1000', BLOCKHASH),
    ).resolves.toEqual({
      ok: false,
      code: 'invalid-mnemonic',
      reason: 'Invalid mnemonic.',
    });
  });

  it('signs an SPL transfer that parses, with TransferChecked decoded', async () => {
    const usdcSol = DEFAULT_TOKENS.find(
      (token) => token.chain === 'sol' && token.symbol === 'USDC',
    )!;
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const from = (await deriveAddresses(mnemonic, '')).sol;
    const signed = await signSplOffline(
      mnemonic,
      '',
      usdcSol.contract,
      recipient,
      '25000000',
      usdcSol.decimals,
      BLOCKHASH,
      true,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.createdRecipientAta).toBe(false);
    const parsed = Transaction.from(
      Buffer.from(signed.signedTxBase64, 'base64'),
    );
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.instructions).toHaveLength(1);
    const instruction = parsed.instructions[0]!;
    expect(instruction.programId.toBase58()).toBe(
      TOKEN_PROGRAM_ID.toBase58(),
    );
    const decoded = decodeTransferCheckedInstruction(instruction);
    expect(decoded.data.amount).toBe(25000000n);
    expect(decoded.data.decimals).toBe(usdcSol.decimals);
    expect(decoded.keys.mint.pubkey.toBase58()).toBe(usdcSol.contract);
    expect(decoded.keys.source.pubkey.toBase58()).toBe(
      deriveAssociatedTokenAddress(from, usdcSol.contract),
    );
    expect(decoded.keys.destination.pubkey.toBase58()).toBe(
      deriveAssociatedTokenAddress(recipient, usdcSol.contract),
    );
    expect(decoded.keys.owner.pubkey.toBase58()).toBe(from);
  });

  it('creates the recipient token account first when it does not exist', async () => {
    const usdcSol = DEFAULT_TOKENS.find(
      (token) => token.chain === 'sol' && token.symbol === 'USDC',
    )!;
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const from = (await deriveAddresses(mnemonic, '')).sol;
    const signed = await signSplOffline(
      mnemonic,
      '',
      usdcSol.contract,
      recipient,
      '25000000',
      usdcSol.decimals,
      BLOCKHASH,
      false,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.createdRecipientAta).toBe(true);
    const parsed = Transaction.from(
      Buffer.from(signed.signedTxBase64, 'base64'),
    );
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.instructions).toHaveLength(2);
    const createAta = parsed.instructions[0]!;
    expect(createAta.programId.toBase58()).toBe(
      ASSOCIATED_TOKEN_PROGRAM_ID.toBase58(),
    );
    expect(createAta.data.length).toBe(0);
    expect(createAta.keys[1]?.pubkey.toBase58()).toBe(
      deriveAssociatedTokenAddress(recipient, usdcSol.contract),
    );
    const transfer = parsed.instructions[1]!;
    expect(transfer.programId.toBase58()).toBe(TOKEN_PROGRAM_ID.toBase58());
    expect(
      decodeTransferCheckedInstruction(transfer).data.amount,
    ).toBe(25000000n);
    expect(from).not.toBe(recipient);
  });

  it('refuses invalid SPL signing inputs', async () => {
    const usdcSol = DEFAULT_TOKENS.find(
      (token) => token.chain === 'sol' && token.symbol === 'USDC',
    )!;
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    await expect(
      signSplOffline(
        mnemonic,
        '',
        usdcSol.contract,
        recipient,
        '25000000',
        256,
        BLOCKHASH,
        true,
      ),
    ).resolves.toMatchObject({ ok: false, code: 'invalid-input' });
    await expect(
      signSplOffline(
        mnemonic,
        '',
        'not-a-mint!!',
        recipient,
        '25000000',
        usdcSol.decimals,
        BLOCKHASH,
        true,
      ),
    ).resolves.toMatchObject({ ok: false, code: 'invalid-input' });
  });

  it('previews a native SOL send at the 5,000-lamport base fee', async () => {
    await expect(previewSendAmount('sol', FROM, FROM, '0.001')).resolves.toEqual({
      ok: true,
      amountBaseUnits: '1000000',
      feeBaseUnits: '5000',
      totalBaseUnits: '1005000',
      // The stub adapter's note, not the real adapter's: the preview
      // quotes the stub's fee. The value asserted is the 5,000 fee.
      feeNote: 'stub fee',
    });
  });

  it('previews an SPL send with zero rent when the recipient token account exists', async () => {
    const usdcSol = DEFAULT_TOKENS.find(
      (token) => token.chain === 'sol' && token.symbol === 'USDC',
    )!;
    await expect(
      previewTokenSendAmount('sol', usdcSol, FROM, FROM, '25', '100000000', undefined, {
        fetchSolanaAccountExists: async () => true,
      }),
    ).resolves.toEqual({
      ok: true,
      token: usdcSol,
      amountBaseUnits: '25000000',
      feeBaseUnits: '5000',
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      feeNote:
        'Base fee of 5,000 lamports for one signature; the recipient already has a token account for this token.',
    });
  });

  it('previews an SPL send with the live rent when the recipient token account is missing', async () => {
    const usdcSol = DEFAULT_TOKENS.find(
      (token) => token.chain === 'sol' && token.symbol === 'USDC',
    )!;
    await expect(
      previewTokenSendAmount('sol', usdcSol, FROM, FROM, '25', '100000000', undefined, {
        fetchSolanaAccountExists: async () => false,
        fetchSolanaRentExemption: async () => 1488440,
      }),
    ).resolves.toEqual({
      ok: true,
      token: usdcSol,
      amountBaseUnits: '25000000',
      feeBaseUnits: '5000',
      rentBaseUnits: '1488440',
      attachedBaseUnits: '0',
      feeNote:
        'Base fee of 5,000 lamports for one signature, plus 1488440 lamports to create the recipient token account (rent-exempt minimum).',
    });
  });

  it('simulates native and SPL sends on a live blockhash', async () => {
    const usdcSol = DEFAULT_TOKENS.find(
      (token) => token.chain === 'sol' && token.symbol === 'USDC',
    )!;
    await expect(simulateSend('sol', FROM, FROM, '0.001')).resolves.toMatchObject({
      ok: true,
      feeBaseUnits: '5000',
    });
    await expect(
      simulateTokenSend('sol', usdcSol, FROM, FROM, '25', undefined, {
        fetchTokenBalance: async () => ({
          status: 'ok' as const,
          data: {
            chain: 'sol' as const,
            address: FROM,
            networkId: 'test',
            valueBaseUnits: '100000000',
            decimals: 6,
            source: 'stub',
            fetchedAt: 0,
          },
          source: 'stub',
          fetchedAt: 0,
        }),
        fetchSolanaAccountExists: async () => true,
      }),
    ).resolves.toMatchObject({
      ok: true,
      feeBaseUnits: '5000',
      rentBaseUnits: '0',
    });
  });
});

describe('Solana wire format byte-identity (Lane C)', () => {
  // The contract for ./solana-tx: its serialised bytes must be identical
  // to @solana/web3.js for the same inputs. A fixed test-only seed (never
  // a real wallet) drives both constructions, so any drift in message
  // compilation, account ordering or signing fails here.
  const SEED = new Uint8Array([
    1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20,
    21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32,
  ]);
  const BLOCKHASH = 'FyuXxRoUgru9MrwnmRkfFzZiyZ5WR4JePH98mcqPpgHM';
  const USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';

  function toBase64(bytes: Uint8Array): string {
    return Buffer.from(bytes).toString('base64');
  }

  it('derives the same public key as Keypair.fromSeed', () => {
    const keypair = Keypair.fromSeed(SEED);
    expect(solKeypairPublicKey(SEED).toBase58()).toBe(
      keypair.publicKey.toBase58(),
    );
  });

  it('serialises a native transfer identically to web3.js', () => {
    const keypair = Keypair.fromSeed(SEED);
    const from = keypair.publicKey.toBase58();
    const recipient = Keypair.fromSeed(
      new Uint8Array(32).fill(9),
    ).publicKey.toBase58();
    const mine = new SolTransaction({
      feePayer: new SolPublicKey(from),
      recentBlockhash: BLOCKHASH,
    });
    mine.add(
      solSystemTransferInstruction(
        new SolPublicKey(from),
        new SolPublicKey(recipient),
        1000000n,
      ),
    );
    mine.sign(SEED);
    const reference = new Transaction({
      feePayer: new PublicKey(from),
      recentBlockhash: BLOCKHASH,
    });
    reference.add(
      SystemProgram.transfer({
        fromPubkey: new PublicKey(from),
        toPubkey: new PublicKey(recipient),
        lamports: 1000000n,
      }),
    );
    reference.sign(keypair);
    expect(toBase64(mine.serialize())).toBe(
      toBase64(reference.serialize()),
    );
    const parsed = SolTransaction.from(mine.serialize());
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.feePayer.toBase58()).toBe(from);
    expect(parsed.recentBlockhash).toBe(BLOCKHASH);
    expect(parsed.signature).not.toBeNull();
    expect(parsed.instructions).toHaveLength(1);
    expect(parsed.instructions[0]!.programId.toBase58()).toBe(
      SOL_SYSTEM_PROGRAM_ID.toBase58(),
    );
  });

  it('serialises an SPL TransferChecked identically to web3.js', () => {
    const keypair = Keypair.fromSeed(SEED);
    const from = keypair.publicKey.toBase58();
    const recipient = Keypair.fromSeed(
      new Uint8Array(32).fill(9),
    ).publicKey.toBase58();
    const senderAta = deriveAssociatedTokenAddress(from, USDC_MINT)!;
    const recipientAta = deriveAssociatedTokenAddress(recipient, USDC_MINT)!;
    const data = new Uint8Array(10);
    const view = new DataView(data.buffer);
    view.setUint8(0, 12);
    view.setBigUint64(1, 25000000n, true);
    view.setUint8(9, 6);
    const mine = new SolTransaction({
      feePayer: new SolPublicKey(from),
      recentBlockhash: BLOCKHASH,
    });
    mine.add({
      keys: [
        { pubkey: new SolPublicKey(senderAta), isSigner: false, isWritable: true },
        { pubkey: new SolPublicKey(USDC_MINT), isSigner: false, isWritable: false },
        { pubkey: new SolPublicKey(recipientAta), isSigner: false, isWritable: true },
        { pubkey: new SolPublicKey(from), isSigner: true, isWritable: false },
      ],
      programId: SOL_TOKEN_PROGRAM_ID,
      data,
    });
    mine.sign(SEED);
    const reference = new Transaction({
      feePayer: new PublicKey(from),
      recentBlockhash: BLOCKHASH,
    });
    reference.add(
      createTransferCheckedInstruction(
        new PublicKey(senderAta),
        new PublicKey(USDC_MINT),
        new PublicKey(recipientAta),
        new PublicKey(from),
        25000000n,
        6,
      ),
    );
    reference.sign(keypair);
    expect(toBase64(mine.serialize())).toBe(
      toBase64(reference.serialize()),
    );
    const parsed = SolTransaction.from(mine.serialize());
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.instructions).toHaveLength(1);
  });

  it('serialises an SPL transfer with ATA creation identically to web3.js', () => {
    const keypair = Keypair.fromSeed(SEED);
    const from = keypair.publicKey.toBase58();
    const recipient = Keypair.fromSeed(
      new Uint8Array(32).fill(9),
    ).publicKey.toBase58();
    const senderAta = deriveAssociatedTokenAddress(from, USDC_MINT)!;
    const recipientAta = deriveAssociatedTokenAddress(recipient, USDC_MINT)!;
    const data = new Uint8Array(10);
    const view = new DataView(data.buffer);
    view.setUint8(0, 12);
    view.setBigUint64(1, 25000000n, true);
    view.setUint8(9, 6);
    const mine = new SolTransaction({
      feePayer: new SolPublicKey(from),
      recentBlockhash: BLOCKHASH,
    });
    mine.add({
      keys: [
        { pubkey: new SolPublicKey(from), isSigner: true, isWritable: true },
        { pubkey: new SolPublicKey(recipientAta), isSigner: false, isWritable: true },
        { pubkey: new SolPublicKey(recipient), isSigner: false, isWritable: false },
        { pubkey: new SolPublicKey(USDC_MINT), isSigner: false, isWritable: false },
        { pubkey: SOL_SYSTEM_PROGRAM_ID, isSigner: false, isWritable: false },
        { pubkey: SOL_TOKEN_PROGRAM_ID, isSigner: false, isWritable: false },
      ],
      programId: SOL_ASSOCIATED_TOKEN_PROGRAM_ID,
      data: new Uint8Array(0),
    });
    mine.add({
      keys: [
        { pubkey: new SolPublicKey(senderAta), isSigner: false, isWritable: true },
        { pubkey: new SolPublicKey(USDC_MINT), isSigner: false, isWritable: false },
        { pubkey: new SolPublicKey(recipientAta), isSigner: false, isWritable: true },
        { pubkey: new SolPublicKey(from), isSigner: true, isWritable: false },
      ],
      programId: SOL_TOKEN_PROGRAM_ID,
      data,
    });
    mine.sign(SEED);
    const reference = new Transaction({
      feePayer: new PublicKey(from),
      recentBlockhash: BLOCKHASH,
    });
    reference.add(
      createAssociatedTokenAccountInstruction(
        new PublicKey(from),
        new PublicKey(recipientAta),
        new PublicKey(recipient),
        new PublicKey(USDC_MINT),
      ),
    );
    reference.add(
      createTransferCheckedInstruction(
        new PublicKey(senderAta),
        new PublicKey(USDC_MINT),
        new PublicKey(recipientAta),
        new PublicKey(from),
        25000000n,
        6,
      ),
    );
    reference.sign(keypair);
    expect(toBase64(mine.serialize())).toBe(
      toBase64(reference.serialize()),
    );
    const parsed = SolTransaction.from(mine.serialize());
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.instructions).toHaveLength(2);
  });
});

describe('signJettonOffline (Lane 2)', () => {
  // The USDT Jetton wallet of the tether treasury (TonAPI, live
  // 2026-11-24): a real Jetton wallet in raw '0:' form.
  const JETTON_WALLET =
    '0:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002';
  const RECIPIENT = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';

  it('signs offline; BOC envelope and message hash verify, and the BOC differs from a native transfer to the same destination', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).ton;
    const signed = await signJettonOffline(
      mnemonic,
      '',
      JETTON_WALLET,
      RECIPIENT,
      '1000000',
      0,
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    expect(signed.messageHash).toMatch(/^0x[0-9a-f]{64}$/);
    const boc = Buffer.from(signed.signedBocBase64, 'base64');
    expect(boc.subarray(0, 4).toString('hex')).toBe('b5ee9c72');
    expect(boc.length).toBeGreaterThan(100);
    // A different amount signs a different BOC.
    const other = await signJettonOffline(
      mnemonic,
      '',
      JETTON_WALLET,
      RECIPIENT,
      '2000000',
      0,
    );
    expect(other.ok).toBe(true);
    if (!other.ok) return;
    expect(other.signedBocBase64).not.toBe(signed.signedBocBase64);
    // A native TON transfer to the same Jetton wallet (same amount,
    // same seqno) is a different message entirely.
    const native = await signTonOffline(
      mnemonic,
      '',
      JETTON_WALLET,
      '1000000',
      0,
    );
    expect(native.ok).toBe(true);
    if (!native.ok) return;
    expect(native.signedBocBase64).not.toBe(signed.signedBocBase64);
  });

  it('asserts the review-time intent before signing (C-M02)', async () => {
    const mnemonic = await createWallet();
    // Fixture master: the binding is a string comparison against
    // what the caller passes, so the value only needs to agree
    // between the intent and the option.
    const MASTER = 'fixture-jetton-master';
    const intent = createTransactionIntent('ton', MASTER, '1000000', '', RECIPIENT);
    const signed = await signJettonOffline(mnemonic, '', JETTON_WALLET, RECIPIENT, '1000000', 0, {
      intent,
      tokenContract: MASTER,
    });
    expect(signed.ok).toBe(true);
    const wrongRecipient = createTransactionIntent(
      'ton',
      MASTER,
      '1000000',
      '',
      'UQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA_zzzz',
    );
    expect(
      await signJettonOffline(mnemonic, '', JETTON_WALLET, RECIPIENT, '1000000', 0, {
        intent: wrongRecipient,
        tokenContract: MASTER,
      }),
    ).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
    // An intent without the master to check against refuses outright.
    expect(
      await signJettonOffline(mnemonic, '', JETTON_WALLET, RECIPIENT, '1000000', 0, {
        intent,
      }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Jetton signing needs the token contract to bind the reviewed intent.',
    });
  });

  it('rejects an invalid mnemonic', async () => {
    expect(
      await signJettonOffline(
        'abandon abandon',
        '',
        JETTON_WALLET,
        RECIPIENT,
        '1000',
        0,
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-mnemonic',
      reason: 'Invalid mnemonic.',
    });
  });
});

describe('previewTokenSendAmount / simulateTokenSend (Lane 2)', () => {
  const ethFrom = '0x7ef5cdbe01777d62438affeb695e33fc233597987';
  const ethTo = '0x1111111111111111111111111111111111111111';
  const usdc = DEFAULT_TOKENS.find(
    (token) => token.chain === 'eth' && token.symbol === 'USDC',
  )!;
  const usdtTrx = DEFAULT_TOKENS.find(
    (token) => token.chain === 'trx' && token.symbol === 'USDT',
  )!;
  // TON USDT's symbol is 'USD₮' in the defaults — find it by contract.
  const usdtTon = DEFAULT_TOKENS.find(
    (token) =>
      token.chain === 'ton' &&
      token.contract ===
        'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
  )!;
  const tonAddress = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
  const trxAddress = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';

  function tokenStub(
    chain: ChainId,
    balance: string,
    decimals: number,
    fee: AdapterResult<FeeEstimate>,
    inputs: AdapterResult<TxInput>,
  ): ChainAdapter {
    return {
      chain,
      networkId: 'test',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain,
          address: 'stub',
          networkId: 'test',
          valueBaseUnits: balance,
          decimals,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => fee,
      getTxInputs: async () => inputs,
      broadcast: async () => {
        throw new Error('disabled');
      },
    };
  }

  function okFee(
    chain: ChainId,
    feeBaseUnits: string,
  ): AdapterResult<FeeEstimate> {
    return {
      status: 'ok',
      data: {
        chain,
        networkId: 'test',
        feeBaseUnits,
        unit: 'wei',
        note: 'stub',
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    };
  }

  function okInputs(data: TxInput): AdapterResult<TxInput> {
    return { status: 'ok', data, source: 'stub', fetchedAt: 0 };
  }

  function stubTokenBalance(
    valueBaseUnits: string,
  ): AdapterResult<AdapterBalance> {
    return {
      status: 'ok',
      data: {
        chain: 'eth',
        address: 'stub',
        networkId: 'test',
        valueBaseUnits,
        decimals: 6,
        source: 'stub',
        fetchedAt: 0,
      },
      source: 'stub',
      fetchedAt: 0,
    };
  }

  it('previews a 25 USDC send on ETH: 20 gwei x 100000 gas', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      previewTokenSendAmount('eth', usdc, ethFrom, ethTo, '25', '100000000'),
    ).resolves.toEqual({
      ok: true,
      token: usdc,
      amountBaseUnits: '25000000',
      feeBaseUnits: '2000000000000000',
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      // W-02: no estimator on the stub adapter — the fallback limit
      // and the note saying so.
      feeNote:
        'Token-transfer estimate at current gas price, 100000 gas (gas estimate unavailable, standard 100,000 gas limit); not a final fee',
      gasLimitBaseUnits: '100000',
      maxFeePerGasWei: '20000000000',
    });
  });

  // P2-A, M2: a picked fee tier replaces the recovered gas price —
  // the tier's max fee x 100000 gas.
  it('previews a 25 USDC send with the Fast tier fee (40 gwei x 100000 gas)', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      previewTokenSendAmount('eth', usdc, ethFrom, ethTo, '25', '100000000', {
        feeTier: {
          id: 'fast',
          label: 'Fast',
          maxFeePerGasWei: '40000000000',
          maxPriorityFeePerGasWei: '2000000000',
        },
      }),
    ).resolves.toEqual({
      ok: true,
      token: usdc,
      amountBaseUnits: '25000000',
      feeBaseUnits: '4000000000000000',
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      // W-02: no estimator on the stub adapter — the fallback limit
      // and the note saying so.
      feeNote:
        'Fast tier at 40 Gwei max fee, 100000 gas (gas estimate unavailable, standard 100,000 gas limit); not a final fee',
      gasLimitBaseUnits: '100000',
      maxFeePerGasWei: '40000000000',
      maxPriorityFeePerGasWei: '2000000000',
    });
  });

  it('previews a TRC-20 send at the verified upper bound when the live energy estimate is unavailable', async () => {
    registerAdapter(
      tokenStub(
        'trx',
        '100000000',
        6,
        okFee('trx', '280'),
        okInputs({ kind: 'account', balanceSun: '100000000' }),
      ),
    );
    // Audit W-10: the estimator is injected and returns null (the
    // simulation failed), so the preview falls back to the verified
    // upper bound — 150,000 energy, which covers a first-time
    // recipient (measured 130,285 on 2026-11-30). The old 65,000
    // constant understated that case by ~2x.
    await expect(
      previewTokenSendAmount(
        'trx',
        usdtTrx,
        trxAddress,
        trxAddress,
        '1',
        '10000000',
        undefined,
        { estimateTrc20Energy: async () => null },
      ),
    ).resolves.toEqual({
      ok: true,
      token: usdtTrx,
      amountBaseUnits: '1000000',
      feeBaseUnits: '42000000',
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      feeNote:
        'Upper-bound estimate at the current energy fee (150000 energy — covers a first-time recipient; verified 130,285 on 2026-11-30): the network charges only the energy actually used.',
      energyUnits: '150000',
      energyLive: false,
    });
  });

  it('previews a TRC-20 send at the live simulated energy for an existing holder', async () => {
    registerAdapter(
      tokenStub(
        'trx',
        '100000000',
        6,
        okFee('trx', '280'),
        okInputs({ kind: 'account', balanceSun: '100000000' }),
      ),
    );
    await expect(
      previewTokenSendAmount(
        'trx',
        usdtTrx,
        trxAddress,
        trxAddress,
        '1',
        '10000000',
        undefined,
        { estimateTrc20Energy: async () => 64285n },
      ),
    ).resolves.toEqual({
      ok: true,
      token: usdtTrx,
      amountBaseUnits: '1000000',
      feeBaseUnits: '17999800',
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      feeNote:
        'Live energy estimate (64285 energy) at the current energy fee: the network charges only the energy actually used.',
      energyUnits: '64285',
      energyLive: true,
    });
  });

  it('previews a TRC-20 send at the live simulated energy for a first-time recipient', async () => {
    registerAdapter(
      tokenStub(
        'trx',
        '100000000',
        6,
        okFee('trx', '280'),
        okInputs({ kind: 'account', balanceSun: '100000000' }),
      ),
    );
    // A brand-new recipient costs 130,285 energy (TronGrid
    // triggerconstantcontract, verified 2026-11-30) — more than the
    // old 65,000 constant priced the whole transfer at.
    await expect(
      previewTokenSendAmount(
        'trx',
        usdtTrx,
        trxAddress,
        trxAddress,
        '1',
        '10000000',
        undefined,
        { estimateTrc20Energy: async () => 130285n },
      ),
    ).resolves.toEqual({
      ok: true,
      token: usdtTrx,
      amountBaseUnits: '1000000',
      feeBaseUnits: '36479800',
      rentBaseUnits: '0',
      attachedBaseUnits: '0',
      feeNote:
        'Live energy estimate (130285 energy) at the current energy fee: the network charges only the energy actually used.',
      energyUnits: '130285',
      energyLive: true,
    });
  });

  it('previews a Jetton send: unknown fee, 0.05 TON attached', async () => {
    registerAdapter(
      tokenStub(
        'ton',
        '1000000000',
        9,
        okFee('ton', '1000000'),
        okInputs({ kind: 'seqno', seqno: 3 }),
      ),
    );
    await expect(
      previewTokenSendAmount(
        'ton',
        usdtTon,
        tonAddress,
        tonAddress,
        '1',
        '10000000',
      ),
    ).resolves.toEqual({
      ok: true,
      token: usdtTon,
      amountBaseUnits: '1000000',
      feeBaseUnits: '0',
      rentBaseUnits: '0',
      attachedBaseUnits: '50000000',
      feeNote:
        'TON fee is charged by the network when the transaction is broadcast; it is not known in advance. The Jetton transfer itself attaches 0.05 TON, which comes out of your balance on top of this amount.',
      feeUnknown: true,
    });
  });

  it('refuses when the token balance is short', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      previewTokenSendAmount('eth', usdc, ethFrom, ethTo, '25', '10000000'),
    ).resolves.toEqual({
      ok: false,
      code: 'insufficient-funds',
      reason: 'Amount exceeds available balance.',
    });
  });

  it('refuses when the native balance does not cover the fee', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      previewTokenSendAmount('eth', usdc, ethFrom, ethTo, '25', '100000000'),
    ).resolves.toEqual({
      ok: false,
      code: 'insufficient-gas',
      reason: 'The ETH balance does not cover the estimated fee.',
    });
  });

  it('refuses when the token balance is not loaded', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      previewTokenSendAmount('eth', usdc, ethFrom, ethTo, '25', null),
    ).resolves.toEqual({
      ok: false,
      code: 'adapter-unavailable',
      reason: 'The USDC balance is not loaded yet.',
    });
  });

  it('refuses a chain with no token standard', async () => {
    const fakeBtcToken: TokenRecord = {
      chain: 'btc',
      contract: '',
      name: 'Fake',
      symbol: 'FAKE',
      decimals: 8,
      coingeckoId: null,
      addedAtMs: 0,
    };
    await expect(
      previewTokenSendAmount(
        'btc',
        fakeBtcToken,
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
        'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd',
        '1',
        '100000000',
      ),
    ).resolves.toEqual({
      ok: false,
      code: 'adapter-unavailable',
      reason:
        'Bitcoin has no token standard — only its native coin can be sent.',
    });
  });

  it('refuses a non-ETH devnet token send', async () => {
    const usdcMatic = DEFAULT_TOKENS.find(
      (token) => token.chain === 'matic' && token.symbol === 'USDC',
    )!;
    await expect(
      previewTokenSendAmount(
        'matic',
        usdcMatic,
        ethFrom,
        ethTo,
        '25',
        '100000000',
        { devnet: true },
      ),
    ).resolves.toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Polygon has no devnet network in this wallet.',
    });
  });

  it('simulates an ETH token send with live balance and nonce inputs', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      simulateTokenSend('eth', usdc, ethFrom, ethTo, '25', undefined, {
        fetchTokenBalance: async () => stubTokenBalance('100000000'),
      }),
    ).resolves.toMatchObject({
      ok: true,
      amountBaseUnits: '25000000',
      feeBaseUnits: '2000000000000000',
    });
  });

  it('simulates a stale ETH token balance', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        '1000000000000000000',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      simulateTokenSend('eth', usdc, ethFrom, ethTo, '25', undefined, {
        fetchTokenBalance: async () => stubTokenBalance('10000000'),
      }),
    ).resolves.toMatchObject({
      ok: false,
      code: 'insufficient-funds',
      reason: 'Amount exceeds available balance.',
    });
  });

  it('simulates a TRX token send refused when the native balance no longer covers the fee', async () => {
    registerAdapter(
      tokenStub(
        'trx',
        '100000000',
        6,
        okFee('trx', '280'),
        okInputs({ kind: 'account', balanceSun: '1000000' }),
      ),
    );
    await expect(
      simulateTokenSend(
        'trx',
        usdtTrx,
        trxAddress,
        trxAddress,
        '1',
        undefined,
        {
          fetchTokenBalance: async () => stubTokenBalance('10000000'),
          // Audit W-10: the live energy estimate is stubbed to null
          // (simulation unavailable) so the test stays hermetic — no
          // TronGrid call — and the upper-bound fee still exceeds the
          // 1,000,000 SUN balance.
          estimateTrc20Energy: async () => null,
        },
      ),
    ).resolves.toMatchObject({
      ok: false,
      code: 'insufficient-funds',
      reason: 'The TRX balance no longer covers the estimated fee.',
    });
  });

  it('simulates a Jetton send with seqno inputs', async () => {
    registerAdapter(
      tokenStub(
        'ton',
        '1000000000',
        9,
        okFee('ton', '1000000'),
        okInputs({ kind: 'seqno', seqno: 3 }),
      ),
    );
    await expect(
      simulateTokenSend('ton', usdtTon, tonAddress, tonAddress, '1', undefined, {
        fetchTokenBalance: async () => stubTokenBalance('10000000'),
      }),
    ).resolves.toMatchObject({
      ok: true,
      amountBaseUnits: '1000000',
      feeUnknown: true,
    });
  });

  // C-L06 (fix-audit-3 Lane C): a malformed base-units string must
  // return a failure, never throw inside BigInt().
  it('previewTokenSendAmount returns adapter-unavailable for a malformed cached token balance', async () => {
    await expect(
      previewTokenSendAmount('eth', usdc, ethFrom, ethTo, '25', 'not-a-number'),
    ).resolves.toEqual({
      ok: false,
      code: 'adapter-unavailable',
      reason: 'The USDC balance is not loaded yet.',
    });
  });

  it('previewSendAmount returns adapter-unavailable for a malformed live balance', async () => {
    registerAdapter(
      tokenStub(
        'eth',
        'not-a-number',
        18,
        okFee('eth', '420000000000000'),
        okInputs({ kind: 'nonce', nonce: 5 }),
      ),
    );
    await expect(
      previewSendAmount('eth', ethFrom, ethTo, '0.001'),
    ).resolves.toEqual({
      ok: false,
      code: 'adapter-unavailable',
      reason: 'The balance is not loaded yet.',
    });
  });

  it('simulateTokenSend on TRX reports bad-balance for a malformed adapter balance', async () => {
    registerAdapter(
      tokenStub(
        'trx',
        '100000000',
        6,
        okFee('trx', '280'),
        okInputs({ kind: 'account', balanceSun: 'not-a-number' }),
      ),
    );
    await expect(
      simulateTokenSend(
        'trx',
        usdtTrx,
        trxAddress,
        trxAddress,
        '1',
        undefined,
        {
          fetchTokenBalance: async () => stubTokenBalance('10000000'),
          estimateTrc20Energy: async () => null,
        },
      ),
    ).resolves.toMatchObject({
      ok: false,
      code: 'simulation-failed',
      reason: 'The TRON adapter did not return a valid balance.',
      error: { code: 'bad-balance' },
    });
  });
});

describe('estimateTrc20TransferEnergy (audit W-10)', () => {
  const usdtTrx = DEFAULT_TOKENS.find(
    (token) => token.chain === 'trx' && token.symbol === 'USDT',
  )!;
  const trxAddress = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';

  // Live TronGrid triggerconstantcontract shape (verified 2026-11-30):
  // result.result is true even when the call reverts, so the receipt
  // ret entries are the revert signal, not result.result.
  function triggerResponse(overrides: Record<string, unknown> = {}) {
    return {
      transaction: {
        ret: [{}],
        raw_data: { contract: [{ parameter: { value: {} } }] },
      },
      constant_result: [
        '0000000000000000000000000000000000000000000000000000000000000000',
      ],
      result: { result: true },
      energy_used: 64285,
      energy_penalty: 49635,
      ...overrides,
    };
  }

  function stubFetch(payload: unknown, calls: string[] = [], bodies: unknown[] = []) {
    return vi.fn(async (url: string | URL, init?: { body?: unknown }) => {
      calls.push(String(url));
      bodies.push(init?.body);
      return {
        ok: true,
        status: 200,
        json: async () => payload,
      };
    }) as unknown as typeof fetch;
  }

  it('returns the simulated energy for an existing holder and posts the exact transfer calldata', async () => {
    const calls: string[] = [];
    const bodies: unknown[] = [];
    const fetchFn = stubFetch(triggerResponse(), calls, bodies);
    const energy = await estimateTrc20TransferEnergy({
      ownerAddress: trxAddress,
      contract: usdtTrx.contract,
      toAddress: trxAddress,
      amountBaseUnits: '1000000',
      fetchFn,
    });
    expect(energy).toBe(64285n);
    expect(calls).toEqual(['https://api.trongrid.io/wallet/triggerconstantcontract']);
    const body = JSON.parse(String(bodies[0])) as Record<string, unknown>;
    expect(body['function_selector']).toBe('transfer(address,uint256)');
    const toHex = tronAddressToHex(trxAddress)!;
    expect(body['parameter']).toBe(
      `${toHex.slice(2).padStart(64, '0')}${(1000000).toString(16).padStart(64, '0')}`,
    );
  });

  it('returns the simulated energy for a first-time recipient (130,285 measured live)', async () => {
    const fetchFn = stubFetch(triggerResponse({ energy_used: 130285 }));
    const energy = await estimateTrc20TransferEnergy({
      ownerAddress: trxAddress,
      contract: usdtTrx.contract,
      toAddress: trxAddress,
      amountBaseUnits: '1000000',
      fetchFn,
    });
    expect(energy).toBe(130285n);
  });

  it('returns null when the simulation reverts', async () => {
    const fetchFn = stubFetch(
      triggerResponse({
        energy_used: 3459,
        result: { result: true, message: '524556455254206f70636f6465206578656375746564' },
        transaction: { ret: [{ ret: 'FAILED' }] },
      }),
    );
    await expect(
      estimateTrc20TransferEnergy({
        ownerAddress: trxAddress,
        contract: usdtTrx.contract,
        toAddress: trxAddress,
        amountBaseUnits: '1000000',
        fetchFn,
      }),
    ).resolves.toBeNull();
  });

  it('returns null on a non-OK response, a transport throw, or a malformed body', async () => {
    const failing = vi.fn(async () => ({
      ok: false,
      status: 500,
      json: async () => ({}),
    })) as unknown as typeof fetch;
    await expect(
      estimateTrc20TransferEnergy({
        ownerAddress: trxAddress,
        contract: usdtTrx.contract,
        toAddress: trxAddress,
        amountBaseUnits: '1000000',
        fetchFn: failing,
      }),
    ).resolves.toBeNull();
    const throwing = vi.fn(async () => {
      throw new Error('fetch failed');
    }) as unknown as typeof fetch;
    await expect(
      estimateTrc20TransferEnergy({
        ownerAddress: trxAddress,
        contract: usdtTrx.contract,
        toAddress: trxAddress,
        amountBaseUnits: '1000000',
        fetchFn: throwing,
      }),
    ).resolves.toBeNull();
    const malformed = stubFetch({ nope: true });
    await expect(
      estimateTrc20TransferEnergy({
        ownerAddress: trxAddress,
        contract: usdtTrx.contract,
        toAddress: trxAddress,
        amountBaseUnits: '1000000',
        fetchFn: malformed,
      }),
    ).resolves.toBeNull();
  });

  it('returns null for bad addresses or a bad amount without fetching', async () => {
    const fetchFn = stubFetch(triggerResponse());
    await expect(
      estimateTrc20TransferEnergy({
        ownerAddress: 'not-an-address',
        contract: usdtTrx.contract,
        toAddress: trxAddress,
        amountBaseUnits: '1000000',
        fetchFn,
      }),
    ).resolves.toBeNull();
    await expect(
      estimateTrc20TransferEnergy({
        ownerAddress: trxAddress,
        contract: usdtTrx.contract,
        toAddress: trxAddress,
        amountBaseUnits: '1.5',
        fetchFn,
      }),
    ).resolves.toBeNull();
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('uses the Nile endpoint on devnet', async () => {
    const calls: string[] = [];
    const fetchFn = stubFetch(triggerResponse(), calls);
    await estimateTrc20TransferEnergy({
      ownerAddress: trxAddress,
      contract: usdtTrx.contract,
      toAddress: trxAddress,
      amountBaseUnits: '1000000',
      devnet: true,
      fetchFn,
    });
    expect(calls).toEqual(['https://nile.trongrid.io/wallet/triggerconstantcontract']);
  });

  it('the upper bound covers the measured new-recipient cost', () => {
    expect(TRC20_ENERGY_UPPER_BOUND).toBe(150000n);
    expect(TRC20_ENERGY_UPPER_BOUND).toBeGreaterThan(130285n);
  });
});

describe('review-time signing intent binding (A-7)', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
  const OTHER = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
  const BLOCKHASH = 'FyuXxRoUgru9MrwnmRkfFzZiyZ5WR4JePH98mcqPpgHM';
  const usdcEth = DEFAULT_TOKENS.find(
    (token) => token.chain === 'eth' && token.symbol === 'USDC',
  )!;
  const usdcSol = DEFAULT_TOKENS.find(
    (token) => token.chain === 'sol' && token.symbol === 'USDC',
  )!;
  const intentMismatch = {
    ok: false,
    code: 'intent-mismatch',
    reason: 'Transaction does not match the approved intent.',
  };

  it('EVM native: refuses when the review intent names a different recipient', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      OTHER,
      '10000000000000000',
      '',
    );
    await expect(
      signEvmOffline('eth', mnemonic, '', TO, '10000000000000000', '0', '20000000000', {
        intent,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('EVM native: refuses when the review intent names a different amount', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      TO,
      '10000000000000001',
      '',
    );
    await expect(
      signEvmOffline('eth', mnemonic, '', TO, '10000000000000000', '0', '20000000000', {
        intent,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('EVM native: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      TO,
      '10000000000000000',
      '',
    );
    const signed = await signEvmOffline(
      'eth',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
      { intent },
    );
    expect(signed.ok).toBe(true);
  });

  it('EVM token: refuses when the review intent names a different recipient', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      usdcEth.contract,
      '25000000',
      '',
      OTHER.toLowerCase(),
    );
    await expect(
      signEvmTokenOffline(
        'eth',
        mnemonic,
        '',
        usdcEth.contract,
        TO,
        '25000000',
        '3',
        '20000000000',
        { intent },
      ),
    ).resolves.toEqual(intentMismatch);
  });

  it('EVM token: refuses when the review intent names a different amount', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      usdcEth.contract,
      '25000001',
      '',
      TO.toLowerCase(),
    );
    await expect(
      signEvmTokenOffline(
        'eth',
        mnemonic,
        '',
        usdcEth.contract,
        TO,
        '25000000',
        '3',
        '20000000000',
        { intent },
      ),
    ).resolves.toEqual(intentMismatch);
  });

  it('EVM token: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const intent = createTransactionIntent(
      'eth',
      usdcEth.contract,
      '25000000',
      '',
      TO.toLowerCase(),
    );
    const signed = await signEvmTokenOffline(
      'eth',
      mnemonic,
      '',
      usdcEth.contract,
      TO,
      '25000000',
      '3',
      '20000000000',
      { intent },
    );
    expect(signed.ok).toBe(true);
  });

  it('SOL native: refuses when the review intent names a different recipient', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const other = (await deriveAddresses(await createWallet(), '')).sol;
    const intent = createTransactionIntent('sol', other, '1000000', '');
    await expect(
      signSolOffline(mnemonic, '', recipient, '1000000', BLOCKHASH, {
        intent,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('SOL native: refuses when the review intent names a different amount', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const intent = createTransactionIntent('sol', recipient, '1000001', '');
    await expect(
      signSolOffline(mnemonic, '', recipient, '1000000', BLOCKHASH, {
        intent,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('SOL native: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const intent = createTransactionIntent('sol', recipient, '1000000', '');
    const signed = await signSolOffline(mnemonic, '', recipient, '1000000', BLOCKHASH, {
      intent,
    });
    expect(signed.ok).toBe(true);
  });

  it('SPL: refuses when the review intent names a different recipient', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const other = (await deriveAddresses(await createWallet(), '')).sol;
    const intent = createTransactionIntent(
      'sol',
      usdcSol.contract,
      '25000000',
      '',
      other,
    );
    await expect(
      signSplOffline(
        mnemonic,
        '',
        usdcSol.contract,
        recipient,
        '25000000',
        usdcSol.decimals,
        BLOCKHASH,
        true,
        { intent },
      ),
    ).resolves.toEqual(intentMismatch);
  });

  it('SPL: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const intent = createTransactionIntent(
      'sol',
      usdcSol.contract,
      '25000000',
      '',
      recipient,
    );
    const signed = await signSplOffline(
      mnemonic,
      '',
      usdcSol.contract,
      recipient,
      '25000000',
      usdcSol.decimals,
      BLOCKHASH,
      true,
      { intent },
    );
    expect(signed.ok).toBe(true);
  });

  // 1A-F31: TRX native and TON assert the review intent in code but
  // had no A-7 test; TRC-20 and Jetton had neither the assertion nor
  // a test. All four are pinned here.
  const TRX_DEST = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
  const TRX_OTHER = 'TNPeeYKH3tQvJ6Y7QkRz8YqKz6YqKz6YqKz6YqKz6Yq';
  const TRX_HEADER = (from: string) => ({
    timestamp: Date.now(),
    number: 1,
    txTrieRoot: '00'.repeat(32),
    parentHash: '00'.repeat(32),
    witnessAddress: from,
  });

  it('TRX native: refuses when the review intent names a different recipient or amount', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const badRecipient = createTransactionIntent('trx', TRX_OTHER, '1000000', '');
    await expect(
      signTrxOffline(mnemonic, '', TRX_DEST, '1000000', TRX_HEADER(from), {
        intent: badRecipient,
      }),
    ).resolves.toEqual(intentMismatch);
    const badAmount = createTransactionIntent('trx', TRX_DEST, '1000001', '');
    await expect(
      signTrxOffline(mnemonic, '', TRX_DEST, '1000000', TRX_HEADER(from), {
        intent: badAmount,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('TRX native: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const intent = createTransactionIntent('trx', TRX_DEST, '1000000', '');
    const signed = await signTrxOffline(
      mnemonic,
      '',
      TRX_DEST,
      '1000000',
      TRX_HEADER(from),
      { intent },
    );
    expect(signed.ok).toBe(true);
  });

  it('TON native: refuses when the review intent names a different recipient or amount', async () => {
    const mnemonic = await createWallet();
    const to = (await deriveAddresses(await createWallet(), '')).ton;
    const other = (await deriveAddresses(await createWallet(), '')).ton;
    const badRecipient = createTransactionIntent('ton', other, '1000000', '');
    await expect(
      signTonOffline(mnemonic, '', to, '1000000', 0, { intent: badRecipient }),
    ).resolves.toEqual(intentMismatch);
    const badAmount = createTransactionIntent('ton', to, '1000001', '');
    await expect(
      signTonOffline(mnemonic, '', to, '1000000', 0, { intent: badAmount }),
    ).resolves.toEqual(intentMismatch);
  });

  it('TON native: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const to = (await deriveAddresses(await createWallet(), '')).ton;
    const intent = createTransactionIntent('ton', to, '1000000', '');
    const signed = await signTonOffline(mnemonic, '', to, '1000000', 0, {
      intent,
    });
    expect(signed.ok).toBe(true);
  });

  it('TRC-20: refuses when the review intent names a different recipient or amount', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const usdt = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
    const badRecipient = createTransactionIntent(
      'trx',
      usdt,
      '1000000',
      '',
      TRX_OTHER,
    );
    await expect(
      signTrc20Offline(mnemonic, '', usdt, TRX_DEST, '1000000', TRX_HEADER(from), {
        intent: badRecipient,
      }),
    ).resolves.toEqual(intentMismatch);
    const badAmount = createTransactionIntent(
      'trx',
      usdt,
      '1000001',
      '',
      TRX_DEST,
    );
    await expect(
      signTrc20Offline(mnemonic, '', usdt, TRX_DEST, '1000000', TRX_HEADER(from), {
        intent: badAmount,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('TRC-20: signs when the review intent matches', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddresses(mnemonic, '')).trx;
    const usdt = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
    const intent = createTransactionIntent(
      'trx',
      usdt,
      '1000000',
      '',
      TRX_DEST,
    );
    const signed = await signTrc20Offline(
      mnemonic,
      '',
      usdt,
      TRX_DEST,
      '1000000',
      TRX_HEADER(from),
      { intent },
    );
    expect(signed.ok).toBe(true);
  });

  it('Jetton: refuses when the review intent names a different recipient or amount', async () => {
    const mnemonic = await createWallet();
    const jettonWallet =
      '0:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002';
    const recipient = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
    const other = 'UQB7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
    const master = 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs';
    const badRecipient = createTransactionIntent(
      'ton',
      master,
      '1000000',
      '',
      other,
    );
    await expect(
      signJettonOffline(mnemonic, '', jettonWallet, recipient, '1000000', 0, {
        intent: badRecipient,
        tokenContract: master,
      }),
    ).resolves.toEqual(intentMismatch);
    const badAmount = createTransactionIntent(
      'ton',
      master,
      '1000001',
      '',
      recipient,
    );
    await expect(
      signJettonOffline(mnemonic, '', jettonWallet, recipient, '1000000', 0, {
        intent: badAmount,
        tokenContract: master,
      }),
    ).resolves.toEqual(intentMismatch);
  });

  it('Jetton: signs when the review intent matches, and refuses an intent without its master contract', async () => {
    const mnemonic = await createWallet();
    const jettonWallet =
      '0:2626cf30b702bdded845efc883efa45029ff59defdacc4ce7b8b0a5966d75002';
    const recipient = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
    const master = 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs';
    const intent = createTransactionIntent(
      'ton',
      master,
      '1000000',
      '',
      recipient,
    );
    const signed = await signJettonOffline(
      mnemonic,
      '',
      jettonWallet,
      recipient,
      '1000000',
      0,
      { intent, tokenContract: master },
    );
    expect(signed.ok).toBe(true);
    // An intent with no master to check it against cannot be verified,
    // so the signer refuses rather than signing unchecked.
    await expect(
      signJettonOffline(mnemonic, '', jettonWallet, recipient, '1000000', 0, {
        intent,
      }),
    ).resolves.toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Jetton signing needs the token contract to bind the reviewed intent.',
    });
  });
});

describe('post-sign verification for the TRX signers (1A-F32)', () => {
  const FROM = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
  const TO = 'TWuKAx5ibV2fa65UL4Rg4W4hke3LdE2G8B';
  const USDT = 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t';
  // The verifier recomputes the transaction id from raw_data_hex
  // (1A-F32, Copy B), so the fixtures carry a fixed raw_data_hex and
  // TXID is its sha256, computed the same way the TRX describe above
  // does.
  const RAW_DATA_HEX = '0123456789abcdef'.repeat(8);
  const TXID = createHash('sha256')
    .update(Buffer.from(RAW_DATA_HEX, 'hex'))
    .digest('hex');
  const fromHex = tronAddressToHex(FROM)!;
  const toHex = tronAddressToHex(TO)!;
  const usdtHex = tronAddressToHex(USDT)!;

  function nativeJson(
    value: Record<string, unknown>,
    extra: Record<string, unknown> = {},
  ): string {
    return JSON.stringify({
      txID: TXID,
      raw_data_hex: RAW_DATA_HEX,
      raw_data: {
        contract: [{ type: 'TransferContract', parameter: { value } }],
        timestamp: 1700000000000,
      },
      signature: ['00'.repeat(65)],
      ...extra,
    });
  }

  function trc20Json(
    value: Record<string, unknown>,
    extra: Record<string, unknown> = {},
  ): string {
    return JSON.stringify({
      txID: TXID,
      raw_data_hex: RAW_DATA_HEX,
      raw_data: {
        contract: [{ type: 'TriggerSmartContract', parameter: { value } }],
        timestamp: 1700000000000,
      },
      signature: ['00'.repeat(65)],
      ...extra,
    });
  }

  function trc20Data(to: string, amount: number): string {
    const recipientWord =
      '0000000000000000000000' + tronAddressToHex(to)!;
    const amountWord = amount.toString(16).padStart(64, '0');
    return `a9059cbb${recipientWord}${amountWord}`;
  }

  const nativeValue = {
    owner_address: fromHex,
    to_address: toHex,
    amount: 1000000,
  };
  const nativeExpected = {
    from: FROM,
    to: TO,
    amountBaseUnits: '1000000',
    txId: TXID,
  };

  it('accepts an honest native TRX signed JSON', () => {
    expect(
      verifyTrxSignedTx(nativeJson(nativeValue), nativeExpected),
    ).toEqual({ ok: true });
  });

  it('accepts a string amount in the native JSON', () => {
    expect(
      verifyTrxSignedTx(
        nativeJson({ ...nativeValue, amount: '1000000' }),
        nativeExpected,
      ),
    ).toEqual({ ok: true });
  });

  it.each([
    ['a different recipient', { ...nativeValue, to_address: fromHex }],
    ['a different owner', { ...nativeValue, owner_address: toHex }],
    ['a different amount', { ...nativeValue, amount: 999999 }],
    ['a non-numeric amount', { ...nativeValue, amount: 'abc' }],
  ])('refuses a native JSON with %s', (_label, value) => {
    expect(verifyTrxSignedTx(nativeJson(value), nativeExpected).ok).toBe(
      false,
    );
  });

  it('refuses a native JSON with a mismatched txID', () => {
    expect(
      verifyTrxSignedTx(nativeJson(nativeValue), {
        ...nativeExpected,
        txId: 'cd'.repeat(32),
      }).ok,
    ).toBe(false);
  });

  it('refuses a native JSON with two contracts', () => {
    const json = JSON.stringify({
      txID: TXID,
      raw_data: {
        contract: [
          { type: 'TransferContract', parameter: { value: nativeValue } },
          { type: 'TransferContract', parameter: { value: nativeValue } },
        ],
      },
    });
    expect(verifyTrxSignedTx(json, nativeExpected).ok).toBe(false);
  });

  it('refuses malformed JSON and a non-TransferContract', () => {
    expect(verifyTrxSignedTx('not-json', nativeExpected).ok).toBe(false);
    expect(
      verifyTrxSignedTx(
        nativeJson(nativeValue, {
          raw_data: {
            contract: [
              {
                type: 'TriggerSmartContract',
                parameter: { value: nativeValue },
              },
            ],
          },
        }),
        nativeExpected,
      ).ok,
    ).toBe(false);
  });

  const trc20Value = {
    contract_address: usdtHex,
    owner_address: fromHex,
    data: trc20Data(TO, 1000000),
  };
  const trc20Expected = {
    from: FROM,
    tokenContract: USDT,
    to: TO,
    amountBaseUnits: '1000000',
    txId: TXID,
  };

  it('accepts an honest TRC-20 signed JSON', () => {
    expect(verifyTrc20SignedTx(trc20Json(trc20Value), trc20Expected)).toEqual(
      { ok: true },
    );
  });

  it('accepts the calldata in the parameter field (1A-F32 fallback)', () => {
    const value = {
      contract_address: usdtHex,
      owner_address: fromHex,
      parameter: trc20Data(TO, 1000000),
    };
    expect(verifyTrc20SignedTx(trc20Json(value), trc20Expected)).toEqual({
      ok: true,
    });
  });

  it.each([
    ['a different calldata recipient', trc20Data(FROM, 1000000)],
    ['a different calldata amount', trc20Data(TO, 999999)],
    ['calldata without the transfer selector', '00'.repeat(68)],
  ])('refuses a TRC-20 JSON with %s', (_label, data) => {
    expect(
      verifyTrc20SignedTx(
        trc20Json({ ...trc20Value, data }),
        trc20Expected,
      ).ok,
    ).toBe(false);
  });

  it.each([
    ['a different contract', { ...trc20Value, contract_address: fromHex }],
    ['a different owner', { ...trc20Value, owner_address: toHex }],
  ])('refuses a TRC-20 JSON with %s', (_label, value) => {
    expect(verifyTrc20SignedTx(trc20Json(value), trc20Expected).ok).toBe(
      false,
    );
  });

  it('refuses a TRC-20 JSON with a mismatched txID', () => {
    expect(
      verifyTrc20SignedTx(trc20Json(trc20Value), {
        ...trc20Expected,
        txId: 'cd'.repeat(32),
      }).ok,
    ).toBe(false);
  });
});

describe('verifyBtcSignedOutputs (1A-F34)', () => {
  const DEST = 'aa'.repeat(20);
  const CHANGE = 'bb'.repeat(20);
  const OTHER = 'cc'.repeat(20);
  const DUST = 546;

  function check(
    outputs: Array<{ scriptHex: string; valueBaseUnits: number }>,
    plannedChange: number,
  ) {
    return verifyBtcSignedOutputs(outputs, {
      destScriptHex: DEST,
      amountBaseUnits: 1000,
      changeScriptHex: CHANGE,
      plannedChangeBaseUnits: plannedChange,
      dustBaseUnits: DUST,
    });
  }

  it('accepts the exact destination-only set when change is dust', () => {
    expect(
      check([{ scriptHex: DEST, valueBaseUnits: 1000 }], 100),
    ).toEqual({ ok: true });
  });

  it('accepts destination plus change above dust', () => {
    expect(
      check(
        [
          { scriptHex: DEST, valueBaseUnits: 1000 },
          { scriptHex: CHANGE, valueBaseUnits: 5000 },
        ],
        5000,
      ),
    ).toEqual({ ok: true });
  });

  it('refuses an extra output', () => {
    expect(
      check(
        [
          { scriptHex: DEST, valueBaseUnits: 1000 },
          { scriptHex: OTHER, valueBaseUnits: 100 },
        ],
        100,
      ),
    ).toEqual({
      ok: false,
      reason: 'Signed outputs do not match the plan.',
    });
  });

  it('refuses a stray change output at or below dust', () => {
    expect(
      check(
        [
          { scriptHex: DEST, valueBaseUnits: 1000 },
          { scriptHex: CHANGE, valueBaseUnits: 100 },
        ],
        100,
      ),
    ).toEqual({
      ok: false,
      reason: 'Signed outputs do not match the plan.',
    });
  });

  it('refuses a missing change output above dust', () => {
    expect(check([{ scriptHex: DEST, valueBaseUnits: 1000 }], 5000)).toEqual({
      ok: false,
      reason: 'Signed outputs do not match the plan.',
    });
  });

  it('refuses a missing destination output', () => {
    expect(
      check([{ scriptHex: CHANGE, valueBaseUnits: 5000 }], 5000),
    ).toEqual({
      ok: false,
      reason: 'Signed outputs do not match the plan.',
    });
  });

  it('refuses a wrong destination amount', () => {
    expect(
      check(
        [
          { scriptHex: DEST, valueBaseUnits: 999 },
          { scriptHex: CHANGE, valueBaseUnits: 5000 },
        ],
        5000,
      ),
    ).toEqual({
      ok: false,
      reason: 'Signed outputs do not match the plan.',
    });
  });

  it('accepts a self-send (destination equals change) with change above dust', () => {
    const self = verifyBtcSignedOutputs(
      [
        { scriptHex: DEST, valueBaseUnits: 1000 },
        { scriptHex: DEST, valueBaseUnits: 5000 },
      ],
      {
        destScriptHex: DEST,
        amountBaseUnits: 1000,
        changeScriptHex: DEST,
        plannedChangeBaseUnits: 5000,
        dustBaseUnits: DUST,
      },
    );
    expect(self).toEqual({ ok: true });
  });
});

describe('signEvmCallOffline (Lane 3, refuel deposit)', () => {
  // The live gas.zip deposit for 0.005 ETH -> Base (2026-11-26):
  // the quote's own deposit address, calldata and value.
  const DEPOSIT_TO = '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762';
  const DEPOSIT_DATA =
    '0xc9630cb00000000000000000000000000000000000000000000000000000000000000036eafd154aed18c7b98205d008dd21f5de29122042000000000000000000000000';
  const DEPOSIT_VALUE = '5000000000000000';
  const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

  it('signs the gas.zip deposit: to is the deposit address, value is the deposit, calldata is the quote data, chain id 1, gas 180000', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmCallOffline(
      'eth',
      mnemonic,
      '',
      DEPOSIT_TO,
      DEPOSIT_VALUE,
      DEPOSIT_DATA,
      '3',
      '20000000000',
      '180000',
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.txHash).toBe(keccak256(signed.signedTxHex));
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.to?.toLowerCase()).toBe(DEPOSIT_TO.toLowerCase());
    expect(parsed.value).toBe(5000000000000000n);
    expect(parsed.data?.toLowerCase()).toBe(DEPOSIT_DATA.toLowerCase());
    expect(parsed.nonce).toBe(3);
    expect(parsed.chainId).toBe(1);
    expect(parsed.gas).toBe(180000n);
    // W-01: the contract-call signer is type 2 too (max fee 20
    // Gwei, zero tip — no priority fee was supplied).
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(20000000000n);
    expect(parsed.maxPriorityFeePerGas ?? 0n).toBe(0n); // viem parses a zero tip as undefined
    // The in-module verifier accepts the signed tx against its intent.
    await expect(
      verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: DEPOSIT_TO,
        valueBaseUnits: DEPOSIT_VALUE,
        data: DEPOSIT_DATA,
        nonce: '3',
        chainId: 1,
        gasLimitBaseUnits: '180000',
      }),
    ).resolves.toEqual({ ok: true });
    // And it rejects the same tx against a wrong value, wrong
    // calldata, wrong gas limit and a wrong chain id.
    await expect(
      verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: DEPOSIT_TO,
        valueBaseUnits: '5000000000000001',
        data: DEPOSIT_DATA,
        nonce: '3',
        chainId: 1,
        gasLimitBaseUnits: '180000',
      }),
    ).resolves.toEqual({
      ok: false,
      reason: 'Signed contract-call value does not match the signing intent.',
    });
    await expect(
      verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: DEPOSIT_TO,
        valueBaseUnits: DEPOSIT_VALUE,
        data: '0x010036',
        nonce: '3',
        chainId: 1,
        gasLimitBaseUnits: '180000',
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed contract-call calldata does not match the signing intent.',
    });
    await expect(
      verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: DEPOSIT_TO,
        valueBaseUnits: DEPOSIT_VALUE,
        data: DEPOSIT_DATA,
        nonce: '3',
        chainId: 1,
        gasLimitBaseUnits: '300000',
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed contract-call gas limit does not match the signing intent.',
    });
    await expect(
      verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: DEPOSIT_TO,
        valueBaseUnits: DEPOSIT_VALUE,
        data: DEPOSIT_DATA,
        nonce: '3',
        chainId: 56,
        gasLimitBaseUnits: '180000',
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed contract-call chain id does not match the signing intent.',
    });
  });

  it('refuses odd-length calldata: the calldata must be whole bytes', async () => {
    const mnemonic = await createWallet();
    // R44 (Lane D2): signEvmCallOffline used to accept odd-length hex
    // (0x[0-9a-fA-F]*) while signEvmCalldataOffline requires whole
    // bytes — the regexes are aligned now, so both refuse it here,
    // before any key is derived.
    await expect(
      signEvmCallOffline(
        'eth',
        mnemonic,
        '',
        DEPOSIT_TO,
        DEPOSIT_VALUE,
        '0x123',
        '3',
        '20000000000',
        '180000',
      ),
    ).resolves.toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'Value, nonce, gas price and gas limit must be unsigned decimal integer strings, the call target an EVM address, and the calldata 0x hex.',
    });
  });

  it('binds the reviewed destination recipient: a mismatched recipient refuses', async () => {
    const mnemonic = await createWallet();
    const { createTransactionIntent } = await import('./signing-intent');
    const intent = createTransactionIntent(
      'eth',
      DEPOSIT_TO,
      DEPOSIT_VALUE,
      '',
      RECIPIENT,
    );
    const signed = await signEvmCallOffline(
      'eth',
      mnemonic,
      '',
      DEPOSIT_TO,
      DEPOSIT_VALUE,
      DEPOSIT_DATA,
      '0',
      '1000000000',
      '180000',
      { intent, recipient: RECIPIENT },
    );
    expect(signed.ok).toBe(true);
    expect(
      await signEvmCallOffline(
        'eth',
        mnemonic,
        '',
        DEPOSIT_TO,
        DEPOSIT_VALUE,
        DEPOSIT_DATA,
        '0',
        '1000000000',
        '180000',
        {
          intent,
          recipient: '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979',
        },
      ),
    ).toEqual({
      ok: false,
      code: 'intent-mismatch',
      reason: 'Transaction does not match the approved intent.',
    });
  });

  it('refuses a non-EVM chain, a bad data hex and a zero gas limit', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmCallOffline(
        'sol',
        mnemonic,
        '',
        DEPOSIT_TO,
        DEPOSIT_VALUE,
        DEPOSIT_DATA,
        '0',
        '1',
        '180000',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Solana is not an EVM chain.',
    });
    expect(
      await signEvmCallOffline(
        'eth',
        mnemonic,
        '',
        DEPOSIT_TO,
        DEPOSIT_VALUE,
        'zz',
        '0',
        '1',
        '180000',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'Value, nonce, gas price and gas limit must be unsigned decimal integer strings, the call target an EVM address, and the calldata 0x hex.',
    });
    expect(
      await signEvmCallOffline(
        'eth',
        mnemonic,
        '',
        DEPOSIT_TO,
        DEPOSIT_VALUE,
        DEPOSIT_DATA,
        '0',
        '1',
        '0',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'Value, nonce, gas price and gas limit must be unsigned decimal integer strings, the call target an EVM address, and the calldata 0x hex.',
    });
  });

  it('rejects an invalid mnemonic', async () => {
    expect(
      await signEvmCallOffline(
        'eth',
        'abandon abandon',
        '',
        DEPOSIT_TO,
        DEPOSIT_VALUE,
        DEPOSIT_DATA,
        '0',
        '1',
        '180000',
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-mnemonic',
      reason: 'Invalid mnemonic.',
    });
  });
});

describe('W-01: EIP-1559 signing (audit fix)', () => {
  const TO = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
  const USDC = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';

  it('evmFeeFields: type 2 with the tier fees, zero tip without a priority fee, legacy for a zero priority fee or a legacy-only chain', () => {
    expect(evmFeeFields('eth', '30000000000', '2000000000')).toEqual({
      kind: 'eip1559',
      maxFeePerGas: 30000000000n,
      maxPriorityFeePerGas: 2000000000n,
    });
    expect(evmFeeFields('eth', '30000000000')).toEqual({
      kind: 'eip1559',
      maxFeePerGas: 30000000000n,
      maxPriorityFeePerGas: 0n,
    });
    // A zero priority fee means the fee market reported no priority
    // fee at all (adapter fell back to a gas price): legacy.
    expect(evmFeeFields('eth', '30000000000', '0')).toEqual({
      kind: 'legacy',
      gasPrice: 30000000000n,
    });
    // Theta is flagged legacy-only in the registry: the flag wins
    // even when a priority fee is supplied.
    expect(evmFeeFields('theta', '30000000000', '2000000000')).toEqual({
      kind: 'legacy',
      gasPrice: 30000000000n,
    });
  });

  it('signEvmOffline signs type 2 with the tier max fee and priority fee', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'eth',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '30000000000',
      { maxPriorityFeePerGasWei: '2000000000' },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    // The acceptance check: the signed bytes start with 0x02.
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(30000000000n);
    expect(parsed.maxPriorityFeePerGas).toBe(2000000000n);
    expect(parsed.gasPrice).toBeUndefined();
    expect(parsed.gas).toBe(21000n);
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 1,
      }),
    ).resolves.toEqual({ ok: true });
  });

  it('signEvmOffline falls back to legacy on Theta (registry flag)', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'theta',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
      { maxPriorityFeePerGasWei: '2000000000' },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.signedTxHex.startsWith('0x02')).toBe(false);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.type).toBe('legacy');
    expect(parsed.gasPrice).toBe(20000000000n);
    expect(parsed.chainId).toBe(361);
    await expect(
      verifyEthSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: TO,
        amountBaseUnits: '10000000000000000',
        nonce: '0',
        chainId: 361,
      }),
    ).resolves.toEqual({ ok: true });
  });

  it('signEvmOffline falls back to legacy when the priority fee is zero', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'eth',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
      { maxPriorityFeePerGasWei: '0' },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.signedTxHex.startsWith('0x02')).toBe(false);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.type).toBe('legacy');
    expect(parsed.gasPrice).toBe(20000000000n);
  });

  it('signEvmOffline takes the gas limit from options', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'eth',
      mnemonic,
      '',
      TO,
      '10000000000000000',
      '0',
      '20000000000',
      { gasLimitBaseUnits: '50000' },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.gas).toBe(50000n);
  });

  it('signEvmOffline refuses a non-positive gas limit option', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmOffline('eth', mnemonic, '', TO, '1000', '0', '1', {
        gasLimitBaseUnits: '0',
      }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Gas limit must be a positive decimal integer string.',
    });
  });

  it('signEvmTokenOffline signs type 2 with the tier fees and the estimated limit', async () => {
    const mnemonic = await createWallet();
    const signed = await signEvmTokenOffline(
      'eth',
      mnemonic,
      '',
      USDC,
      TO,
      '25000000',
      '3',
      '20000000000',
      { maxPriorityFeePerGasWei: '1500000000', gasLimitBaseUnits: '65000' },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.type).toBe('eip1559');
    expect(parsed.maxFeePerGas).toBe(20000000000n);
    expect(parsed.maxPriorityFeePerGas).toBe(1500000000n);
    expect(parsed.gas).toBe(65000n);
    // The verifier accepts the signed tx when the intent carries
    // the estimated limit, and rejects it against the fixed limit.
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: USDC,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
        gasLimitBaseUnits: '65000',
      }),
    ).resolves.toEqual({ ok: true });
    await expect(
      verifyEvmTokenSignedTx(signed.signedTxHex, {
        from: signed.from,
        contract: USDC,
        to: TO,
        amountBaseUnits: '25000000',
        nonce: '3',
        chainId: 1,
      }),
    ).resolves.toEqual({
      ok: false,
      reason:
        'Signed token transaction gas limit does not match the signing intent.',
    });
  });
});

describe('W-02: gas estimation in the send preview (audit fix)', () => {
  const FROM = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
  const CONTRACT = '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48';
  const EOA = '0x0000000000000000000000000000000000000002';

  /**
   * ETH adapter stub with a controllable eth_estimateGas result and
   * eth_getCode result. `estimateGas` null means the estimate RPC
   * fails; `hasEstimator` false means the adapter has no estimator
   * at all. The flat fee is 20 Gwei x 21000 in every case.
   */
  function w02EthAdapter(
    estimateGas: bigint | null,
    code = '0x',
    hasEstimator = true,
  ): ChainAdapter {
    return {
      chain: 'eth',
      networkId: 'test',
      getBalance: async () => ({
        status: 'ok',
        data: {
          chain: 'eth',
          address: 'stub',
          networkId: 'test',
          valueBaseUnits: '10000000000000000000',
          decimals: 18,
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      getHistory: async () => ({
        status: 'ok',
        data: [],
        source: 'stub',
        fetchedAt: 0,
      }),
      estimateFee: async () => ({
        status: 'ok',
        data: {
          chain: 'eth',
          networkId: 'test',
          feeBaseUnits: '420000000000000',
          unit: 'wei',
          note: 'stub fee',
          source: 'stub',
          fetchedAt: 0,
        },
        source: 'stub',
        fetchedAt: 0,
      }),
      ...(hasEstimator
        ? {
            estimateCallGas: async () =>
              estimateGas === null
                ? { status: 'error', reason: 'estimate failed' }
                : {
                    status: 'ok',
                    data: { gasLimitBaseUnits: estimateGas.toString() },
                    source: 'stub',
                    fetchedAt: 0,
                  },
            getCode: async () => ({
              status: 'ok',
              data: { code },
              source: 'stub',
              fetchedAt: 0,
            }),
          }
        : {}),
      getTxInputs: async () => ({
        status: 'ok',
        data: { kind: 'nonce', nonce: 0 },
        source: 'stub',
        fetchedAt: 0,
      }),
      broadcast: async (): Promise<never> => {
        throw new Error('disabled');
      },
    };
  }

  it('preview uses the estimate plus margin for a contract recipient', async () => {
    registerAdapter(w02EthAdapter(50000n, '0x60006000'));
    const preview = await previewSendAmount('eth', FROM, CONTRACT, '0.01');
    expect(preview.ok).toBe(true);
    if (!preview.ok) return;
    // 50,000 estimated + 20% margin = 60,000; fee is 20 Gwei x 60,000.
    expect(preview.gasLimitBaseUnits).toBe('60000');
    expect(preview.maxFeePerGasWei).toBe('20000000000');
    expect(preview.feeBaseUnits).toBe('1200000000000000');
    expect(preview.feeNote).toContain('60000 gas');
    expect(preview.feeNote).toContain('recipient is a contract');
  });

  it('preview raises the limit above 21000 for an Arbitrum-style estimate', async () => {
    // Live Arbitrum One probe (2026-11-30): a plain transfer
    // estimates 21,893 gas, not 21,000 — the L1 data component.
    registerAdapter(w02EthAdapter(21893n, '0x'));
    const preview = await previewSendAmount('eth', FROM, EOA, '0.01');
    expect(preview.ok).toBe(true);
    if (!preview.ok) return;
    // 21,893 + 20% margin = 26,271 (integer division floors).
    expect(preview.gasLimitBaseUnits).toBe('26271');
    expect(preview.feeBaseUnits).toBe('525420000000000');
  });

  it('preview refuses when the estimate exceeds the cap', async () => {
    registerAdapter(w02EthAdapter(9000000n, '0x'));
    const preview = await previewSendAmount('eth', FROM, EOA, '0.01');
    expect(preview).toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'The network estimates this send needs 10800000 gas, above the 10000000 limit this wallet will sign.',
    });
  });

  it('preview refuses when the estimate fails for a contract recipient', async () => {
    registerAdapter(w02EthAdapter(null, '0x60006000'));
    const preview = await previewSendAmount('eth', FROM, CONTRACT, '0.01');
    expect(preview.ok).toBe(false);
    if (preview.ok) return;
    expect(preview.code).toBe('adapter-unavailable');
    expect(preview.reason).toContain('could not estimate gas');
  });

  it('preview falls back to 21000 when the estimate fails for an EOA', async () => {
    registerAdapter(w02EthAdapter(null, '0x'));
    const preview = await previewSendAmount('eth', FROM, EOA, '0.01');
    expect(preview.ok).toBe(true);
    if (!preview.ok) return;
    expect(preview.gasLimitBaseUnits).toBe('21000');
    expect(preview.feeBaseUnits).toBe('420000000000000');
    expect(preview.feeNote).toContain('gas estimate unavailable');
  });

  it('preview falls back to 21000 when the adapter has no estimator', async () => {
    registerAdapter(w02EthAdapter(null, '0x', false));
    const preview = await previewSendAmount('eth', FROM, EOA, '0.01');
    expect(preview.ok).toBe(true);
    if (!preview.ok) return;
    expect(preview.gasLimitBaseUnits).toBe('21000');
    expect(preview.feeBaseUnits).toBe('420000000000000');
  });

  it('simulateSend surfaces the estimated limit for the signer', async () => {
    registerAdapter(w02EthAdapter(50000n, '0x60006000'));
    const simulation = await simulateSend('eth', FROM, CONTRACT, '0.01');
    expect(simulation.ok).toBe(true);
    if (!simulation.ok) return;
    expect(simulation.gasLimitBaseUnits).toBe('60000');
    expect(simulation.maxFeePerGasWei).toBe('20000000000');
  });

  it('the signer uses the preview estimated limit', async () => {
    registerAdapter(w02EthAdapter(50000n, '0x60006000'));
    const preview = await previewSendAmount('eth', FROM, CONTRACT, '0.01');
    expect(preview.ok).toBe(true);
    if (!preview.ok || preview.gasLimitBaseUnits === undefined) return;
    const mnemonic = await createWallet();
    const signed = await signEvmOffline(
      'eth',
      mnemonic,
      '',
      CONTRACT,
      preview.amountBaseUnits,
      '0',
      preview.maxFeePerGasWei ?? '20000000000',
      {
        maxPriorityFeePerGasWei: '1000000000',
        gasLimitBaseUnits: preview.gasLimitBaseUnits,
      },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.signedTxHex.startsWith('0x02')).toBe(true);
    const parsed = parseTransaction(signed.signedTxHex);
    expect(parsed.gas).toBe(60000n);
    expect(parsed.maxFeePerGas).toBe(20000000000n);
    expect(parsed.maxPriorityFeePerGas).toBe(1000000000n);
  });

  it('estimateEvmSendGas refuses an over-cap estimate and falls back for an EOA', async () => {
    const adapter = w02EthAdapter(9000000n, '0x');
    const overCap = await estimateEvmSendGas({
      adapter,
      from: FROM,
      to: EOA,
      valueBaseUnits: '10000000000000000',
      data: '0x',
      fallbackGasLimit: 21000n,
    });
    expect(overCap).toEqual({
      ok: false,
      code: 'invalid-input',
      reason:
        'The network estimates this send needs 10800000 gas, above the 10000000 limit this wallet will sign.',
    });
    const eoaFallback = await estimateEvmSendGas({
      adapter: w02EthAdapter(null, '0x'),
      from: FROM,
      to: EOA,
      valueBaseUnits: '10000000000000000',
      data: '0x',
      fallbackGasLimit: 21000n,
    });
    expect(eoaFallback).toEqual({
      ok: true,
      gasLimitBaseUnits: '21000',
      estimated: false,
      contractRecipient: false,
    });
  });

  it('token preview uses the estimate for an ERC-20 transfer', async () => {
    registerAdapter(w02EthAdapter(65000n, '0x'));
    const usdc = DEFAULT_TOKENS.find(
      (token) => token.chain === 'eth' && token.symbol === 'USDC',
    )!;
    const preview = await previewTokenSendAmount(
      'eth',
      usdc,
      FROM,
      EOA,
      '25',
      '25000000',
    );
    expect(preview.ok).toBe(true);
    if (!preview.ok) return;
    // 65,000 estimated + 20% margin = 78,000; fee is 20 Gwei x 78,000.
    expect(preview.gasLimitBaseUnits).toBe('78000');
    expect(preview.maxFeePerGasWei).toBe('20000000000');
    expect(preview.feeBaseUnits).toBe('1560000000000000');
    expect(preview.feeNote).toContain('78000 gas');
  });

  it('token preview refuses when the estimate fails for a contract token recipient', async () => {
    registerAdapter(w02EthAdapter(null, '0x60006000'));
    const usdc = DEFAULT_TOKENS.find(
      (token) => token.chain === 'eth' && token.symbol === 'USDC',
    )!;
    const preview = await previewTokenSendAmount(
      'eth',
      usdc,
      FROM,
      CONTRACT,
      '25',
      '25000000',
    );
    expect(preview.ok).toBe(false);
    if (preview.ok) return;
    expect(preview.code).toBe('adapter-unavailable');
  });
});
describe('W-03 receive discovery: signers spend from a chosen receive index', () => {
  const TO_ETH = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';
  const TO_BTC = 'bc1qpsp72plnsqe6e2dvtsetxtww2cz36ztmfxghpd';
  const TO_TRX = 'TJ9VWHMsmZLeA5Xp6WmDLiN4as1eySgB9c';
  const TO_TON = 'UQC7gZvGVdCxZhPAazZj43bagBcSYfNvwQZomejemM5wD3zn';
  const BLOCKHASH = 'FyuXxRoUgru9MrwnmRkfFzZiyZ5WR4JePH98mcqPpgHM';

  it('signEthOffline at index 2 signs with the index-2 key (recovered sender matches)', async () => {
    const mnemonic = await createWallet();
    const expected = (await deriveAddressesAt(mnemonic, '', 0, 2)).eth;
    const signed = await signEthOffline(mnemonic, '', TO_ETH, '10000000000000000', '0', '20000000000', {
      addressIndex: 2,
    });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from.toLowerCase()).toBe(expected.toLowerCase());
    const parsed = parseTransaction(signed.signedTxHex);
    // W-01: ETH signs EIP-1559 (type 2) since the W-01 fix, so the
    // recovery payload uses the EIP-1559 fields (the legacy gasPrice
    // form cannot infer a type from a type-2 tx and throws
    // InvalidSerializableTransactionError). Same pattern as the W-01
    // tests above.
    const payload = serializeTransaction({
      chainId: 1,
      nonce: parsed.nonce,
      type: 'eip1559',
      maxFeePerGas: parsed.maxFeePerGas,
      maxPriorityFeePerGas: parsed.maxPriorityFeePerGas,
      gas: parsed.gas,
      to: parsed.to,
      value: parsed.value,
      data: parsed.data ?? '0x',
    });
    const recovered = await recoverAddress({
      hash: keccak256(payload),
      signature: {
        r: parsed.r as `0x${string}`,
        s: parsed.s as `0x${string}`,
        yParity: Number(parsed.yParity),
      },
    });
    expect(recovered.toLowerCase()).toBe(expected.toLowerCase());
    // WASM derivation + signing is slow on the 1.5-CPU sandbox; the
    // file's existing slow signing tests carry the same 60 s budget
    // (see the ERC-20 multi-chain test below).
  }, 60000);

  it('signBtcOffline at index 2 spends the index-2 address and returns change to it', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddressesAt(mnemonic, '', 0, 2)).btc;
    const fakeTxid = createHash('sha256')
      .update('w03-btc-index-2-utxo')
      .digest('hex');
    const signed = await signBtcOffline(
      mnemonic,
      '',
      TO_BTC,
      '50000',
      [{ txid: fakeTxid, vout: 0, valueBaseUnits: '100000' }],
      '10',
      from,
      { addressIndex: 2 },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    const parsed = parseBtcRawTx(signed.signedTxHex);
    const core = await loadCore();
    const scriptHex = (address: string): string =>
      Buffer.from(
        core.BitcoinScript.lockScriptForAddress(address, core.CoinType.bitcoin).data(),
      ).toString('hex');
    expect(parsed.outputs).toContainEqual({ value: 50000n, scriptHex: scriptHex(TO_BTC) });
    expect(parsed.outputs).toContainEqual({ value: 48590n, scriptHex: scriptHex(from) });
  }, 60000);

  it('signTrxOffline at index 2 spends from the index-2 TRON address', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddressesAt(mnemonic, '', 0, 2)).trx;
    const signed = await signTrxOffline(mnemonic, '', TO_TRX, '1000000', {
      timestamp: Date.now(),
      number: 1,
      txTrieRoot: '00'.repeat(32),
      parentHash: '00'.repeat(32),
      witnessAddress: from,
    }, { addressIndex: 2 });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    const json = JSON.parse(signed.signedTxJson) as {
      raw_data: { contract: { parameter: { value: { owner_address: string } } }[] };
      raw_data_hex: string;
      signature: string[];
    };
    const contract = json.raw_data.contract[0];
    expect(contract).toBeDefined();
    if (contract === undefined) return;
    expect(contract.parameter.value.owner_address).toBe(
      bytesToHex(tronAddressToBytes(from)).slice(2),
    );
  }, 60000);

  it('signTonOffline at index 2 reports the index-2 TON address as sender', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddressesAt(mnemonic, '', 0, 2)).ton;
    const signed = await signTonOffline(mnemonic, '', TO_TON, '1000000000', 0, {
      addressIndex: 2,
    });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
  }, 60000);

  it('signSolOffline at index 2 signs with the index-2 key (fee payer matches)', async () => {
    const mnemonic = await createWallet();
    const from = (await deriveAddressesAt(mnemonic, '', 0, 2)).sol;
    const recipient = (await deriveAddresses(await createWallet(), '')).sol;
    const signed = await signSolOffline(mnemonic, '', recipient, '1000000', BLOCKHASH, {
      addressIndex: 2,
    });
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from).toBe(from);
    const parsed = Transaction.from(Buffer.from(signed.signedTxBase64, 'base64'));
    expect(parsed.verifySignatures()).toBe(true);
    expect(parsed.feePayer?.toBase58()).toBe(from);
  }, 60000);

  it('refuses a non-integer or negative receive index before any derivation', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEthOffline(mnemonic, '', TO_ETH, '1000', '0', '1', { addressIndex: -1 }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    });
    expect(
      await signEthOffline(mnemonic, '', TO_ETH, '1000', '0', '1', { addressIndex: 1.5 }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    });
    // 1A-F37: 2^31 is outside the valid BIP-32 range.
    expect(
      await signEthOffline(mnemonic, '', TO_ETH, '1000', '0', '1', { addressIndex: 0x80000000 }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    });
    expect(
      await signBtcOffline(
        mnemonic,
        '',
        TO_BTC,
        '1000',
        [{ txid: '00'.repeat(32), vout: 0, valueBaseUnits: '100000' }],
        '1',
        TO_BTC,
        { addressIndex: -1 },
      ),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    });
  });
});

describe('W-03 follow-up: swap/refuel call signers spend from a chosen receive index', () => {
  const ROUTER = '0x6a000f20005980200259b80c5102003040001068';
  const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
  const DATA = '0x876a02f60000000000000000000000000000000000000000000000000000000000000000';
  const DEPOSIT_TO = '0x2a37D63EAdFe4b4682a3c28C1c2cD4F109Cc2762';
  const DEPOSIT_DATA =
    '0xc9630cb00000000000000000000000000000000000000000000000000000000000000036eafd154aed18c7b98205d008dd21f5de29122042000000000000000000000000';
  const DEPOSIT_VALUE = '5000000000000000';

  it('signEvmCalldataOffline at index 2 signs the swap with the index-2 key (recovered sender matches)', async () => {
    const mnemonic = await createWallet();
    const expected = (await deriveAddressesAt(mnemonic, '', 0, 2)).eth;
    const signed = await signEvmCalldataOffline(
      'eth',
      mnemonic,
      '',
      ROUTER,
      '100000000000000000',
      DATA,
      '0',
      '215013',
      '100579361',
      { recipient: RECIPIENT, addressIndex: 2 },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from.toLowerCase()).toBe(expected.toLowerCase());
    const parsed = parseTransaction(signed.signedTxHex);
    // W-01: the swap signer is type 2, so the recovery payload uses
    // the EIP-1559 fields (same pattern as the W-03 signEthOffline
    // test above).
    const payload = serializeTransaction({
      chainId: 1,
      nonce: parsed.nonce,
      type: 'eip1559',
      maxFeePerGas: parsed.maxFeePerGas,
      maxPriorityFeePerGas: parsed.maxPriorityFeePerGas,
      gas: parsed.gas,
      to: parsed.to,
      value: parsed.value,
      data: parsed.data ?? '0x',
    });
    const recovered = await recoverAddress({
      hash: keccak256(payload),
      signature: {
        r: parsed.r as `0x${string}`,
        s: parsed.s as `0x${string}`,
        yParity: Number(parsed.yParity),
      },
    });
    expect(recovered.toLowerCase()).toBe(expected.toLowerCase());
  }, 60000);

  it('signEvmCallOffline at index 2 signs the refuel deposit with the index-2 key', async () => {
    const mnemonic = await createWallet();
    const expected = (await deriveAddressesAt(mnemonic, '', 0, 2)).eth;
    const signed = await signEvmCallOffline(
      'eth',
      mnemonic,
      '',
      DEPOSIT_TO,
      DEPOSIT_VALUE,
      DEPOSIT_DATA,
      '3',
      '20000000000',
      '180000',
      { addressIndex: 2 },
    );
    expect(signed.ok).toBe(true);
    if (!signed.ok) return;
    expect(signed.from.toLowerCase()).toBe(expected.toLowerCase());
    // The in-module verifier accepts the signed tx against its intent
    // with the index-2 sender.
    await expect(
      verifyEvmCallSignedTx(signed.signedTxHex, {
        from: signed.from,
        to: DEPOSIT_TO,
        valueBaseUnits: DEPOSIT_VALUE,
        data: DEPOSIT_DATA,
        nonce: '3',
        chainId: 1,
        gasLimitBaseUnits: '180000',
      }),
    ).resolves.toEqual({ ok: true });
  }, 60000);

  it('both call signers refuse a non-integer or negative receive index before any derivation', async () => {
    const mnemonic = await createWallet();
    expect(
      await signEvmCalldataOffline('eth', mnemonic, '', ROUTER, '1000', DATA, '0', '215013', '1', {
        addressIndex: -1,
      }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    });
    expect(
      await signEvmCallOffline('eth', mnemonic, '', DEPOSIT_TO, DEPOSIT_VALUE, DEPOSIT_DATA, '0', '1', '180000', {
        addressIndex: 1.5,
      }),
    ).toEqual({
      ok: false,
      code: 'invalid-input',
      reason: 'Invalid receive address index.',
    });
  });
});

describe('signed Tron JSON raw-size cap (Iter50)', () => {
  it('fails verification on an oversized signed transaction', () => {
    const huge = 'x'.repeat(1_100_000);
    expect(
      verifyTrxSignedTx(huge, {
        from: 'TFrom',
        to: 'TTo',
        amountBaseUnits: '1',
        txId: 'abc',
      }).ok,
    ).toBe(false);
    expect(
      verifyTrc20SignedTx(huge, {
        from: 'TFrom',
        to: 'TTo',
        amountBaseUnits: '1',
        tokenContract: 'TContract',
        txId: 'abc',
      }).ok,
    ).toBe(false);
  });
});
