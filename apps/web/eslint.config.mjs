// ESLint flat config for the web wallet (repo-study Phase 3, item 26).
//
// Minimal on purpose: the recommended JS + TypeScript rule sets, no
// framework plugins. The lint gate in CI (`npm run lint`) fails on any
// error from this config. A rule that cannot be satisfied is fixed in
// the code or routed through a CONSTRAINTS.md exception — never silenced
// with an inline disable (the floor guard flags new suppressions).
import globals from 'globals';
import js from '@eslint/js';
import tseslint from 'typescript-eslint';

export default tseslint.config(
  {
    ignores: ['dist/', 'node_modules/', 'public/wallet-core.wasm'],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  {
    // Lane D, gap 11 (2026-11-23): the scripts/ tooling runs on Node,
    // not in the browser — without node globals every `console` /
    // `process` / `URL` read was a no-undef error (25 of them, and the
    // lint script never even covered scripts/). The src block below
    // stays browser-scoped; this block is node-scoped.
    files: ['scripts/**/*.mjs'],
    languageOptions: {
      globals: globals.node,
    },
  },
  {
    // 1E-F29 (fix-audit-3 merge): offline.js is a plain browser script
    // served from public/ — without browser globals every `document` /
    // `window` read was a no-undef error. Same per-directory scoping
    // as the scripts/ node block above.
    files: ['public/offline.js'],
    languageOptions: {
      globals: globals.browser,
    },
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    languageOptions: {
      parserOptions: {
        ecmaFeatures: { jsx: true },
      },
    },
    rules: {
      // React 19 with the automatic JSX runtime: React need not be in
      // scope. The TS rule set already covers unused imports.
      'no-unused-vars': 'off',
      // B39: no console output from wallet source.
      'no-console': 'error',
      // A leading underscore marks an intentionally unused parameter:
      // the non-EVM adapters share createDisabledBroadcast()
      // (adapters/types.ts), whose argument is `_signedTx` because
      // those chains cannot broadcast — it always throws
      // BROADCAST_DISABLED_MESSAGE. EVM broadcast is live since
      // 2026-11-29 (first live mainnet send, DECISIONS.md §73) and
      // its argument is the used `signedTx`. That convention is
      // enforced here, not silenced per file.
      '@typescript-eslint/no-unused-vars': [
        'error',
        { args: 'after-used', argsIgnorePattern: '^_' },
      ],
    },
  },
  {
    files: ['src/**/*.test.{ts,tsx}', 'src/test-setup.ts'],
    rules: { 'no-console': 'off' },
  },
);
