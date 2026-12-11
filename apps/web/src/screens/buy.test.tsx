// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter } from 'react-router';
import { BuyScreen } from './buy';
import { useWallet } from '../state/wallet-context';
import { availableFor, chainConfig } from '../wallet/chains';
import type { ChainId } from '../engine/boundary';

vi.mock('../state/wallet-context', () => ({
  useWallet: vi.fn(),
}));

vi.mock('../wallet/chains', () => {
  const chainConfig = vi.fn();
  return {
    availableFor: vi.fn(),
    chainConfig,
    // Merge fix (Lane 5 moved filterChains here from
    // chain-search-select): the mock must provide it, because Receive
    // imports the picker, which re-exports it. Same rule as the real
    // helper, driven by the mocked chainConfig.
    filterChains: (chains: readonly ChainId[], query: string): ChainId[] => {
      const needle = String(query).trim().toLowerCase();
      if (needle === '') return [...chains];
      return chains.filter((chain) => {
        const config = chainConfig(chain);
        return (
          config.displayName.toLowerCase().includes(needle) ||
          config.symbol.toLowerCase().includes(needle) ||
          chain.toLowerCase().includes(needle)
        );
      });
    },
    // Lane A: every chain rotates, SOL and TON included.
    canRotateReceiveAddress: () => true,
    SUPPORTED_CHAINS: [
      'btc', 'eth', 'trx', 'ton', 'sol', 'bsc', 'matic', 'arb', 'op', 'base', 'avax', 'ltc', 'doge',
      'gnosis', 'celo', 'linea', 'mantle', 'scroll', 'opbnb', 'metis', 'aurora', 'fantom', 'zksync', 'cronos', 'kava', 'filecoin',
      'zora', 'mode', 'fraxtal', 'berachain', 'sei', 'arbnova', 'worldchain', 'manta', 'unichain', 'ink', 'abstract', 'soneium', 'apechain',
      'sonic', 'hyperevm', 'monad', 'ronin', 'immutable', 'fuse', 'velas', 'syscoin', 'theta', 'iotex', 'xlayer', 'boba', 'taiko',
      'astar', 'telos', 'conflux', 'core', 'songbird', 'rootstock', 'pulsechain', 'xdc', 'chiliz', 'etc', 'flare', 'zetachain', 'hemi',
      'bob', 'flowevm', 'cosmos', 'osmosis', 'xrp', 'stellar', 'polkadot', 'near', 'aptos', 'tezos', 'algorand', 'hedera', 'injective',
      'celestia', 'dydx', 'seicosmos', 'axelar', 'noble', 'juno', 'cardano', 'kaspa', 'starknet',
    ],
    // payment-links.ts (EIP-681) reads evmChainId off CHAINS.
    CHAINS: {
      btc: { evmChainId: null },
      eth: { evmChainId: 1 },
      trx: { evmChainId: null },
      ton: { evmChainId: null },
      sol: { evmChainId: null },
      bsc: { evmChainId: 56 },
      matic: { evmChainId: 137 },
      arb: { evmChainId: 42161 },
      op: { evmChainId: 10 },
      base: { evmChainId: 8453 },
      avax: { evmChainId: 43114 },
      ltc: { evmChainId: null },
      doge: { evmChainId: null },
      gnosis: { evmChainId: 100 },
      celo: { evmChainId: 42220 },
      linea: { evmChainId: 59144 },
      mantle: { evmChainId: 5000 },
      scroll: { evmChainId: 534352 },
      opbnb: { evmChainId: 204 },
      metis: { evmChainId: 1088 },
      aurora: { evmChainId: 1313161554 },
      fantom: { evmChainId: 250 },
      zksync: { evmChainId: 324 },
      cronos: { evmChainId: 25 },
      kava: { evmChainId: 2222 },
      filecoin: { evmChainId: 314 },
      zora: { evmChainId: 7777777 },
      mode: { evmChainId: 34443 },
      fraxtal: { evmChainId: 252 },
      berachain: { evmChainId: 80094 },
      sei: { evmChainId: 1329 },
      arbnova: { evmChainId: 42170 },
      worldchain: { evmChainId: 480 },
      manta: { evmChainId: 169 },
      unichain: { evmChainId: 130 },
      ink: { evmChainId: 57073 },
      abstract: { evmChainId: 2741 },
      soneium: { evmChainId: 1868 },
      apechain: { evmChainId: 33139 },
      sonic: { evmChainId: 146 },
      hyperevm: { evmChainId: 999 },
      monad: { evmChainId: 143 },
      ronin: { evmChainId: 2020 },
      immutable: { evmChainId: 13371 },
      fuse: { evmChainId: 122 },
      velas: { evmChainId: 106 },
      syscoin: { evmChainId: 57 },
      theta: { evmChainId: 361 },
      iotex: { evmChainId: 4689 },
      xlayer: { evmChainId: 196 },
      boba: { evmChainId: 288 },
      taiko: { evmChainId: 167000 },
      astar: { evmChainId: 592 },
      telos: { evmChainId: 40 },
      conflux: { evmChainId: 1030 },
      core: { evmChainId: 1116 },
      songbird: { evmChainId: 19 },
      rootstock: { evmChainId: 30 },
      pulsechain: { evmChainId: 369 },
      xdc: { evmChainId: 50 },
      chiliz: { evmChainId: 88888 },
      etc: { evmChainId: 61 },
      flare: { evmChainId: 14 },
      zetachain: { evmChainId: 7000 },
      hemi: { evmChainId: 43111 },
      bob: { evmChainId: 60808 },
      flowevm: { evmChainId: 747 },
      cosmos: { evmChainId: null },
      osmosis: { evmChainId: null },
      xrp: { evmChainId: null },
      stellar: { evmChainId: null },
      polkadot: { evmChainId: null },
      near: { evmChainId: null },
      aptos: { evmChainId: null },
      tezos: { evmChainId: null },
      algorand: { evmChainId: null },
      hedera: { evmChainId: null },
      injective: { evmChainId: null },
      celestia: { evmChainId: null },
      dydx: { evmChainId: null },
      seicosmos: { evmChainId: null },
      axelar: { evmChainId: null },
      noble: { evmChainId: null },
      juno: { evmChainId: null },
      cardano: { evmChainId: null },
      kaspa: { evmChainId: null },
      starknet: { evmChainId: null },
    },
  };
});

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

const CHAINS = {
  btc: { displayName: 'Bitcoin', symbol: 'BTC' },
  eth: { displayName: 'Ethereum', symbol: 'ETH' },
  trx: { displayName: 'TRON', symbol: 'TRX' },
  ton: { displayName: 'TON', symbol: 'TON' },
  sol: { displayName: 'Solana', symbol: 'SOL' },
  bsc: { displayName: 'BNB Smart Chain', symbol: 'BNB' },
  matic: { displayName: 'Polygon', symbol: 'POL' },
  arb: { displayName: 'Arbitrum One', symbol: 'ETH' },
  op: { displayName: 'OP Mainnet', symbol: 'ETH' },
  base: { displayName: 'Base', symbol: 'ETH' },
  avax: { displayName: 'Avalanche C-Chain', symbol: 'AVAX' },
  ltc: { displayName: 'Litecoin', symbol: 'LTC' },
  doge: { displayName: 'Dogecoin', symbol: 'DOGE' },
  gnosis: { displayName: 'Gnosis', symbol: 'XDAI' },
  celo: { displayName: 'Celo', symbol: 'CELO' },
  linea: { displayName: 'Linea', symbol: 'ETH' },
  mantle: { displayName: 'Mantle', symbol: 'MNT' },
  scroll: { displayName: 'Scroll', symbol: 'ETH' },
  opbnb: { displayName: 'opBNB', symbol: 'BNB' },
  metis: { displayName: 'Metis', symbol: 'METIS' },
  aurora: { displayName: 'Aurora', symbol: 'ETH' },
  fantom: { displayName: 'Fantom', symbol: 'FTM' },
  zksync: { displayName: 'ZKsync Era', symbol: 'ETH' },
  cronos: { displayName: 'Cronos', symbol: 'CRO' },
  kava: { displayName: 'Kava', symbol: 'KAVA' },
  filecoin: { displayName: 'Filecoin', symbol: 'FIL' },
  zora: { displayName: 'Zora', symbol: 'ETH' },
  mode: { displayName: 'Mode', symbol: 'ETH' },
  fraxtal: { displayName: 'Fraxtal', symbol: 'frxETH' },
  berachain: { displayName: 'Berachain', symbol: 'BERA' },
  sei: { displayName: 'Sei', symbol: 'SEI' },
  arbnova: { displayName: 'Arbitrum Nova', symbol: 'ETH' },
  worldchain: { displayName: 'World Chain', symbol: 'ETH' },
  manta: { displayName: 'Manta Pacific', symbol: 'ETH' },
  unichain: { displayName: 'Unichain', symbol: 'ETH' },
  ink: { displayName: 'Ink', symbol: 'ETH' },
  abstract: { displayName: 'Abstract', symbol: 'ETH' },
  soneium: { displayName: 'Soneium', symbol: 'ETH' },
  apechain: { displayName: 'ApeChain', symbol: 'APE' },
  sonic: { displayName: 'Sonic', symbol: 'S' },
  hyperevm: { displayName: 'HyperEVM', symbol: 'HYPE' },
  monad: { displayName: 'Monad', symbol: 'MON' },
  ronin: { displayName: 'Ronin', symbol: 'RON' },
  immutable: { displayName: 'Immutable zkEVM', symbol: 'IMX' },
  fuse: { displayName: 'Fuse', symbol: 'FUSE' },
  velas: { displayName: 'Velas', symbol: 'VLX' },
  syscoin: { displayName: 'Syscoin', symbol: 'SYS' },
  theta: { displayName: 'Theta', symbol: 'TFUEL' },
  iotex: { displayName: 'IoTeX', symbol: 'IOTX' },
  xlayer: { displayName: 'X Layer', symbol: 'OKB' },
  boba: { displayName: 'Boba Network', symbol: 'ETH' },
  taiko: { displayName: 'Taiko', symbol: 'ETH' },
  astar: { displayName: 'Astar', symbol: 'ASTR' },
  telos: { displayName: 'Telos', symbol: 'TLOS' },
  conflux: { displayName: 'Conflux eSpace', symbol: 'CFX' },
  core: { displayName: 'Core', symbol: 'CORE' },
  songbird: { displayName: 'Songbird', symbol: 'SGB' },
  rootstock: { displayName: 'Rootstock', symbol: 'RBTC' },
  pulsechain: { displayName: 'PulseChain', symbol: 'PLS' },
  xdc: { displayName: 'XDC Network', symbol: 'XDC' },
  chiliz: { displayName: 'Chiliz', symbol: 'CHZ' },
  etc: { displayName: 'Ethereum Classic', symbol: 'ETC' },
  flare: { displayName: 'Flare', symbol: 'FLR' },
  zetachain: { displayName: 'ZetaChain', symbol: 'ZETA' },
  hemi: { displayName: 'Hemi', symbol: 'ETH' },
  bob: { displayName: 'BOB', symbol: 'ETH' },
  flowevm: { displayName: 'Flow EVM', symbol: 'FLOW' },
  cosmos: { displayName: 'Cosmos Hub', symbol: 'ATOM' },
  osmosis: { displayName: 'Osmosis', symbol: 'OSMO' },
  xrp: { displayName: 'XRP Ledger', symbol: 'XRP' },
  stellar: { displayName: 'Stellar', symbol: 'XLM' },
  polkadot: { displayName: 'Polkadot', symbol: 'DOT' },
  near: { displayName: 'NEAR Protocol', symbol: 'NEAR' },
  aptos: { displayName: 'Aptos', symbol: 'APT' },
  tezos: { displayName: 'Tezos', symbol: 'XTZ' },
  algorand: { displayName: 'Algorand', symbol: 'ALGO' },
  hedera: { displayName: 'Hedera', symbol: 'HBAR' },
  injective: { displayName: 'Injective', symbol: 'INJ' },
  celestia: { displayName: 'Celestia', symbol: 'TIA' },
  dydx: { displayName: 'dYdX', symbol: 'DYDX' },
  seicosmos: { displayName: 'Sei (Cosmos)', symbol: 'SEI' },
  axelar: { displayName: 'Axelar', symbol: 'AXL' },
  noble: { displayName: 'Noble', symbol: 'USDC' },
  juno: { displayName: 'Juno', symbol: 'JUNO' },
  cardano: { displayName: 'Cardano', symbol: 'ADA' },
  kaspa: { displayName: 'Kaspa', symbol: 'KAS' },
  starknet: { displayName: 'Starknet', symbol: 'STRK' },
} as const;

type ChainKey = keyof typeof CHAINS;

const VAULT_ETH = '0x27Ef5cDBe01777D62438AfFeb695e33fC2335979';

// The current setWallet mock's setSelectedChain, so a test can assert
// a pick landed on it (the mock never updates selectedChain itself).
let mockSetSelectedChain: ReturnType<typeof vi.fn> = vi.fn();

function setWallet(overrides: Record<string, unknown> = {}): void {
  mockSetSelectedChain = vi.fn();
  vi.mocked(useWallet).mockReturnValue({
    addresses: {
      btc: [],
      eth: [{ index: 0, address: '0xWatchOnlyEthAddress0000000000000000000' }],
      trx: [],
      ton: [],
    },
    vaultAddresses: {
      btc: [],
      eth: [VAULT_ETH],
      trx: [],
      ton: [],
    },
    selectedChain: 'eth',
    setSelectedChain: mockSetSelectedChain,
    ...overrides,
  } as unknown as ReturnType<typeof useWallet>);
}

async function clickButton(div: HTMLDivElement, text: string): Promise<void> {
  const button = [...div.querySelectorAll('button')].find((candidate) =>
    candidate.textContent?.includes(text),
  );
  expect(button).not.toBeUndefined();
  await act(async () => {
    button?.click();
  });
}


async function selectBuyProvider(div: HTMLDivElement, id: string): Promise<void> {
  const row = div.querySelector(`[data-provider="${id}"]`) as HTMLButtonElement | null;
  expect(row).not.toBeNull();
  await act(async () => {
    row?.click();
  });
}



async function mountScreen(entry = '/buy') {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={[entry]}>
        <BuyScreen />
      </MemoryRouter>,
    );
  });
  return {
    div,
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  // P1 (Lane S4): the screen reads the shared last-used chain on
  // entry — clear it so every test starts on the chain step.
  localStorage.clear();
  vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'trx', 'ton']);
  vi.mocked(chainConfig).mockImplementation(
    (chain: ChainId) => CHAINS[chain as ChainKey] as unknown as ReturnType<typeof chainConfig>,
  );
});

describe('buy screen', () => {
  it('shows the Buy panel for ?buy=1 with the honest unconfigured state', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      // Lane G: no provider configured — one honest panel, Back at
      // the top, no picker and no owner-facing setup internals.
      expect(mounted.div.textContent).toContain('Buy crypto');
      expect(mounted.div.textContent).toContain("Buy isn't set up yet");
      expect(mounted.div.textContent).toContain(
        'No buy provider is configured in this wallet yet',
      );
      expect(mounted.div.textContent).toContain('Back to Receive');
      expect(mounted.div.textContent).toContain('Receive instead');
      expect(mounted.div.querySelector('[data-provider]')).toBeNull();
      expect(mounted.div.textContent).not.toContain('hostApiKey');
      expect(
        [...mounted.div.querySelectorAll('button')].find((candidate) =>
          candidate.textContent?.startsWith('Buy with'),
        ),
      ).toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  });
  it('opens the real Onramp URL in a pop-up from the Buy panel', async () => {
    vi.stubEnv('VITE_COINBASE_ONRAMP_APP_ID', 'test-app-id');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    setWallet();
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #70): pick Coinbase from the select bar first.
      await selectBuyProvider(mounted.div, 'coinbase');
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Buy with Coinbase',
      );
      expect(button).not.toBeUndefined();
      // The vault address wins over the watch-only one (Receive's
      // own resolution: receive, then vault, then watch-only).
      expect(mounted.div.textContent).toContain(VAULT_ETH);
      await act(async () => {
        button?.click();
      });
      // The URL is built first, then a blank pop-up opens and is
      // navigated to it (blocked pop-ups are detectable this way).
      expect(openSpy).toHaveBeenCalledTimes(1);
      const openedUrl = popup.location.href;
      expect(openSpy).toHaveBeenCalledWith(
        'about:blank',
        '_blank',
        'width=430,height=600',
      );
      const url = new URL(openedUrl);
      expect(url.origin).toBe('https://pay.coinbase.com');
      expect(url.pathname).toBe('/buy/select-asset');
      expect(url.searchParams.get('appId')).toBe('test-app-id');
      expect(url.searchParams.get('addresses')).toBe(
        `{"${VAULT_ETH}":["ethereum"]}`,
      );
      expect(mounted.div.textContent).toContain(
        'Pop-up opened — complete your purchase in the Coinbase window.',
      );
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('disables the Buy button once a pop-up is open, so a repeat click cannot open a duplicate', async () => {
    // The old "reports a blocked pop-up" test is gone on purpose:
    // with noopener, window.open returns null even when the pop-up
    // opened, so the Coinbase path can no longer report "blocked"
    // (see onramp.test.ts). What the panel can still promise is
    // that one click opens exactly one pop-up.
    vi.stubEnv('VITE_COINBASE_ONRAMP_APP_ID', 'test-app-id');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    setWallet();
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #70): pick Coinbase from the select bar first.
      await selectBuyProvider(mounted.div, 'coinbase');
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Buy with Coinbase',
      );
      expect(button).not.toBeUndefined();
      expect(button?.disabled).toBe(false);
      await act(async () => {
        button?.click();
      });
      expect(openSpy).toHaveBeenCalledTimes(1);
      expect(button?.disabled).toBe(true);
      await act(async () => {
        button?.click();
      });
      expect(openSpy).toHaveBeenCalledTimes(1);
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('lists every Buy destination, not just the first one', async () => {
    // Bug-hunt v2 (H V5): the panel showed only the first (Bitcoin)
    // destination as THE delivery address while the URL carried up
    // to ten. The row now lists each address with its networks.
    vi.stubEnv('VITE_COINBASE_ONRAMP_APP_ID', 'test-app-id');
    const VAULT_BTC = 'bc1qtestbtcaddress0000000000000000000000000';
    setWallet({
      vaultAddresses: {
        btc: [VAULT_BTC],
        eth: [VAULT_ETH],
        trx: [],
        ton: [],
      },
    });
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #70): pick Coinbase from the select bar first.
      await selectBuyProvider(mounted.div, 'coinbase');
      expect(mounted.div.textContent).toContain('Deliver to');
      expect(mounted.div.textContent).toContain(VAULT_BTC);
      expect(mounted.div.textContent).toContain(VAULT_ETH);
      expect(mounted.div.textContent).toContain('Bitcoin');
      expect(mounted.div.textContent).toContain('Ethereum');
    } finally {
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('asks for unlock on the Buy panel when the vault is locked', async () => {
    vi.stubEnv('VITE_COINBASE_ONRAMP_APP_ID', 'test-app-id');
    setWallet({ vaultState: 'locked' });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Unlock your wallet to buy');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
    } finally {
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });

  // QR-colour deep re-fix (D6, Lane E diagnosis, 2026-11-29): a
  // locked vault HAS an address — it is hidden by design — so the
  // details step must offer Unlock, not "Import a wallet". The
  // no-vault case keeps Import; a locked vault with a watched
  // address still shows its card (watch-only stays usable locked).
  it('hides provider setup internals while none is configured (Lane G)', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('[data-provider]')).toBeNull();
      for (const internal of ['hostApiKey', 'sk_live_', 'partnerRef', 'widget_id', 'KYB']) {
        expect(mounted.div.textContent).not.toContain(internal);
      }
      expect(
        [...mounted.div.querySelectorAll('button')].find((candidate) =>
          candidate.textContent?.startsWith('Buy with'),
        ),
      ).toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  });
  it('opens the Ramp widget pre-filled with the vault address and asset', async () => {
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'test-ramp-key');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        'Not available in Louisiana',
      );
      await clickButton(mounted.div, 'Buy with Ramp');
      // Blank pop-up first, then navigated: read the URL from the
      // pop-up location.
      expect(openSpy).toHaveBeenCalledTimes(1);
      const openedUrl = popup.location.href;
      expect(openSpy).toHaveBeenCalledWith(
        'about:blank',
        '_blank',
        'width=430,height=600',
      );
      const url = new URL(openedUrl);
      expect(url.origin).toBe('https://app.ramp.network');
      expect(url.searchParams.get('hostApiKey')).toBe('test-ramp-key');
      expect(url.searchParams.get('userAddress')).toBe(VAULT_ETH);
      expect(url.searchParams.get('enabledCryptoAssets')).toBe('ETH');
      expect(url.searchParams.get('variant')).toBe('hosted-auto');
      expect(url.searchParams.get('defaultFlow')).toBe('ONRAMP');
      expect(mounted.div.textContent).toContain(
        'Pop-up opened — complete your purchase in the Ramp window.',
      );
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('pre-fills Ramp with the selected chain, not Bitcoin map order', async () => {
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'test-ramp-key');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    // Selected chain is eth (fixture default); the wallet also has
    // a BTC address, which map order would wrongly pre-fill.
    setWallet({
      vaultAddresses: {
        btc: ['bc1qtestbtcaddress0000000000000000000000000'],
        eth: [VAULT_ETH],
        trx: [],
        ton: [],
      },
    });
    const mounted = await mountScreen();
    try {
      await clickButton(mounted.div, 'Buy with Ramp');
      const url = new URL(popup.location.href);
      expect(url.searchParams.get('userAddress')).toBe(VAULT_ETH);
      expect(url.searchParams.get('enabledCryptoAssets')).toBe('ETH');
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('opens MoonPay without a pre-filled address and says so plainly', async () => {
    vi.stubEnv('VITE_MOONPAY_API_KEY', 'pk_live_test');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    setWallet();
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #70): pick MoonPay from the select bar first.
      await selectBuyProvider(mounted.div, 'moonpay');
      expect(mounted.div.textContent).toContain(
        'paste your own address inside MoonPay',
      );
      await clickButton(mounted.div, 'Buy with MoonPay');
      const openedUrl = popup.location.href;
      const url = new URL(openedUrl);
      expect(url.origin).toBe('https://buy.moonpay.com');
      expect(url.searchParams.get('apiKey')).toBe('pk_live_test');
      expect(url.searchParams.get('defaultCurrencyCode')).toBe('eth');
      expect(url.searchParams.has('walletAddress')).toBe(false);
      expect(url.searchParams.has('signature')).toBe(false);
      expect(mounted.div.textContent).toContain(
        'Pop-up opened — complete your purchase in the MoonPay window.',
      );
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('opens Banxa pre-filled with the vault address, coin and chain', async () => {
    vi.stubEnv('VITE_BANXA_PARTNER_REF', 'bawa');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    setWallet();
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #70): pick Banxa from the select bar first.
      await selectBuyProvider(mounted.div, 'banxa');
      expect(mounted.div.textContent).toContain(
        'A plain redirect — no quote in Bawa',
      );
      await clickButton(mounted.div, 'Buy with Banxa');
      const openedUrl = popup.location.href;
      const url = new URL(openedUrl);
      expect(url.origin).toBe('https://bawa.banxa.com');
      expect(url.searchParams.get('walletAddress')).toBe(VAULT_ETH);
      expect(url.searchParams.get('coinType')).toBe('ETH');
      expect(url.searchParams.get('blockchain')).toBe('ETH');
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('offers TON on Ramp but not on Coinbase for a TON-only wallet', async () => {
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'test-ramp-key');
    vi.stubEnv('VITE_COINBASE_ONRAMP_APP_ID', 'test-app-id');
    const popup = {
      location: { href: '' },
      close: vi.fn(),
      closed: false,
    };
    const openSpy = vi
      .spyOn(window, 'open')
      .mockReturnValue(popup as unknown as WindowProxy);
    const TON_ADDRESS = 'UQTestTonAddress1234567890';
    setWallet({
      addresses: { btc: [], eth: [], trx: [], ton: [] },
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [TON_ADDRESS] },
    });
    const mounted = await mountScreen();
    try {
      // Lane X (Lane D #70): pick Coinbase from the select bar first.
      await selectBuyProvider(mounted.div, 'coinbase');
      expect(mounted.div.textContent).toContain(
        'No address on a network Coinbase delivers to.',
      );
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Buy with Coinbase',
        ),
      ).toBeUndefined();
      // Lane X (Lane D #70): Ramp's button shows once Ramp is picked.
      await selectBuyProvider(mounted.div, 'ramp');
      await clickButton(mounted.div, 'Buy with Ramp');
      const openedUrl = popup.location.href;
      const url = new URL(openedUrl);
      expect(url.searchParams.get('userAddress')).toBe(TON_ADDRESS);
      expect(url.searchParams.get('enabledCryptoAssets')).toBe('TON_GRAM');
    } finally {
      openSpy.mockRestore();
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
  it('says no address to deliver to when no provider covers the wallet', async () => {
    setWallet({
      addresses: { btc: [], eth: [], trx: [], ton: [], fantom: [] },
      vaultAddresses: {
        btc: [],
        eth: [],
        trx: [],
        ton: [],
        fantom: ['0xFantomAddress000000000000000000'],
      },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No address to deliver to');
      expect(mounted.div.textContent).toContain(
        'no address on a network any Buy provider delivers to',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('lists providers with readiness chips when one is configured', async () => {
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'dummy-ramp-key');
    setWallet();
    const mounted = await mountScreen();
    try {
      const rows = mounted.div.querySelectorAll('[data-provider]');
      expect(rows).toHaveLength(7);
      expect(mounted.div.textContent).toContain('Ready');
      expect(mounted.div.textContent).toContain('Not set up');
      expect(mounted.div.textContent).toContain('Needs a backend');
      await selectBuyProvider(mounted.div, 'transak');
      expect(mounted.div.textContent).toContain('Needs a backend —');
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (candidate) => candidate.textContent === 'Buy with Transak',
        ),
      ).toBeUndefined();
      await selectBuyProvider(mounted.div, 'moonpay');
      expect(mounted.div.textContent).toContain('Not set up yet');
    } finally {
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });

  it('shows the paste-address chip for MoonPay with a dummy publishable key', async () => {
    vi.stubEnv('VITE_MOONPAY_API_KEY', 'pk_live_dummy');
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('Paste address');
      await selectBuyProvider(mounted.div, 'moonpay');
      expect(mounted.div.textContent).toContain(
        'address pre-fill needs a signing backend',
      );
    } finally {
      vi.unstubAllEnvs();
      await mounted.cleanup();
    }
  });
});
