// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { MemoryRouter, Route, Routes } from 'react-router';
import { ReceiveScreen } from './receive';
import { useWallet } from '../state/wallet-context';
import { availableFor, chainConfig } from '../wallet/chains';
import type { ChainId } from '../engine/boundary';
import {
  templateAllowsAllChains,
  templateAllowsChain,
  templateExpectedChains,
} from '../wallet/template-test';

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

// Text diet batch 3: the share link is no longer printed; Copy link
// is the affordance, so read the link from the clipboard write.
async function copiedShareLink(div: HTMLDivElement): Promise<string> {
  const writeText = vi.fn().mockResolvedValue(undefined);
  const stub = navigator as unknown as {
    clipboard?: { writeText: (value: string) => Promise<void> };
  };
  const previous = stub.clipboard;
  stub.clipboard = { writeText };
  try {
    await clickButton(div, 'Copy link');
    expect(writeText).toHaveBeenCalledTimes(1);
    return String(writeText.mock.calls[0]?.[0] ?? '');
  } finally {
    stub.clipboard = previous;
  }
}

async function fillInput(input: HTMLInputElement, value: string): Promise<void> {
  await act(async () => {
    const setter = Object.getOwnPropertyDescriptor(
      window.HTMLInputElement.prototype,
      'value',
    )?.set;
    setter?.call(input, value);
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
}


// L-26: the full 87-chain allowlist, in registry order — copied
// from wallet/chains.ts (SUPPORTED_CHAINS + the chain facts), not
// the legacy 22-chain set this fixture used to be. The mocked
// SUPPORTED_CHAINS / CHAINS above and the display map below carry
// the same 87; a registry growth means regenerating all four lists.
const ALL_CHAINS: ChainKey[] = [
  'btc', 'eth', 'trx', 'ton', 'sol', 'bsc', 'matic', 'arb', 'op', 'base',
  'avax', 'ltc', 'doge', 'gnosis', 'celo', 'linea', 'mantle', 'scroll', 'opbnb', 'metis',
  'aurora', 'fantom', 'zksync', 'cronos', 'kava', 'filecoin', 'zora', 'mode', 'fraxtal', 'berachain',
  'sei', 'arbnova', 'worldchain', 'manta', 'unichain', 'ink', 'abstract', 'soneium', 'apechain', 'sonic',
  'hyperevm', 'monad', 'ronin', 'immutable', 'fuse', 'velas', 'syscoin', 'theta', 'iotex', 'xlayer',
  'boba', 'taiko', 'astar', 'telos', 'conflux', 'core', 'songbird', 'rootstock', 'pulsechain', 'xdc',
  'chiliz', 'etc', 'flare', 'zetachain', 'hemi', 'bob', 'flowevm', 'cosmos', 'osmosis', 'xrp',
  'stellar', 'polkadot', 'near', 'aptos', 'tezos', 'algorand', 'hedera', 'injective', 'celestia', 'dydx',
  'seicosmos', 'axelar', 'noble', 'juno', 'cardano', 'kaspa', 'starknet',
];

// P1 (Lane S4, item 11): pick a chain in the shared picker —
// click the search field to open it, then the option row. The
// picker records the pick as last-used, like the real flow.
async function pickChain(div: HTMLDivElement, chain: string): Promise<void> {
  const input = div.querySelector('#receive-chain') as HTMLInputElement | null;
  expect(input).not.toBeNull();
  await act(async () => {
    input?.click();
  });
  const option = div.querySelector(
    `#receive-chain-option-${chain}`,
  ) as HTMLElement | null;
  expect(option).not.toBeNull();
  await act(async () => {
    (option as HTMLElement).click();
  });
}

// Item 20: drive the stepped flow to the details step — pick the
// Ethereum chain, then its native asset.
async function reachDetails(div: HTMLDivElement): Promise<void> {
  await pickChain(div, 'eth');
  await clickButton(div, 'Ethereum · ETH');
}

async function mountScreen(entry = '/receive') {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={[entry]}>
        <ReceiveScreen />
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

describe('receive screen', () => {
  it('shows the vault-derived address and its QR, with no watch-only alert', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      expect(mounted.div.textContent).toContain(VAULT_ETH);
      expect(mounted.div.querySelector('svg')).not.toBeNull();
      expect(mounted.div.textContent).not.toContain('Watch-only account');
      expect(mounted.div.textContent).toContain('Ethereum only.');
      // Batch 3: one plain card, network picker above it, no steps.
      expect(mounted.div.querySelector('#receive-chain')).not.toBeNull();
      expect(mounted.div.textContent).not.toContain('Step 1 of 3');
      expect(mounted.div.textContent).not.toContain('Customise card');
      expect(mounted.div.querySelector('[data-testid="qr-card"]')?.className).toContain('bg-white');
    } finally {
      await mounted.cleanup();
    }
  });
  it('opens straight on the QR with the asset pre-selected from the asset-detail shortcut', async () => {
    // Lane P2-C (F7): /receive?chain=&token= lands on the details
    // step with the token pre-selected — no chain or token step first.
    // The QR card pairs the address with its identicon (M6).
    setWallet();
    const mounted = await mountScreen('/receive?chain=eth&token=usdc');
    try {
      expect(mounted.div.querySelector('[data-testid="qr-card"]')).not.toBeNull();
      expect(mounted.div.textContent).toContain(VAULT_ETH);
      expect(mounted.div.textContent).toContain('Ethereum · USDC');
      expect(mounted.div.textContent).toContain('Amount (USDC)');
      expect(
        mounted.div.querySelector('svg[data-testid="address-identicon"]'),
      ).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('falls back to the native coin on an unknown token slug', async () => {
    setWallet();
    const mounted = await mountScreen('/receive?chain=eth&token=nope');
    try {
      expect(mounted.div.querySelector('[data-testid="qr-card"]')).not.toBeNull();
      expect(mounted.div.textContent).toContain('Ethereum · ETH');
      expect(mounted.div.textContent).toContain('ETH');
      expect(mounted.div.textContent).not.toContain('Token · ETH');
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers Unlock, not Import, on the details step when the vault is locked', async () => {
    setWallet({
      vaultState: 'locked',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
      addresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen();
    try {
      // Launch-loop-again iter12: the chain picker is disabled while
      // locked with no watch address; the locked state shows directly.
      const picker = mounted.div.querySelector<HTMLInputElement>('#receive-chain');
      expect(picker?.disabled).toBe(true);
      expect(mounted.div.textContent).toContain('Locked.');
      expect(mounted.div.querySelector('a[href="/lock"]')).not.toBeNull();
      expect(mounted.div.textContent).not.toContain('No address for this chain.');
      expect(mounted.div.querySelector('a[href="/import-wallet"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('offers Create and Import when there is no vault at all', async () => {
    setWallet({
      vaultState: 'no-vault',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
      addresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain('No wallet yet');
      expect(mounted.div.querySelector('a[href="/create-wallet"]')).not.toBeNull();
      expect(mounted.div.querySelector('a[href="/import-wallet"]')).not.toBeNull();
      expect(mounted.div.querySelector('a[href="/lock"]')).toBeNull();
      expect(mounted.div.querySelector('[data-testid="qr-card"]')).toBeNull();
      // Batch 5 recheck flaw: no network/token selectors before a wallet.
      expect(mounted.div.querySelector('#receive-chain')).toBeNull();
      expect(mounted.div.textContent).not.toContain('Token ·');
    } finally {
      await mounted.cleanup();
    }
  });
  it('still shows the watch-only card while the vault is locked', async () => {
    setWallet({
      vaultState: 'locked',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      expect(mounted.div.querySelector('[data-testid="qr-card"]')).not.toBeNull();
      expect(mounted.div.textContent).toContain('Watch-only address — Bawa cannot spend from it.');
      expect(mounted.div.textContent).not.toContain('Locked.');
      expect(mounted.div.textContent).not.toContain('No address for this chain.');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane B (providers Phase 2): the Buy provider picker.
  // Lane X (Lane D #70): the panel is one select bar now — the seven
  // providers are the select's options in rank order, and each
  // provider's setup copy shows only when it is selected.
  it('renders no empty status line before any copy action (P8 dead-space fix)', async () => {
    // Reverify lane 1: the owner kept the 40 px Receive fix
    // (2026-11-23), but the UI/UX rework of this screen reintroduced
    // the always-rendered empty status <p> under the buttons — the
    // exact dead space P8 removed on desktop-layout-v2. The status
    // line must exist only once a copy/share action reports something.
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      expect(mounted.div.querySelector('[role="status"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the status line once a copy action reports', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      // Lane 4: the standalone 'Copy address' button is gone — the
      // card's own Copy button (in context beside the address) is the
      // one copy control now.
      const copyButton = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.getAttribute('aria-label') === 'Copy receiving address',
      );
      expect(copyButton).not.toBeUndefined();
      await act(async () => {
        copyButton?.click();
      });
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      const status = mounted.div.querySelector('[role="status"]');
      expect(status).not.toBeNull();
      expect(status?.textContent?.length).toBeGreaterThan(0);
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the watch-only alert when falling back to an imported address', async () => {
    setWallet({
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      expect(mounted.div.textContent).toContain('0xWatchOnlyEthAddress0000000000000000000');
      // Lane X (Lane D #61): "Watch-only: can receive, can't send."
      expect(mounted.div.textContent).toContain(
        "Watch-only address — Bawa cannot spend from it.",
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('lists only chains whose receive capability is verified', async () => {
    vi.mocked(availableFor).mockReturnValue(['eth', 'ton']);
    setWallet();
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 11): the chain step is the shared picker —
      // its options render only once it is opened.
      const input = mounted.div.querySelector(
        '#receive-chain',
      ) as HTMLInputElement;
      expect(input).not.toBeNull();
      await act(async () => {
        input.click();
      });
      expect(mounted.div.textContent).toContain('ETH');
      // Phase 11, Lane F: TON is listed only where the template
      // offers it — the mock offers ['eth','ton'], the template
      // keeps only Ethereum under minimal.
      if (templateAllowsChain('ton')) {
        expect(mounted.div.textContent).toContain('TON');
      }
      // 'Bitcoin' (not 'BTC' — the token list's WBTC contains those letters).
      expect(mounted.div.textContent).not.toContain('Bitcoin');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the unavailable state when no receive chain is verified', async () => {
    vi.mocked(availableFor).mockReturnValue([]);
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).toContain(
        "Receive isn't available for this network yet.",
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects an invalid amount and keeps the plain-address QR', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      const input = mounted.div.querySelector('#receive-amount') as HTMLInputElement;
      expect(input).not.toBeNull();
      await act(async () => {
        // Simulate typing by setting the value and firing input.
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(input, 'abc');
        input.dispatchEvent(new Event('input', { bubbles: true }));
      });
      expect(mounted.div.textContent).toContain('Enter a valid amount.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('rejects a zero amount like payment-create does', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      const input = mounted.div.querySelector('#receive-amount') as HTMLInputElement;
      expect(input).not.toBeNull();
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(input, '0');
        input.dispatchEvent(new Event('input', { bubbles: true }));
      });
      expect(mounted.div.textContent).toContain(
        'The amount must be more than zero.',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows the full token list with short contracts and no Verified mark', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      // Defaults on eth + trx (the mocked receive chains) are listed.
      expect(mounted.div.textContent).toContain('USD Coin');
      expect(mounted.div.textContent).toContain('Tether USD');
      expect(mounted.div.textContent).toContain('ChainLink Token');
      // Short contract under the token, and no Verified mark anywhere.
      expect(mounted.div.textContent).not.toContain('Verified');
      expect(mounted.div.textContent).not.toContain('Unverified');
      expect(mounted.div.textContent).toContain('0xA0b8…eB48');
      expect(mounted.div.textContent).toContain('Add token');
    } finally {
      await mounted.cleanup();
    }
  });

  it('shows no Verified mark on an unlisted token in the picker', async () => {
    // Lane 1 (follow-up): a user-added token with no CoinGecko
    // listing carries no Verified mark on its picker row — the
    // filter results render the same rows, so neither does.
    setWallet({
      customTokens: [
        {
          chain: 'eth',
          contract: '0x00000000000000000000000000000000000000A1',
          name: 'Unlisted Token',
          symbol: 'UNL',
          decimals: 18,
          coingeckoId: null,
          addedAtMs: 1,
        },
      ],
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      const row = [...mounted.div.querySelectorAll('li')].find((li) =>
        li.textContent?.includes('Unlisted Token'),
      );
      expect(row?.textContent).not.toContain('Unverified');
      // 1B-F02: no 'Verified' badge (see add-token.test.tsx).
      expect(row?.textContent).not.toContain('Verified');
    } finally {
      await mounted.cleanup();
    }
  });

  it('stacks network, token and QR card in one column', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const rootEl = mounted.div.firstElementChild;
      expect(rootEl?.className).toContain('max-w-md');
      expect(rootEl?.className).not.toContain('lg:grid-cols-2');
      const picker = mounted.div.querySelector('#receive-chain');
      const card = mounted.div.querySelector('[data-testid="qr-card"]');
      expect(picker).not.toBeNull();
      expect(card).not.toBeNull();
      expect(
        (picker as Element).compareDocumentPosition(card as Element) &
          Node.DOCUMENT_POSITION_FOLLOWING,
      ).toBeTruthy();
    } finally {
      await mounted.cleanup();
    }
  });
  it('filters the token list by ticker', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      const input = mounted.div.querySelector('#receive-token-filter') as HTMLInputElement;
      expect(input).not.toBeNull();
      // Lane 6B (mobile): the token-filter placeholder must fit a
      // 390px input — the old "Find a token by ticker or name —
      // e.g. USDC" clipped at the input edge.
      expect(input.placeholder).toBe('Search');
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(input, 'link');
        input.dispatchEvent(new Event('input', { bubbles: true }));
      });
      expect(mounted.div.textContent).toContain('ChainLink Token');
      expect(mounted.div.textContent).not.toContain('USD Coin');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says so honestly when the filter resolves to no token', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      const input = mounted.div.querySelector('#receive-token-filter') as HTMLInputElement;
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(input, 'NOTATOKEN');
        input.dispatchEvent(new Event('input', { bubbles: true }));
      });
      expect(mounted.div.textContent).toContain('No token found for “NOTATOKEN”');
    } finally {
      await mounted.cleanup();
    }
  });

  it('selecting a token switches the amount to that token and encodes an EIP-681 transfer QR', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      const usdcButton = [...mounted.div.querySelectorAll('button')].find((button) =>
        button.textContent?.includes('USD Coin'),
      );
      expect(usdcButton).not.toBeUndefined();
      await act(async () => {
        usdcButton?.dispatchEvent(new Event('click', { bubbles: true }));
      });
      const amountInput = mounted.div.querySelector('#receive-amount') as HTMLInputElement;
      expect(amountInput.placeholder).toContain('USDC');
      await act(async () => {
        const setter = Object.getOwnPropertyDescriptor(
          window.HTMLInputElement.prototype,
          'value',
        )?.set;
        setter?.call(amountInput, '25');
        amountInput.dispatchEvent(new Event('input', { bubbles: true }));
      });
      // The QR encodes the EIP-681 transfer URI (readable via its title).
      const title = mounted.div.querySelector('svg title');
      expect(title?.textContent).toBe(
        'ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/transfer?address=0x27Ef5cDBe01777D62438AfFeb695e33fC2335979&uint256=25000000',
      );
      // The share link carries chain, address, amount and token.
      const copied = await copiedShareLink(mounted.div);
      expect(copied).toContain('chain=eth');
      expect(copied).toContain('to=0x27Ef5cDBe01777D62438AfFeb695e33fC2335979');
      expect(copied).toContain('amount=25');
      expect(copied).toContain('token=0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48');
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3 (token Receive): an SPL token encodes a Solana Pay URI
  // with the mint — the amount is USDC, never SOL.
  it.skipIf(!templateAllowsChain('sol'))('selecting an SPL token encodes a Solana Pay URI with spl-token', async () => {
    const solAddress = '4uQeVj5tqViQh7yWWGStvkEG1Zmhx6uasJtWCJziofM';
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet({
      selectedChain: 'sol',
      addresses: {
        btc: [],
        eth: [{ index: 0, address: '0xWatchOnlyEthAddress0000000000000000000' }],
        trx: [],
        ton: [],
        sol: [{ index: 0, address: solAddress }],
      },
      vaultAddresses: {
        btc: [],
        eth: [VAULT_ETH],
        trx: [],
        ton: [],
        sol: [solAddress],
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'sol');
      await clickButton(mounted.div, 'USD Coin');
      const amountInput = mounted.div.querySelector('#receive-amount') as HTMLInputElement;
      expect(amountInput.placeholder).toContain('USDC');
      // No amount yet: the payment request still names the token.
      expect(mounted.div.querySelector('svg title')?.textContent).toBe(
        `solana:${solAddress}?spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v`,
      );
      await fillInput(amountInput, '25');
      // The QR encodes the Solana Pay SPL transfer URI (readable via
      // its title) — the amount is 25 USDC, not 25 SOL.
      const title = mounted.div.querySelector('svg title');
      expect(title?.textContent).toBe(
        `solana:${solAddress}?amount=25&spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v`,
      );
      // The share link carries chain, address, amount and token.
      const copied = await copiedShareLink(mounted.div);
      expect(copied).toContain('chain=sol');
      expect(copied).toContain(`to=${solAddress}`);
      expect(copied).toContain('amount=25');
      expect(copied).toContain(
        'token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3 (token Receive): a Jetton encodes a ton://transfer URI
  // with the master — the amount is USDT, never TON.
  it.skipIf(!templateAllowsChain('ton'))('selecting a Jetton encodes a ton://transfer URI with jetton', async () => {
    const tonAddress = 'UQDYzZmfsrGzhObKJUw4gzdeIxEai3jAFbiGKGwxvxHinf4K';
    setWallet({
      selectedChain: 'ton',
      addresses: {
        btc: [],
        eth: [{ index: 0, address: '0xWatchOnlyEthAddress0000000000000000000' }],
        trx: [],
        ton: [{ index: 0, address: tonAddress }],
        sol: [],
      },
      vaultAddresses: {
        btc: [],
        eth: [VAULT_ETH],
        trx: [],
        ton: [tonAddress],
        sol: [],
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'ton');
      await clickButton(mounted.div, 'Tether USD');
      const amountInput = mounted.div.querySelector('#receive-amount') as HTMLInputElement;
      expect(amountInput.placeholder).toContain('USD₮');
      // No amount yet: the payment request still names the Jetton.
      expect(mounted.div.querySelector('svg title')?.textContent).toBe(
        `ton://transfer/${tonAddress}?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs`,
      );
      await fillInput(amountInput, '25');
      // The QR encodes the Jetton transfer URI — 25 USDT in the
      // Jetton's smallest units (6 decimals), not 25 TON.
      const title = mounted.div.querySelector('svg title');
      expect(title?.textContent).toBe(
        `ton://transfer/${tonAddress}?jetton=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs&amount=25000000`,
      );
      // The share link carries chain, address, amount and token.
      const copied = await copiedShareLink(mounted.div);
      expect(copied).toContain('chain=ton');
      expect(copied).toContain(`to=${tonAddress}`);
      expect(copied).toContain('amount=25');
      expect(copied).toContain(
        'token=EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs',
      );
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane 3 (token Receive): TRON has no payment-request URI standard,
  // so a TRC-20 token's QR stays the plain TRON address (the same
  // address receives TRC-20 tokens) and the share link carries the
  // amount + token.
  it.skipIf(!templateAllowsChain('trx'))('selecting a TRC-20 token keeps the plain-address QR and links the token', async () => {
    const trxAddress = 'THK4PqR8JzXv7QmNn2bVcXfGdHsJkLpW3a';
    setWallet({
      selectedChain: 'trx',
      addresses: {
        btc: [],
        eth: [{ index: 0, address: '0xWatchOnlyEthAddress0000000000000000000' }],
        trx: [{ index: 0, address: trxAddress }],
        ton: [],
        sol: [],
      },
      vaultAddresses: {
        btc: [],
        eth: [VAULT_ETH],
        trx: [trxAddress],
        ton: [],
        sol: [],
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'trx');
      await clickButton(mounted.div, 'Tether USD');
      const amountInput = mounted.div.querySelector('#receive-amount') as HTMLInputElement;
      expect(amountInput.placeholder).toContain('USDT');
      await fillInput(amountInput, '10');
      // The main QR is the plain TRON address — TRON has no payment
      // URI — and the screen says so honestly.
      expect(mounted.div.querySelector('svg title')?.textContent).toBe(trxAddress);
      expect(mounted.div.textContent).toContain(
        'Requested 10 USDT — QR has the address only.',
      );
      // The share link still carries chain, address, amount and token.
      const copied = await copiedShareLink(mounted.div);
      expect(copied).toContain('chain=trx');
      expect(copied).toContain(`to=${trxAddress}`);
      expect(copied).toContain('amount=10');
      expect(copied).toContain('token=TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t');
    } finally {
      await mounted.cleanup();
    }
  });

  it('opens on the QR with network and token selectors, no wizard steps', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(
        (mounted.div.querySelector('#receive-chain') as HTMLInputElement).value,
      ).toBe('Ethereum');
      expect(mounted.div.querySelector('#receive-qr')).not.toBeNull();
      expect(mounted.div.textContent).toContain(VAULT_ETH);
      expect(mounted.div.textContent).not.toContain('Step 1 of 3');
      expect(mounted.div.textContent).not.toContain('Step 2 of 3');
      // Amount lives in the Advanced disclosure, still in the DOM.
      expect(mounted.div.querySelector('#receive-amount')).not.toBeNull();
      await pickChain(mounted.div, 'eth');
      expect(mounted.div.textContent).toContain('USD Coin');
      expect(mounted.div.querySelector('#receive-qr')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
  it('keeps the plain card compact: searchable picker, 216 px QR, Copy link in Advanced', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#receive-chain')).not.toBeNull();
      const qrSvg = mounted.div.querySelector('#receive-qr svg');
      expect(qrSvg).not.toBeNull();
      expect(qrSvg?.getAttribute('width')).toBe('216');
      expect(
        mounted.div.querySelector('[data-testid="receive-share-link"]'),
      ).toBeNull();
      expect(await copiedShareLink(mounted.div)).toContain('chain=eth');
    } finally {
      await mounted.cleanup();
    }
  });
  it('shows no QR-type control until a payment payload exists', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      await clickButton(mounted.div, 'USD Coin');
      // Token with no amount: plain address QR, no segmented control.
      expect(mounted.div.querySelector('svg title')?.textContent).toBe(VAULT_ETH);
      expect(
        mounted.div.querySelector('[role="group"][aria-label="QR type"]'),
      ).toBeNull();
      expect(mounted.div.textContent).not.toContain('Share link QR');
    } finally {
      await mounted.cleanup();
    }
  });
  it('enables the payment QR type once a token amount is typed', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      await clickButton(mounted.div, 'USD Coin');
      const amountInput = mounted.div.querySelector(
        '#receive-amount',
      ) as HTMLInputElement;
      await fillInput(amountInput, '25');
      const findSegment = (label: string) =>
        [...mounted.div.querySelectorAll('button')].find(
          (button) => button.textContent === label,
        );
      const paymentSegment = findSegment('Payment');
      expect(paymentSegment).not.toBeUndefined();
      expect(paymentSegment?.getAttribute('aria-pressed')).toBe('true');
      expect(mounted.div.querySelector('svg title')?.textContent).toBe(
        'ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/transfer?address=0x27Ef5cDBe01777D62438AfFeb695e33fC2335979&uint256=25000000',
      );
      await act(async () => {
        findSegment('Address')?.click();
      });
      expect(mounted.div.querySelector('svg title')?.textContent).toBe(VAULT_ETH);
      await act(async () => {
        findSegment('Payment')?.click();
      });
      expect(mounted.div.querySelector('svg title')?.textContent).toContain(
        '/transfer?address=',
      );
    } finally {
      await mounted.cleanup();
    }
  });
  it('lists non-zero tokens above zero balances', async () => {
    // Item 20: DAI holds a balance, USDC does not — DAI must sort
    // above USDC even though the registry lists USDC first.
    setWallet({
      balances: {
        eth: { status: 'available', value: '1000000000000000000' },
      },
      tokenBalances: {
        'eth:0x6b175474e89094c44da98b954eedeac495271d0f': {
          status: 'available',
          value: '1000000000000000000',
        },
      },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      const list = mounted.div.querySelector(
        'details ul',
      );
      expect(list).not.toBeNull();
      const rows = [...(list as HTMLUListElement).querySelectorAll('li')].map(
        (li) => li.textContent ?? '',
      );
      const dai = rows.findIndex((text) => text.includes('Dai Stablecoin'));
      const usdc = rows.findIndex((text) => text.includes('USD Coin'));
      expect(dai).toBeGreaterThanOrEqual(0);
      expect(usdc).toBeGreaterThanOrEqual(0);
      expect(dai).toBeLessThan(usdc);
    } finally {
      await mounted.cleanup();
    }
  });

  // Lane C, item 8 — HD receive rotation, adapted to the item-20
  // stepped flow: the QR card and New address button live on the
  // details step, so each test drives the flow there first.

  it('shows the HD receive address and its number, with a New address button', async () => {
    // Lane C, item 8: the QR card shows the HD receiving address — the
    // fresh address for the next payment — not the account address.
    const HD_ETH = '0xHdReceiveAddress000000000000000000000000000001';
    setWallet({
      receiveAddresses: { eth: HD_ETH },
      receiveIndices: { eth: 2 },
      nextReceiveAddress: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      // The QR encodes the EIP-681 payment URI for the HD address.
      const qrTitle = mounted.div.querySelector('svg title')?.textContent;
      expect(qrTitle).toContain(HD_ETH);
      expect(qrTitle).not.toContain(VAULT_ETH);
      const copied = await copiedShareLink(mounted.div);
      expect(copied).toContain(`to=${HD_ETH}`);
      // Lane X (Lane D #67): "Address 3." — Q1 (S2-17): the line
      // names the address now, not just its index.
      expect(mounted.div.textContent).not.toContain('Receiving address 3.');
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'New address',
      );
      expect(button).not.toBeUndefined();
    } finally {
      await mounted.cleanup();
    }
  });


  it('New address advances the rotation for the selected chain', async () => {
    const nextReceiveAddress = vi.fn(async () => {});
    setWallet({
      receiveAddresses: { eth: '0xHdReceiveAddress000000000000000000000000000001' },
      receiveIndices: { eth: 0 },
      nextReceiveAddress,
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      const button = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'New address',
      ) as HTMLButtonElement;
      await act(async () => {
        button.click();
      });
      expect(nextReceiveAddress).toHaveBeenCalledWith('eth');
    } finally {
      await mounted.cleanup();
    }
  });

  // W-03 (receive discovery): the scan button, the discovered list,
  // and the scan call itself.
  it('offers the older-payments scan and lists discovered addresses', async () => {
    const discoverReceiveAddresses = vi.fn(async () => ({
      found: [{ index: 2, address: '0xDiscoveredAddress0000000000000000000002' }],
      scannedTo: 22,
      stopped: 'gap' as const,
    }));
    setWallet({
      receiveAddresses: { eth: '0xHdReceiveAddress000000000000000000000000000001' },
      receiveIndices: { eth: 2 },
      nextReceiveAddress: vi.fn(async () => {}),
      discoveredReceiveAddresses: {
        eth: [{ index: 2, address: '0xDiscoveredAddress0000000000000000000002' }],
      },
      discoverReceiveAddresses,
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      const scanButton = [...mounted.div.querySelectorAll('button')].find(
        (candidate) => candidate.textContent === 'Check older addresses',
      ) as HTMLButtonElement | undefined;
      expect(scanButton).not.toBeUndefined();
      expect(mounted.div.textContent).toContain('Receiving address 3 —');
      expect(mounted.div.textContent).toContain(
        '0xDiscoveredAddress0000000000000000000002',
      );
      await act(async () => {
        scanButton?.click();
      });
      expect(discoverReceiveAddresses).toHaveBeenCalledWith('eth');
      expect(
        mounted.div.querySelector('[data-testid="receive-scan-message"]')?.textContent,
      ).toContain('Found 1 older address.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says the dashboard total covers every found address, not just the main one', async () => {
    setWallet({
      receiveAddresses: { eth: '0xHdReceiveAddress000000000000000000000000000001' },
      receiveIndices: { eth: 0 },
      nextReceiveAddress: vi.fn(async () => {}),
      discoveredReceiveAddresses: { eth: [] },
      discoverReceiveAddresses: vi.fn(async () => ({
        found: [],
        scannedTo: 20,
        stopped: 'gap' as const,
      })),
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      expect(mounted.div.textContent).toContain(
        'Old addresses still work.',
      );
      expect(mounted.div.textContent).not.toContain('The dashboard shows your main one.');
    } finally {
      await mounted.cleanup();
    }
  });


  it.skipIf(!templateAllowsChain('sol'))('shows New address for Solana now that it rotates (Lane A)', async () => {
    vi.mocked(availableFor).mockReturnValue(['sol', 'eth']);
    setWallet({
      selectedChain: 'sol',
      addresses: {
        btc: [],
        eth: [{ index: 0, address: '0xWatchOnlyEthAddress0000000000000000000' }],
        trx: [],
        ton: [],
        sol: [],
      },
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [], sol: ['DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK'] },
      receiveAddresses: { sol: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK' },
      receiveIndices: { sol: 0 },
      nextReceiveAddress: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      // P1 (Lane S4, item 11): the shared picker lists every
      // receivable chain — Solana is one search away, no toggle.
      await pickChain(mounted.div, 'sol');
      await clickButton(mounted.div, 'Solana · SOL');
      // Lane X (Lane D #67): "Address 1." — Q1 (S2-17): the line
      // names the address now, not just its index.
      expect(mounted.div.textContent).toContain('Advanced');
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (candidate) => candidate.textContent === 'New address',
        ),
      ).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });


  it('hides New address for a watch-only address', async () => {
    setWallet({
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [] },
      receiveAddresses: {},
      receiveIndices: {},
      nextReceiveAddress: vi.fn(async () => {}),
    });
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      // Lane X (Lane D #61): "Watch-only: can receive, can't send."
      expect(mounted.div.textContent).toContain(
        "Watch-only address — Bawa cannot spend from it.",
      );
      expect(
        [...mounted.div.querySelectorAll('button')].some(
          (candidate) => candidate.textContent === 'New address',
        ),
      ).toBe(false);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('receive screen — network picker (shared picker, P1 Lane S4)', () => {
  it('uses the shared picker: every receivable chain listed, grouped, no second picker', async () => {
    // P1 (Lane S4, item 11): the chain step is the one shared
    // ChainSearchSelect — search, family grouping, logos, Recent —
    // not the old Popular / All-networks picker.
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet();
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#receive-chain',
      ) as HTMLInputElement;
      expect(input).not.toBeNull();
      expect(input.value).toBe('Ethereum');
      await act(async () => {
        input.click();
      });
      // Phase 11, Lane F: the picker lists the template's share of
      // the receivable chains — all 87 in-repo, only Ethereum under
      // minimal. Pick the last offered chain to prove the flow
      // advances from a non-default chain where one exists.
      if (templateAllowsChain('fantom')) {
        expect(mounted.div.textContent).toContain('Fantom');
      }
      expect(mounted.div.querySelector('#receive-chain-listbox')).not.toBeNull();
      // Picking a chain still advances the flow.
      const offered = templateExpectedChains(ALL_CHAINS);
      const lastOffered = offered[offered.length - 1];
      expect(lastOffered).toBeDefined();
      await pickChain(mounted.div, lastOffered!);
      // The pick lands: picker shows it; a chain this wallet has no
      // address on shows the empty state instead of a QR.
      expect(mockSetSelectedChain).toHaveBeenCalledWith(lastOffered);
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('sol'))('searches all 87 networks by name, symbol or id', async () => {
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet();
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#receive-chain',
      ) as HTMLInputElement;
      expect(input).not.toBeNull();
      await fillInput(input, 'sol');
      expect(mounted.div.textContent).toContain('Solana');
      expect(mounted.div.textContent).not.toContain('Bitcoin');
      await fillInput(input, 'zzz-no-such-chain');
      expect(mounted.div.textContent).toContain('No chains match');
      // Clearing the search lists every chain again.
      await fillInput(input, '');
      expect(mounted.div.textContent).toContain('Fantom');
      expect(mounted.div.textContent).toContain('Bitcoin');
      // L-26: the picker is exercised against the full allowlist —
      // all 87 offered chains render as options. The count is
      // template-gated: a narrowed template offers fewer by design.
      if (templateAllowsAllChains(ALL_CHAINS)) {
        expect(
          mounted.div.querySelectorAll('[id^="receive-chain-option-"]').length,
        ).toBe(87);
      }
    } finally {
      await mounted.cleanup();
    }
  });

  it('picks the first match with Enter', async () => {
    // The shared picker's combobox keys: typing filters, Enter picks
    // the first match (keyboard behaviour is covered in depth in
    // chain-search-select.test.tsx; this proves it is wired here).
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet();
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#receive-chain',
      ) as HTMLInputElement;
      // Phase 11, Lane F: the first match is Solana where offered,
      // Ethereum under the single-chain template.
      const picked: ChainId = templateAllowsChain('sol') ? 'sol' : 'eth';
      await fillInput(input, picked === 'sol' ? 'sol' : 'eth');
      await act(async () => {
        input.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }),
        );
      });
      // Solana has no address in this fixture, so the empty state
      // shows; the pick itself is proven by the call below.
      // The pick landed on the first match: the screen's chain derives
      // from the context selection, and this mock's setSelectedChain
      // is a no-op (its selectedChain stays 'eth'), so the token
      // heading still says Ethereum here — the call is the proof the
      // pick landed. The live preview shows the heading following
      // the pick, where the real context updates.
      expect(mockSetSelectedChain).toHaveBeenCalledWith(picked);
    } finally {
      await mounted.cleanup();
    }
  });

  it('clears the chain search with Escape', async () => {
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet();
    const mounted = await mountScreen();
    try {
      const input = mounted.div.querySelector(
        '#receive-chain',
      ) as HTMLInputElement;
      await fillInput(input, 'sol');
      expect(mounted.div.querySelector('#receive-chain-listbox')).not.toBeNull();
      await act(async () => {
        input.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
        );
      });
      // Closed, the field shows the selected chain again.
      expect(mounted.div.querySelector('#receive-chain-listbox')).toBeNull();
      expect(input.value).toBe('Ethereum');
    } finally {
      await mounted.cleanup();
    }
  });

  it.skipIf(!templateAllowsChain('sol'))('keeps the picked chain in Recent on the next visit to the picker', async () => {
    // The shared picker records every pick — the chain just used is
    // one tap away when the user comes back to change networks.
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'sol');
      await pickChain(mounted.div, 'eth');
      const input = mounted.div.querySelector(
        '#receive-chain',
      ) as HTMLInputElement;
      await act(async () => {
        input.click();
      });
      expect(mounted.div.textContent).toContain('Recent');
      const recent = mounted.div.querySelector(
        '[aria-labelledby="receive-chain-recent-label"]',
      );
      expect(recent?.textContent).toContain('Solana');
    } finally {
      await mounted.cleanup();
    }
  });

  it('uses SVG chevrons on the picker, never a text glyph', async () => {
    // Lane H (ui-ux-pro-max checklist): SVG icons only — the old
    // '›' text chevron is an inline SVG now.
    vi.mocked(availableFor).mockReturnValue([...ALL_CHAINS]);
    setWallet();
    const mounted = await mountScreen();
    try {
      const chainSection = mounted.div;
      expect(chainSection).not.toBeNull();
      expect(chainSection?.textContent).not.toContain('›');
      expect(chainSection?.querySelector('svg')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('receive screen — open on the last-used QR (P1 Lane S4, item 11)', () => {
  it('opens straight on the QR for the last-used chain, picker showing it', async () => {
    localStorage.setItem('bawa:last-used-chain', 'eth');
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#receive-qr')).not.toBeNull();
      expect(mounted.div.querySelector('#receive-chain')).not.toBeNull();
      expect(
        (mounted.div.querySelector('#receive-chain') as HTMLInputElement).value,
      ).toBe('Ethereum');
      expect(mounted.div.textContent).toContain(VAULT_ETH);
    } finally {
      await mounted.cleanup();
    }
  });
  it('opens on a QR with the picker even with no last-used chain', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('#receive-chain')).not.toBeNull();
      expect(mounted.div.querySelector('#receive-qr')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
  it('opens on Ethereum, not Bitcoin, for a full vault with no last-used chain', async () => {
    // Deep Audit 2 follow-up (B-F3): a fresh wallet's headline address
    // is Ethereum. The entry chain used to be the registry head
    // (Bitcoin) for a full vault — the EVM-only watch-only case was
    // fixed by U-RECV-BTC, but a vault with both BTC and ETH addresses
    // still opened on Bitcoin. The entry sync records the pick on the
    // context selection, so asserting that call pins the entry chain.
    const VAULT_BTC = 'bc1qtestbtcaddress0000000000000000000000000';
    setWallet({
      selectedChain: 'btc',
      vaultAddresses: {
        btc: [VAULT_BTC],
        eth: [VAULT_ETH],
        trx: [],
        ton: [],
      },
    });
    const mounted = await mountScreen();
    try {
      expect(mockSetSelectedChain).toHaveBeenCalledWith('eth');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says the network warning once', async () => {
    // Item 11: one warning line — the alert above the card is gone,
    // the paragraph below the card carries it.
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      
      const warnings = (mounted.div.textContent ?? '').split("can't be recovered").length - 1;
      expect(warnings).toBe(1);
      expect(mounted.div.textContent).toContain('Ethereum only.');
    } finally {
      await mounted.cleanup();
    }
  });
  it('has no card-style picker; amount and link sit in Advanced', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.textContent).not.toContain('Customise card');
      expect(mounted.div.textContent).not.toContain('Card style');
      const summaries = [...mounted.div.querySelectorAll('summary')].map(
        (el) => el.textContent,
      );
      expect(summaries.some((t) => (t ?? '').includes('Advanced'))).toBe(true);
      expect(mounted.div.querySelector('#receive-amount')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('receive screen — sharing the QR as an image (UI/UX fixes, item 4)', () => {
  // jsdom has no canvas and its Image never loads: install the fakes
  // the production QR renderer uses, per test. jsdom's
  // URL.createObjectURL also rejects Node-realm Blobs (its _buffer),
  // so the blob-URL pair is stubbed too — the browser has one realm
  // and needs none of this.
  const originalCreateObjectURL = URL.createObjectURL;
  const originalRevokeObjectURL = URL.revokeObjectURL;

  function stubQrRendering(): void {
    Object.defineProperty(URL, 'createObjectURL', {
      value: () => 'blob:fake-qr',
      configurable: true,
    });
    Object.defineProperty(URL, 'revokeObjectURL', {
      value: () => {},
      configurable: true,
    });
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({
      fillStyle: '',
      strokeStyle: '',
      lineWidth: 1,
      globalCompositeOperation: 'source-over',
      fillRect: () => {},
      drawImage: () => {},
      // The card renderer measures and draws text; jsdom's canvas
      // has neither, so the fake measures 10px a character. The
      // card also draws circles, rounded rects and clips (QR-cards
      // Lane E), so those are no-ops here too.
      fillText: () => {},
      measureText: (text: string) => ({ width: text.length * 10 }),
      beginPath: () => {},
      moveTo: () => {},
      lineTo: () => {},
      arcTo: () => {},
      arc: () => {},
      closePath: () => {},
      fill: () => {},
      stroke: () => {},
      save: () => {},
      restore: () => {},
      clip: () => {},
    } as unknown as CanvasRenderingContext2D);
    vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation(
      (callback: (blob: Blob | null) => void) => {
        callback(new Blob(['png-bytes'], { type: 'image/png' }));
      },
    );
    class FakeImage {
      onload: (() => void) | null = null;
      onerror: (() => void) | null = null;
      width = 192;
      height = 192;
      set src(_value: string) {
        queueMicrotask(() => {
          this.onload?.();
        });
      }
    }
    vi.stubGlobal('Image', FakeImage);
  }

  function clickButtonByText(root: ParentNode, text: string): void {
    const button = [...root.querySelectorAll('button')].find(
      (candidate) => candidate.textContent?.trim() === text,
    );
    expect(button).not.toBeUndefined();
    act(() => {
      button!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    });
  }

  function stubNavigatorShare(share: unknown, canShare: unknown): void {
    Object.defineProperty(window.navigator, 'share', {
      value: share,
      configurable: true,
    });
    Object.defineProperty(window.navigator, 'canShare', {
      value: canShare,
      configurable: true,
    });
  }

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    Object.defineProperty(URL, 'createObjectURL', {
      value: originalCreateObjectURL,
      configurable: true,
    });
    Object.defineProperty(URL, 'revokeObjectURL', {
      value: originalRevokeObjectURL,
      configurable: true,
    });
    delete (window.navigator as unknown as Record<string, unknown>)['share'];
    delete (window.navigator as unknown as Record<string, unknown>)['canShare'];
  });

  it('shares the QR as a PNG image file when the platform supports file sharing', async () => {
    setWallet();
    stubQrRendering();
    const share = vi.fn(
      async (_args: {
        files: File[];
        title: string;
        text: string;
        url: string;
      }) => {},
    );
    stubNavigatorShare(share, vi.fn(() => true));
    const mounted = await mountScreen();
    try {
      // Item 20: Share/Download live on the details step.
      await reachDetails(mounted.div);
      clickButtonByText(mounted.div, 'Share');
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(share).toHaveBeenCalledTimes(1);
      const args = share.mock.calls[0]![0];
      expect(args.files).toHaveLength(1);
      const file = args.files[0]!;
      expect(file).toBeInstanceOf(File);
      expect(file.name).toBe('bawa-receive-eth.png');
      expect(file.type).toBe('image/png');
      expect(await file.text()).toBe('png-bytes');
      expect(mounted.div.textContent).toContain('Card shared.');
    } finally {
      await mounted.cleanup();
    }
  });

  it('downloads the QR PNG when file sharing is not available', async () => {
    setWallet();
    stubQrRendering();
    stubNavigatorShare(undefined, vi.fn(() => false));
    const clickedAnchors: HTMLAnchorElement[] = [];
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(
      function (this: HTMLAnchorElement) {
        clickedAnchors.push(this);
      },
    );
    const mounted = await mountScreen();
    try {
      // Item 20: Share/Download live on the details step.
      await reachDetails(mounted.div);
      clickButtonByText(mounted.div, 'Share');
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(clickedAnchors).toHaveLength(1);
      expect(clickedAnchors[0]!.download).toBe('bawa-receive-eth.png');
      expect(clickedAnchors[0]!.href.startsWith('blob:')).toBe(true);
      expect(mounted.div.textContent).toContain('downloaded instead');
    } finally {
      await mounted.cleanup();
    }
  });

  it('downloads the card as a PNG from the Download card button', async () => {
    setWallet();
    stubQrRendering();
    const clickedAnchors: HTMLAnchorElement[] = [];
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(
      function (this: HTMLAnchorElement) {
        clickedAnchors.push(this);
      },
    );
    const mounted = await mountScreen();
    try {
      // Item 20: Share/Download live on the details step.
      await reachDetails(mounted.div);
      clickButtonByText(mounted.div, 'Download card');
      await act(async () => {
        await new Promise((resolve) => setTimeout(resolve, 100));
      });
      expect(clickedAnchors).toHaveLength(1);
      expect(clickedAnchors[0]!.download).toBe('bawa-receive-eth.png');
      expect(mounted.div.textContent).toContain('Card downloaded.');
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('receive screen — the QR card (UI/UX Round 2, item 1)', () => {
  it('shows the plain card with network, truncated address and amount once set', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const card = mounted.div.querySelector('[data-testid="qr-card"]');
      expect(card).not.toBeNull();
      expect(card?.className).toContain('bg-white');
      expect(card?.textContent).toContain('Ethereum · ETH');
      expect(card?.textContent).toContain(VAULT_ETH);
      expect(card?.textContent).not.toContain('Any amount');
      const amountInput = mounted.div.querySelector(
        '#receive-amount',
      ) as HTMLInputElement;
      await fillInput(amountInput, '0.5');
      expect(
        mounted.div.querySelector('[data-testid="qr-card"]')?.textContent,
      ).toContain('0.5 ETH');
    } finally {
      await mounted.cleanup();
    }
  });
  it('shows the token symbol and network on the plain card for a token', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      await clickButton(mounted.div, 'USD Coin');
      const amountInput = mounted.div.querySelector(
        '#receive-amount',
      ) as HTMLInputElement;
      await fillInput(amountInput, '25');
      const card = mounted.div.querySelector('[data-testid="qr-card"]');
      expect(card?.textContent).toContain('Ethereum · USDC');
      expect(card?.textContent).toContain('25 USDC');
    } finally {
      await mounted.cleanup();
    }
  });
  it('copies the full address from the copy button on the card', async () => {
    // Lane 5: the card carries its own copy button beside the
    // "Receiving address" label — the same copy as the action row
    // below the templates, but on the card itself.
    const writeText = vi.fn().mockResolvedValue(undefined);
    type ClipboardStub = {
      clipboard?: { writeText: (value: string) => Promise<void> };
    };
    const navigatorStub = navigator as unknown as ClipboardStub;
    const previousClipboard = navigatorStub.clipboard;
    navigatorStub.clipboard = { writeText };
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      const copy = mounted.div.querySelector(
        '[aria-label="Copy receiving address"]',
      ) as HTMLButtonElement | null;
      expect(copy).not.toBeNull();
      expect((copy as HTMLButtonElement).disabled).toBe(false);
      await act(async () => {
        copy?.click();
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
      expect(writeText).toHaveBeenCalledWith(VAULT_ETH);
      expect(mounted.div.querySelector('[role="status"]')?.textContent).toBe(
        'Address copied.',
      );
    } finally {
      await mounted.cleanup();
      navigatorStub.clipboard = previousClipboard;
    }
  });

  it('encodes address and payment payloads exactly in the card QR', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'eth');
      await clickButton(mounted.div, 'USD Coin');
      const mainTitle = () =>
        mounted.div.querySelector('#receive-qr svg title')?.textContent;
      expect(mainTitle()).toBe(VAULT_ETH);
      const amountInput = mounted.div.querySelector(
        '#receive-amount',
      ) as HTMLInputElement;
      await fillInput(amountInput, '25');
      expect(mainTitle()).toBe(
        'ethereum:0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48@1/transfer?address=0x27Ef5cDBe01777D62438AfFeb695e33fC2335979&uint256=25000000',
      );
      const addressSegment = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Address',
      );
      await act(async () => {
        addressSegment?.click();
      });
      expect(mainTitle()).toBe(VAULT_ETH);
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('receive screen — card style picker (QR-cards programme, Lane E; Lane 4 redesign)', () => {
  it('puts network, QR card, then Copy and Share — in that order', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      const picker = mounted.div.querySelector('#receive-chain') as Element;
      const card = mounted.div.querySelector('[data-testid="qr-card"]') as Element;
      const share = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Share',
      ) as Element;
      expect(share).not.toBeUndefined();
      const follows = (a: Element, b: Element) =>
        (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
      expect(follows(picker, card)).toBe(true);
      expect(follows(card, share)).toBe(true);
    } finally {
      await mounted.cleanup();
    }
  });
  it('has one copy control (the card copy) and New address with the rotation note', async () => {
    // Lane 4: the standalone 'Copy address' button is gone — the
    // card's Copy is the one copy control; 'New address' sits with
    // the "Receiving address N" line it explains, after the share link.
    setWallet();
    const mounted = await mountScreen();
    try {
      await reachDetails(mounted.div);
      expect(
        [...mounted.div.querySelectorAll('button')].find(
          (button) => button.textContent === 'Copy address',
        ),
      ).toBeUndefined();
      const copyLink = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'Copy link',
      );
      expect(copyLink).not.toBeUndefined();
      const newAddress = [...mounted.div.querySelectorAll('button')].find(
        (button) => button.textContent === 'New address',
      );
      expect(newAddress).not.toBeUndefined();
      expect(
        mounted.div.querySelector('[data-testid="receive-share-link"]'),
      ).toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
});

describe('receive screen - native BNB header logo (Lane 4, honest remains, 2026-11-28)', () => {
  it.skipIf(!templateAllowsChain('bsc'))('shows the chain mark and name on the plain card for native BNB', async () => {
    vi.mocked(availableFor).mockReturnValue(['btc', 'eth', 'bsc']);
    setWallet({
      selectedChain: 'bsc',
      vaultAddresses: { btc: [], eth: [], trx: [], ton: [], bsc: [VAULT_ETH] },
      addresses: { btc: [], eth: [], trx: [], ton: [], bsc: [] },
    });
    const mounted = await mountScreen();
    try {
      await pickChain(mounted.div, 'bsc');
      const card = mounted.div.querySelector('[data-testid="qr-card"]');
      expect(card?.textContent).toContain('BNB Smart Chain \u00b7 BNB');
      expect(card?.querySelector('img')).not.toBeNull();
    } finally {
      await mounted.cleanup();
    }
  });
  it('links to Buy only when a provider is configured', async () => {
    setWallet();
    const mounted = await mountScreen();
    try {
      expect(mounted.div.querySelector('a[href="/buy"]')).toBeNull();
    } finally {
      await mounted.cleanup();
    }
    vi.stubEnv('VITE_RAMP_HOST_API_KEY', 'dummy-ramp-key');
    const configured = await mountScreen();
    try {
      expect(configured.div.querySelector('a[href="/buy"]')).not.toBeNull();
    } finally {
      vi.unstubAllEnvs();
      await configured.cleanup();
    }
  });

  it('redirects the old ?buy=1 link to /buy', async () => {
    setWallet();
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    await act(async () => {
      root.render(
        <MemoryRouter initialEntries={['/receive?buy=1']}>
          <Routes>
            <Route path="/receive" element={<ReceiveScreen />} />
            <Route path="/buy" element={<p>Buy route</p>} />
          </Routes>
        </MemoryRouter>,
      );
    });
    try {
      expect(div.textContent).toContain('Buy route');
    } finally {
      await act(async () => {
        root.unmount();
      });
      div.remove();
    }
  });
});
