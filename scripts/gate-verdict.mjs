// gate-verdict.mjs — the quality-gates verdict line (F-41). Pure
// function, no I/O. The verdict distinguishes four outcomes:
//   - 'quality-gates: OK' — no failures and no skips.
//   - 'quality-gates: OK with skips' — no failures and only INTENTIONAL
//     skips (currently only android-tests via --skip-android).
//   - 'quality-gates: INCOMPLETE' — no failures, but a gate was skipped
//     because its evidence was not produced (the tool was not available,
//     e.g. audit-pip / sast-bandit / sast-ruff via reportOnlyScan) —
//     'OK with skips' hid that the evidence does not exist.
//   - 'quality-gates: FAILED' — one or more gates failed (skips listed too).
// Exit 0 is preserved for intentional --skip-android (the caller decides
// the exit code from the failure count, not from the verdict string).
const INTENTIONAL_SKIPS = new Set(['android-tests']);

export function verdict(failures, skippedNames) {
  const skipped = skippedNames ?? [];
  const evidenceMissing = skipped.filter((name) => !INTENTIONAL_SKIPS.has(name));
  if (failures > 0) {
    const skips = skipped.length > 0
      ? ` (${skipped.length} skipped: ${skipped.join(', ')})`
      : '';
    return `quality-gates: FAILED (${failures} gates failed)${skips}`;
  }
  if (evidenceMissing.length > 0) {
    const intentional = skipped.filter((name) => INTENTIONAL_SKIPS.has(name));
    const extra = intentional.length > 0
      ? ` (${intentional.length} skipped: ${intentional.join(', ')})`
      : '';
    return `quality-gates: INCOMPLETE (${evidenceMissing.length} missing evidence: ${evidenceMissing.join(', ')})${extra}`;
  }
  if (skipped.length > 0) {
    return `quality-gates: OK with skips (${skipped.length} skipped: ${skipped.join(', ')})`;
  }
  return 'quality-gates: OK';
}
