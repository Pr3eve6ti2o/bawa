// Phase 8: wallet templates. The template config is build-time data:
// which chains a fresh vault enables and which features exist at all.
// These tests pin the resolver (unknown values fall back to the full
// wallet, never to an invented chain or a crash) and the pure helpers
// the sidebar, bottom nav, routes and dashboard actions share.
import { describe, expect, it } from 'vitest';

import {
  TEMPLATE_CONFIG,
  TEMPLATE_FEATURES,
  filterAllowedChains,
  filterTemplateGroups,
  filterTemplateItems,
  isTemplateActionEnabled,
  isTemplateRouteEnabled,
  resolveTemplateConfig,
  templateAllowedChains,
  templateFeatureForRoute,
  type TemplateConfig,
} from './template';
import { DEFAULT_ENABLED_CHAINS } from '../wallet/tokens';

import templateJson from '../../template.json';

describe('resolveTemplateConfig', () => {
  it('resolves the committed template.json as-is (whatever template this build is)', () => {
    // The singleton is the committed file, not necessarily the full
    // wallet: in a generated copy this file IS the template, so the
    // test pins the wiring (config == resolved file), not web-wallet.
    expect(TEMPLATE_CONFIG).toEqual(resolveTemplateConfig(templateJson));
    expect(TEMPLATE_CONFIG.id).toBe((templateJson as { id: string }).id);
  });

  it('resolves the full-wallet literal to the full wallet', () => {
    const full = resolveTemplateConfig({
      id: 'web-wallet',
      name: 'Bawa web wallet (full)',
      chains: 'curated',
      allowedChains: 'all',
      features: { send: true, swap: true, priceAlerts: true, addressBook: true, multiAccount: true, watchOnly: true },
    });
    expect(full.id).toBe('web-wallet');
    expect(full.chains).toBe('curated');
    expect(full.allowedChains).toBe('all');
    expect(full.features).toEqual({
      send: true,
      swap: true,
      priceAlerts: true,
      addressBook: true,
      multiAccount: true,
      watchOnly: true,
    });
  });

  it('keeps an explicit single-chain list, in registry order', () => {
    const config = resolveTemplateConfig({
      id: 'web-minimal-starter',
      name: 'Minimal starter',
      chains: ['eth'],
      allowedChains: ['eth'],
      features: { send: true, swap: false },
    });
    expect(config.chains).toEqual(['eth']);
    expect(config.allowedChains).toEqual(['eth']);
    expect(config.features.swap).toBe(false);
    expect(config.features.send).toBe(true);
    // Features not mentioned stay on.
    expect(config.features.priceAlerts).toBe(true);
  });

  it('defaults allowedChains to unrestricted when absent', () => {
    const config = resolveTemplateConfig({ chains: ['eth'], features: {} });
    expect(config.allowedChains).toBe('all');
  });

  it('drops unknown allowed chains and falls back to unrestricted when none remain', () => {
    const mixed = resolveTemplateConfig({
      chains: ['eth'],
      allowedChains: ['eth', 'no-such-chain', 'btc'],
      features: {},
    });
    expect(mixed.allowedChains).toEqual(['btc', 'eth']);
    const none = resolveTemplateConfig({ allowedChains: ['no-such-chain'], features: {} });
    expect(none.allowedChains).toBe('all');
    const junk = resolveTemplateConfig({ allowedChains: 42, features: {} });
    expect(junk.allowedChains).toBe('all');
  });

  it('expands "all" through templateDefaultChains', () => {
    const config = resolveTemplateConfig({ chains: 'all', features: {} });
    expect(config.chains).toBe('all');
  });

  it('drops unknown chains and falls back when none remain', () => {
    const mixed = resolveTemplateConfig({ chains: ['eth', 'no-such-chain', 'btc'], features: {} });
    expect(mixed.chains).toEqual(['btc', 'eth']);
    const none = resolveTemplateConfig({ chains: ['no-such-chain'], features: {} });
    expect(none.chains).toBe('curated');
    const junk = resolveTemplateConfig({ chains: 42, features: {} });
    expect(junk.chains).toBe('curated');
  });

  it('falls back to the full wallet for non-object input', () => {
    for (const raw of [null, undefined, 'web-minimal-starter', 7, []]) {
      const config = resolveTemplateConfig(raw);
      expect(config.id).toBe('web-wallet');
      expect(config.chains).toBe('curated');
      expect(config.features.send).toBe(true);
    }
  });

  it('treats a non-boolean feature value as on', () => {
    const config = resolveTemplateConfig({ features: { send: 'yes', swap: 0 } });
    expect(config.features.send).toBe(true);
    expect(config.features.swap).toBe(true);
  });

  it('ignores unknown feature keys', () => {
    const config = resolveTemplateConfig({ features: { staking: false, send: false } });
    expect(config.features.send).toBe(false);
    expect(config).not.toHaveProperty('features.staking');
  });
});

describe('templateAllowedChains / filterAllowedChains (Phase 8C)', () => {
  const minimal: TemplateConfig = {
    id: 'web-minimal-starter',
    name: 'Minimal starter',
    chains: ['eth'],
    allowedChains: ['eth'],
    features: { send: true, swap: false, priceAlerts: false, addressBook: false, multiAccount: false, watchOnly: true },
  };
  const portfolio: TemplateConfig = {
    id: 'web-multichain-portfolio',
    name: 'Portfolio',
    chains: 'curated',
    allowedChains: 'curated',
    features: { send: true, swap: false, priceAlerts: false, addressBook: false, multiAccount: false, watchOnly: true },
  };

  it('returns null for an unrestricted allowlist', () => {
    const full = resolveTemplateConfig({
      id: 'web-wallet',
      chains: 'curated',
      allowedChains: 'all',
      features: {},
    });
    expect(templateAllowedChains(full)).toBeNull();
    expect(templateAllowedChains(resolveTemplateConfig({ allowedChains: 'all' }))).toBeNull();
  });

  it('resolves "curated" to the 22 curated chains, from the one source', () => {
    const allowed = templateAllowedChains(portfolio);
    expect(allowed).toEqual([...DEFAULT_ENABLED_CHAINS]);
    expect(allowed).toHaveLength(22);
  });

  it('returns an explicit list as-is', () => {
    expect(templateAllowedChains(minimal)).toEqual(['eth']);
  });

  it('filterAllowedChains leaves the list unchanged when unrestricted', () => {
    const full = resolveTemplateConfig({
      id: 'web-wallet',
      chains: 'curated',
      allowedChains: 'all',
      features: {},
    });
    const input = ['btc', 'eth', 'sol'] as const;
    expect(filterAllowedChains(input, { config: full })).toEqual(['btc', 'eth', 'sol']);
  });

  it('filterAllowedChains narrows to the allowlist, preserving input order', () => {
    expect(filterAllowedChains(['sol', 'eth', 'btc'], { config: minimal })).toEqual(['eth']);
    expect(
      filterAllowedChains(['sol', 'cosmos', 'btc', 'eth', 'trx'], { config: portfolio }),
    ).toEqual(['sol', 'btc', 'eth', 'trx']);
  });

  it('filterAllowedChains never empties a picker: an empty intersection returns the input', () => {
    expect(filterAllowedChains(['sol', 'btc'], { config: minimal })).toEqual(['sol', 'btc']);
  });

  it('filterAllowedChains with emptyMeansUnchanged false returns [] for an empty intersection', () => {
    expect(
      filterAllowedChains(['sol', 'btc'], { config: minimal, emptyMeansUnchanged: false }),
    ).toEqual([]);
    expect(
      filterAllowedChains(['eth', 'sol'], { config: minimal, emptyMeansUnchanged: false }),
    ).toEqual(['eth']);
  });
});

describe('template route and nav helpers (default full template)', () => {
  it('maps the five gated routes to their features', () => {
    expect(templateFeatureForRoute('/send')).toBe('send');
    expect(templateFeatureForRoute('/swap')).toBe('swap');
    expect(templateFeatureForRoute('/alerts')).toBe('priceAlerts');
    expect(templateFeatureForRoute('/address-book')).toBe('addressBook');
    expect(templateFeatureForRoute('/wallets')).toBe('multiAccount');
    expect(templateFeatureForRoute('/receive')).toBeNull();
    expect(templateFeatureForRoute('/')).toBeNull();
    // Query strings and trailing slashes do not change the route.
    expect(templateFeatureForRoute('/send?scan=1')).toBe('send');
    expect(templateFeatureForRoute('/swap/')).toBe('swap');
  });

  it('enables every route under the default template', () => {
    // Phase 11, Lane F: the singleton is whatever template this build
    // is — in a generated copy it is NOT the full wallet. Pin the full
    // wallet through the explicit literal, and pin the singleton
    // relatively: a route is enabled exactly when its feature is on.
    // In-repo the singleton IS the full wallet, so every route is on.
    const full = resolveTemplateConfig({
      id: 'web-wallet',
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
    expect(templateAllowedChains(full)).toBeNull();
    for (const feature of TEMPLATE_FEATURES) {
      expect(full.features[feature]).toBe(true);
    }
    for (const path of ['/', '/assets', '/receive', '/send', '/swap', '/alerts', '/address-book', '/wallets', '/security']) {
      const feature = templateFeatureForRoute(path);
      expect(isTemplateRouteEnabled(path)).toBe(
        feature === null || TEMPLATE_CONFIG.features[feature],
      );
    }
    expect(isTemplateActionEnabled('Send')).toBe(TEMPLATE_CONFIG.features.send);
    expect(isTemplateActionEnabled('Swap')).toBe(TEMPLATE_CONFIG.features.swap);
    expect(isTemplateActionEnabled('Receive')).toBe(true);
  });

  it('filters nav items and drops groups left empty', () => {
    const moneyItems = [{ to: '/' }, { to: '/send' }, { to: '/swap' }];
    const walletsItems = [{ to: '/wallets' }];
    const groups = [
      { heading: 'Money', items: moneyItems },
      { heading: 'Wallets', items: walletsItems },
    ];
    // Phase 11, Lane F: the filtered lists hold exactly the items
    // whose route this build's template enables — under the default
    // template that is all of them; under a narrowed template the
    // switched-off routes drop out and an emptied group goes with them.
    const enabled = (to: string): boolean => {
      const feature = templateFeatureForRoute(to);
      return feature === null || TEMPLATE_CONFIG.features[feature];
    };
    expect(filterTemplateItems(moneyItems)).toEqual(
      moneyItems.filter((item) => enabled(item.to)),
    );
    expect(filterTemplateGroups(groups)).toEqual(
      groups
        .map((group) => ({
          ...group,
          items: group.items.filter((item) => enabled(item.to)),
        }))
        .filter((group) => group.items.length > 0),
    );
  });

  it('filterTemplateItems keeps ungated routes', () => {
    const items = [{ to: '/' }, { to: '/receive' }, { to: '/transactions' }];
    expect(filterTemplateItems(items)).toEqual(items);
  });
});
