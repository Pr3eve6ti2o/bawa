// Bundled NFT preview examples (Batch 6, DECISIONS §104). Original
// artwork generated in code as SVG — no copied assets, no real
// collection names, no contract, no floor price, no fiat value, no
// explorer or marketplace link. These render through the exact same
// grid/card/detail components as on-chain items, always behind a
// persistent Preview banner and a per-card Preview badge, and only
// when a lookup found no real NFT (see screens/nft-grid.tsx).
import type { NftItem } from './types';

interface PreviewSpec {
  slug: string;
  name: string;
  collectionName: string;
  description: string;
  sky: string;
  ground: string;
  accent: string;
  shape: 'kite' | 'stone' | 'wave' | 'lantern' | 'sprout' | 'moon';
}

/** One original geometric scene per example, drawn in code. */
function previewArt(spec: PreviewSpec): string {
  const shapes: Record<PreviewSpec['shape'], string> = {
    kite: `<polygon points="200,70 290,200 200,340 110,200" fill="${spec.accent}"/><line x1="200" y1="340" x2="160" y2="390" stroke="${spec.accent}" stroke-width="6"/>`,
    stone: `<ellipse cx="200" cy="240" rx="110" ry="80" fill="${spec.accent}"/><ellipse cx="165" cy="210" rx="38" ry="24" fill="#ffffff" opacity="0.35"/>`,
    wave: `<path d="M0,260 Q100,190 200,260 T400,260 L400,400 L0,400 Z" fill="${spec.accent}"/><circle cx="310" cy="100" r="42" fill="#ffffff" opacity="0.8"/>`,
    lantern: `<rect x="155" y="110" width="90" height="150" rx="42" fill="${spec.accent}"/><line x1="200" y1="60" x2="200" y2="110" stroke="${spec.accent}" stroke-width="6"/><circle cx="200" cy="185" r="26" fill="#ffffff" opacity="0.75"/>`,
    sprout: `<path d="M200,330 C200,240 200,190 200,140" stroke="${spec.accent}" stroke-width="10" fill="none"/><ellipse cx="160" cy="140" rx="52" ry="26" fill="${spec.accent}" transform="rotate(-30 160 140)"/><ellipse cx="242" cy="118" rx="52" ry="26" fill="${spec.accent}" transform="rotate(28 242 118)"/>`,
    moon: `<circle cx="215" cy="185" r="95" fill="${spec.accent}"/><circle cx="262" cy="150" r="82" fill="${spec.sky}"/><circle cx="105" cy="95" r="7" fill="#ffffff"/><circle cx="320" cy="300" r="6" fill="#ffffff"/>`,
  };
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 400">` +
    `<rect width="400" height="400" fill="${spec.sky}"/>` +
    `<rect y="320" width="400" height="80" fill="${spec.ground}"/>` +
    shapes[spec.shape] +
    `</svg>`;
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

const PREVIEW_SPECS: PreviewSpec[] = [
  {
    slug: 'paper-kite',
    name: 'Preview Kite No. 1',
    collectionName: 'Bawa Preview Kites',
    description: 'Example artwork generated in the app. Not a real NFT.',
    sky: '#dceefb',
    ground: '#b7d8a8',
    accent: '#e4572e',
    shape: 'kite',
  },
  {
    slug: 'tide-stone',
    name: 'Preview Stone No. 2',
    collectionName: 'Bawa Preview Stones',
    description: 'Example artwork generated in the app. Not a real NFT.',
    sky: '#e8e4f5',
    ground: '#c9c2e3',
    accent: '#5b5ea6',
    shape: 'stone',
  },
  {
    slug: 'sample-wave',
    name: 'Preview Wave No. 3',
    collectionName: 'Bawa Preview Waves',
    description: 'Example artwork generated in the app. Not a real NFT.',
    sky: '#d7f0ee',
    ground: '#9fd4cf',
    accent: '#17877b',
    shape: 'wave',
  },
  {
    slug: 'sample-lantern',
    name: 'Preview Lantern No. 4',
    collectionName: 'Bawa Preview Lanterns',
    description: 'Example artwork generated in the app. Not a real NFT.',
    sky: '#2e2a4f',
    ground: '#23203f',
    accent: '#f2b134',
    shape: 'lantern',
  },
  {
    slug: 'sample-seed',
    name: 'Preview Seed No. 5',
    collectionName: 'Bawa Preview Seeds',
    description: 'Example artwork generated in the app. Not a real NFT.',
    sky: '#eef6df',
    ground: '#cfe3ae',
    accent: '#4c956c',
    shape: 'sprout',
  },
  {
    slug: 'sample-moon',
    name: 'Preview Moon No. 6',
    collectionName: 'Bawa Preview Moons',
    description: 'Example artwork generated in the app. Not a real NFT.',
    sky: '#1d2440',
    ground: '#161b31',
    accent: '#f4e3b2',
    shape: 'moon',
  },
];

/** The preview examples, as ordinary NftItems with preview provenance. */
export const PREVIEW_NFT_ITEMS: readonly NftItem[] = PREVIEW_SPECS.map(
  (spec) => ({
    id: `preview:${spec.slug}`,
    provenance: 'preview',
    chain: 'eth',
    chainLabel: 'Preview',
    networkId: 'preview',
    standard: 'preview',
    contractAddress: null,
    tokenId: null,
    amount: '1',
    name: spec.name,
    collectionName: spec.collectionName,
    description: spec.description,
    imageUrl: previewArt(spec),
    traits: [],
    explorerUrl: null,
    suspectedSpam: false,
    source: 'preview',
    fetchedAt: 0,
  }),
);
