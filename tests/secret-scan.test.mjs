// Regression tests for scripts/secret-scan.mjs (F-25/26).
// Each test builds a scratch git repo, plants files, and asserts the
// scanner's verdict. Planted secrets are fake literals (never real
// keys); the exempted lines are the exact reviewed contents.
import { afterEach, beforeEach, describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import {
  mkdirSync,
  mkdtempSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { secretScan } from '../scripts/secret-scan.mjs';

const repoRoot = fileURLToPath(new URL('../', import.meta.url));

function git(root, args) {
  const result = spawnSync('git', args, { cwd: root, encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr);
  return result;
}

function write(root, rel, content) {
  const path = join(root, rel);
  mkdirSync(join(root, rel.split('/').slice(0, -1).join('/')), { recursive: true });
  writeFileSync(path, content, 'utf8');
}

describe('secret-scan (F-25/26)', () => {
  let root;
  beforeEach(() => {
    root = mkdtempSync(join(tmpdir(), 'bawa-secret-scan-'));
    git(root, ['init', '-q']);
    git(root, ['config', 'user.email', 'test@example.invalid']);
    git(root, ['config', 'user.name', 'test']);
  });
  afterEach(() => {
    rmSync(root, { recursive: true, force: true });
  });

  test('F-26: the exact reviewed lines pass, a planted line in each file fails', () => {
    // tools/decrypt_seed.py — exact reviewed line only.
    write(root, 'tools/decrypt_seed.py', 'def decrypt(path, key):\n    pass\n\n\ndef main():\n    mnemonic = decrypt(\n        args.path,\n        key,\n    )\n');
    // test/differential_test.py — both exact reviewed lines.
    write(root, 'test/differential_test.py', 'MNEMONIC = (\n    "ripple scissors kick mammal hire column oak again sun offer wealth "\n    "tomorrow wagon turn fatal"\n)\n\n\ndef main():\n    seed = Bip39SeedGenerator(MNEMONIC).Generate()\n');
    // test/test_make_wallet.py — the exact reviewed line (x3).
    const reviewed = '        mnemonic = " ".join(["abandon"] * 23 + ["art"])\n';
    write(root, 'test/test_make_wallet.py', reviewed.repeat(3));
    // test/fixture-oracle.py — the exact reviewed lines (MNEMONIC = (
    // plus the seed line twice, as in the real file, lines 62 and 236).
    write(root, 'test/fixture-oracle.py', 'MNEMONIC = (\n    "ripple scissors kick mammal hire column oak again sun offer wealth "\n    "tomorrow wagon turn fatal"\n)\n\n\ndef oracle_addresses():\n    seed = Bip39SeedGenerator(MNEMONIC).Generate()\n\n\ndef wrong_path():\n    seed = Bip39SeedGenerator(MNEMONIC).Generate()\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'the reviewed lines must pass');

    // Plant a NON-exempt secret assignment in each of the four files.
    write(root, 'tools/decrypt_seed.py', 'mnemonic = "hunter2 hunter2 hunter2 hunter2"\n');
    write(root, 'test/differential_test.py', 'seed = "abcdef0123456789"\n');
    write(root, 'test/test_make_wallet.py', 'private_key = "0x1234"\n');
    write(root, 'test/fixture-oracle.py', 'mnemonic = "hunter2 hunter2 hunter2 hunter2"\n');
    assert.equal(
      secretScan(root),
      false,
      'a non-exempt secret assignment must fail in each previously exempted file',
    );
  });

  test('F-26: a near-miss of the reviewed line is not exempt', () => {
    // Same shape, different value: the exemption is exact-content only.
    // NOTE (Lane 1D): the ["zoo"] variant used to be the near-miss here,
    // but it is itself a reviewed line now (test_make_wallet.py:334,
    // test_tampered_checksum_word_rejected) with its own allowlist
    // entry, so the near-miss uses ["ability"] instead.
    write(root, 'test/test_make_wallet.py', '        mnemonic = " ".join(["abandon"] * 23 + ["ability"])\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), false);
  });

  test('F-25: an untracked file with a secret fails', () => {
    write(root, 'notes.txt', 'mnemonic = "word1 word2 word3 word4"\n');
    assert.equal(secretScan(root), false);
  });

  test('F-25: a TRACKED .log file with a secret fails (no longer excluded)', () => {
    write(root, 'reports/run.log', 'mnemonic = "word1 word2 word3 word4"\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), false);
  });

  test('F-25: an UNTRACKED .log file with a secret is still excluded', () => {
    write(root, 'scratch.log', 'mnemonic = "word1 word2 word3 word4"\n');
    assert.equal(secretScan(root), true);
  });

  test('F-25: a generated/ file with a secret fails, including a .log', () => {
    write(root, 'generated/web-wallet/notes.txt', 'mnemonic = "word1 word2 word3 word4"\n');
    write(root, 'generated/web-wallet/build.log', 'seed = "abcdef0123456789"\n');
    assert.equal(secretScan(root), false);
  });

  test('F-25: node_modules stays excluded', () => {
    write(root, 'node_modules/pkg/index.js', 'mnemonic = "word1 word2 word3 word4"\n');
    assert.equal(secretScan(root), true);
  });

  test('T44-F1: every documented private extended-key prefix fails', () => {
    // Fake shape-only literals (repeated '1's), never real keys.
    const long = '1'.repeat(105);
    for (const prefix of ['yprv', 'tprv', 'vprv', 'uprv', 'Yprv', 'Zprv']) {
      write(root, `keys-${prefix}.txt`, `${prefix}${long}\n`);
      assert.equal(
        secretScan(root),
        false,
        `${prefix} literal must fail the gate`,
      );
    }
  });

  test('T44-F2: WIF private keys fail', () => {
    write(root, 'wif-k.txt', `K${'1'.repeat(50)}\n`);
    assert.equal(secretScan(root), false, 'compressed WIF must fail');
    write(root, 'wif-5.txt', `5${'1'.repeat(50)}\n`);
    assert.equal(secretScan(root), false, 'uncompressed WIF must fail');
  });

  test('T44-F2 (s4b): compressed and testnet WIF fail', () => {
    // 52-char compressed mainnet (K/L) and testnet (c); 51-char
    // testnet uncompressed (9). The first fix covered 51-char 5/K/L
    // only. Fake shape-only literals (repeated '1's), never real keys.
    write(root, 'wif-k52.txt', `K${'1'.repeat(51)}\n`);
    assert.equal(secretScan(root), false, '52-char compressed WIF must fail');
    write(root, 'wif-l52.txt', `L${'1'.repeat(51)}\n`);
    assert.equal(secretScan(root), false, '52-char compressed WIF must fail');
    write(root, 'wif-c52.txt', `c${'1'.repeat(51)}\n`);
    assert.equal(secretScan(root), false, '52-char testnet WIF must fail');
    write(root, 'wif-9.txt', `9${'1'.repeat(50)}\n`);
    assert.equal(secretScan(root), false, '51-char testnet WIF must fail');
  });

  test('T44-F2 (s4b): a too-short Base58 run starting with K still passes', () => {
    // 50 chars total is too short to be WIF: the gate must not flag it.
    write(root, 'wif-short.txt', `K${'1'.repeat(49)}\n`);
    assert.equal(secretScan(root), true);
  });

  test('F-36: a WIF glued to a preceding Base58 character still fails', () => {
    // The WIF starts with K but is preceded by 'x' (a Base58 char), so
    // there is no word boundary before it — the old pattern missed it.
    // Fake shape-only literals (repeated '1's), never real keys.
    write(root, 'wif-embedded.txt', `xK${'1'.repeat(50)}\n`);
    assert.equal(secretScan(root), false, 'embedded WIF must fail');
    write(root, 'wif-embedded2.txt', `aK${'1'.repeat(51)}\n`);
    assert.equal(secretScan(root), false, 'embedded 52-char WIF must fail');
  });

  test('F-36 (guard): a long base58 run whose tail is WIF-shaped still passes', () => {
    // A 111-char base58 run (xpub-shaped) whose last 52 chars start
    // with K: the naive no-boundary pattern matched that tail as a
    // WIF and flagged the repo's real xpubs/zpubs. The guard (no two
    // preceding base58 chars) lets it pass. Built by concatenation so
    // no long base58 literal sits in this file.
    const longRun = 'xpub' + '1'.repeat(55) + 'K' + '1'.repeat(51);
    assert.equal(longRun.length, 111);
    write(root, 'xpub.txt', longRun + '\n');
    assert.equal(secretScan(root), true, 'xpub-shaped run must pass');
  });

  test('F-37: a secret after a NUL byte still fails', () => {
    // The file contains a NUL byte; the old readText skipped it
    // entirely, so the WIF after the NUL evaded the gate. Fake
    // shape-only literal (repeated '1's), never a real key.
    writeFileSync(
      join(root, 'nul-wif.txt'),
      Buffer.concat([Buffer.from('prefix\x00middle ', 'utf8'), Buffer.from(`K${'1'.repeat(50)}\n`, 'utf8')]),
    );
    assert.equal(secretScan(root), false, 'WIF after a NUL byte must fail');
  });

  test('1E-F15: a secret in BOM-less UTF-16 still fails (LE and BE)', () => {
    // Without a BOM the old readText decoded the file as UTF-8, so the
    // WIF arrived as "K\01\01..." and no pattern could match it.
    // Fake shape-only literal (repeated '1's), never a real key.
    const wifLine = `K${'1'.repeat(50)}\n`;
    writeFileSync(
      join(root, 'utf16le-wif.txt'),
      Buffer.from(wifLine, 'utf16le'),
    );
    assert.equal(secretScan(root), false, 'BOM-less UTF-16LE WIF must fail');
    writeFileSync(
      join(root, 'utf16be-wif.txt'),
      Buffer.from(wifLine, 'utf16le').swap16(),
    );
    assert.equal(secretScan(root), false, 'BOM-less UTF-16BE WIF must fail');
  });

  test('1E-F15: NULs split across both parities are not mis-decoded', () => {
    // Ten NULs, five on each parity, and no secret: the heuristic must
    // not fire, so the file decodes as UTF-8 and passes. (A mis-decode
    // would not invent a pattern-shaped line here, but the scan would
    // still be reading the wrong text.)
    writeFileSync(
      join(root, 'split-nul.txt'),
      Buffer.from('ab\x00cd\x00ef\x00gh\x00ij\x00kl\x00mn\x00op\x00qr\x00st\x00', 'utf8'),
    );
    assert.equal(secretScan(root), true, 'parity-split NULs must pass');
  });

  test('T44-F3: seedPhrase / secret_key assignment spellings fail', () => {
    write(root, 'a.txt', 'seedPhrase = "abandon abandon abandon"\n');
    assert.equal(secretScan(root), false, 'seedPhrase assignment must fail');
    write(root, 'b.txt', 'seed_phrase = "abandon abandon abandon"\n');
    assert.equal(secretScan(root), false, 'seed_phrase assignment must fail');
    write(root, 'c.txt', 'secret_key = "hunter2"\n');
    assert.equal(secretScan(root), false, 'secret_key assignment must fail');
    write(root, 'd.txt', 'mnemonic_words = ["abandon"]\n');
    assert.equal(secretScan(root), false, 'mnemonic_words assignment must fail');
  });

  test('T44-F3 (s4b): declaration, export, JSON and member forms fail', () => {
    // The member and JSON planted strings are built by concatenation:
    // written out in full, the test file itself would trip the gate it
    // is testing (the planted content is identical either way).
    write(root, 'a.js', 'const mnemonic = "abandon abandon abandon"\n');
    assert.equal(secretScan(root), false, 'const mnemonic must fail');
    write(root, 'b.sh', 'export SEED="abandon abandon abandon"\n');
    assert.equal(secretScan(root), false, 'export SEED must fail');
    write(root, 'c.json', '{"private' + '_key": "1111111111111111"}\n');
    assert.equal(secretScan(root), false, 'JSON private_key must fail');
    write(root, 'd.js', 'wallet.' + 'seed = "abandon abandon abandon"\n');
    assert.equal(secretScan(root), false, 'member seed assignment must fail');
    write(root, 'e.txt', 'priv_key = "1111111111111111"\n');
    assert.equal(secretScan(root), false, 'priv_key must fail');
    write(root, 'f.txt', 'private-key = "1111111111111111"\n');
    assert.equal(secretScan(root), false, 'private-key must fail');
    write(root, 'g.txt', 'private_key_hex = "1111111111111111"\n');
    assert.equal(secretScan(root), false, 'private_key_hex must fail');
    write(root, 'h.txt', 'recovery_phrase = "abandon abandon abandon"\n');
    assert.equal(secretScan(root), false, 'recovery_phrase must fail');
    write(root, 'i.txt', 'passphrase = "hunter2 hunter2"\n');
    assert.equal(secretScan(root), false, 'passphrase must fail');
  });

  test('T44-F3 (s9): a property on its own line of formatted JSON fails', () => {
    // s9 High: the { or , must be on the same line as the key, so an
    // indented property of pretty-printed JSON was missed.
    write(root, 'config.json', '{\n  "private_key": "1111111111111111111111111111111111111111111111111111111111111111"\n}\n');
    assert.equal(secretScan(root), false, 'multiline JSON private_key must fail');
  });

  test('T44-F3 (s8): unquoted object-property keys fail', () => {
    // Built by concatenation: written out in full, the test file
    // itself would trip the gate it is testing (the planted content
    // is identical either way). s8 High: the old quoted-key branch
    // missed unquoted property keys entirely.
    write(root, 'e.js', 'const wallet = { private' + 'Key: "1111111111111111111111111111111111111111111111111111111111111111" };\n');
    assert.equal(secretScan(root), false, 'unquoted privateKey property must fail');
  });

  test('T44-F3 (s4b): comparisons and prose about keys still pass', () => {
    // == / != must not flag: the separator is a single = or :.
    write(root, 'a.js', 'if (seed == "expected") { ok(); }\n');
    write(root, 'b.js', 'if (config.seed !== "expected") { ok(); }\n');
    write(root, 'c.md', 'The mnemonic is twelve words; the seed derives the keys.\n');
    write(root, 'd.md', 'Set SEED to your phrase before running the tool.\n');
    // s8 Low: a ternary is not an object property assignment.
    write(root, 'e.js', 'const label = useMnemonic ? "mnemonic" : "seed";\n');
    // s9 Low: a member followed by a colon is a ternary, not an
    // assignment.
    write(root, 'f.js', 'const display = unlocked ? wallet.mnemonic : "";\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true);
  });

  test('T44-F1/F2: bare prefix mentions in prose still pass', () => {
    // The docs name the prefixes without a key literal; naming them
    // must not trip the gate.
    write(
      root,
      'docs-note.md',
      'Any of `xprv`/`xpub`, `yprv`/`ypub`, `zprv`/`zpub`, `tprv`/`tpub`, `uprv`/`upub` or `vprv`/`vpub`, followed by Base58 characters.\n',
    );
    write(root, 'wif-note.md', 'A WIF key starts with 5, K or L and is 51 characters.\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true);
  });

  test('T43: PEM private-key blocks fail', () => {
    // Built by concatenation: written out in full, this test file
    // would trip the gate it is testing (the planted content is
    // identical either way).
    write(root, 'key.pem', '-----BEGIN ' + 'PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n');
    assert.equal(secretScan(root), false, 'PEM block must fail');
  });

  test('T43: a 64-hex value next to a data-key name fails', () => {
    const hex = 'a'.repeat(64);
    write(root, 'a.txt', 'BAWA_DATA_KEY_HEX = "' + hex + '"\n');
    assert.equal(secretScan(root), false, 'data-key hex must fail');
  });

  test('T43: seed_hex with a 64-hex value fails', () => {
    write(root, 'a.txt', 'seed_hex = "' + 'b'.repeat(64) + '"\n');
    assert.equal(secretScan(root), false, 'seed_hex must fail');
  });

  test('T43: a bare 64-hex string still passes', () => {
    write(root, 'a.txt', 'sha256 = "' + 'c'.repeat(64) + '"\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'bare 64-hex must pass');
  });

  test('T43: a 12-word BIP-39 run fails', () => {
    // Built from fragments across two source lines: written out in
    // full, this test file would trip the gate it is testing (the
    // planted content is identical either way).
    const run = ['abandon', 'ability', 'able', 'about', 'above', 'absent',
      'absorb', 'abstract', 'absurd', 'abuse', 'access', 'accident'].join(' ');
    write(root, 'm.txt', run + '\n');
    assert.equal(secretScan(root), false, '12-word run must fail');
  });

  test('T43: the known published vectors pass', () => {
    // Each planted line is exactly one known vector, so the complete-
    // run exemption applies; a longer run starting with one still fails
    // (next test).
    write(root, 'v.txt', 'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal\n');
    write(root, 'h.txt', 'test test test test test test test test test test test junk\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'known vectors must pass');
  });

  test('T43: a 24-word run starting with the allowlisted 15-word vector still fails', () => {
    // r2a §2: allowlisting complete runs, not substrings of longer
    // mnemonics — removing the 15-word prefix would leave nine words
    // and hide a non-allowlisted secret.
    const vector = 'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
    const extra = ['abandon', 'ability', 'able', 'about', 'above', 'absent',
      'absorb', 'abstract', 'absurd'].join(' ');
    write(root, 'm.txt', vector + ' ' + extra + '\n');
    assert.equal(secretScan(root), false, 'vector-prefix 24-word run must fail');
  });

  test('T43: a known vector with one extra word attached still passes', () => {
    // The documented vectors read as 16-word runs in prose: "15-word"
    // contributes the BIP-39 word "word", and the WEB-GUIDE table rows
    // follow the vector with the "Empty" passphrase cell. One extra
    // word is exempt; two are not (next test).
    const vector = 'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
    write(root, 'a.txt', vector + ' word\n');
    write(root, 'b.txt', vector + ' empty\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'vector plus one word must pass');
  });

  test('T43: a known vector with two extra words attached still fails', () => {
    // The one-word allowance is tight: two extra words are real
    // mnemonic material, not prose.
    const vector = 'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal';
    write(root, 'm.txt', vector + ' word empty\n');
    assert.equal(secretScan(root), false, 'vector plus two words must fail');
  });

  test('T43: a TRACKED file under a build tree fails (no longer excluded)', () => {
    write(root, 'apps/web/dist/probe.txt', 'mnemonic = "word1 word2 word3 word4"\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), false, 'tracked build file must fail');
  });

  test('T43: a TRACKED file under node_modules fails (no longer excluded)', () => {
    write(root, 'node_modules/pkg/index.js', 'mnemonic = "word1 word2 word3 word4"\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), false, 'tracked node_modules file must fail');
  });

  test('a clean tree passes', () => {
    write(root, 'README.md', '# hello\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true);
  });

  test('T35: the exact reviewed privateKey protobuf lines pass, a literal key in the same files fails', () => {
    // tools/mainnet-signing/local-signing.mjs — wallet-core SigningInput
    // protobuf field assignments; the value is a runtime variable, never
    // a literal secret. Two distinct exact lines (one covers 3 occurrences).
    write(root, 'tools/mainnet-signing/local-signing.mjs', '    privateKey: [priv],\n    privateKey: priv,\n    privateKey: priv,\n    privateKey: priv,\n');
    // tests/mainnet-signing.test.mjs — the same field in a test fixture.
    write(root, 'tests/mainnet-signing.test.mjs', '      privateKey: priv(1),\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'the reviewed privateKey lines must pass');

    // Plant a NON-exempt literal key in each file. Built by
    // concatenation: written out in full, the test file itself would
    // trip the gate it is testing.
    write(root, 'tools/mainnet-signing/local-signing.mjs', '    private' + 'Key: "1111111111111111111111111111111111111111111111111111111111111111",\n');
    write(root, 'tests/mainnet-signing.test.mjs', '      private' + 'Key: "1111111111111111111111111111111111111111111111111111111111111111",\n');
    assert.equal(secretScan(root), false, 'a literal private key must fail in each previously exempted file');
  });

  test('R03: the 9 reviewed lines pass, a non-exempt literal in each file fails', () => {
    // test/smoke.test.js — synthetic version-mismatch fixtures
    // (VER_0295B005 / VER_02AA7A99, T40-F2): rejection fixtures for
    // validateExtendedKey, never real keys. Added to knownTestVectors.
    write(root, 'test/smoke.test.js', '  VER_0295B005: "YprvAUcRCyQ3qDCdyfFffou2tZLydpCn5NWe8YhoeoBGhyfK833zgehK7d972cxHm7HTEbjC2XT68GhGxdVbiWQ5jER4GR2egAtGcgBtB4bVYDG",\n  VER_02AA7A99: "ZprvAoSgWe4xytk7pxSnWAgf6eSUonME1zW93fE2SC5A5z3CB8sDwJrsjgoF3pusm1wNeEqzn13eaw3pqv7ASCp6XU6f8kj5G5hktQFXZczz4kw",\n');
    // tests/mainnet-guards.test.mjs — redaction assertion, not a secret.
    write(root, 'tests/mainnet-guards.test.mjs', '    assert.equal(out, \'seed_phrase: [REDACTED]\');\n');
    // tests/mainnet-unsigned-tx.test.mjs — negative-test inputs.
    // Built by concatenation: written out in full, the test file
    // itself would trip the gate it is testing.
    const unsignedTx = '    assert.throws(() => buildBtcP2wpkhUnsignedTx({ ...good(), privat' +
      'eKey: \'00\'.repeat(32) }), /Invalid/);\n' +
      '    assert.throws(() => buildBtcP2wpkhUnsignedTx({ ...good(), mnemon' +
      'ic: \'abandon \'.repeat(11) + \'about\' }), /Invalid/);\n' +
      '    assert.throws(() => buildEthLegacyUnsignedTx({ ...ethLegacyInput(), se' +
      'ed: \'abandon\' }), /Invalid/);\n' +
      '    assert.throws(() => buildTonV4R2UnsignedTransfer({ ...good(), privat' +
      'eKey: \'00\'.repeat(32) }), /Invalid/);\n';
    write(root, 'tests/mainnet-unsigned-tx.test.mjs', unsignedTx);
    // tools/make_wallet.py — runtime derivation/decryption into a
    // variable, never a literal secret.
    write(root, 'tools/make_wallet.py', '    seed = Bip39SeedGenerator(mnemonic).Generate()\n        mnemonic = assert_bundle_decrypts(reported, data_key)\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'the 9 reviewed lines must pass');

    // Plant a NON-exempt literal in each file. A different extended
    // key, a different privateKey value, a literal-valued redaction
    // line, and a literal seed assignment must all fail.
    write(root, 'test/smoke.test.js', '  VER_OTHER: "Yprv' + '1'.repeat(105) + '",\n');
    write(root, 'tests/mainnet-guards.test.mjs', '    assert.equal(out, \'seed_phra' + 'se: "hunter2 hunter2"\');\n');
    write(root, 'tests/mainnet-unsigned-tx.test.mjs', '    assert.throws(() => buildBtcP2wpkhUnsignedTx({ ...good(), privat' + 'eKey: \'11\'.repeat(32) }), /Invalid/);\n');
    write(root, 'tools/make_wallet.py', '    seed = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"\n');
    assert.equal(secretScan(root), false, 'a non-exempt literal must fail in each previously exempted file');
  });

  test('P1D: the 4 reviewed lines pass, a non-exempt variant in each file fails', () => {
    // Lane 1D (2026-12-01): the gate failed at 843f0948 on three false
    // positives, all pattern 2 branch B/D. Each is reviewed below; any
    // other line text in these files still fails the gate.
    // apps/android/.../CoreWalletEngine.kt — Kotlin parameter
    // declarations, not assignments: the parameter names spell seed
    // material, the values are types.
    write(
      root,
      'apps/android/core/src/main/java/com/bawa/wallet/core/CoreWalletEngine.kt',
      '        mnemonic' + 'Words: List<String>,\n        passphrase: String,\n',
    );
    // apps/web/package-lock.json — an npm dependency name and version,
    // not a secret. The allowlist entry is a linePrefix match on
    // '"mnemonic-words":' (scripts/secret-scan.mjs, fix-audit-2 L-25),
    // so a version bump (2.0.0 -> 2.0.1) does NOT re-break the gate —
    // both versions are planted below to prove it.
    write(root, 'apps/web/package-lock.json', '    "mnemonic-' + 'words": "2.0.0",\n    "mnemonic-' + 'words": "2.0.1",\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'the 4 reviewed lines must pass');

    // Plant a NON-exempt variant in each file: same shape, different
    // content — a missing comma, a literal value. The package-lock
    // variant is a genuinely non-exempt line ("seed_phrase" with a
    // literal value), NOT a version bump — a bumped mnemonic-words
    // version is exempt by design (linePrefix, see above) and must
    // not be used as the failing half.
    write(
      root,
      'apps/android/core/src/main/java/com/bawa/wallet/core/CoreWalletEngine.kt',
      '        mnemonic' + 'Words: List<String>\n        passphrase: "hunter2 hunter2"\n',
    );
    write(root, 'apps/web/package-lock.json', '    "seed_' + 'phrase": "hunter2 hunter2",\n');
    assert.equal(
      secretScan(root),
      false,
      'a non-exempt variant must fail in each previously exempted file',
    );
  });

  test('P1D: the CLI exits 0 on a clean tree and 1 on a dirty tree', () => {
    const script = join(repoRoot, 'scripts', 'secret-scan.mjs');
    const runCli = (args, cwd) =>
      spawnSync(process.execPath, [script, ...args], { cwd, encoding: 'utf8' });
    write(root, 'README.md', '# hello\n');
    git(root, ['add', '.']);
    let result = runCli([root], root);
    assert.equal(result.status, 0, result.stderr);
    assert.match(result.stdout, /secret-scan: OK/);
    // No-arg form scans the working directory (the CI shape).
    result = runCli([], root);
    assert.equal(result.status, 0, result.stderr);
    // A planted secret fails with exit 1 and the location on stderr.
    write(root, 'notes.txt', 'mnemonic = "word1 word2 word3 word4"\n');
    result = runCli([root], root);
    assert.equal(result.status, 1, result.stdout);
    assert.match(result.stderr, /notes\.txt/);
  });

  test('P1D: the published BIP-39 / BIP-32 vectors pass, a non-vector secret fails', () => {
    // Trezor vectors.json mnemonics (verified first-hand 2026-12-01 by
    // entropy->mnemonic and mnemonic->seed derivation with bip_utils).
    // Planted EXACTLY as they appear in the real files: the bare
    // literals are P5-only (covered by knownMnemonicVectors), while the
    // `mnemonic: '...'` lines are dual P2+P5 (the P2 half is covered by
    // the per-line allowlist entry for that file, the P5 half by the
    // vector set). Planting an invented `mnemonic: '...'` variant in a
    // different file would fail the P2 half — that is the gate working.
    write(
      root,
      'apps/web/src/wallet/bip39-oracle.test.ts',
      "  'legal winner thank year wave sausage worth useful legal winner thank yellow',\n" +
      "  'gravity machine north sort system female filter attitude volume fold club stay feature office ecology stable narrow fog',\n",
    );
    write(
      root,
      'apps/web/src/wallet/bip39-vectors.test.ts',
      "  mnemonic: 'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo vote',\n" +
      "  mnemonic: 'ozone drill grab fiber curtain grace pudding thank cruise elder eight picnic',\n",
    );
    // go-ethereum-hdwallet / hd-wallet-derive README fixtures (published).
    write(
      root,
      'tests/mainnet-derivation-vectors.test.mjs',
      "const GOETH_FIXTURE = 'tag volcano eight thank tide danger coast health above argue embrace heavy';\n" +
      "const HDWD_FIXTURE = 'refuse brush romance together undo document tortoise life equal trash sun ask';\n",
    );
    // 21-word zero-entropy vector (28 zero bytes -> abandon x20 + admit).
    write(
      root,
      'apps/web/src/screens/import-wallet.test.tsx',
      "      'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon admit';\n",
    );
    // BIP-32 xprvs derived from the published Trezor seeds (verified
    // first-hand by derivation: seed -> master xprv, m/44'/0'/0' account
    // xprv). Planted as literals: the scrub removes them before the
    // patterns are tested, exactly like the four xprvs already there.
    write(
      root,
      'apps/web/src/wallet/core.test.ts',
      "        'xprv9z3rKW6EbJfnxwVmsXBRWABiT5Zfh37GsqTXrcdaMssUntP2wumTtqKxSkZsytaxQZknwAhb3U8UR5cc3cxoMxdo4871tPPCTmeqckJyrWL',\n" +
      "        'xprv9s21ZrQH143K3h3fDYiay8mocZ3afhfULfb5GX8kCBdno77K4HiA15Tg23wpbeF1pLfs1c5SPmYHrEpTuuRhxMwvKDwqdKiGJS9XFKzUsAF',\n" +
      "        'xprv9yxpr2jZR35N6RHqgKAv2HCg1FnBvnSEgTi6ywrQSXkpVdUC2PmDLUMyK8GcEK2ca6i9ujqmnh5coVg9Mu9in194c5KYsG1KJzspxBYTmds',\n" +
      "        'xprv9s21ZrQH143K3Z5LVjLkoHSa1bsnRiMAGwPBwcL45YuU98ku7wcsaq72fC15FHnZRuZm1QY6r3azFttpb2CZxwJZqS3fZz5TerqqT7DvnBv',\n",
    );
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'the published vectors must pass');

    // A non-vector xprv and a non-vector 12-word run must still fail.
    // Built by concatenation: written out in full, this test file
    // itself would trip the gate it is testing.
    write(root, 'apps/web/src/wallet/core.test.ts', "        'xprv" + "9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHj',\n");
    const run = ['abandon', 'ability', 'able', 'about', 'above', 'absent',
      'absorb', 'abstract', 'absurd', 'abuse', 'access', 'accident'].join(' ');
    write(root, 'apps/web/src/wallet/bip39-oracle.test.ts', run + '\n');
    assert.equal(secretScan(root), false, 'non-vector secrets must still fail');
  });

  test('P1D: the reviewed app-code lines pass, a literal secret in the same files fails', () => {
    // Representative reviewed lines (pattern 2 type annotations and
    // protobuf field assignments with runtime values, never literals;
    // pattern 4 published-vector entropy/seed hex). The full gate run
    // on the real tree verifies every reviewed line, not just this sample.
    write(root, 'apps/web/src/wallet/send.ts', '        privateKey: [],\n        privateKey: [keyBytes],\n        privateKey: keyBytes,\n        privateKey: seed,\n    mnemonic: string,\n    passphrase: string,\n');
    write(root, 'apps/web/src/wallet/core.ts', '    mnemonic: string,\n    passphrase = \'\',\n');
    write(root, 'apps/web/src/wallet/stonfi-signing.ts', '    mnemonic: string,\n    passphrase: string,\n    privateKey: seed,\n');
    write(root, 'apps/web/src/wallet/payment-link-signing.ts', '  seed: Uint8Array,\n');
    write(root, 'apps/web/src/wallet/stonfi-signing.test.ts', '  mnemonic: string,\n  passphrase: string,\n');
    write(root, 'apps/web/src/wallet/bip39-validation.ts', '  mnemonic: string;\n  passphrase: string;\n');
    // Pattern 4: the published Trezor vector entropy / seed hex.
    // Built by concatenation in 32-char pieces: written out in full,
    // this test file itself would trip the gate it is testing (pattern
    // 4 needs a 64+ hex run next to the name).
    write(root, 'apps/web/src/wallet/bip39-oracle.test.ts', '    entropy: \'' + '00000000000000000000000000000000' + '00000000000000000000000000000000\',\n');
    write(root, 'apps/web/src/wallet/bip39-vectors.test.ts', '      seedHex: \'' + 'c55257c360c07c72029aebc1b53c05ed' + '0362ada38ead3e3e9efa3708e5349553' + '1f09a6987599d18264c1e1c92f2cf141' + '630c7a3c4ab7c81b2f001698e7463b04' + '\',\n');
    // A test-double API named `seed` (cache seeding), not seed material.
    write(root, 'apps/web/src/app/service-worker-navigation.test.ts', '  seed: (url: string, response: FakeResponse) => Promise<void>;\n');
    // A synthetic test key (0x1111...), never a real key.
    write(root, 'apps/web/src/wallet/address-detection.test.ts', 'const PRIVATE_KEY = `0x${\'11\'.repeat(32)}`;\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'the reviewed lines must pass');

    // Plant a NON-exempt literal in each sampled file. Built by
    // concatenation: written out in full, this test file itself would
    // trip the gate it is testing.
    write(root, 'apps/web/src/wallet/send.ts', '    private' + 'Key: "1111111111111111111111111111111111111111111111111111111111111111",\n');
    write(root, 'apps/web/src/wallet/core.ts', '    mnemonic = "hunter2 hunter2 hunter2 hunter2"\n');
    write(root, 'apps/web/src/wallet/payment-link-signing.ts', '  seed = "hunter2 hunter2 hunter2 hunter2"\n');
    write(root, 'apps/web/src/wallet/stonfi-signing.test.ts', '  mnemonic = "hunter2 hunter2 hunter2 hunter2"\n');
    write(root, 'apps/web/src/wallet/bip39-vectors.test.ts', '      seedHex: "' + 'a'.repeat(128) + '",\n');
    write(root, 'apps/web/src/wallet/bip39-oracle.test.ts', '    entropy: "' + 'b'.repeat(64) + '",\n');
    assert.equal(secretScan(root), false, 'a literal secret must fail in each previously exempted file');
  });

  test('type annotations in a new file pass without allowlist entries; literals still fail', () => {
    // A brand-new file (no allowlist entry anywhere) whose seed-named
    // parameters/fields carry only type annotations: TS and Kotlin
    // spellings, generics, unions, nullable and a trivial default.
    write(root, 'apps/web/src/wallet/new-annotated.ts',
      'export interface Shape {\n' +
      '  mnemonic: string;\n' +
      '  passphrase: string | undefined;\n' +
      '  seed: Uint8Array,\n' +
      '  privateKey: string[];\n' +
      '}\n' +
      'export function f(\n' +
      '  mnemonic: string,\n' +
      '  passphrase: String?,\n' +
      '  mnemonicWords: List<String>,\n' +
      '  privateKey: Boolean = false,\n' +
      ') { return mnemonic; }\n');
    git(root, ['add', '.']);
    assert.equal(secretScan(root), true, 'type annotations must not flag');

    // A literal value, a constant, and a type annotation with a
    // literal initializer in that same new file must still fail.
    write(root, 'apps/web/src/wallet/new-annotated.ts',
      '  mnemonic: SOME_CONSTANT,\n');
    assert.equal(secretScan(root), false, 'a constant value must still flag');
    write(root, 'apps/web/src/wallet/new-annotated.ts',
      '  mnemonic: string = \'hunter2 hunter2\',\n');
    assert.equal(secretScan(root), false, 'a literal initializer must still flag');
    write(root, 'apps/web/src/wallet/new-annotated.ts',
      '  mnemonic: \'hunter2 hunter2\',\n');
    assert.equal(secretScan(root), false, 'a literal value must still flag');
  });
});
