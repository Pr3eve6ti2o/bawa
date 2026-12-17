import { describe, expect, it } from 'vitest';
import { isValidStarknetAddress } from '../engine/starknet-derive';
import {
  CUSTOM_TOKENS_KEY,
  DEFAULT_ENABLED_CHAINS,
  DEFAULT_TOKENS,
  ENABLED_CHAINS_KEY,
  addCustomTokenToList,
  removeCustomTokenFromList,
  detectTokenAddressKind,
  isDuplicateToken,
  isVerifiedToken,
  orderAssetsByBalance,
  readCustomTokens,
  readEnabledChains,
  resolveTokenByTickerOrName,
  resolveTokensByContract,
  shortContract,
  tokenKey,
  tokenSlug,
  verificationSourceOf,
  tokenKeyOf,
  tokenStandardFor,
  validateEvmContractAddress,
  validateSolMintAddress,
  validateTokenMetadata,
  validateTonJettonAddress,
  validateTronContractAddress,
  writeCustomTokens,
  writeEnabledChains,
  type TokenRecord,
  type TokenStore,
} from './tokens';

function memoryStore(initial: Record<string, string> = {}): TokenStore {
  const data = { ...initial };
  return {
    getItem: (key: string) => (key in data ? data[key]! : null),
    setItem: (key: string, value: string) => {
      data[key] = value;
    },
  };
}

const USDC: TokenRecord = {
  chain: 'eth',
  contract: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
  name: 'USD Coin',
  symbol: 'USDC',
  decimals: 6,
  coingeckoId: 'usd-coin',
  addedAtMs: 0,
};


describe('DEFAULT_TOKENS — UI/UX fixes, item 18', () => {
  // The 8 original defaults + 13 verified primaries (item 18):
  // SPL USDC + Jetton USDT (item 13, live-verified in CDP), WETH on
  // Ethereum, USDC/USDT(0) on Polygon/Arbitrum/Optimism/Base/Avalanche
  // and USDT on BNB Smart Chain. Every contract, name, symbol and
  // decimals below was verified live on-chain (eth_call / Solana RPC /
  // TonAPI) and against the CoinGecko contract endpoint, 2026-11-23.
  const EXPECTED_NEW = [
    {
      chain: 'sol',
      contract: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
    },
    {
      // Polish lane F1 (Swap S15, 2026-11-29): Solana USDT — LI.FI
      // live list + Solana RPC mint check (see tokens.ts).
      chain: 'sol',
      contract: 'Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 6,
      coingeckoId: 'tether',
    },
    {
      chain: 'ton',
      contract: 'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      name: 'Tether USD',
      symbol: 'USD₮',
      decimals: 6,
      coingeckoId: 'tether',
    },
    {
      chain: 'eth',
      contract: '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2',
      name: 'Wrapped Ether',
      symbol: 'WETH',
      decimals: 18,
      coingeckoId: 'weth',
    },
    {
      chain: 'matic',
      contract: '0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
    },
    {
      chain: 'matic',
      contract: '0xc2132D05D31c914a87C6611C10748AEb04B58e8F',
      name: 'USDT0',
      symbol: 'USDT0',
      decimals: 6,
      coingeckoId: 'usdt0',
    },
    {
      chain: 'arb',
      contract: '0xaf88d065e77c8cC2239327C5EDb3A432268e5831',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
    },
    {
      chain: 'arb',
      contract: '0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9',
      name: 'USD₮0',
      symbol: 'USD₮0',
      decimals: 6,
      coingeckoId: 'usdt0',
    },
    {
      chain: 'op',
      contract: '0x0b2C639c533813f4Aa9D7837CAf62653d097Ff85',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
    },
    {
      chain: 'op',
      contract: '0x94b008aA00579c1307B0EF2c499aD98a8ce58e58',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 6,
      coingeckoId: 'bridged-usdt',
    },
    {
      chain: 'base',
      contract: '0xfde4C96c8593536E31F229EA8f37b2ADa2699bb2',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 6,
      coingeckoId: 'l2-standard-bridged-usdt-base',
    },
    {
      chain: 'avax',
      contract: '0xB97EF9Ef8734C71904D8002F8b6Bc66Dd9c48a6E',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
    },
    {
      chain: 'avax',
      contract: '0x9702230A8Ea53601f5cD2dc00fDBc13d4dF4A8c7',
      name: 'TetherToken',
      symbol: 'USDt',
      decimals: 6,
      coingeckoId: 'tether',
    },
    {
      chain: 'bsc',
      contract: '0x55d398326f99059fF775485246999027B3197955',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 18,
      coingeckoId: 'binance-bridged-usdt-bnb-smart-chain',
    },
    {
      chain: 'starknet',
      contract: '0x049d36570d4e46f48e99674bd3fcc84644ddd6b96f7c741b1562b82f9e004dc7',
      name: 'Ether',
      symbol: 'ETH',
      decimals: 18,
      coingeckoId: 'ethereum',
    },
  ] as const;

  it('holds 23 verified defaults (8 original + 13 item-18 primaries + Solana USDT + Starknet ETH)', () => {
    expect(DEFAULT_TOKENS).toHaveLength(23);
    for (const expected of EXPECTED_NEW) {
      const found = DEFAULT_TOKENS.find(
        (token) => tokenKeyOf(token) === tokenKey(expected.chain, expected.contract),
      );
      expect(found).toMatchObject({
        chain: expected.chain,
        contract: expected.contract,
        name: expected.name,
        symbol: expected.symbol,
        decimals: expected.decimals,
        coingeckoId: expected.coingeckoId,
      });
    }
  });

  it('has no duplicate defaults and every contract is valid for its chain', () => {
    const keys = DEFAULT_TOKENS.map((token) => tokenKeyOf(token));
    expect(new Set(keys).size).toBe(keys.length);
    for (const token of DEFAULT_TOKENS) {
      expect(token.coingeckoId).not.toBeNull();
      if (token.chain === 'sol') {
        expect(validateSolMintAddress(token.contract).ok).toBe(true);
      } else if (token.chain === 'ton') {
        expect(validateTonJettonAddress(token.contract).ok).toBe(true);
      } else if (token.chain === 'trx') {
        expect(validateTronContractAddress(token.contract).ok).toBe(true);
      } else if (token.chain === 'starknet') {
        // A Starknet contract is 0x + up to 64 hex — not an EVM
        // address, so it validates by the Starknet rule, not viem's.
        expect(isValidStarknetAddress(token.contract)).toBe(true);
      } else {
        expect(validateEvmContractAddress(token.contract).ok).toBe(true);
      }
      expect(isDuplicateToken(DEFAULT_TOKENS, token.chain, token.contract)).toBe(true);
    }
  });
});

describe('tokenStandardFor — UI/UX fixes, item 13', () => {
  it('offers SPL on Solana and Jetton on TON', () => {
    expect(tokenStandardFor('sol')).toEqual({ standard: 'spl' });
    expect(tokenStandardFor('ton')).toEqual({ standard: 'jetton' });
  });

  it('still offers ERC-20 on every EVM chain and TRC-20 on TRON', () => {
    for (const chain of [
      'eth',
      'bsc',
      'matic',
      'arb',
      'op',
      'base',
      'avax',
      'gnosis',
      'celo',
      'linea',
      'mantle',
      'scroll',
      'opbnb',
      'metis',
      'aurora',
      'fantom',
    ] as const) {
      expect(tokenStandardFor(chain)).toEqual({ standard: 'erc20' });
    }
    expect(tokenStandardFor('trx')).toEqual({ standard: 'trc20' });
  });

  it('keeps native-coin-only chains unselectable', () => {
    for (const chain of ['btc', 'ltc', 'doge'] as const) {
      expect(tokenStandardFor(chain)).toEqual({
        standard: null,
        reason: 'Native coin only',
      });
    }
  });
});

describe('validateSolMintAddress — UI/UX fixes, item 13', () => {
  it('accepts the USDC mint', () => {
    expect(
      validateSolMintAddress(
        'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      ),
    ).toEqual({
      ok: true,
      normalized: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
    });
  });

  it('rejects bad base58, short and over-long mints without touching the network', () => {
    // A 43-char base58 string can still decode to 32 bytes (the USDC
    // mint minus its last char does), so the short/over-long cases use
    // vectors whose decoded byte length is provably wrong: all-'1'
    // collapses to one zero byte, all-'z' overflows to 33 bytes.
    for (const bad of [
      '',
      '1'.repeat(43),
      'z'.repeat(45),
      'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1O', // 'O' is not base58
      '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48', // an EVM address, not a mint
    ]) {
      const result = validateSolMintAddress(bad);
      expect(result.ok).toBe(false);
      if (!result.ok) expect(result.error).toContain('Solana mint');
    }
  });
});

describe('validateTonJettonAddress — UI/UX fixes, item 13', () => {
  it('accepts the USDT jetton master and the raw form', () => {
    expect(
      validateTonJettonAddress(
        'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      ).ok,
    ).toBe(true);
    expect(
      validateTonJettonAddress(`0:${'ab'.repeat(32)}`).ok,
    ).toBe(true);
  });

  it('rejects short, garbage and wrong-prefix addresses', () => {
    for (const bad of [
      '',
      'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sD', // 47 chars
      'EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs!', // '!' is not base64
      '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48', // an EVM address
      '1:ab', // bad workchain/hash shape
    ]) {
      const result = validateTonJettonAddress(bad);
      expect(result.ok).toBe(false);
      if (!result.ok) expect(result.error).toContain('Jetton');
    }
  });
});

describe('validateTokenMetadata — UI/UX fixes, item 13', () => {
  it('accepts a real non-ASCII symbol (TON USDT is USD₮ on TonAPI)', () => {
    expect(validateTokenMetadata('Tether USD', 'USD₮', 6)).toBeNull();
  });

  it('still rejects an empty, whitespace or control-character symbol', () => {
    expect(validateTokenMetadata('Tether USD', '', 6)).not.toBeNull();
    expect(validateTokenMetadata('Tether USD', 'US DT', 6)).not.toBeNull();
    expect(validateTokenMetadata('Tether USD', 'US\u0001DT', 6)).not.toBeNull();
  });
});

describe('orderAssetsByBalance', () => {
  // Item 20: how top wallets order a token list — non-zero balances
  // first (highest fiat value first), zero balances below in registry
  // order, nothing hidden when nothing has a balance.
  const asset = (
    key: string,
    hasBalance: boolean,
    fiatMinorUnits: number | null,
  ) => ({ key, hasBalance, fiatMinorUnits });

  it('puts non-zero balances first, highest fiat value first', () => {
    const ordered = orderAssetsByBalance([
      asset('zero-a', false, null),
      asset('small', true, 100),
      asset('big', true, 5000),
      asset('zero-b', false, null),
    ]);
    expect(ordered.map((a) => a.key)).toEqual([
      'big',
      'small',
      'zero-a',
      'zero-b',
    ]);
  });

  it('keeps registry order when nothing has a balance', () => {
    const ordered = orderAssetsByBalance([
      asset('first', false, null),
      asset('second', false, null),
      asset('third', false, null),
    ]);
    expect(ordered.map((a) => a.key)).toEqual(['first', 'second', 'third']);
  });

  it('puts a non-zero balance without a price above zero balances', () => {
    const ordered = orderAssetsByBalance([
      asset('zero', false, null),
      asset('priceless', true, null),
    ]);
    expect(ordered.map((a) => a.key)).toEqual(['priceless', 'zero']);
  });

  it('does not mutate the input list', () => {
    const input = [asset('a', true, 1), asset('b', false, null)];
    const snapshot = [...input];
    orderAssetsByBalance(input);
    expect(input).toEqual(snapshot);
  });
});
// Restored from Lane A (uiux-a-layout): unit coverage the B-side
// rewrite of this file dropped. Lane A tokenStandardFor and
// DEFAULT_TOKENS describes are NOT restored — B supersedes them
// (SPL/Jetton support, item 13; 22 default tokens, item 18).

describe('isVerifiedToken', () => {
  // Verified-tick rule (token gaps, item 2): a token is official when it
  // is one of the curated in-repo defaults — verified twice (in-repo +
  // live CoinGecko) — or when its contract resolved to a real CoinGecko
  // listing at add time (coingeckoId set by the contract endpoint). A
  // user-added token by raw contract with no CoinGecko listing gets no
  // tick. (Uniswap token-list pattern: membership in a curated list is
  // the verification; Trust Wallet assets pattern: a reviewed listing
  // with logo + info.json is the verification.)
  it('marks every default token verified', () => {
    for (const token of DEFAULT_TOKENS) {
      expect(isVerifiedToken(token)).toBe(true);
    }
  });

  it('marks a user-added token verified when CoinGecko listed its contract', () => {
    const added: TokenRecord = {
      chain: 'eth',
      contract: '0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2',
      name: 'Wrapped Ether',
      symbol: 'WETH',
      decimals: 18,
      coingeckoId: 'weth',
      addedAtMs: 1,
    };
    expect(isVerifiedToken(added)).toBe(true);
  });

  it('does not mark a user-added token verified when CoinGecko has no listing for it', () => {
    const added: TokenRecord = {
      chain: 'eth',
      contract: '0x0000000000000000000000000000000000000001',
      name: 'Unknown Token',
      symbol: 'UNKN',
      decimals: 18,
      coingeckoId: null,
      addedAtMs: 1,
    };
    expect(isVerifiedToken(added)).toBe(false);
  });

  // Lane A (token-verify): a trusted list other than CoinGecko verifies
  // too — a memecoin with a real 1inch / Jupiter / Uniswap / PancakeSwap
  // listing is Verified, while a copycat contract with the same
  // name/symbol and no listing is not.
  it('marks a user-added token verified when a trusted list holds its contract', () => {
    const added: TokenRecord = {
      chain: 'eth',
      contract: '0x1e6bb68acec8fefbd87d192be09bb274170a0548',
      name: 'Aave interest bearing AMPL',
      symbol: 'aAMPL',
      decimals: 9,
      coingeckoId: null,
      addedAtMs: 1,
      verifiedSource: 'one-inch',
    };
    expect(isVerifiedToken(added)).toBe(true);
  });

  it('does not mark a copycat verified even when it copies a listed token', () => {
    const copycat: TokenRecord = {
      chain: 'sol',
      contract: 'BonkUg9t46HnxF4erZzmnB4Ae6oEcDS4V66zqUoUhwWY',
      name: 'Bonk',
      symbol: 'Bonk',
      decimals: 5,
      coingeckoId: null,
      addedAtMs: 1,
      verifiedSource: null,
    };
    expect(isVerifiedToken(copycat)).toBe(false);
  });
});

describe('verificationSourceOf', () => {
  it('prefers the recorded source, then the CoinGecko id, then curation', () => {
    const listed: TokenRecord = {
      chain: 'eth',
      contract: '0x1e6bb68acec8fefbd87d192be09bb274170a0548',
      name: 'Aave interest bearing AMPL',
      symbol: 'aAMPL',
      decimals: 9,
      coingeckoId: null,
      addedAtMs: 1,
      verifiedSource: 'one-inch',
    };
    expect(verificationSourceOf(listed)).toBe('one-inch');
    const legacy: TokenRecord = {
      ...listed,
      verifiedSource: undefined,
      coingeckoId: 'usd-coin',
    };
    expect(verificationSourceOf(legacy)).toBe('coingecko');
    expect(verificationSourceOf(DEFAULT_TOKENS[0]!)).toBe('curated');
    const unverified: TokenRecord = {
      ...listed,
      verifiedSource: null,
      coingeckoId: null,
    };
    expect(verificationSourceOf(unverified)).toBeNull();
  });

  it('round-trips the new record fields through storage', () => {
    const store = new Map<string, string>();
    const record: TokenRecord = {
      chain: 'sol',
      contract: 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263',
      name: 'Bonk',
      symbol: 'Bonk',
      decimals: 5,
      coingeckoId: 'bonk',
      addedAtMs: 1,
      verifiedSource: 'jupiter-strict',
      iconUrl: 'https://raw.githubusercontent.com/trustwallet/assets/e8f61783ac6451fa8b7b1b4f72bf4a9607f6872e/blockchains/solana/assets/DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263/logo.png',
      iconSource: 'trustwallet',
    };
    writeCustomTokens([record], {
      getItem: (key: string) => store.get(key) ?? null,
      setItem: (key: string, value: string) => {
        store.set(key, value);
      },
    });
    const read = readCustomTokens({
      getItem: (key: string) => store.get(key) ?? null,
      setItem: (key: string, value: string) => {
        store.set(key, value);
      },
    });
    expect(read).toHaveLength(1);
    expect(read[0]).toMatchObject({
      verifiedSource: 'jupiter-strict',
      iconSource: 'trustwallet',
    });
    expect(read[0]?.iconUrl).toContain('trustwallet/assets');
  });
});

describe('shortContract', () => {
  it('shortens an EVM contract to first 6 + ellipsis + last 4', () => {
    expect(shortContract('0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48')).toBe(
      '0xA0b8…eB48',
    );
  });

  it('shortens a TRON contract the same way', () => {
    expect(shortContract('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t')).toBe(
      'TR7NHq…Lj6t',
    );
  });

  it('returns a short value unchanged', () => {
    expect(shortContract('0x1234')).toBe('0x1234');
  });
});

describe('resolveTokenByTickerOrName', () => {
  const list: TokenRecord[] = [
    USDC,
    {
      chain: 'trx',
      contract: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 6,
      coingeckoId: 'tether',
      addedAtMs: 0,
    },
    {
      chain: 'base',
      contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
      addedAtMs: 0,
    },
  ];

  it('resolves an exact ticker, case-insensitive, with chain and contract', () => {
    const found = resolveTokenByTickerOrName('usdc', list);
    expect(found).toHaveLength(2);
    expect(found[0]).toMatchObject({ chain: 'eth', symbol: 'USDC' });
    expect(found[1]).toMatchObject({ chain: 'base', symbol: 'USDC' });
  });

  it('resolves by name', () => {
    const found = resolveTokenByTickerOrName('Tether USD', list);
    expect(found).toHaveLength(1);
    expect(found[0]).toMatchObject({ chain: 'trx', symbol: 'USDT' });
  });

  it('resolves a partial ticker or name', () => {
    // 'usd' matches USDC (symbol) and 'Tether USD' (name) alike.
    const found = resolveTokenByTickerOrName('usd', list);
    expect(found).toHaveLength(3);
    expect(found.map((t) => `${t.chain}:${t.symbol}`).sort()).toEqual([
      'base:USDC',
      'eth:USDC',
      'trx:USDT',
    ]);
  });

  it('returns an empty list for a blank query', () => {
    expect(resolveTokenByTickerOrName('   ', list)).toEqual([]);
  });

  it('returns an empty list when nothing resolves — never invents a token', () => {
    expect(resolveTokenByTickerOrName('NOTATOKEN', list)).toEqual([]);
  });
});

describe('resolveTokensByContract', () => {
  const list: TokenRecord[] = [
    USDC,
    {
      chain: 'trx',
      contract: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
      name: 'Tether USD',
      symbol: 'USDT',
      decimals: 6,
      coingeckoId: 'tether',
      addedAtMs: 0,
    },
    {
      chain: 'base',
      contract: '0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913',
      name: 'USD Coin',
      symbol: 'USDC',
      decimals: 6,
      coingeckoId: 'usd-coin',
      addedAtMs: 0,
    },
  ];

  it('finds a token by contract, case-insensitive', () => {
    const found = resolveTokensByContract(
      '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
      list,
    );
    expect(found).toHaveLength(1);
    expect(found[0]).toMatchObject({ chain: 'eth', symbol: 'USDC' });
  });

  it('finds a TRON contract by its base58 address', () => {
    const found = resolveTokensByContract(
      'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
      list,
    );
    expect(found).toHaveLength(1);
    expect(found[0]).toMatchObject({ chain: 'trx', symbol: 'USDT' });
  });

  it('returns one record per chain when the same contract is on several chains', () => {
    // The same EVM contract on eth and base (lowercase vs checksummed
    // in the list) — the caller offers the pick, it never guesses.
    const shared: TokenRecord[] = [
      { ...USDC, chain: 'eth' },
      { ...USDC, chain: 'base' },
    ];
    const found = resolveTokensByContract(USDC.contract, shared);
    expect(found.map((t) => t.chain).sort()).toEqual(['base', 'eth']);
  });

  it('returns one record when the same token appears twice on one chain', () => {
    // U1 (§5.3): a default and a user-added copy of the same token
    // share a chain — a duplicate is not a second chain, and the
    // dialog must not offer it as a pick.
    const doubled: TokenRecord[] = [
      { ...USDC, chain: 'eth' },
      { ...USDC, chain: 'eth', addedAtMs: 1 },
      { ...USDC, chain: 'base' },
    ];
    const found = resolveTokensByContract(USDC.contract, doubled);
    expect(found.map((t) => t.chain).sort()).toEqual(['base', 'eth']);
  });

  it('returns an empty list for an unknown contract or a blank query', () => {
    expect(
      resolveTokensByContract(
        '0x0000000000000000000000000000000000000000',
        list,
      ),
    ).toEqual([]);
    expect(resolveTokensByContract('   ', list)).toEqual([]);
  });
});

describe('detectTokenAddressKind', () => {
  it('detects an EVM contract, checksummed or short or bare-hex', () => {
    expect(
      detectTokenAddressKind('0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48'),
    ).toBe('evm');
    // A short 0x value is a mistyped EVM address, not a ticker.
    expect(detectTokenAddressKind('0xA0b8')).toBe('evm');
    expect(
      detectTokenAddressKind('A0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48'),
    ).toBe('evm');
  });

  it('detects a TRON contract by checksum, and a mistyped one as a TRON attempt', () => {
    expect(detectTokenAddressKind('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t')).toBe(
      'trx',
    );
    expect(detectTokenAddressKind('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6')).toBe(
      'trx',
    );
  });

  it('detects a TON Jetton master in friendly and raw form', () => {
    expect(
      detectTokenAddressKind('EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs'),
    ).toBe('ton');
    expect(detectTokenAddressKind(`0:${'ab'.repeat(32)}`)).toBe('ton');
  });

  it('detects a Solana mint, including one starting with T', () => {
    expect(
      detectTokenAddressKind('EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v'),
    ).toBe('sol');
    // 43 base58 chars decoding to 32 bytes, starting with T — a
    // mint, not a TRON address (no valid TRON checksum).
    expect(
      detectTokenAddressKind('TDvk95qJzNGGG1PhJ3zNYSfc3uAnLKXyVjRmRxcQg24'),
    ).toBe('sol');
    // A short base58 string that decodes to the wrong length is a
    // mistyped mint, and still gets the Solana format error.
    expect(detectTokenAddressKind('EPjFWdd5AufqSSqeM2qN1xzybapC8G4wE')).toBe(
      'sol',
    );
  });

  it('detects native-coin addresses, which have no tokens to add', () => {
    // Bitcoin genesis address: 34 chars, 25-byte decode.
    expect(detectTokenAddressKind('1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa')).toBe(
      'native-coin',
    );
    expect(
      detectTokenAddressKind('bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq'),
    ).toBe('native-coin');
  });

  it('calls a long shapeless string malformed, and short text a name or ticker', () => {
    expect(detectTokenAddressKind('not-a-real-address-at-all-1234567890')).toBe(
      'malformed-address',
    );
    expect(detectTokenAddressKind('sushi')).toBe('name-or-ticker');
    expect(detectTokenAddressKind('USDC')).toBe('name-or-ticker');
    expect(detectTokenAddressKind('')).toBe('name-or-ticker');
    expect(detectTokenAddressKind('   ')).toBe('name-or-ticker');
  });
});

describe('tokenKey', () => {
  it('normalises EVM contracts to lowercase', () => {
    expect(tokenKey('eth', '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48')).toBe(
      'eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
    );
  });

  it('keeps TRON contracts exact in the key (iteration 54)', () => {
    expect(tokenKey('trx', 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t')).toBe(
      'trx:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
    );
    // Base58 is case-sensitive; the record keeps the address
    // exactly as verified.
    expect(
      DEFAULT_TOKENS.find((t) => t.chain === 'trx')?.contract,
    ).toBe('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t');
  });
});

describe('validateEvmContractAddress', () => {
  it('accepts a checksummed address and returns the normalised form', () => {
    const result = validateEvmContractAddress(
      '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    );
    expect(result).toEqual({
      ok: true,
      normalized: '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    });
  });

  it('accepts a lowercase address and checksums it', () => {
    const result = validateEvmContractAddress(
      '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
    );
    expect(result.ok).toBe(true);
    if (result.ok) {
      expect(result.normalized).toBe('0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48');
    }
  });

  it('rejects a short address with a specific message', () => {
    const result = validateEvmContractAddress('0xA0b86991c6218b36c1d19D4a');
    expect(result).toEqual({
      ok: false,
      error: 'Enter a 40-character contract address starting with 0x',
    });
  });

  it('rejects an address without the 0x prefix', () => {
    const result = validateEvmContractAddress(
      'A0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    );
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('starting with 0x');
    }
  });

  it('rejects non-hex characters', () => {
    const result = validateEvmContractAddress(
      '0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eBZZ',
    );
    expect(result.ok).toBe(false);
  });

  it('rejects a bad checksum with a specific message', () => {
    // Checksummed USDC with one letter's case flipped.
    const result = validateEvmContractAddress(
      '0xA0B86991c6218b36c1d19D4a2e9Eb0cE3606eB48',
    );
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('checksum');
    }
  });
});

describe('validateTronContractAddress', () => {
  it('accepts the TRON USDT contract', () => {
    expect(
      validateTronContractAddress('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t'),
    ).toEqual({
      ok: true,
      normalized: 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t',
    });
  });

  it('rejects a bad checksum with a specific message', () => {
    const result = validateTronContractAddress(
      'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6u',
    );
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.error).toContain('TRON');
    }
  });

  it('rejects an address that does not start with T', () => {
    expect(validateTronContractAddress('AR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t').ok).toBe(false);
  });

  it('rejects a short address', () => {
    expect(validateTronContractAddress('TR7NHqjeKQxGTCi8q8ZY4pL8otSzgj').ok).toBe(false);
  });
});

describe('validateTokenMetadata', () => {
  it('accepts valid metadata', () => {
    expect(validateTokenMetadata('USD Coin', 'USDC', 6)).toBeNull();
    expect(validateTokenMetadata('Tether USD', 'USDT', 0)).toBeNull();
    expect(validateTokenMetadata('Token', 'TKN', 36)).toBeNull();
  });

  it('rejects an empty name', () => {
    expect(validateTokenMetadata('', 'USDC', 6)).toContain('name');
  });

  it('rejects a symbol longer than 11 characters', () => {
    expect(validateTokenMetadata('Token', 'VERYLONGSYMBOL', 18)).toContain('symbol');
  });

  it('rejects a symbol with a space', () => {
    expect(validateTokenMetadata('Token', 'US DC', 18)).toContain('symbol');
  });

  it('rejects decimals outside 0-36', () => {
    expect(validateTokenMetadata('Token', 'TKN', -1)).toContain('decimals');
    expect(validateTokenMetadata('Token', 'TKN', 37)).toContain('decimals');
    expect(validateTokenMetadata('Token', 'TKN', 1.5)).toContain('decimals');
  });
});

describe('duplicate detection', () => {
  it('treats the same EVM contract in different case as already added', () => {
    expect(isDuplicateToken([USDC], 'eth', '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48')).toBe(true);
    expect(isDuplicateToken([USDC], 'eth', '0xdAC17F958D2ee523a2206206994597C13D831ec7')).toBe(false);
    expect(isDuplicateToken([USDC], 'trx', 'TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t')).toBe(false);
  });

  it('refuses to add a duplicate with "Already added"', () => {
    const result = addCustomTokenToList([USDC], { ...USDC, addedAtMs: 1 });
    expect(result).toEqual({ error: 'Already added' });
  });

  it('appends a new token', () => {
    const other: TokenRecord = {
      ...USDC,
      contract: '0xdAC17F958D2ee523a2206206994597C13D831ec7',
      symbol: 'USDT',
      name: 'Tether USD',
      addedAtMs: 1,
    };
    const result = addCustomTokenToList([USDC], other);
    expect(result).toEqual({ list: [USDC, other] });
  });
});

describe('removeCustomTokenFromList (Lane C §6b fix)', () => {
  it('removes the matching token and keeps the rest', () => {
    const other: TokenRecord = {
      ...USDC,
      contract: '0xdAC17F958D2ee523a2206206994597C13D831ec7',
      symbol: 'USDT',
      name: 'Tether USD',
      addedAtMs: 1,
    };
    expect(removeCustomTokenFromList([USDC, other], 'eth', USDC.contract)).toEqual({
      list: [other],
    });
  });

  it('matches the contract case-insensitively, like duplicate detection', () => {
    expect(
      removeCustomTokenFromList(
        [USDC],
        'eth',
        '0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48',
      ),
    ).toEqual({ list: [] });
  });

  it('does not remove a token on another chain with the same contract', () => {
    expect(removeCustomTokenFromList([USDC], 'trx', USDC.contract)).toEqual({
      error: 'Not found',
    });
  });

  it('reports Not found when the token is not in the list', () => {
    expect(removeCustomTokenFromList([], 'eth', USDC.contract)).toEqual({
      error: 'Not found',
    });
  });
});

describe('enabled-chains persistence', () => {
  it('defaults to the 22 curated chains when nothing is stored (Lane 80-APP)', () => {
    expect(readEnabledChains(memoryStore())).toEqual([...DEFAULT_ENABLED_CHAINS]);
    expect(DEFAULT_ENABLED_CHAINS).toHaveLength(22);
  });

  it('round-trips a stored subset', () => {
    const store = memoryStore();
    writeEnabledChains(['btc', 'eth'], store);
    expect(store.getItem(ENABLED_CHAINS_KEY)).toContain('btc');
    expect(readEnabledChains(store)).toEqual(['btc', 'eth']);
  });

  it('falls back to the 22 curated chains on corrupt storage', () => {
    expect(readEnabledChains(memoryStore({ [ENABLED_CHAINS_KEY]: 'not json' }))).toEqual([
      ...DEFAULT_ENABLED_CHAINS,
    ]);
  });

  it('drops unknown chain ids from storage', () => {
    const store = memoryStore({
      [ENABLED_CHAINS_KEY]: JSON.stringify({ version: 1, chains: ['btc', 'nope'] }),
    });
    expect(readEnabledChains(store)).toEqual(['btc']);
  });

  it('uses an explicit fallback when nothing valid is stored (Phase 8 templates)', () => {
    expect(readEnabledChains(memoryStore(), ['eth'])).toEqual(['eth']);
    expect(
      readEnabledChains(memoryStore({ [ENABLED_CHAINS_KEY]: 'not json' }), ['eth']),
    ).toEqual(['eth']);
    // A stored list still wins over the fallback.
    const store = memoryStore();
    writeEnabledChains(['btc', 'eth'], store);
    expect(readEnabledChains(store, ['eth'])).toEqual(['btc', 'eth']);
  });
});

describe('custom-tokens persistence', () => {
  it('starts empty when nothing is stored', () => {
    expect(readCustomTokens(memoryStore())).toEqual([]);
  });

  it('round-trips stored tokens', () => {
    const store = memoryStore();
    writeCustomTokens([USDC], store);
    expect(readCustomTokens(store)).toEqual([USDC]);
  });

  it('drops records with invalid decimals', () => {
    const store = memoryStore({
      [CUSTOM_TOKENS_KEY]: JSON.stringify({
        version: 1,
        tokens: [USDC, { ...USDC, contract: '0x0000000000000000000000000000000000000001', decimals: 99 }],
      }),
    });
    expect(readCustomTokens(store)).toEqual([USDC]);
  });

  it('returns empty on a version mismatch', () => {
    const store = memoryStore({
      [CUSTOM_TOKENS_KEY]: JSON.stringify({ version: 2, tokens: [USDC] }),
    });
    expect(readCustomTokens(store)).toEqual([]);
  });
});

describe('readCustomTokens bounds (iter45)', () => {
  it('drops unbounded fields and future stamps, dedupes and caps', () => {
    const tokens = [
      USDC,
      { ...USDC, name: 'x'.repeat(500) },
      { ...USDC, contract: '0x0000000000000000000000000000000000000002', addedAtMs: Date.now() + 365 * 24 * 60 * 60 * 1000 },
      { ...USDC, contract: '0x0000000000000000000000000000000000000003', iconUrl: 'https://example.com/' + 'y'.repeat(3000) },
      ...Array.from({ length: 1500 }, (_, i) => ({
        ...USDC,
        contract: '0x' + String(i + 16).padStart(40, '0'),
      })),
    ];
    const store = memoryStore({
      [CUSTOM_TOKENS_KEY]: JSON.stringify({ version: 1, tokens }),
    });
    const read = readCustomTokens(store);
    expect(read).toHaveLength(1000);
    expect(read[0]).toEqual(USDC);
    expect(read.some((token) => token.name.length > 120)).toBe(false);
  });
});

describe('enabled chains walk (Iter46)', () => {
  it('bounds a crafted stored list and keeps registry order', () => {
    const store = memoryStore({
      [ENABLED_CHAINS_KEY]: JSON.stringify({
        version: 1,
        chains: [...Array.from({ length: 5000 }, () => 'zzz'), 'eth', 'btc'],
      }),
    });
    // The valid entries sit past the bounded walk, so the
    // curated fallback stands instead of a whole-array scan.
    expect(readEnabledChains(store)).toEqual([...DEFAULT_ENABLED_CHAINS]);
    const ok = memoryStore({
      [ENABLED_CHAINS_KEY]: JSON.stringify({
        version: 1,
        chains: ['eth', 'btc', 'eth'],
      }),
    });
    expect(readEnabledChains(ok)).toEqual(['btc', 'eth']);
  });
});

describe('stored raw-size caps (Iter50)', () => {
  it('reads oversized enabled-chains and custom-token records as corrupt', () => {
    const chains = memoryStore({
      [ENABLED_CHAINS_KEY]: 'x'.repeat(70_000),
    });
    expect(readEnabledChains(chains)).toEqual([...DEFAULT_ENABLED_CHAINS]);
    const tokens = memoryStore({
      [CUSTOM_TOKENS_KEY]: 'x'.repeat(2_100_000),
    });
    expect(readCustomTokens(tokens)).toEqual([]);
  });
});

describe('iter52 unsafe token text', () => {
  it('rejects bidi symbols and empty-after-clean names', () => {
    expect(validateTokenMetadata('USD Coin', 'US\u202eDC', 6)).not.toBeNull();
    expect(validateTokenMetadata('\u202e\u200b', 'USDC', 6)).not.toBeNull();
    expect(validateTokenMetadata('USD Coin', 'USDC', 6)).toBeNull();
  });
  it('cleans stored token name and symbol on read', () => {
    const store = memoryStore({ [CUSTOM_TOKENS_KEY]: JSON.stringify({ version: 1, tokens: [{ chain: 'eth', contract: '0x1111111111111111111111111111111111111111', name: 'Fake\u202eCoin\nX', symbol: 'FK\u200bC', decimals: 18, coingeckoId: null, addedAtMs: 1 }] }) });
    const tokens = readCustomTokens(store);
    expect(tokens).toHaveLength(1);
    expect(tokens[0]?.name).toBe('Fake Coin X');
    expect(tokens[0]?.symbol).toBe('FK C'.replace(' ', ''));
  });
});

describe('iter54 identity spelling', () => {
  const mint = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
  const variant = 'epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v';
  it('keys case-variant Solana mints as distinct tokens', () => {
    expect(tokenKey('sol', mint)).not.toBe(tokenKey('sol', variant));
    expect(tokenKey('eth', '0xABABABABABABABABABABABABABABABABABABABAB')).toBe(
      tokenKey('eth', '0xabababababababababababababababababababab'),
    );
  });
  it('keeps both case-variant mints on stored read', () => {
    const mk = (contract: string, symbol: string) => ({
      chain: 'sol', contract, symbol, name: symbol, decimals: 6,
      coingeckoId: null, addedAtMs: Date.now(),
    });
    const store = memoryStore({
      [CUSTOM_TOKENS_KEY]: JSON.stringify({
        version: 1,
        tokens: [mk(mint, 'CASEA'), mk(variant, 'CASEB')],
      }),
    });
    expect(readCustomTokens(store).map((token) => token.symbol)).toEqual([
      'CASEA',
      'CASEB',
    ]);
  });
  it('slugs a user-added Solana token with its case intact', () => {
    const record: TokenRecord = {
      chain: 'sol', contract: variant, symbol: 'CASEB', name: 'Case Beta',
      decimals: 6, coingeckoId: null, addedAtMs: 1,
    };
    expect(tokenSlug(record)).toBe(variant);
  });
  it('resolves by contract exactly on Solana, folded on EVM', () => {
    const record: TokenRecord = {
      chain: 'sol', contract: mint, symbol: 'CASEA', name: 'Case Alpha',
      decimals: 6, coingeckoId: null, addedAtMs: 1,
    };
    expect(resolveTokensByContract(variant, [record])).toEqual([]);
    expect(resolveTokensByContract(mint, [record])).toHaveLength(1);
  });
});
