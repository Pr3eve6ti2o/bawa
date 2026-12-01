// Template configuration for generated wallet templates (Phase 8).
// Moved from src/config/ (Lane G, Phase 11): config/ is not an
// importable layer - the checker allows no layer to import it - so
// this config lives in wallet/, which app, screens and state may
// all import. Behaviour unchanged.
//
// A template is a build-time configuration of the web wallet: which chains
// are enabled by default (`chains`), which chains the build may show or
// use at all (`allowedChains` — 'all' means unrestricted, the
// pre-template behaviour), and which features exist at all. The generator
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

import { SUPPORTED_CHAINS, type ChainId } from './chains';
import { DEFAULT_ENABLED_CHAINS } from './tokens';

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
  /** Chains a fresh vault enables by default. */
  chains: TemplateChainSet;
  /**
   * Chains this build may show or use at all. 'all' (the default) means
   * every supported chain — the pre-template behaviour. A template that
   * narrows `chains` must narrow this too, or the narrowing is only a
   * default: the receive/send chain pickers, the Networks toggles and
   * the enabled-chains clamp all read this, not `chains`.
   */
  allowedChains: TemplateChainSet;
  features: Record<TemplateFeature, boolean>;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * Validate an untrusted template value (the committed file, or a
 * generator-written one) into a config. Anything unrecognised falls back
 * to the full wallet: `chains` to 'curated', `allowedChains` to 'all'
 * (unrestricted), each feature to true.
 * A chain list is filtered to real chain ids in registry order, so a
 * typo or a removed chain can never invent a chain or crash the app.
 */
export function resolveTemplateConfig(raw: unknown): TemplateConfig {
  const record = isRecord(raw) ? raw : {};
  const id = typeof record.id === 'string' && record.id !== '' ? record.id : 'web-wallet';
  const name =
    typeof record.name === 'string' && record.name !== '' ? record.name : 'Bawa web wallet (full)';

  const resolveChainSet = (value: unknown, fallback: TemplateChainSet): TemplateChainSet => {
    if (value === 'all' || value === 'curated') return value;
    if (Array.isArray(value)) {
      const listed = value.filter(
        (chain): chain is ChainId =>
          typeof chain === 'string' &&
          (SUPPORTED_CHAINS as readonly string[]).includes(chain),
      );
      // An empty or fully-unknown list is a broken template, not a
      // "no chains" wallet: fall back instead of returning nothing.
      return listed.length > 0
        ? SUPPORTED_CHAINS.filter((chain) => listed.includes(chain))
        : fallback;
    }
    return fallback;
  };

  const chains = resolveChainSet(record.chains, 'curated');
  // A template that narrows `chains` without narrowing `allowedChains`
  // would only change a default the user could widen again; the
  // allowlist is therefore required to be explicit per template, and
  // the default (full wallet) stays unrestricted.
  const allowedChains = resolveChainSet(record.allowedChains, 'all');

  const rawFeatures = isRecord(record.features) ? record.features : {};
  const features = {} as Record<TemplateFeature, boolean>;
  for (const feature of TEMPLATE_FEATURES) {
    features[feature] = rawFeatures[feature] !== false;
  }

  return { id, name, chains, allowedChains, features };
}

/** The template this build was generated with (the committed default in-repo). */
export const TEMPLATE_CONFIG: TemplateConfig = resolveTemplateConfig(templateJson);

export function isTemplateFeatureEnabled(feature: TemplateFeature): boolean {
  return TEMPLATE_CONFIG.features[feature];
}

/**
 * The chains this build may show or use at all. Returns null for 'all'
 * (unrestricted — the pre-template behaviour), the 22 curated chains
 * for 'curated', and the list itself for an explicit list. The curated
 * list lives in `wallet/tokens.ts` (`DEFAULT_ENABLED_CHAINS`); this
 * module does not duplicate it. (Importing `tokens.ts` is not a cycle:
 * it does not import this module.) The optional config is the seam the
 * tests use to exercise a narrowed template; callers use the default.
 */
export function templateAllowedChains(config: TemplateConfig = TEMPLATE_CONFIG): ChainId[] | null {
  if (config.allowedChains === 'all') return null;
  if (config.allowedChains === 'curated') return [...DEFAULT_ENABLED_CHAINS];
  return [...config.allowedChains];
}

/**
 * Restrict a chain list to a build's allowlist, preserving the input
 * order. Unrestricted builds (allowedChains 'all') get the input back
 * unchanged. An intersection that would leave nothing — a caller
 * offering only chains the template excludes (e.g. the devnet chain
 * set under a single-chain template) — returns the input unchanged
 * rather than bricking the screen: the template restricts where it
 * can, it never renders an empty picker. Callers that must never admit
 * an excluded chain (the enabled-chains state) pass
 * `{ emptyMeansUnchanged: false }` and handle the empty result
 * themselves.
 */
export function filterAllowedChains(
  chains: readonly ChainId[],
  {
    config = TEMPLATE_CONFIG,
    emptyMeansUnchanged = true,
  }: { config?: TemplateConfig; emptyMeansUnchanged?: boolean } = {},
): ChainId[] {
  const allowed = templateAllowedChains(config);
  if (allowed === null) return [...chains];
  const allowedSet = new Set(allowed);
  const kept = chains.filter((chain) => allowedSet.has(chain));
  if (kept.length > 0) return kept;
  return emptyMeansUnchanged ? [...chains] : [];
}

/**
 * The chain list a fresh vault enables by default under this template.
 * Returns null for 'curated', meaning "the app's own curated default"
 * (`DEFAULT_ENABLED_CHAINS` in `wallet/tokens.ts`) — the list lives in
 * exactly one place, and the caller (`wallet-context`) supplies it, so
 * this function stays a pure mapping from the template value.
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
