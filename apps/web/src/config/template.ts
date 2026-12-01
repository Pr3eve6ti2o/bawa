// Template configuration for generated wallet templates (Phase 8).
//
// A template is a build-time configuration of the web wallet: which chains
// are enabled by default and which features exist at all. The generator
// (`scripts/generate-project.mjs`) writes a template's `template.json`
// into the generated copy; the app in this repo ships the committed
// default below (`apps/web/template.json`), which is the full wallet —
// the 22 curated chains with every feature on — so the in-repo behaviour
// is exactly the pre-template behaviour.
//
// The config is data, never code: unknown chains are dropped, unknown
// feature keys are ignored, and a missing or malformed value falls back
// to the full wallet rather than failing the build. Nothing here holds
// secrets, and nothing here changes derivation, signing or broadcast
// policy — a template only hides chains and features that already exist.
import templateJson from '../../template.json';

import { SUPPORTED_CHAINS, type ChainId } from '../wallet/chains';

/** Features a template can switch off. Every feature defaults to on. */
export type TemplateFeature =
  | 'send'
  | 'swap'
  | 'priceAlerts'
  | 'addressBook'
  | 'multiAccount'
  | 'watchOnly';

export const TEMPLATE_FEATURES: readonly TemplateFeature[] = [
  'send',
  'swap',
  'priceAlerts',
  'addressBook',
  'multiAccount',
  'watchOnly',
];

/** Chain selection a template may declare. */
export type TemplateChainSet = 'all' | 'curated' | readonly ChainId[];

export interface TemplateConfig {
  id: string;
  name: string;
  chains: TemplateChainSet;
  features: Record<TemplateFeature, boolean>;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * Validate an untrusted template value (the committed file, or a
 * generator-written one) into a config. Anything unrecognised falls back
 * to the full wallet: `chains` to 'curated', each feature to true.
 * A chain list is filtered to real chain ids in registry order, so a
 * typo or a removed chain can never invent a chain or crash the app.
 */
export function resolveTemplateConfig(raw: unknown): TemplateConfig {
  const record = isRecord(raw) ? raw : {};
  const id = typeof record.id === 'string' && record.id !== '' ? record.id : 'web-wallet';
  const name =
    typeof record.name === 'string' && record.name !== '' ? record.name : 'Bawa web wallet (full)';

  let chains: TemplateChainSet = 'curated';
  if (record.chains === 'all' || record.chains === 'curated') {
    chains = record.chains;
  } else if (Array.isArray(record.chains)) {
    const listed = record.chains.filter(
      (chain): chain is ChainId =>
        typeof chain === 'string' &&
        (SUPPORTED_CHAINS as readonly string[]).includes(chain),
    );
    // An empty or fully-unknown list is a broken template, not a
    // "no chains" wallet: fall back to the curated default.
    chains = listed.length > 0 ? SUPPORTED_CHAINS.filter((chain) => listed.includes(chain)) : 'curated';
  }

  const rawFeatures = isRecord(record.features) ? record.features : {};
  const features = {} as Record<TemplateFeature, boolean>;
  for (const feature of TEMPLATE_FEATURES) {
    features[feature] = rawFeatures[feature] !== false;
  }

  return { id, name, chains, features };
}

/** The template this build was generated with (the committed default in-repo). */
export const TEMPLATE_CONFIG: TemplateConfig = resolveTemplateConfig(templateJson);

export function isTemplateFeatureEnabled(feature: TemplateFeature): boolean {
  return TEMPLATE_CONFIG.features[feature];
}

/**
 * The chain list a fresh vault enables by default under this template.
 * Returns null for 'curated', meaning "the app's own curated default"
 * (`DEFAULT_ENABLED_CHAINS` in `wallet/tokens.ts`) — the list lives in
 * exactly one place, and this module must not duplicate it (or import
 * `tokens.ts`, which would be a cycle: tokens reads this module).
 * 'all' returns all 87 supported chains; an explicit list returns itself.
 */
export function templateDefaultChains(): ChainId[] | null {
  if (TEMPLATE_CONFIG.chains === 'all') return [...SUPPORTED_CHAINS];
  if (Array.isArray(TEMPLATE_CONFIG.chains)) return [...TEMPLATE_CONFIG.chains];
  return null;
}

/** Routes that exist only when their feature is on. All other routes are always on. */
export const TEMPLATE_ROUTE_FEATURES: Readonly<Record<string, TemplateFeature>> = {
  '/send': 'send',
  '/swap': 'swap',
  '/alerts': 'priceAlerts',
  '/address-book': 'addressBook',
  '/wallets': 'multiAccount',
};

function normaliseRoutePath(path: string): string {
  const withoutQuery = path.split(/[?#]/, 1)[0] ?? path;
  const trimmed = withoutQuery.length > 1 ? withoutQuery.replace(/\/+$/, '') : withoutQuery;
  return trimmed === '' ? '/' : trimmed;
}

export function templateFeatureForRoute(path: string): TemplateFeature | null {
  return TEMPLATE_ROUTE_FEATURES[normaliseRoutePath(path)] ?? null;
}

export function isTemplateRouteEnabled(path: string): boolean {
  const feature = templateFeatureForRoute(path);
  return feature === null || isTemplateFeatureEnabled(feature);
}

/** Dashboard action tiles that exist only when their feature is on. */
export const TEMPLATE_ACTION_FEATURES: Readonly<Record<string, TemplateFeature>> = {
  Send: 'send',
  Swap: 'swap',
};

export function isTemplateActionEnabled(label: string): boolean {
  const feature = TEMPLATE_ACTION_FEATURES[label];
  return feature === undefined || isTemplateFeatureEnabled(feature);
}

/**
 * Drop nav items whose route is switched off by the template. Generic over
 * the item type so the sidebar, the mobile bottom nav and any other list
 * share the one rule. The exported full lists stay untouched (tests pin
 * them); only the rendered lists are filtered.
 */
export function filterTemplateItems<T extends { to: string }>(items: readonly T[]): T[] {
  return items.filter((item) => isTemplateRouteEnabled(item.to));
}

/** As above, for grouped nav lists; a group left with no items is dropped. */
export function filterTemplateGroups<G extends { items: readonly { to: string }[] }>(
  groups: readonly G[],
): G[] {
  return groups
    .map((group) => ({ ...group, items: filterTemplateItems(group.items) }))
    .filter((group) => group.items.length > 0);
}
