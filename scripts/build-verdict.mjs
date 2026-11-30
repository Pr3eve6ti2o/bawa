// scripts/build-verdict.mjs — derive the one-prompt builder's report
// verdict from the steps that actually ran (W-14, 2026-11-30).
//
// The report used to copy the registry profile status verbatim
// (STARTER_IMPLEMENTED_AND_VERIFIED for web-wallet), so a run whose
// build step FAILED and whose test step never ran still reported
// VERIFIED. A run is verified only when every step ran and passed;
// anything else is UNVERIFIED (evidence vocabulary, AGENTS.md §5:
// "Code or a claim without sufficient verification evidence").
// A fully passing run keeps the profile's own status, which is the
// registry's honesty label for that starter's scope
// (STARTER_IMPLEMENTED_AND_VERIFIED, DOCUMENTED_NOT_TESTED, ...).
export function computeVerification(steps, profileStatus) {
  if (
    Array.isArray(steps) &&
    steps.length > 0 &&
    steps.every((step) => step?.status === 'VERIFIED')
  ) {
    return profileStatus;
  }
  return 'UNVERIFIED';
}
