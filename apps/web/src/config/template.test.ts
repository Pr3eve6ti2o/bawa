// Phase 8: wallet templates. The template config is build-time data:
// which chains a fresh vault enables and which features exist at all.
// These tests pin the resolver (unknown values fall back to the full
// wallet, never to an invented chain or a crash) and the pure helpers
// the sidebar, bottom nav, routes and dashboard actions share.
import { describe, expect, it } from 'vitest';

import {
  TEMPLATE_CONFIG,
  filterTemplateGroups,
  filterTemplateItems,
  isTemplateActionEnabled,
  isTemplateFeatureEnabled,
  isTemplateRouteEnabled,
  resolveTemplateConfig,
  templateDefaultChains,
  templateFeatureForRoute,
} from './template';

describe('resolveTemplateConfig', () => {
  it('resolves the committed default to the full wallet', () => {
    expect(TEMPLATE_CONFIG.id).toBe('web-wallet');
    expect(TEMPLATE_CONFIG.chains).toBe('curated');
    expect(TEMPLATE_CONFIG.features).toEqual({
      send: true,
      swap: true,
      priceAlerts: true,
      addressBook: true,
      multiAccount: true,
      watchOnly: true,
    });
    expect(templateDefaultChains()).toBeNull();
    for (const feature of ['send', 'swap', 'priceAlerts', 'addressBook', 'multiAccount', 'watchOnly'] as const) {
      expect(isTemplateFeatureEnabled(feature)).toBe(true);
    }
  });

  it('keeps an explicit single-chain list, in registry order', () => {
    const config = resolveTemplateConfig({
      id: 'web-minimal-starter',
      name: 'Minimal starter',
      chains: ['eth'],
      features: { send: true, swap: false },
    });
    expect(config.chains).toEqual(['eth']);
    expect(config.features.swap).toBe(false);
    expect(config.features.send).toBe(true);
    // Features not mentioned stay on.
    expect(config.features.priceAlerts).toBe(true);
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
    for (const path of ['/', '/assets', '/receive', '/send', '/swap', '/alerts', '/address-book', '/wallets', '/security']) {
      expect(isTemplateRouteEnabled(path)).toBe(true);
    }
    expect(isTemplateActionEnabled('Send')).toBe(true);
    expect(isTemplateActionEnabled('Swap')).toBe(true);
    expect(isTemplateActionEnabled('Receive')).toBe(true);
  });

  it('filters nav items and drops groups left empty', () => {
    const moneyItems = [{ to: '/' }, { to: '/send' }, { to: '/swap' }];
    const walletsItems = [{ to: '/wallets' }];
    const groups = [
      { heading: 'Money', items: moneyItems },
      { heading: 'Wallets', items: walletsItems },
    ];
    // Default template: nothing filtered.
    expect(filterTemplateItems(moneyItems)).toHaveLength(3);
    expect(filterTemplateGroups(groups)).toHaveLength(2);
  });

  it('filterTemplateItems keeps ungated routes', () => {
    const items = [{ to: '/' }, { to: '/receive' }, { to: '/transactions' }];
    expect(filterTemplateItems(items)).toEqual(items);
  });
});
