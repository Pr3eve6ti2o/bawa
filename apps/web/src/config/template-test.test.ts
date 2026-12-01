// Phase 11, Lane F: unit tests for the template-aware test helpers
// (config/template-test.ts).
//
// These tests pin the helper logic through explicit configs built by
// resolveTemplateConfig — never through the singleton. The singleton is
// the full wallet in-repo and the template in a generated copy, so an
// assertion on it would be true in one shape and false in the other;
// the per-test uses of the helpers (skipIf / adapted expectations) are
// what exercise the singleton under both shapes.
import { describe, expect, it } from 'vitest';

import {
  templateAllowsAllChains,
  templateAllowsChain,
  templateAllowsFeature,
  templateExpectedChains,
} from './template-test';
import { resolveTemplateConfig, type TemplateConfig } from './template';
import { SUPPORTED_CHAINS } from '../wallet/chains';

const FULL: TemplateConfig = resolveTemplateConfig({
  id: 'web-wallet',
  name: 'Bawa web wallet (full)',
  chains: 'curated',
  allowedChains: 'all',
  features: {
    send: true,
    swap: true,
    priceAlerts: true,
    addressBook: true,
    multiAccount: true,
    watchOnly: true,
  },
});

const MINIMAL: TemplateConfig = resolveTemplateConfig({
  id: 'web-minimal-starter',
  name: 'Minimal starter',
  chains: ['eth'],
  allowedChains: ['eth'],
  features: {
    send: true,
    swap: false,
    priceAlerts: false,
    addressBook: false,
    multiAccount: false,
    watchOnly: true,
  },
});

const CURATED: TemplateConfig = resolveTemplateConfig({
  id: 'web-multichain-portfolio',
  name: 'Portfolio',
  chains: 'curated',
  allowedChains: 'curated',
  features: {
    send: true,
    swap: false,
    priceAlerts: false,
    addressBook: false,
    multiAccount: false,
    watchOnly: true,
  },
});

describe('templateAllowsChain', () => {
  it('allows every chain under the full wallet', () => {
    for (const chain of ['eth', 'sol', 'ton', 'trx', 'bsc', 'op'] as const) {
      expect(templateAllowsChain(chain, FULL)).toBe(true);
    }
  });

  it('allows only the allowlist under a narrowed template', () => {
    expect(templateAllowsChain('eth', MINIMAL)).toBe(true);
    expect(templateAllowsChain('sol', MINIMAL)).toBe(false);
    expect(templateAllowsChain('ton', MINIMAL)).toBe(false);
    expect(templateAllowsChain('btc', MINIMAL)).toBe(false);
    expect(templateAllowsChain('op', MINIMAL)).toBe(false);
  });

  it('allows the curated chains under a curated template', () => {
    expect(templateAllowsChain('eth', CURATED)).toBe(true);
    expect(templateAllowsChain('sol', CURATED)).toBe(true);
    expect(templateAllowsChain('cosmos', CURATED)).toBe(false);
  });
});

describe('templateAllowsFeature', () => {
  it('allows every feature under the full wallet', () => {
    for (const feature of [
      'send',
      'swap',
      'priceAlerts',
      'addressBook',
      'multiAccount',
      'watchOnly',
    ] as const) {
      expect(templateAllowsFeature(feature, FULL)).toBe(true);
    }
  });

  it('follows the switched-off features under a narrowed template', () => {
    expect(templateAllowsFeature('send', MINIMAL)).toBe(true);
    expect(templateAllowsFeature('watchOnly', MINIMAL)).toBe(true);
    expect(templateAllowsFeature('swap', MINIMAL)).toBe(false);
    expect(templateAllowsFeature('priceAlerts', MINIMAL)).toBe(false);
    expect(templateAllowsFeature('addressBook', MINIMAL)).toBe(false);
    expect(templateAllowsFeature('multiAccount', MINIMAL)).toBe(false);
  });
});

describe('templateExpectedChains', () => {
  it('returns the offered list unchanged under the full wallet', () => {
    const offered = ['sol', 'eth', 'btc'] as const;
    expect(templateExpectedChains(offered, { config: FULL })).toEqual([
      'sol',
      'eth',
      'btc',
    ]);
  });

  it('narrows to the allowlist, preserving offered order', () => {
    expect(
      templateExpectedChains(['sol', 'eth', 'btc'], { config: MINIMAL }),
    ).toEqual(['eth']);
    expect(
      templateExpectedChains(SUPPORTED_CHAINS, { config: CURATED }),
    ).toHaveLength(22);
  });

  it('never empties a picker by default: an empty intersection returns the offered list', () => {
    expect(
      templateExpectedChains(['sol', 'btc'], { config: MINIMAL }),
    ).toEqual(['sol', 'btc']);
  });

  it('returns [] for an empty intersection when emptyMeansUnchanged is false', () => {
    expect(
      templateExpectedChains(['sol', 'btc'], {
        config: MINIMAL,
        emptyMeansUnchanged: false,
      }),
    ).toEqual([]);
    expect(
      templateExpectedChains(['eth', 'sol'], {
        config: MINIMAL,
        emptyMeansUnchanged: false,
      }),
    ).toEqual(['eth']);
  });
});

describe('templateAllowsAllChains', () => {
  it('is true for any list under the full wallet', () => {
    expect(templateAllowsAllChains(['eth', 'sol', 'ton'], FULL)).toBe(true);
  });

  it('is true only when every offered chain is allowed', () => {
    expect(templateAllowsAllChains(['eth'], MINIMAL)).toBe(true);
    expect(templateAllowsAllChains(['eth', 'sol'], MINIMAL)).toBe(false);
    expect(templateAllowsAllChains(['sol'], MINIMAL)).toBe(false);
  });

  it('is not fooled by the never-empty rule: an empty intersection is not "all allowed"', () => {
    expect(templateAllowsAllChains(['sol', 'btc'], MINIMAL)).toBe(false);
  });
});
