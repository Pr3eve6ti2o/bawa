// Template-aware test helpers (Phase 11, Lane F).
//
// The vendored test suite runs in two shapes: in-repo (the full wallet —
// template.json is the committed full-wallet default) and in a generated
// template copy (template.json IS that template). A test that encodes a
// full-wallet assumption must skip or adapt when the template removes the
// chain or feature it assumes — otherwise a narrowed template fails its
// own suite for doing what the template says.
//
// These helpers read the real TEMPLATE_CONFIG singleton by default, so in
// a generated copy they answer for that template with no per-test wiring,
// and in-repo (unrestricted allowlist, every feature on) every condition
// is false and every expectation is the full-wallet one: the in-repo suite
// runs unchanged. Tests use them in exactly two ways:
//   it.skipIf(!templateAllowsChain('sol')) — the test's premise is a
//     chain the template removes;
//   templateExpectedChains(offered) — the chains a picker actually offers
//     under this template (offered ∩ allowlist, with the picker's own
//     "never empties a picker" rule: an empty intersection returns the
//     offered list unchanged, exactly like filterAllowedChains).
// The optional config is the seam the unit tests use to exercise a
// narrowed template; callers use the default. No app behaviour lives
// here: this module only reads the config.
import {
  filterAllowedChains,
  templateAllowedChains,
  type TemplateConfig,
  type TemplateFeature,
  TEMPLATE_CONFIG,
} from './template';
import type { ChainId } from '../wallet/chains';

/** True when this build's template offers the chain at all. */
export function templateAllowsChain(
  chain: ChainId,
  config: TemplateConfig = TEMPLATE_CONFIG,
): boolean {
  const allowed = templateAllowedChains(config);
  return allowed === null || allowed.includes(chain);
}

/** True when this build's template has the feature switched on. */
export function templateAllowsFeature(
  feature: TemplateFeature,
  config: TemplateConfig = TEMPLATE_CONFIG,
): boolean {
  return config.features[feature];
}

/**
 * The chains a picker actually offers under this template: the offered
 * list narrowed to the allowlist, preserving order. Unrestricted builds
 * get the offered list back unchanged. The `emptyMeansUnchanged` option
 * mirrors filterAllowedChains: pickers pass nothing (an empty
 * intersection returns the offered list — a picker never renders
 * empty); callers that must never admit an excluded chain (the
 * enabled-chains clamp) pass false.
 */
export function templateExpectedChains(
  offered: readonly ChainId[],
  {
    config = TEMPLATE_CONFIG,
    emptyMeansUnchanged = true,
  }: { config?: TemplateConfig; emptyMeansUnchanged?: boolean } = {},
): ChainId[] {
  return filterAllowedChains(offered, { config, emptyMeansUnchanged });
}

/**
 * True when every offered chain is in this build's template — the
 * condition for a test whose assertions hard-code the full offered list
 * (counts, family tabs, search matches). Uses the allowlist directly,
 * not the filtered list: an empty intersection must NOT read as "all
 * allowed" (the picker's never-empty rule would say so).
 */
export function templateAllowsAllChains(
  offered: readonly ChainId[],
  config: TemplateConfig = TEMPLATE_CONFIG,
): boolean {
  const allowed = templateAllowedChains(config);
  if (allowed === null) return true;
  const allowedSet = new Set(allowed);
  return offered.every((chain) => allowedSet.has(chain));
}
