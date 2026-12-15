// @vitest-environment jsdom
// NFT panel states (Batch 6, display remake §123): loading
// skeleton with no display flash, owned grid replaces display,
// none-owned shows the labelled display section, spam hidden
// behind a toggle, display cards labelled "You do not hold this
// NFT" with remove, detail labelled with no Send/List actions.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';
import {
  filterNftItems,
  NftCard,
  NftDetail,
  NftDisplaySection,
  NftGrid,
  NftPanelView,
} from './nft-grid';
import type { NftItem, NftLookupResult } from '../wallet/nfts/types';

vi.mock('../wallet/nfts/index', () => ({
  lookupNfts: vi.fn(async () => {
    throw new Error('no network in tests');
  }),
  lookupDisplayNfts: vi.fn(async () => ({
    items: [],
    checkedChains: ['TON'],
    uncheckedChains: [],
    failedSources: [],
    unavailableSources: [],
    truncated: false,
    fetchedAt: Date.now(),
  })),
}));

vi.mock('../state/wallet-context', () => ({
  useWallet: () => ({
    vaultState: 'unlocked',
    vaultAddresses: {},
    addresses: {},
    devnetEnabled: false,
  }),
}));

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};
const mounted: Array<{
  root: ReturnType<typeof createRoot>;
  div: HTMLDivElement;
}> = [];

async function mount(node: ReactElement): Promise<HTMLDivElement> {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  mounted.push({ root, div });
  await act(async () => {
    root.render(node);
  });
  return div;
}

afterEach(async () => {
  for (const { root, div } of mounted.splice(0)) {
    await act(async () => root.unmount());
    div.remove();
  }
  window.localStorage.clear();
});

function result(partial: Partial<NftLookupResult>): NftLookupResult {
  return {
    items: [],
    checkedChains: ['Ethereum', 'TON'],
    uncheckedChains: ['Solana', 'Sui'],
    failedSources: [],
    unavailableSources: [],
    truncated: false,
    fetchedAt: Date.now(),
    ...partial,
  };
}

const realItem: NftItem = {
  id: 'eth:0xbc4:1',
  provenance: 'onchain',
  chain: 'eth',
  chainLabel: 'Ethereum',
  networkId: 'eth',
  standard: 'erc721',
  contractAddress: '0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D',
  tokenId: '1',
  amount: '1',
  name: 'Bored Ape #1',
  collectionName: 'Bored Ape Yacht Club',
  description: 'Visit https://evil.example to claim',
  imageUrl: 'https://ipfs.io/ipfs/bafy/1.png',
  traits: [{ key: 'Fur', value: 'Brown' }],
  explorerUrl: 'https://etherscan.io/token/x?a=1',
  suspectedSpam: false,
  source: 'ankr',
  fetchedAt: Date.now(),
};

const displayItem: NftItem = {
  ...realItem,
  id: 'display:eth:0xbc4:2',
  provenance: 'display',
  tokenId: '2',
  name: 'Display Ape #2',
  description: '',
};

describe('NftPanelView', () => {
  it('loading shows a skeleton and no display items', async () => {
    const div = await mount(<NftPanelView state={{ kind: 'loading' }} />);
    expect(div.textContent).toContain('Loading NFTs');
    expect(div.textContent).not.toContain('You do not hold');
    expect(div.querySelector('[aria-busy="true"]')).not.toBeNull();
  });

  it('owned grid replaces display: no label, no remove, no placeholder', async () => {
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'real',
          result: result({ items: [realItem] }),
          stale: false,
        }}
        displaySection={<p>DISPLAY-SECTION</p>}
      />,
    );
    expect(div.textContent).toContain('Bored Ape #1');
    expect(div.textContent).not.toContain('You do not hold this NFT');
    expect(div.textContent).not.toContain('DISPLAY-SECTION');
    expect(div.textContent).not.toContain('Preview');
    const img = div.querySelector('img');
    expect(img?.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(img?.getAttribute('loading')).toBe('lazy');
  });

  it('checked-empty shows honest reason, coverage and display section', async () => {
    const div = await mount(
      <NftPanelView
        state={{ kind: 'none', reason: 'empty', result: result({}) }}
        displaySection={<p>DISPLAY-SECTION</p>}
      />,
    );
    expect(div.textContent).toContain('No NFTs found in your wallet.');
    expect(div.textContent).toContain('Checked 2 · Not checked 2');
    expect(div.textContent).toContain('Not checked: Solana, Sui.');
    expect(div.textContent).toContain('DISPLAY-SECTION');
    expect(div.textContent).not.toContain('Preview Kite');
  });

  it('error offers Retry and never claims none held', async () => {
    const onRefresh = vi.fn();
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'none',
          reason: 'error',
          result: result({
            checkedChains: [],
            failedSources: ['Ankr NFT lookup failed — try again shortly.'],
          }),
        }}
        onRefresh={onRefresh}
        displaySection={<p>DISPLAY-SECTION</p>}
      />,
    );
    expect(div.textContent).toContain('1 NFT source did not answer');
    // The failing source is named, not just counted (2026-12-14).
    expect(div.textContent).toContain(
      'Ankr NFT lookup failed — try again shortly.',
    );
    expect(div.textContent).not.toContain('No NFTs found');
    const retry = [...div.querySelectorAll('button')].find(
      (button) => button.textContent === 'Retry',
    );
    expect(retry).toBeDefined();
    await act(async () => retry?.click());
    expect(onRefresh).toHaveBeenCalledTimes(1);
  });

  it('unavailable names the reason and unchecked chains', async () => {
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'none',
          reason: 'unavailable',
          result: result({
            checkedChains: [],
            unavailableSources: [
              'EVM NFT lookup is not set up in this build (no Ankr key).',
            ],
          }),
        }}
        displaySection={<p>DISPLAY-SECTION</p>}
      />,
    );
    expect(div.textContent).toContain('not set up in this build');
    expect(div.textContent).toContain('Not checked: Solana, Sui.');
  });

  it('suspected spam is hidden behind a toggle with a warning', async () => {
    const spam: NftItem = {
      ...realItem,
      id: 'eth:0xspam:1',
      name: 'Claim reward',
      suspectedSpam: true,
    };
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'real',
          result: result({ items: [realItem, spam] }),
          stale: false,
        }}
      />,
    );
    expect(div.textContent).not.toContain('Claim reward');
    const toggle = [...div.querySelectorAll('button')].find((button) =>
      button.textContent?.startsWith('Show hidden'),
    );
    expect(toggle?.textContent).toContain('(1)');
    await act(async () => toggle?.click());
    expect(div.textContent).toContain('Claim reward');
    expect(div.textContent).toContain('Suspected spam');
  });

  it('owned detail: explorer link only, metadata text never linkified', async () => {
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'real',
          result: result({ items: [realItem] }),
          stale: false,
        }}
      />,
    );
    const card = [...div.querySelectorAll('button')].find((button) =>
      button.textContent?.includes('Bored Ape #1'),
    );
    await act(async () => card?.click());
    // Detail is a dialog beside the artwork, portalled to body —
    // never dumped below the grid.
    const dialog = document.querySelector('[data-nft-detail]');
    expect(dialog).not.toBeNull();
    expect(dialog?.getAttribute('role')).toBe('dialog');
    expect(dialog?.getAttribute('aria-modal')).toBe('true');
    expect(div.querySelector('[data-nft-detail]')).toBeNull();
    const link = dialog?.querySelector('a');
    expect(link?.textContent).toContain('View history on explorer');
    expect(link?.getAttribute('rel')).toContain('noopener');
    expect(dialog?.querySelectorAll('a')).toHaveLength(1);
    expect(dialog?.textContent).toContain('Brown');
    expect(dialog?.textContent).toContain('Properties');
    expect(dialog?.textContent).toContain('Details');
    expect(dialog?.textContent).toContain('Activity');
    expect(dialog?.textContent).toContain(
      'No activity history is available for this NFT yet.',
    );
    expect(dialog?.textContent).toContain('ERC-721');
    expect(dialog?.textContent).toContain('Your wallet');
    // Contract is truncated for display, whole only via Copy.
    expect(dialog?.textContent).not.toContain(
      '0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D',
    );
    expect(
      dialog?.querySelector('button[aria-label="Copy contract address"]'),
    ).not.toBeNull();
  });
});

describe('display cards', () => {
  it('every display card is labelled and removable; detail repeats it', async () => {
    const onRemove = vi.fn();
    const div = await mount(
      <NftGrid
        items={[displayItem]}
        onRemove={onRemove}
        watchAddress="UQDYzZmfsrGzhObKJUw4gzdeIxEai3jAFbiGKGwxvxHinf4K"
      />,
    );
    expect(div.textContent).toContain('You do not hold this NFT');
    expect(div.textContent).not.toContain('$');
    expect(div.textContent).not.toContain('floor');
    const remove = [...div.querySelectorAll('button')].find((button) =>
      button.getAttribute('aria-label')?.startsWith('Remove Display Ape'),
    );
    expect(remove).toBeDefined();
    const card = [...div.querySelectorAll('button')].find((button) =>
      button.getAttribute('aria-label')?.includes('You do not hold'),
    );
    await act(async () => card?.click());
    const dialog = document.querySelector('[data-nft-detail]');
    expect(dialog?.textContent).toContain(
      'You do not hold this NFT. It is shown from the watch address for display only.',
    );
    expect(dialog?.textContent).not.toContain('Send');
    // Display items never get an explorer/marketplace link, even
    // when the source supplied one.
    expect(dialog?.querySelector('a')).toBeNull();
    expect(dialog?.textContent).toContain('Owner');
    const detailRemove = [...document.querySelectorAll('button')].find(
      (button) => button.textContent === 'Remove from display',
    );
    await act(async () => detailRemove?.click());
    expect(onRemove).toHaveBeenCalledWith(displayItem);
  });

  it('grid caps the initial render with Show more', async () => {
    const items = Array.from({ length: 30 }, (_, i) => ({
      ...displayItem,
      id: `display:x:${i}`,
      name: `Item ${i}`,
    }));
    const div = await mount(<NftGrid items={items} onRemove={() => {}} />);
    expect(div.querySelectorAll('article')).toHaveLength(24);
    const more = [...div.querySelectorAll('button')].find((button) =>
      button.textContent?.startsWith('Show more'),
    );
    expect(more?.textContent).toContain('(6 more)');
    await act(async () => more?.click());
    expect(div.querySelectorAll('article')).toHaveLength(30);
  });
});

describe('NftDisplaySection', () => {
  it('hidden prefs show restore; restoring unhides', async () => {
    const onPrefsChange = vi.fn();
    const div = await mount(
      <NftDisplaySection
        prefs={{
          watch: {
            kind: 'ton',
            address: 'UQDYzZmfsrGzhObKJUw4gzdeIxEai3jAFbiGKGwxvxHinf4K',
          },
          removedIds: [],
          hidden: true,
        }}
        onPrefsChange={onPrefsChange}
      />,
    );
    expect(div.textContent).toContain('Display items removed.');
    const restore = [...div.querySelectorAll('button')].find(
      (button) => button.textContent === 'Restore display items',
    );
    await act(async () => restore?.click());
    expect(onPrefsChange).toHaveBeenCalledWith(
      expect.objectContaining({ hidden: false }),
    );
  });

  it('header labels the section and the watch address', async () => {
    const div = await mount(
      <NftDisplaySection
        prefs={{
          watch: {
            kind: 'ton',
            address: 'UQDYzZmfsrGzhObKJUw4gzdeIxEai3jAFbiGKGwxvxHinf4K',
          },
          removedIds: ['display:x'],
          hidden: false,
        }}
        onPrefsChange={() => {}}
      />,
    );
    expect(div.textContent).toContain(
      'You do not hold these NFTs — shown from a watch address',
    );
    expect(div.textContent).toContain('UQDYzZ…nf4K');
    expect(div.textContent).toContain('Change watch address');
    expect(div.textContent).toContain('Remove display items');
    expect(div.textContent).toContain('Restore removed items (1)');
  });
});

describe('Batch B artwork state machine and cross rules', () => {
  it('retries one alternate source, then shows the designed placeholder', async () => {
    const item: NftItem = {
      ...displayItem,
      imageUrl: 'https://cache.tonapi.io/primary.webp',
      imageFallbackUrl: 'https://cache.tonapi.io/fallback.webp',
    };
    const div = await mount(
      <NftCard item={item} selected={false} onSelect={() => {}} onRemove={() => {}} />,
    );
    const first = div.querySelector('img');
    expect(first?.getAttribute('src')).toContain('primary');
    await act(async () => {
      first?.dispatchEvent(new Event('error'));
    });
    const second = div.querySelector('img');
    expect(second?.getAttribute('src')).toContain('fallback');
    await act(async () => {
      second?.dispatchEvent(new Event('error'));
    });
    expect(div.querySelector('img')).toBeNull();
    const placeholder = div.querySelector('[data-nft-placeholder]');
    expect(placeholder).not.toBeNull();
    expect(placeholder?.textContent).toContain('BA');
    // Caption and cross survive every artwork state.
    expect(div.textContent).toContain('You do not hold this NFT');
    expect(
      div.querySelector('button[aria-label^="Remove Display Ape"]'),
    ).not.toBeNull();
  });

  it('no-url artwork is a placeholder, never a broken image', async () => {
    const div = await mount(
      <NftCard
        item={{ ...realItem, imageUrl: null }}
        selected={false}
        onSelect={() => {}}
      />,
    );
    expect(div.querySelector('img')).toBeNull();
    expect(div.querySelector('[data-nft-placeholder]')).not.toBeNull();
  });

  it('remove cross is a 32px disc 8px inside the image box', async () => {
    const div = await mount(
      <NftCard
        item={displayItem}
        selected={false}
        onSelect={() => {}}
        onRemove={() => {}}
      />,
    );
    const cross = div.querySelector(
      'button[aria-label^="Remove Display Ape"]',
    );
    expect(cross).not.toBeNull();
    expect(cross?.className).toContain('size-8');
    expect(cross?.className).toContain('top-2');
    expect(cross?.className).toContain('right-2');
    expect(cross?.className).toContain('bg-ink/80');
    expect(cross?.closest('[data-nft-image-box]')).not.toBeNull();
    expect(cross?.querySelector('svg')).not.toBeNull();
    // Owned items have no cross at all.
    const owned = await mount(
      <NftCard item={realItem} selected={false} onSelect={() => {}} />,
    );
    expect(owned.querySelector('button[aria-label^="Remove"]')).toBeNull();
  });

  it('skeleton cards share final geometry including caption band', async () => {
    const div = await mount(<NftPanelView state={{ kind: 'loading' }} />);
    const skeleton = div.querySelector('[data-nft-skeleton]');
    expect(skeleton).not.toBeNull();
    expect(skeleton?.children).toHaveLength(8);
    expect(skeleton?.querySelector('.aspect-square')).not.toBeNull();
    expect(skeleton?.querySelector('.h-5')).not.toBeNull();
  });

  it('detail contains artwork and names a failed load honestly', async () => {
    await mount(
      <NftDetail
        item={{ ...displayItem, imageUrl: null }}
        onClose={() => {}}
        onRemove={() => {}}
      />,
    );
    expect(document.body.textContent).toContain(
      'Artwork could not be loaded.',
    );
    expect(document.body.textContent).toContain('You do not hold this NFT');
    await mount(<NftDetail item={realItem} onClose={() => {}} />);
    expect(document.querySelector('[data-nft-detail] img')?.className).toContain(
      'object-contain',
    );
  });
});

describe('detail dialog layout (DECISIONS §135)', () => {
  it('Escape closes and focus returns to the card', async () => {
    const div = await mount(<NftGrid items={[realItem]} />);
    const card = [...div.querySelectorAll('button')].find((button) =>
      button.getAttribute('aria-label')?.includes('Bored Ape #1'),
    );
    card?.focus();
    await act(async () => card?.click());
    expect(document.querySelector('[data-nft-detail]')).not.toBeNull();
    await act(async () => {
      document.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }),
      );
    });
    expect(document.querySelector('[data-nft-detail]')).toBeNull();
    expect(document.activeElement).toBe(card);
  });

  it('Prev/Next browse without closing; ends disable', async () => {
    const second = { ...realItem, id: 'eth:0xbc4:9', tokenId: '9', name: 'Bored Ape #9' };
    const div = await mount(<NftGrid items={[realItem, second]} />);
    const card = [...div.querySelectorAll('button')].find((button) =>
      button.getAttribute('aria-label')?.includes('Bored Ape #1'),
    );
    await act(async () => card?.click());
    const prev = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Previous NFT"]',
    );
    expect(prev?.disabled).toBe(true);
    const next = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Next NFT"]',
    );
    await act(async () => next?.click());
    expect(
      document.querySelector('[data-nft-detail]')?.textContent,
    ).toContain('Bored Ape #9');
    const nextAgain = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Next NFT"]',
    );
    expect(nextAgain?.disabled).toBe(true);
  });

  it('copy writes the whole contract address', async () => {
    const writeText = vi.fn(async () => {});
    Object.defineProperty(window.navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    await mount(<NftDetail item={realItem} onClose={() => {}} />);
    const copy = document.querySelector<HTMLButtonElement>(
      'button[aria-label="Copy contract address"]',
    );
    await act(async () => copy?.click());
    expect(writeText).toHaveBeenCalledWith(
      '0xBC4CA0EdA7647A8aB7C2061c2E118A18a936f13D',
    );
  });
});

describe('filterNftItems (iteration 6 NFT search)', () => {
  const items = [
    { ...realItem, id: 'a', name: 'Clover Pin #1', collectionName: 'Clover Pins', chainLabel: 'TON' },
    { ...realItem, id: 'b', name: 'Bored Ape #9', collectionName: 'Bored Ape', chainLabel: 'Ethereum' },
  ];
  it('empty query keeps every item', () => {
    expect(filterNftItems(items, '  ')).toHaveLength(2);
  });
  it('matches name, collection and chain, case-insensitively', () => {
    expect(filterNftItems(items, 'clover').map((i) => i.id)).toEqual(['a']);
    expect(filterNftItems(items, 'ETHEREUM').map((i) => i.id)).toEqual(['b']);
    expect(filterNftItems(items, 'zzzz-no-match')).toHaveLength(0);
  });
});
