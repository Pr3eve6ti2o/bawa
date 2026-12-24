## What this changes

## Checks

- [ ] Root checks pass: `npm run check`, `npm test`, `node --test tests/*.test.mjs`, `node scripts/validate-registry.mjs`, `node scripts/secret-scan.mjs`, `python3 -m py_compile tools/make_wallet.py tools/decrypt_seed.py`, `python3 test/differential_test.py`
- [ ] Web wallet checks pass (`npm ci`, `npm run typecheck`, `npm run lint`, `npm run test`, `npm run build` in `apps/web`) if the web wallet changed
- [ ] Android checks pass (`./gradlew testDebugUnitTest assembleDebug` in `apps/android`) if the Android app changed
- [ ] No secrets, mnemonics, private keys or real recovery material are included
- [ ] Affected docs are updated and listed as `docs:affected: <paths>` (see `CONTRIBUTING.md` and `docs/inventory.md`)

## Notes for the reviewer

List any check not run and why. Add evidence, open questions and follow-ups.
