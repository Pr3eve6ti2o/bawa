// @vitest-environment jsdom
// NFT panel states (Batch 6): loading skeleton with no preview
// flash, real grid with no preview mixed in, labelled preview for
// empty/unavailable/error, spam hidden behind a toggle, detail with
// no explorer/Send for preview items.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';
import { NftPanelView } from './nft-grid';
import { PREVIEW_NFT_ITEMS } from '../wallet/nfts/preview-items';
import type { NftItem, NftLookupResult } from '../wallet/nfts/types';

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

describe('NftPanelView', () => {
  it('loading shows a skeleton and no preview items', async () => {
    const div = await mount(<NftPanelView state={{ kind: 'loading' }} />);
    expect(div.textContent).toContain('Loading NFTs');
    expect(div.textContent).not.toContain('Preview Kite');
    expect(div.querySelector('[aria-busy="true"]')).not.toBeNull();
  });

  it('real grid has no preview banner, badge or example items', async () => {
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'real',
          result: result({ items: [realItem] }),
          stale: false,
        }}
      />,
    );
    expect(div.textContent).toContain('Bored Ape #1');
    expect(div.textContent).not.toContain('Preview — example only');
    expect(div.textContent).not.toContain('Preview Kite');
    const img = div.querySelector('img');
    expect(img?.getAttribute('referrerpolicy')).toBe('no-referrer');
    expect(img?.getAttribute('loading')).toBe('lazy');
  });

  it('checked-empty shows banner, per-card badges and checked chains', async () => {
    const div = await mount(
      <NftPanelView
        state={{ kind: 'preview', reason: 'empty', result: result({}) }}
      />,
    );
    expect(div.textContent).toContain(
      'Preview — example only, not in your wallet.',
    );
    expect(div.textContent).toContain('No NFTs found.');
    expect(div.textContent).toContain('Checked 2 · Not checked 2');
    expect(div.textContent).toContain('Not checked: Solana, Sui.');
    expect(div.textContent).toContain('Preview Kite No. 1');
    const badges = [...div.querySelectorAll('span')].filter(
      (span) =>
        span.textContent === 'Preview' && span.className.includes('bg-sun'),
    );
    expect(badges.length).toBe(PREVIEW_NFT_ITEMS.length);
    // No floor price, fiat value or Send anywhere in preview.
    expect(div.textContent).not.toContain('$');
    expect(div.textContent).not.toContain('Send');
    expect(div.textContent).not.toContain('floor');
  });

  it('error preview offers Retry and never claims none held', async () => {
    const onRefresh = vi.fn();
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'preview',
          reason: 'error',
          result: result({
            checkedChains: [],
            failedSources: ['Ankr NFT lookup failed — try again shortly.'],
          }),
        }}
        onRefresh={onRefresh}
      />,
    );
    expect(div.textContent).toContain('Ankr NFT lookup failed');
    expect(div.textContent).not.toContain('No NFTs found');
    const retry = [...div.querySelectorAll('button')].find(
      (button) => button.textContent === 'Retry',
    );
    expect(retry).toBeDefined();
    await act(async () => retry?.click());
    expect(onRefresh).toHaveBeenCalledTimes(1);
  });

  it('unavailable preview names the reason and unchecked chains', async () => {
    const div = await mount(
      <NftPanelView
        state={{
          kind: 'preview',
          reason: 'unavailable',
          result: result({
            checkedChains: [],
            unavailableSources: [
              'EVM NFT lookup is not set up in this build (no Ankr key).',
            ],
          }),
        }}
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

  it('preview detail has no explorer link; real detail does, text-only', async () => {
    const previewDiv = await mount(
      <NftPanelView
        state={{ kind: 'preview', reason: 'empty', result: result({}) }}
      />,
    );
    const card = [...previewDiv.querySelectorAll('button')].find((button) =>
      button.textContent?.includes('Preview Kite No. 1'),
    );
    await act(async () => card?.click());
    // Banner + Preview chip label it; no repeated subtitle.
    expect(previewDiv.textContent).toContain(
      'Preview — example only, not in your wallet.',
    );
    expect(previewDiv.textContent).not.toContain(
      'Example only — not in your wallet.',
    );
    expect(previewDiv.querySelector('a')).toBeNull();

    const realDiv = await mount(
      <NftPanelView
        state={{
          kind: 'real',
          result: result({ items: [realItem] }),
          stale: false,
        }}
      />,
    );
    const realCard = [...realDiv.querySelectorAll('button')].find((button) =>
      button.textContent?.includes('Bored Ape #1'),
    );
    await act(async () => realCard?.click());
    const link = realDiv.querySelector('a');
    expect(link?.textContent).toContain('View on explorer');
    expect(link?.getAttribute('rel')).toContain('noopener');
    // Description URL is text, never linkified: only the explorer link.
    expect(realDiv.querySelectorAll('a')).toHaveLength(1);
    expect(realDiv.textContent).toContain('Brown');
  });
});
