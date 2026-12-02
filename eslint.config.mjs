// ESLint flat config for the repo-root tooling (Lane D, gap 11,
// 2026-11-23). The root scripts/*.mjs are Node CLIs and test files —
// they were never linted anywhere, so Node globals (`console`,
// `process`, `URL`, …) were unchecked. 1E-F35 (2026-12-02): tools/
// JS/MJS is linted too — the security-sensitive files (generate.js,
// derive.js, local-signing.mjs) used to get a syntax check only
// (`node --check`). This config is node-scoped only; the web wallet
// keeps its own config in apps/web/eslint.config.mjs.
// Root lint: `npm run lint` (runs in CI in the root-tests job,
// after the root toolchain install).
import globals from 'globals';
import js from '@eslint/js';

export default [
  {
    ignores: ['node_modules/', '**/node_modules/', 'apps/'],
  },
  js.configs.recommended,
  {
    files: ['scripts/**/*.{mjs,js}'],
    languageOptions: {
      globals: globals.node,
    },
  },
  {
    // 1E-F35: tools/ JS/MJS is linted too — the security-sensitive
    // files (generate.js, derive.js, local-signing.mjs) used to get a
    // syntax check only (node --check in tools/hdwallet-gen). The
    // .js files are CommonJS (tools/hdwallet-gen has no "type":
    // "module"); the .mjs files are ESM by extension.
    files: ['tools/**/*.{mjs,js}'],
    languageOptions: {
      globals: globals.node,
    },
  },
  {
    files: ['tools/hdwallet-gen/*.js'],
    languageOptions: {
      sourceType: 'commonjs',
    },
  },
  {
    // A leading underscore marks a deliberately unused binding — the
    // apps/web config's convention. Used by the intentionally ignored
    // catch errors in generate.js (each has a comment stating why the
    // error is ignored) and by parameters accepted for call-site
    // symmetry in local-signing.mjs (1E-F35).
    files: ['scripts/**/*.{mjs,js}', 'tools/**/*.{mjs,js}'],
    rules: {
      'no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', caughtErrorsIgnorePattern: '^_' },
      ],
    },
  },
];
