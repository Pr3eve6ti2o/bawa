/**
 * crypto-architecture.test.js — static boundary tests for apps/web/src.
 *
 * Run: node scripts/crypto-architecture.test.js (from the repo root, or
 * anywhere — the repo root is resolved from this file's location).
 * Plain node:test; no dependencies; reads files, never executes the app.
 *
 * Each test names the concrete violation it would catch. These are
 * architecture invariants, not behaviour tests: a refactor that moves a
 * boundary must update the allowlist here deliberately, not silently.
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const REPO_ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const SRC = join(REPO_ROOT, 'apps', 'web', 'src');

function walk(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) {
      if (entry === 'node_modules') continue;
      walk(path, out);
    } else if (/\.tsx?$/.test(entry) && !/\.test\.tsx?$/.test(entry)) {
      out.push(path);
    }
  }
  return out;
}

const ALL_FILES = walk(SRC);
const rel = (file) => file.slice(SRC.length + 1);
const layerOf = (file) => {
  const parts = rel(file).split(sep);
  return parts.length > 1 ? parts[0] : '(root)';
};

/**
 * Strip line/block comments and (unless keepStrings) string/template
 * literals, keeping line breaks, so identifier checks see code only.
 * A comment stating a rule (e.g. "adapters never receive mnemonics")
 * must not trip the check. Import specifiers are strings, so the
 * specifier extractor keeps them (keepStrings = true).
 */
function stripCommentsAndStrings(code, keepStrings = false) {
  let out = '';
  let i = 0;
  while (i < code.length) {
    const two = code.slice(i, i + 2);
    if (two === '//') {
      while (i < code.length && code[i] !== '\n') i++;
    } else if (two === '/*') {
      const end = code.indexOf('*/', i + 2);
      const chunk = end === -1 ? code.slice(i) : code.slice(i, end + 2);
      out += chunk.replace(/[^\n]/g, ' ');
      i = end === -1 ? code.length : end + 2;
    } else if (code[i] === "'" || code[i] === '"' || code[i] === '`') {
      const quote = code[i];
      out += keepStrings ? quote : ' ';
      i++;
      while (i < code.length) {
        if (code[i] === '\\') {
          out += keepStrings ? code.slice(i, i + 2) : '  ';
          i += 2;
        } else if (code[i] === quote) {
          out += keepStrings ? quote : ' ';
          i++;
          break;
        } else {
          out += keepStrings ? code[i] : code[i] === '\n' ? '\n' : ' ';
          i++;
        }
      }
    } else {
      out += code[i];
      i++;
    }
  }
  return out;
}

const IMPORT_SPEC_RE =
  /(?:import\s+(?:[^'";]*?\sfrom\s+)?|export\s+(?:[^'";]*?\sfrom\s+)?|import\(\s*)['"]([^'"]+)['"]/g;

function importSpecifiers(code) {
  const stripped = stripCommentsAndStrings(code, true);
  const specs = [];
  for (const match of stripped.matchAll(IMPORT_SPEC_RE)) specs.push(match[1]);
  return specs;
}

function resolveLayer(fromFile, spec) {
  if (!spec.startsWith('.')) return null; // package import: not a layer edge
  const parts = resolve(dirname(fromFile), spec)
    .slice(SRC.length + 1)
    .split(sep);
  return parts.length > 1 ? parts[0] : '(root)';
}

test('adapters never receive secrets', () => {
  // A chain adapter that took vault material would leak it to
  // third-party provider code. The only mention in adapters/ is a
  // comment stating this rule (stripped here). The identifier list
  // covers every secret shape the repo's own redaction lists use —
  // not just the three the old list checked (1E-F21):
  //   - secret-scan's seedKeyAlternatives (scripts/secret-scan.mjs):
  //     mnemonic, seed, seed phrase/words, private key (+ hex),
  //     secret key, passphrase, recovery phrase;
  //   - mainnet-guards' SECRET_FIELD (tools/mainnet-guards/):
  //     mnemonic, private key, seed, wif, xprv/zprv;
  //   - extended-key's PRIVATE_VERSIONS (tools/hdwallet-gen/):
  //     xprv, yprv, zprv, tprv, uprv, vprv (plus entropy, the BIP-39
  //     seed material itself).
  // Bare `seed` is in the list only because the Solana PDA-seed loop
  // variable in token-balances.ts is named `pdaSeed`, not `seed` —
  // a PDA seed is program input, not wallet material, and the rename
  // keeps the two meanings apart. `seeds` (plural) and `seedBytes`
  // do not match the word-boundary `seed` check.
  const SECRET_WORDS = [
    'mnemonic', 'mnemonicWords', 'seed', 'seedPhrase', 'seedWords',
    'seedHex', 'masterSeed', 'walletSeed', 'recoveryPhrase',
    'privateKey', 'privateKeyHex', 'privKey', 'secretKey',
    'passphrase', 'entropy', 'wif',
    'xprv', 'yprv', 'zprv', 'tprv', 'uprv', 'vprv',
  ];
  const bad = [];
  for (const file of ALL_FILES.filter((f) => rel(f).startsWith(`wallet${sep}adapters${sep}`))) {
    const code = stripCommentsAndStrings(readFileSync(file, 'utf8'));
    for (const word of SECRET_WORDS) {
      if (new RegExp(`\\b${word}\\b`).test(code)) bad.push(`${rel(file)}: ${word}`);
    }
  }
  assert.deepEqual(bad, [], `secret identifier in an adapter: ${bad.join('; ')}`);
});

test('wallet-core is imported only by the engine boundary and the offline signers', () => {
  // The WASM engine has three consumers: engine/boundary.ts (initWasm),
  // wallet/send.ts (TW namespace, offline signing) and
  // wallet/stonfi-signing.ts (TW TON protobuf, offline signing of
  // STON.fi Omniston orders — sign only, nothing broadcasts; see its
  // header). A new importer — e.g. a screen or the state layer reaching
  // past the boundary — fails.
  const importers = ALL_FILES.filter((f) =>
    importSpecifiers(readFileSync(f, 'utf8')).includes('@trustwallet/wallet-core'),
  ).map(rel);
  assert.deepEqual(
    importers.sort(),
    ['engine/boundary.ts', 'wallet/send.ts', 'wallet/stonfi-signing.ts'].sort(),
    `unexpected @trustwallet/wallet-core importer: ${importers.join(', ')}`,
  );
});

test('broadcast is mainnet-only behind guards', () => {
  // broadcastSigned used to be a hard disabled stub; the owner
  // authorised real mainnet broadcast (Send-fix Lane D, 020d6b6,
  // DECISIONS §59; live-send order 2026-11-29), so the old
  // disabled-stub pin is stale. What this pins instead is the
  // authorised shape: broadcastSigned submits a user-signed,
  // user-confirmed transaction through the chain's mainnet adapter,
  // behind the test-provenance guard and the mainnet-network guard
  // (a devnet network is refused outright), and non-EVM chains still
  // report 'unsupported' (their adapters throw
  // BROADCAST_DISABLED_MESSAGE). broadcastSignedDevnet stays
  // devnet-only behind its own gates. A new broadcast path, or a
  // loosened guard, fails here.
  const send = readFileSync(join(SRC, 'wallet', 'send.ts'), 'utf8');
  assert.match(send, /export async function broadcastSigned\(/);
  assert.doesNotMatch(
    send,
    /return \{ status: 'disabled', reason: BROADCAST_DISABLED_MESSAGE \};/,
  );
  assert.match(send, /assertNotTestAccount\(\);/);
  assert.match(send, /await adapter\.broadcast\(signedTxHex\)/);
  assert.match(send, /status: 'submitted'/);
  assert.match(send, /isDevnetNetworkId\(adapter\.networkId\)/);
  assert.match(send, /is not a mainnet network/);
  assert.match(send, /status: 'unsupported'/);
  assert.match(send, /export async function broadcastSignedDevnet\(/);
  assert.match(send, /if \(options\?\.devnet !== true\)/);
  assert.match(send, /getDevnetAdapter\(chain\)/);
  assert.match(send, /!isDevnetNetworkId\(adapter\.networkId\)/);
});

test('engine never imports wallet, state or screens', () => {
  // The engine is the bottom layer: if it imported the wallet or UI
  // layers, the dependency direction would invert and the WASM boundary
  // could pull in vault/state code.
  const bad = [];
  for (const file of ALL_FILES.filter((f) => layerOf(f) === 'engine')) {
    for (const spec of importSpecifiers(readFileSync(file, 'utf8'))) {
      const target = resolveLayer(file, spec);
      if (target === 'wallet' || target === 'state' || target === 'screens') {
        bad.push(`${rel(file)} imports ${target} via '${spec}'`);
      }
    }
  }
  assert.deepEqual(bad, [], `engine layer breach: ${bad.join('; ')}`);
});

test('the mnemonic is yielded only to signing and derivation callers', () => {
  // withMnemonicAsync is the only function that yields the mnemonic,
  // and only five callers use it — each keeps the mnemonic inside
  // the closure: screens/send.tsx signs the send offline,
  // screens/swap.tsx signs a STON.fi TON order offline,
  // state/wallet-context.tsx derives receive addresses and exports
  // an account xpub (public values only out), wallet/api-key.ts
  // derives/verifies the per-phrase API key (HKDF over the seed,
  // seed bytes wiped inside the closure), and
  // wallet/payment-link-signing.ts derives the payment-link signing
  // seed and signs the link (seed and signing seed wiped inside
  // the closure; P3 signed links — this pin was not moved with it
  // and failed CI). A sixth caller — e.g. a balance or history
  // path — fails.
  const callers = [];
  for (const file of ALL_FILES) {
    if (rel(file) === join('wallet', 'vault.ts')) continue; // the definition
    const code = stripCommentsAndStrings(readFileSync(file, 'utf8'));
    if (/\bwithMnemonicAsync\s*\(/.test(code)) callers.push(rel(file));
  }
  assert.deepEqual(
    callers.sort(),
    ['screens/send.tsx', 'screens/swap.tsx', 'state/wallet-context.tsx', 'wallet/api-key.ts', 'wallet/payment-link-signing.ts'].sort(),
    `withMnemonicAsync caller: ${callers.join(', ')}`,
  );
});

test('vault creation has two entry points', () => {
  // A vault is created only when the user creates or imports a wallet.
  // A third createVault/replaceVault reference (e.g. an auto-created
  // vault on first run) fails. References count, not only direct
  // calls: import-wallet assigns createVault/replaceVault to a local
  // saveVault (encrypt-before-replace) and calls that.
  const createCallers = [];
  const replaceCallers = [];
  for (const file of ALL_FILES) {
    if (rel(file) === join('wallet', 'vault.ts')) continue; // the definition
    const code = stripCommentsAndStrings(readFileSync(file, 'utf8'));
    if (/\bcreateVault\b/.test(code)) createCallers.push(rel(file));
    if (/\breplaceVault\b/.test(code)) replaceCallers.push(rel(file));
  }
  assert.deepEqual(
    createCallers.sort(),
    ['screens/create-wallet.tsx', 'screens/import-wallet.tsx'].sort(),
    `createVault caller: ${createCallers.join(', ')}`,
  );
  assert.deepEqual(
    replaceCallers.sort(),
    ['screens/import-wallet.tsx'],
    `replaceVault caller: ${replaceCallers.join(', ')}`,
  );
});

test('vault module imports stay in state, screens and wallet', () => {
  // The vault module is imported by the context (state), the entry
  // screens (create/import/send/backup) and wallet-internal helpers.
  // app/ or engine/ importing it would widen vault access.
  const bad = [];
  for (const file of ALL_FILES) {
    for (const spec of importSpecifiers(readFileSync(file, 'utf8'))) {
      if (/(^|\/)vault$/.test(spec)) {
        const layer = layerOf(file);
        if (layer !== 'state' && layer !== 'screens' && layer !== 'wallet') {
          bad.push(`${rel(file)} imports vault from ${layer}`);
        }
      }
    }
  }
  assert.deepEqual(bad, [], `vault import outside state/screens/wallet: ${bad.join('; ')}`);
});
