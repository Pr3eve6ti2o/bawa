// secret-scan.mjs — the repo secret scanner (CI runs it on every push/PR).
//
// Usage: node scripts/secret-scan.mjs [root] (default root: ".").
// Walks the tracked tree (skipping apps/web/dist, Android build dirs
// and .git) and fails on anything that looks like a live secret
// (private keys, tokens, mnemonics, high-entropy strings); test
// vectors and allowlisted fixtures are excluded by the allowlist.
// Exit 0 prints `secret-scan: OK (no secrets found)`. It scans files
// containing NUL bytes and honours WIF boundaries (both fixed in
// Phase 4, Lane 4D). BOM-less UTF-16 is detected by its NUL-byte
// pattern and decoded as UTF-16 (fix-audit-3, 1E-F15) — but only when
// the pattern is dominant (mostly-ASCII text); a mostly non-ASCII
// UTF-16 file can still evade the gate. Accepted limits of this gate,
// by design: it is line-based and literal-based, so multiline values
// (key on one line, value on the next) and indirect references (const
// mnemonic = getMnemonic()) are not detected.

import { spawnSync } from 'node:child_process';
import { lstatSync, readFileSync, readdirSync, readlinkSync } from 'node:fs';
import { isAbsolute, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const excludedTrees = [
  'apps/web/dist', 'apps/android/app/build', 'apps/android/.gradle',
];

// Never scanned: version-control internals are not source files (git
// never lists them as tracked files either).
function alwaysExcluded(file) {
  return file.split('/').some(part => part === '.git');
}

// Directories the filesystem walk never descends into, even in the
// git-failure fallback: dependency trees are not scanned by walking.
// (Tracked files under them are still collected via git ls-files and
// scanned by the filter below.)
function neverTraverse(file) {
  return file.split('/').some(part => part === 'node_modules' || part === '.git');
}

function excluded(file, trackedOrUnknown) {
  // Tracked files are always scanned, whatever directory they are in
  // (T43 c3b §3 / r2a Fix 5): a force-added tracked file under a build
  // tree or node_modules must still fail the gate. Only untracked files
  // get the dependency/build-tree exclusions.
  return alwaysExcluded(file) ||
    (!trackedOrUnknown && (
      file.split('/').some(part => part === 'node_modules') ||
      excludedTrees.some(tree => file === tree || file.startsWith(`${tree}/`)) ||
      file === 'reports' ||
      file.startsWith('reports/') ||
      /\.(?:log|png)$/.test(file)
    ));
}

function inspect(root, file) {
  const parts = file.split('/');
  if (isAbsolute(file) || parts.some(part => !part || part === '.' || part === '..')) {
    throw new Error('Invalid repository path');
  }
  let absolute = root;
  for (let index = 0; index < parts.length; index += 1) {
    absolute = join(absolute, parts[index]);
    const stat = lstatSync(absolute);
    if (index === parts.length - 1) return { absolute, stat };
    if (!stat.isDirectory()) throw new Error('Non-directory parent');
  }
}

function readText(root, file) {
  const { absolute, stat } = inspect(root, file);
  if (stat.isDirectory()) return null; // Submodule gitlinks are not text files.
  // Inspect the tracked symlink text, never the contents of its target.
  if (stat.isSymbolicLink()) return readlinkSync(absolute, 'utf8');
  if (!stat.isFile()) throw new Error('Not a regular file');
  const data = readFileSync(absolute);
  // Recognise BOM-marked UTF-16 first; anything else is decoded as UTF-8.
  // Phase 4, F-37: a file containing a NUL byte used to be skipped
  // entirely (return null), so a secret placed after a NUL byte evaded
  // the gate. toString('utf8') replaces undecodable sequences with
  // U+FFFD and the text is scanned like any other file.
  if (data[0] === 0xff && data[1] === 0xfe) {
    return new TextDecoder('utf-16le', { fatal: true }).decode(data);
  }
  if (data[0] === 0xfe && data[1] === 0xff) {
    return new TextDecoder('utf-16be', { fatal: true }).decode(data);
  }
  // BOM-less UTF-16 (fix-audit-3, 1E-F15): without a BOM the file above
  // decoded as UTF-8, so ASCII text arrived as "a\0b\0c\0..." and every
  // pattern — which needs contiguous characters — missed it. A secret
  // stored as BOM-less UTF-16 evaded the gate entirely. Detect it by
  // the NUL-byte pattern (see detectBomlessUtf16) and decode it as
  // UTF-16 instead. The decode is non-fatal on purpose: the heuristic
  // is a guess about an unmarked file, and a lone surrogate in a
  // mis-detected binary file must not fail the gate — the undecodable
  // byte becomes U+FFFD and the scan continues.
  const utf16 = detectBomlessUtf16(data);
  if (utf16) return new TextDecoder(utf16, { fatal: false }).decode(data);
  return data.toString('utf8');
}

// BOM-less UTF-16 heuristic (1E-F15). UTF-16 text that is mostly ASCII
// carries a NUL high byte per character: on odd offsets for LE, on even
// offsets for BE. The bar is high on purpose — at least 8 NULs, at
// least 90% of them on one parity, and NULs at least 10% of the file —
// so ordinary binary (a .wasm, an image, a NUL-separated list) whose
// NULs fall on both parities is not mis-decoded. Every secret shape the
// gate looks for is ASCII and long (a 51-char WIF is 51 NULs, a 12-word
// mnemonic more), so the 8-NUL floor cannot hide a real secret: any
// file carrying one in UTF-16 clears it by a wide margin.
// Residual limit, accepted: the heuristic only fires when the file is
// predominantly ASCII-range UTF-16. A mostly non-ASCII UTF-16 file, or
// a UTF-16 file whose secret sits in a small ASCII island inside
// non-ASCII text, still decodes as UTF-8 and can evade the gate —
// the gate cannot tell unmarked UTF-16 from binary without a BOM or a
// dominant NUL pattern.
function detectBomlessUtf16(data) {
  let nulEven = 0;
  let nulOdd = 0;
  for (let i = 0; i < data.length; i += 1) {
    if (data[i] !== 0) continue;
    if (i % 2 === 0) nulEven += 1; else nulOdd += 1;
  }
  const nulTotal = nulEven + nulOdd;
  if (nulTotal < 8) return null;
  if (nulTotal / data.length < 0.1) return null;
  if (nulOdd >= 0.9 * nulTotal) return 'utf-16le';
  if (nulEven >= 0.9 * nulTotal) return 'utf-16be';
  return null;
}

function* walk(root, directory, onReadError) {
  let entries;
  try {
    let absolute = root;
    if (directory) {
      const inspected = inspect(root, directory);
      if (!inspected.stat.isDirectory()) throw new Error('Not a directory');
      absolute = inspected.absolute;
    }
    entries = readdirSync(absolute, { withFileTypes: true });
  } catch {
    onReadError(directory || '.');
    return;
  }

  for (const entry of entries) {
    const file = directory ? `${directory}/${entry.name}` : entry.name;
    // Defer untracked-only exclusions until tracking status is known.
    // In particular, suffix-named directories must still be traversed.
    if (neverTraverse(file)) continue;
    if (entry.isDirectory()) yield* walk(root, file, onReadError);
    else yield file; // Symlinks are collected, never traversed.
  }
}

function gitFiles(root, args) {
  try {
    const result = spawnSync('git', args, {
      cwd: root,
      encoding: 'utf8',
      stdio: ['ignore', 'pipe', 'ignore'],
      maxBuffer: 64 * 1024 * 1024,
    });
    if (result.error || result.status !== 0 || result.signal ||
        typeof result.stdout !== 'string') {
      return null;
    }
    return result.stdout.split('\0').filter(Boolean);
  } catch {
    return null;
  }
}

function collectFiles(root, onReadError) {
  const trackedList = gitFiles(root, ['ls-files', '-z']);
  const untrackedList = gitFiles(root, [
    'ls-files', '--others', '--exclude-standard', '-z',
  ]);
  const tracked = new Set(trackedList ?? []);
  const untracked = new Set(untrackedList ?? []);
  const generated = new Set();
  const files = new Set([...tracked, ...untracked]);

  if (trackedList === null || untrackedList === null) {
    // If either Git listing fails, walk conservatively without ignore rules.
    // This also covers generated/ when present.
    for (const file of walk(root, '', onReadError)) files.add(file);
  } else {
    try {
      // Use lstat through inspect so a symlink named generated is not followed.
      if (inspect(root, 'generated').stat.isDirectory()) {
        for (const file of walk(root, 'generated', onReadError)) {
          files.add(file);
          generated.add(file);
        }
      }
    } catch (error) {
      if (error.code !== 'ENOENT') onReadError('generated');
    }
  }

  return [...files].filter(file => {
    // Without a tracked list, only paths explicitly identified as untracked
    // may receive the untracked-only exclusions. Unknown paths are scanned.
    // Files collected from the generated/ walk are scanned in full: the
    // gate scans generated/ when present, including its .log/.png files.
    const trackedOrUnknown = tracked.has(file) || generated.has(file) ||
      (trackedList === null && !untracked.has(file));
    return !excluded(file, trackedOrUnknown);
  }).sort();
}

// Shared alternation for pattern 2 (used four times in one RegExp, so
// it is defined once and cannot drift between the branches).
const seedKeyAlternatives = String.raw`mnemonic(?:[_ -]?(?:words|phrase))?|recovery[_ -]?phrase|seed(?:[_ -]?phrase)?|priv(?:ate)?[_ -]?key(?:[_ -]?hex)?|secret[_ -]?key|passphrase`;

export const secretPatterns = [
  // T44-F1: every documented private extended-key prefix, not just
  // xprv/zprv. The repo's own redaction policy lists xprv, yprv, zprv,
  // Yprv, Zprv, tprv, uprv, vprv (docs/05-watch-only/README.md,
  // docs/14-wallet-app-implementation/README.md); the gate previously
  // missed yprv/tprv/vprv/uprv/Yprv/Zprv entirely, so such a literal
  // committed cleanly. Base58 run length 100+ as before.
  /[xyzYZuUvVtT]prv[1-9A-HJ-NP-Za-km-z]{100,}/,
  // T44-F2 (s4b re-audit): WIF private keys — 51 or 52 Base58
  // characters. 51: uncompressed (5) and testnet uncompressed (9);
  // 52: compressed mainnet (K/L) and testnet (c). The first fix
  // covered 51-char 5/K/L only and missed compressed and testnet WIF.
  // Phase 4, F-36: no leading \b — a WIF glued immediately after
  // another Base58 character (no word boundary) evaded the gate. The
  // trailing \b stays: a longer Base58 run must not be split into a
  // false WIF. Guard: the negative lookahead blocks only an all-hex
  // match that continues a hex run (preceded by a hex char, with a
  // hex WIF prefix 5/9/c and 50-51 hex chars to a boundary) — without
  // it a bare 64-hex string of 'c's matched as a WIF, breaking the
  // T43 decision that bare 64-hex is deliberately not flagged (hex
  // length alone cannot tell a secret from a hash, r2a §3). A real
  // WIF essentially always holds a non-hex base58 char, so the guard
  // does not hide one. Second guard: the match must not be preceded
  // by two consecutive base58 characters — without it the pattern
  // matched a 51/52-char tail of the repo's 111-char xpubs/zpubs
  // (public keys) and the real-repo scan went exit 1. A WIF glued
  // after at most one base58 char (the F-36 case) still matches.
  /(?!(?<=[0-9a-fA-F])[59c][0-9a-fA-F]{50,51}\b)(?<![1-9A-HJ-NP-Za-km-z][1-9A-HJ-NP-Za-km-z])[5KL9c][1-9A-HJ-NP-Za-km-z]{50,51}\b/,
  // T44-F3 (s4b re-audit): seed-material assignment spellings. The
  // first fix covered the spellings but the anchor missed the forms
  // secrets actually take in committed code: declarations, exports,
  // member assignments and JSON objects with a quoted key and a
  // quoted value. Aliases added:
  // privkey / priv_key, private-key, private_key_hex,
  // recovery_phrase, passphrase. Four branches: (A) a declaration
  // whose value must be a literal (quote, backtick or [), so a
  // legitimate const mnemonic = w.mnemonic() does not flag; (B) the
  // plain anchored form, any value, which is why the reviewed
  // call-value lines stay in the allowlist; (C) a member assignment
  // with a literal value; (D) an object property at a line start,
  // { or , boundary, quoted or unquoted key, literal value — this
  // is what catches an unquoted property key (s8 High: the old
  // quoted-key branch missed unquoted properties) and a property
  // on its own line of pretty-printed JSON (s9 High: the { or ,
  // must be on the same line as the key, so an indented property
  // was missed) while NOT flagging a ternary such as "mnemonic" :
  // "seed" (s8 Low: the old branch matched any quoted key
  // followed by a colon, including ternary operands). The member
  // branch (C) accepts = only (s9 Low: a member followed by a
  // colon is a ternary, e.g. wallet.mnemonic : "", not an
  // assignment).
  // The separator cannot be part of == (lookahead), so comparisons
  // do not flag. Branch B splits on the separator: with ':' the value
  // may be a type annotation (mnemonic: string, seed: Uint8Array,
  // mnemonicWords: List<String>, passphrase: String?, a union with
  // undefined/null, an array/generic form, or such a type with a
  // trivial default = false/true/null/undefined/0/''), which carries
  // no secret and must not flag in any file; a curated type-name list
  // keeps constants such as mnemonic: FIFTEEN flagged, and a type
  // followed by a non-trivial literal (mnemonic: string = '...')
  // still flags. With '=' every value flags as before.
  // Type-annotation lines therefore need no allowlist entries. Deliberately NOT covered: generic credential words
  // (password, api_key, token, bare secret) — the gate's contract is
  // wallet seed material, and those words appear legitimately in
  // tests and docs. Multiline values (key on one line, value on the
  // next) and indirect references (const mnemonic = getMnemonic())
  // are not detected: the gate is line-based and literal-based.
  new RegExp(
    String.raw`^\s*(?:(?:export|const|let|var)\s+){1,2}(${seedKeyAlternatives})\s*[:=](?!=)\s*["'\x60\[]|^\s*(${seedKeyAlternatives})\s*:(?!=)\s*(?!(?:readonly\s+)?(?:string|String|number|Number|boolean|Boolean|bigint|Uint8Array|Uint16Array|Uint32Array|Int8Array|Int16Array|Int32Array|ArrayBuffer|Buffer|ByteString|List|Array|ReadonlyArray|Set|Map)(?:\s*<[^<>]*(?:<[^<>]*>[^<>]*)*>)?(?:\s*\[\])*(?:\s*\|\s*(?:undefined|null|(?:string|String|number|Number|boolean|Boolean|bigint|Uint8Array|Uint16Array|Uint32Array|Int8Array|Int16Array|Int32Array|ArrayBuffer|Buffer|ByteString|List|Array|ReadonlyArray|Set|Map)(?:\s*\[\])*))*\??\s*(?:[,;)\]}]|$|=(?!=)\s*(?:false|true|null|undefined|0|''|\"\")\s*(?:[,;)\]}]|$)))\S+|^\s*(${seedKeyAlternatives})\s*=(?!=)\s*\S+|\.(${seedKeyAlternatives})\s*=(?!=)\s*["'\x60\[]|(?:^|\{|,)\s*["']?(${seedKeyAlternatives})["']?\s*:\s*["'\x60\[]`,
    "i",
  ),
  // T43 c3b §2 / r2a Fix 5: PEM private-key blocks. The header alone
  // is enough to flag: a committed PEM block is key material whatever
  // its body holds. (The pattern text itself does not match: the
  // source line carries a regex alternation between BEGIN and
  // PRIVATE KEY, not the literal header.)
  /-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----/,
  // T43 c3b §2 / r2a Fix 5: a 64-or-longer hex value next to a key or
  // seed name — a data key, a seed hex, or entropy — within 32
  // non-hex characters, either order. A bare 64-hex string is
  // deliberately NOT flagged: the tree legitimately contains public
  // SHA-256 digests and public keys, and hex length alone cannot tell
  // a secret from a hash (r2a §3). Seed hex in a declaration is also
  // caught by pattern 2 only when the name spells seed_phrase; the
  // seed_hex spelling needs this contextual pattern.
  new RegExp(
    String.raw`(?:BAWA_DATA_KEY(?:_HEX)?|data[_ -]?key|seed[_ -]?(?:hex|phrase)?|entropy)[^0-9a-fA-F]{0,32}[0-9a-fA-F]{64,}(?![0-9a-fA-F])|\b[0-9a-fA-F]{64,}(?![0-9a-fA-F])[^0-9a-fA-F]{0,32}(?:BAWA_DATA_KEY(?:_HEX)?|data[_ -]?key|seed[_ -]?(?:hex|phrase)?|entropy)`,
    'i',
  ),
];

// T43 c3b §2 / r2a Fix 5: BIP-39 mnemonic literals. The 2048-word
// English list is embedded below (published BIP-39 wordlist, copied
// verbatim from bip_utils; 8 words per source line, so no line of the
// list itself holds the 12-word run the detector flags). Any line with
// 12 or more consecutive list words is flagged, unless the run is one
// of the known published test vectors below, or that vector with at
// most one extra word attached — prose such as "15-word" and a
// following passphrase cell ("word" and "empty" are themselves BIP-39
// words) make the documented vector read as a 16-word run. A longer
// run that merely starts with a vector (e.g. a 24-word run built on
// the 15-word vector) still fails: the extra words are real mnemonic
// material (r2a §2).
const BIP39_WORDS = new Set([
  'abandon', 'ability', 'able', 'about', 'above', 'absent', 'absorb', 'abstract',
  'absurd', 'abuse', 'access', 'accident', 'account', 'accuse', 'achieve', 'acid',
  'acoustic', 'acquire', 'across', 'act', 'action', 'actor', 'actress', 'actual',
  'adapt', 'add', 'addict', 'address', 'adjust', 'admit', 'adult', 'advance',
  'advice', 'aerobic', 'affair', 'afford', 'afraid', 'again', 'age', 'agent',
  'agree', 'ahead', 'aim', 'air', 'airport', 'aisle', 'alarm', 'album',
  'alcohol', 'alert', 'alien', 'all', 'alley', 'allow', 'almost', 'alone',
  'alpha', 'already', 'also', 'alter', 'always', 'amateur', 'amazing', 'among',
  'amount', 'amused', 'analyst', 'anchor', 'ancient', 'anger', 'angle', 'angry',
  'animal', 'ankle', 'announce', 'annual', 'another', 'answer', 'antenna', 'antique',
  'anxiety', 'any', 'apart', 'apology', 'appear', 'apple', 'approve', 'april',
  'arch', 'arctic', 'area', 'arena', 'argue', 'arm', 'armed', 'armor',
  'army', 'around', 'arrange', 'arrest', 'arrive', 'arrow', 'art', 'artefact',
  'artist', 'artwork', 'ask', 'aspect', 'assault', 'asset', 'assist', 'assume',
  'asthma', 'athlete', 'atom', 'attack', 'attend', 'attitude', 'attract', 'auction',
  'audit', 'august', 'aunt', 'author', 'auto', 'autumn', 'average', 'avocado',
  'avoid', 'awake', 'aware', 'away', 'awesome', 'awful', 'awkward', 'axis',
  'baby', 'bachelor', 'bacon', 'badge', 'bag', 'balance', 'balcony', 'ball',
  'bamboo', 'banana', 'banner', 'bar', 'barely', 'bargain', 'barrel', 'base',
  'basic', 'basket', 'battle', 'beach', 'bean', 'beauty', 'because', 'become',
  'beef', 'before', 'begin', 'behave', 'behind', 'believe', 'below', 'belt',
  'bench', 'benefit', 'best', 'betray', 'better', 'between', 'beyond', 'bicycle',
  'bid', 'bike', 'bind', 'biology', 'bird', 'birth', 'bitter', 'black',
  'blade', 'blame', 'blanket', 'blast', 'bleak', 'bless', 'blind', 'blood',
  'blossom', 'blouse', 'blue', 'blur', 'blush', 'board', 'boat', 'body',
  'boil', 'bomb', 'bone', 'bonus', 'book', 'boost', 'border', 'boring',
  'borrow', 'boss', 'bottom', 'bounce', 'box', 'boy', 'bracket', 'brain',
  'brand', 'brass', 'brave', 'bread', 'breeze', 'brick', 'bridge', 'brief',
  'bright', 'bring', 'brisk', 'broccoli', 'broken', 'bronze', 'broom', 'brother',
  'brown', 'brush', 'bubble', 'buddy', 'budget', 'buffalo', 'build', 'bulb',
  'bulk', 'bullet', 'bundle', 'bunker', 'burden', 'burger', 'burst', 'bus',
  'business', 'busy', 'butter', 'buyer', 'buzz', 'cabbage', 'cabin', 'cable',
  'cactus', 'cage', 'cake', 'call', 'calm', 'camera', 'camp', 'can',
  'canal', 'cancel', 'candy', 'cannon', 'canoe', 'canvas', 'canyon', 'capable',
  'capital', 'captain', 'car', 'carbon', 'card', 'cargo', 'carpet', 'carry',
  'cart', 'case', 'cash', 'casino', 'castle', 'casual', 'cat', 'catalog',
  'catch', 'category', 'cattle', 'caught', 'cause', 'caution', 'cave', 'ceiling',
  'celery', 'cement', 'census', 'century', 'cereal', 'certain', 'chair', 'chalk',
  'champion', 'change', 'chaos', 'chapter', 'charge', 'chase', 'chat', 'cheap',
  'check', 'cheese', 'chef', 'cherry', 'chest', 'chicken', 'chief', 'child',
  'chimney', 'choice', 'choose', 'chronic', 'chuckle', 'chunk', 'churn', 'cigar',
  'cinnamon', 'circle', 'citizen', 'city', 'civil', 'claim', 'clap', 'clarify',
  'claw', 'clay', 'clean', 'clerk', 'clever', 'click', 'client', 'cliff',
  'climb', 'clinic', 'clip', 'clock', 'clog', 'close', 'cloth', 'cloud',
  'clown', 'club', 'clump', 'cluster', 'clutch', 'coach', 'coast', 'coconut',
  'code', 'coffee', 'coil', 'coin', 'collect', 'color', 'column', 'combine',
  'come', 'comfort', 'comic', 'common', 'company', 'concert', 'conduct', 'confirm',
  'congress', 'connect', 'consider', 'control', 'convince', 'cook', 'cool', 'copper',
  'copy', 'coral', 'core', 'corn', 'correct', 'cost', 'cotton', 'couch',
  'country', 'couple', 'course', 'cousin', 'cover', 'coyote', 'crack', 'cradle',
  'craft', 'cram', 'crane', 'crash', 'crater', 'crawl', 'crazy', 'cream',
  'credit', 'creek', 'crew', 'cricket', 'crime', 'crisp', 'critic', 'crop',
  'cross', 'crouch', 'crowd', 'crucial', 'cruel', 'cruise', 'crumble', 'crunch',
  'crush', 'cry', 'crystal', 'cube', 'culture', 'cup', 'cupboard', 'curious',
  'current', 'curtain', 'curve', 'cushion', 'custom', 'cute', 'cycle', 'dad',
  'damage', 'damp', 'dance', 'danger', 'daring', 'dash', 'daughter', 'dawn',
  'day', 'deal', 'debate', 'debris', 'decade', 'december', 'decide', 'decline',
  'decorate', 'decrease', 'deer', 'defense', 'define', 'defy', 'degree', 'delay',
  'deliver', 'demand', 'demise', 'denial', 'dentist', 'deny', 'depart', 'depend',
  'deposit', 'depth', 'deputy', 'derive', 'describe', 'desert', 'design', 'desk',
  'despair', 'destroy', 'detail', 'detect', 'develop', 'device', 'devote', 'diagram',
  'dial', 'diamond', 'diary', 'dice', 'diesel', 'diet', 'differ', 'digital',
  'dignity', 'dilemma', 'dinner', 'dinosaur', 'direct', 'dirt', 'disagree', 'discover',
  'disease', 'dish', 'dismiss', 'disorder', 'display', 'distance', 'divert', 'divide',
  'divorce', 'dizzy', 'doctor', 'document', 'dog', 'doll', 'dolphin', 'domain',
  'donate', 'donkey', 'donor', 'door', 'dose', 'double', 'dove', 'draft',
  'dragon', 'drama', 'drastic', 'draw', 'dream', 'dress', 'drift', 'drill',
  'drink', 'drip', 'drive', 'drop', 'drum', 'dry', 'duck', 'dumb',
  'dune', 'during', 'dust', 'dutch', 'duty', 'dwarf', 'dynamic', 'eager',
  'eagle', 'early', 'earn', 'earth', 'easily', 'east', 'easy', 'echo',
  'ecology', 'economy', 'edge', 'edit', 'educate', 'effort', 'egg', 'eight',
  'either', 'elbow', 'elder', 'electric', 'elegant', 'element', 'elephant', 'elevator',
  'elite', 'else', 'embark', 'embody', 'embrace', 'emerge', 'emotion', 'employ',
  'empower', 'empty', 'enable', 'enact', 'end', 'endless', 'endorse', 'enemy',
  'energy', 'enforce', 'engage', 'engine', 'enhance', 'enjoy', 'enlist', 'enough',
  'enrich', 'enroll', 'ensure', 'enter', 'entire', 'entry', 'envelope', 'episode',
  'equal', 'equip', 'era', 'erase', 'erode', 'erosion', 'error', 'erupt',
  'escape', 'essay', 'essence', 'estate', 'eternal', 'ethics', 'evidence', 'evil',
  'evoke', 'evolve', 'exact', 'example', 'excess', 'exchange', 'excite', 'exclude',
  'excuse', 'execute', 'exercise', 'exhaust', 'exhibit', 'exile', 'exist', 'exit',
  'exotic', 'expand', 'expect', 'expire', 'explain', 'expose', 'express', 'extend',
  'extra', 'eye', 'eyebrow', 'fabric', 'face', 'faculty', 'fade', 'faint',
  'faith', 'fall', 'false', 'fame', 'family', 'famous', 'fan', 'fancy',
  'fantasy', 'farm', 'fashion', 'fat', 'fatal', 'father', 'fatigue', 'fault',
  'favorite', 'feature', 'february', 'federal', 'fee', 'feed', 'feel', 'female',
  'fence', 'festival', 'fetch', 'fever', 'few', 'fiber', 'fiction', 'field',
  'figure', 'file', 'film', 'filter', 'final', 'find', 'fine', 'finger',
  'finish', 'fire', 'firm', 'first', 'fiscal', 'fish', 'fit', 'fitness',
  'fix', 'flag', 'flame', 'flash', 'flat', 'flavor', 'flee', 'flight',
  'flip', 'float', 'flock', 'floor', 'flower', 'fluid', 'flush', 'fly',
  'foam', 'focus', 'fog', 'foil', 'fold', 'follow', 'food', 'foot',
  'force', 'forest', 'forget', 'fork', 'fortune', 'forum', 'forward', 'fossil',
  'foster', 'found', 'fox', 'fragile', 'frame', 'frequent', 'fresh', 'friend',
  'fringe', 'frog', 'front', 'frost', 'frown', 'frozen', 'fruit', 'fuel',
  'fun', 'funny', 'furnace', 'fury', 'future', 'gadget', 'gain', 'galaxy',
  'gallery', 'game', 'gap', 'garage', 'garbage', 'garden', 'garlic', 'garment',
  'gas', 'gasp', 'gate', 'gather', 'gauge', 'gaze', 'general', 'genius',
  'genre', 'gentle', 'genuine', 'gesture', 'ghost', 'giant', 'gift', 'giggle',
  'ginger', 'giraffe', 'girl', 'give', 'glad', 'glance', 'glare', 'glass',
  'glide', 'glimpse', 'globe', 'gloom', 'glory', 'glove', 'glow', 'glue',
  'goat', 'goddess', 'gold', 'good', 'goose', 'gorilla', 'gospel', 'gossip',
  'govern', 'gown', 'grab', 'grace', 'grain', 'grant', 'grape', 'grass',
  'gravity', 'great', 'green', 'grid', 'grief', 'grit', 'grocery', 'group',
  'grow', 'grunt', 'guard', 'guess', 'guide', 'guilt', 'guitar', 'gun',
  'gym', 'habit', 'hair', 'half', 'hammer', 'hamster', 'hand', 'happy',
  'harbor', 'hard', 'harsh', 'harvest', 'hat', 'have', 'hawk', 'hazard',
  'head', 'health', 'heart', 'heavy', 'hedgehog', 'height', 'hello', 'helmet',
  'help', 'hen', 'hero', 'hidden', 'high', 'hill', 'hint', 'hip',
  'hire', 'history', 'hobby', 'hockey', 'hold', 'hole', 'holiday', 'hollow',
  'home', 'honey', 'hood', 'hope', 'horn', 'horror', 'horse', 'hospital',
  'host', 'hotel', 'hour', 'hover', 'hub', 'huge', 'human', 'humble',
  'humor', 'hundred', 'hungry', 'hunt', 'hurdle', 'hurry', 'hurt', 'husband',
  'hybrid', 'ice', 'icon', 'idea', 'identify', 'idle', 'ignore', 'ill',
  'illegal', 'illness', 'image', 'imitate', 'immense', 'immune', 'impact', 'impose',
  'improve', 'impulse', 'inch', 'include', 'income', 'increase', 'index', 'indicate',
  'indoor', 'industry', 'infant', 'inflict', 'inform', 'inhale', 'inherit', 'initial',
  'inject', 'injury', 'inmate', 'inner', 'innocent', 'input', 'inquiry', 'insane',
  'insect', 'inside', 'inspire', 'install', 'intact', 'interest', 'into', 'invest',
  'invite', 'involve', 'iron', 'island', 'isolate', 'issue', 'item', 'ivory',
  'jacket', 'jaguar', 'jar', 'jazz', 'jealous', 'jeans', 'jelly', 'jewel',
  'job', 'join', 'joke', 'journey', 'joy', 'judge', 'juice', 'jump',
  'jungle', 'junior', 'junk', 'just', 'kangaroo', 'keen', 'keep', 'ketchup',
  'key', 'kick', 'kid', 'kidney', 'kind', 'kingdom', 'kiss', 'kit',
  'kitchen', 'kite', 'kitten', 'kiwi', 'knee', 'knife', 'knock', 'know',
  'lab', 'label', 'labor', 'ladder', 'lady', 'lake', 'lamp', 'language',
  'laptop', 'large', 'later', 'latin', 'laugh', 'laundry', 'lava', 'law',
  'lawn', 'lawsuit', 'layer', 'lazy', 'leader', 'leaf', 'learn', 'leave',
  'lecture', 'left', 'leg', 'legal', 'legend', 'leisure', 'lemon', 'lend',
  'length', 'lens', 'leopard', 'lesson', 'letter', 'level', 'liar', 'liberty',
  'library', 'license', 'life', 'lift', 'light', 'like', 'limb', 'limit',
  'link', 'lion', 'liquid', 'list', 'little', 'live', 'lizard', 'load',
  'loan', 'lobster', 'local', 'lock', 'logic', 'lonely', 'long', 'loop',
  'lottery', 'loud', 'lounge', 'love', 'loyal', 'lucky', 'luggage', 'lumber',
  'lunar', 'lunch', 'luxury', 'lyrics', 'machine', 'mad', 'magic', 'magnet',
  'maid', 'mail', 'main', 'major', 'make', 'mammal', 'man', 'manage',
  'mandate', 'mango', 'mansion', 'manual', 'maple', 'marble', 'march', 'margin',
  'marine', 'market', 'marriage', 'mask', 'mass', 'master', 'match', 'material',
  'math', 'matrix', 'matter', 'maximum', 'maze', 'meadow', 'mean', 'measure',
  'meat', 'mechanic', 'medal', 'media', 'melody', 'melt', 'member', 'memory',
  'mention', 'menu', 'mercy', 'merge', 'merit', 'merry', 'mesh', 'message',
  'metal', 'method', 'middle', 'midnight', 'milk', 'million', 'mimic', 'mind',
  'minimum', 'minor', 'minute', 'miracle', 'mirror', 'misery', 'miss', 'mistake',
  'mix', 'mixed', 'mixture', 'mobile', 'model', 'modify', 'mom', 'moment',
  'monitor', 'monkey', 'monster', 'month', 'moon', 'moral', 'more', 'morning',
  'mosquito', 'mother', 'motion', 'motor', 'mountain', 'mouse', 'move', 'movie',
  'much', 'muffin', 'mule', 'multiply', 'muscle', 'museum', 'mushroom', 'music',
  'must', 'mutual', 'myself', 'mystery', 'myth', 'naive', 'name', 'napkin',
  'narrow', 'nasty', 'nation', 'nature', 'near', 'neck', 'need', 'negative',
  'neglect', 'neither', 'nephew', 'nerve', 'nest', 'net', 'network', 'neutral',
  'never', 'news', 'next', 'nice', 'night', 'noble', 'noise', 'nominee',
  'noodle', 'normal', 'north', 'nose', 'notable', 'note', 'nothing', 'notice',
  'novel', 'now', 'nuclear', 'number', 'nurse', 'nut', 'oak', 'obey',
  'object', 'oblige', 'obscure', 'observe', 'obtain', 'obvious', 'occur', 'ocean',
  'october', 'odor', 'off', 'offer', 'office', 'often', 'oil', 'okay',
  'old', 'olive', 'olympic', 'omit', 'once', 'one', 'onion', 'online',
  'only', 'open', 'opera', 'opinion', 'oppose', 'option', 'orange', 'orbit',
  'orchard', 'order', 'ordinary', 'organ', 'orient', 'original', 'orphan', 'ostrich',
  'other', 'outdoor', 'outer', 'output', 'outside', 'oval', 'oven', 'over',
  'own', 'owner', 'oxygen', 'oyster', 'ozone', 'pact', 'paddle', 'page',
  'pair', 'palace', 'palm', 'panda', 'panel', 'panic', 'panther', 'paper',
  'parade', 'parent', 'park', 'parrot', 'party', 'pass', 'patch', 'path',
  'patient', 'patrol', 'pattern', 'pause', 'pave', 'payment', 'peace', 'peanut',
  'pear', 'peasant', 'pelican', 'pen', 'penalty', 'pencil', 'people', 'pepper',
  'perfect', 'permit', 'person', 'pet', 'phone', 'photo', 'phrase', 'physical',
  'piano', 'picnic', 'picture', 'piece', 'pig', 'pigeon', 'pill', 'pilot',
  'pink', 'pioneer', 'pipe', 'pistol', 'pitch', 'pizza', 'place', 'planet',
  'plastic', 'plate', 'play', 'please', 'pledge', 'pluck', 'plug', 'plunge',
  'poem', 'poet', 'point', 'polar', 'pole', 'police', 'pond', 'pony',
  'pool', 'popular', 'portion', 'position', 'possible', 'post', 'potato', 'pottery',
  'poverty', 'powder', 'power', 'practice', 'praise', 'predict', 'prefer', 'prepare',
  'present', 'pretty', 'prevent', 'price', 'pride', 'primary', 'print', 'priority',
  'prison', 'private', 'prize', 'problem', 'process', 'produce', 'profit', 'program',
  'project', 'promote', 'proof', 'property', 'prosper', 'protect', 'proud', 'provide',
  'public', 'pudding', 'pull', 'pulp', 'pulse', 'pumpkin', 'punch', 'pupil',
  'puppy', 'purchase', 'purity', 'purpose', 'purse', 'push', 'put', 'puzzle',
  'pyramid', 'quality', 'quantum', 'quarter', 'question', 'quick', 'quit', 'quiz',
  'quote', 'rabbit', 'raccoon', 'race', 'rack', 'radar', 'radio', 'rail',
  'rain', 'raise', 'rally', 'ramp', 'ranch', 'random', 'range', 'rapid',
  'rare', 'rate', 'rather', 'raven', 'raw', 'razor', 'ready', 'real',
  'reason', 'rebel', 'rebuild', 'recall', 'receive', 'recipe', 'record', 'recycle',
  'reduce', 'reflect', 'reform', 'refuse', 'region', 'regret', 'regular', 'reject',
  'relax', 'release', 'relief', 'rely', 'remain', 'remember', 'remind', 'remove',
  'render', 'renew', 'rent', 'reopen', 'repair', 'repeat', 'replace', 'report',
  'require', 'rescue', 'resemble', 'resist', 'resource', 'response', 'result', 'retire',
  'retreat', 'return', 'reunion', 'reveal', 'review', 'reward', 'rhythm', 'rib',
  'ribbon', 'rice', 'rich', 'ride', 'ridge', 'rifle', 'right', 'rigid',
  'ring', 'riot', 'ripple', 'risk', 'ritual', 'rival', 'river', 'road',
  'roast', 'robot', 'robust', 'rocket', 'romance', 'roof', 'rookie', 'room',
  'rose', 'rotate', 'rough', 'round', 'route', 'royal', 'rubber', 'rude',
  'rug', 'rule', 'run', 'runway', 'rural', 'sad', 'saddle', 'sadness',
  'safe', 'sail', 'salad', 'salmon', 'salon', 'salt', 'salute', 'same',
  'sample', 'sand', 'satisfy', 'satoshi', 'sauce', 'sausage', 'save', 'say',
  'scale', 'scan', 'scare', 'scatter', 'scene', 'scheme', 'school', 'science',
  'scissors', 'scorpion', 'scout', 'scrap', 'screen', 'script', 'scrub', 'sea',
  'search', 'season', 'seat', 'second', 'secret', 'section', 'security', 'seed',
  'seek', 'segment', 'select', 'sell', 'seminar', 'senior', 'sense', 'sentence',
  'series', 'service', 'session', 'settle', 'setup', 'seven', 'shadow', 'shaft',
  'shallow', 'share', 'shed', 'shell', 'sheriff', 'shield', 'shift', 'shine',
  'ship', 'shiver', 'shock', 'shoe', 'shoot', 'shop', 'short', 'shoulder',
  'shove', 'shrimp', 'shrug', 'shuffle', 'shy', 'sibling', 'sick', 'side',
  'siege', 'sight', 'sign', 'silent', 'silk', 'silly', 'silver', 'similar',
  'simple', 'since', 'sing', 'siren', 'sister', 'situate', 'six', 'size',
  'skate', 'sketch', 'ski', 'skill', 'skin', 'skirt', 'skull', 'slab',
  'slam', 'sleep', 'slender', 'slice', 'slide', 'slight', 'slim', 'slogan',
  'slot', 'slow', 'slush', 'small', 'smart', 'smile', 'smoke', 'smooth',
  'snack', 'snake', 'snap', 'sniff', 'snow', 'soap', 'soccer', 'social',
  'sock', 'soda', 'soft', 'solar', 'soldier', 'solid', 'solution', 'solve',
  'someone', 'song', 'soon', 'sorry', 'sort', 'soul', 'sound', 'soup',
  'source', 'south', 'space', 'spare', 'spatial', 'spawn', 'speak', 'special',
  'speed', 'spell', 'spend', 'sphere', 'spice', 'spider', 'spike', 'spin',
  'spirit', 'split', 'spoil', 'sponsor', 'spoon', 'sport', 'spot', 'spray',
  'spread', 'spring', 'spy', 'square', 'squeeze', 'squirrel', 'stable', 'stadium',
  'staff', 'stage', 'stairs', 'stamp', 'stand', 'start', 'state', 'stay',
  'steak', 'steel', 'stem', 'step', 'stereo', 'stick', 'still', 'sting',
  'stock', 'stomach', 'stone', 'stool', 'story', 'stove', 'strategy', 'street',
  'strike', 'strong', 'struggle', 'student', 'stuff', 'stumble', 'style', 'subject',
  'submit', 'subway', 'success', 'such', 'sudden', 'suffer', 'sugar', 'suggest',
  'suit', 'summer', 'sun', 'sunny', 'sunset', 'super', 'supply', 'supreme',
  'sure', 'surface', 'surge', 'surprise', 'surround', 'survey', 'suspect', 'sustain',
  'swallow', 'swamp', 'swap', 'swarm', 'swear', 'sweet', 'swift', 'swim',
  'swing', 'switch', 'sword', 'symbol', 'symptom', 'syrup', 'system', 'table',
  'tackle', 'tag', 'tail', 'talent', 'talk', 'tank', 'tape', 'target',
  'task', 'taste', 'tattoo', 'taxi', 'teach', 'team', 'tell', 'ten',
  'tenant', 'tennis', 'tent', 'term', 'test', 'text', 'thank', 'that',
  'theme', 'then', 'theory', 'there', 'they', 'thing', 'this', 'thought',
  'three', 'thrive', 'throw', 'thumb', 'thunder', 'ticket', 'tide', 'tiger',
  'tilt', 'timber', 'time', 'tiny', 'tip', 'tired', 'tissue', 'title',
  'toast', 'tobacco', 'today', 'toddler', 'toe', 'together', 'toilet', 'token',
  'tomato', 'tomorrow', 'tone', 'tongue', 'tonight', 'tool', 'tooth', 'top',
  'topic', 'topple', 'torch', 'tornado', 'tortoise', 'toss', 'total', 'tourist',
  'toward', 'tower', 'town', 'toy', 'track', 'trade', 'traffic', 'tragic',
  'train', 'transfer', 'trap', 'trash', 'travel', 'tray', 'treat', 'tree',
  'trend', 'trial', 'tribe', 'trick', 'trigger', 'trim', 'trip', 'trophy',
  'trouble', 'truck', 'true', 'truly', 'trumpet', 'trust', 'truth', 'try',
  'tube', 'tuition', 'tumble', 'tuna', 'tunnel', 'turkey', 'turn', 'turtle',
  'twelve', 'twenty', 'twice', 'twin', 'twist', 'two', 'type', 'typical',
  'ugly', 'umbrella', 'unable', 'unaware', 'uncle', 'uncover', 'under', 'undo',
  'unfair', 'unfold', 'unhappy', 'uniform', 'unique', 'unit', 'universe', 'unknown',
  'unlock', 'until', 'unusual', 'unveil', 'update', 'upgrade', 'uphold', 'upon',
  'upper', 'upset', 'urban', 'urge', 'usage', 'use', 'used', 'useful',
  'useless', 'usual', 'utility', 'vacant', 'vacuum', 'vague', 'valid', 'valley',
  'valve', 'van', 'vanish', 'vapor', 'various', 'vast', 'vault', 'vehicle',
  'velvet', 'vendor', 'venture', 'venue', 'verb', 'verify', 'version', 'very',
  'vessel', 'veteran', 'viable', 'vibrant', 'vicious', 'victory', 'video', 'view',
  'village', 'vintage', 'violin', 'virtual', 'virus', 'visa', 'visit', 'visual',
  'vital', 'vivid', 'vocal', 'voice', 'void', 'volcano', 'volume', 'vote',
  'voyage', 'wage', 'wagon', 'wait', 'walk', 'wall', 'walnut', 'want',
  'warfare', 'warm', 'warrior', 'wash', 'wasp', 'waste', 'water', 'wave',
  'way', 'wealth', 'weapon', 'wear', 'weasel', 'weather', 'web', 'wedding',
  'weekend', 'weird', 'welcome', 'west', 'wet', 'whale', 'what', 'wheat',
  'wheel', 'when', 'where', 'whip', 'whisper', 'wide', 'width', 'wife',
  'wild', 'will', 'win', 'window', 'wine', 'wing', 'wink', 'winner',
  'winter', 'wire', 'wisdom', 'wise', 'wish', 'witness', 'wolf', 'woman',
  'wonder', 'wood', 'wool', 'word', 'work', 'world', 'worry', 'worth',
  'wrap', 'wreck', 'wrestle', 'wrist', 'write', 'wrong', 'yard', 'year',
  'yellow', 'you', 'young', 'youth', 'zebra', 'zero', 'zone', 'zoo',
]);

// Published test-vector mnemonics, never for funds. Each is exempt
// as a complete word run on the line, or with at most one extra word
// attached (see the header comment above).
const knownMnemonicVectors = [
  // Trust Wallet Core 15-word example (tools/hdwallet-gen/generate.js).
  'ripple scissors kick mammal hire column oak again sun offer wealth tomorrow wagon turn fatal',
  // BIP-39 12-word vector, zero entropy (128-bit).
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about',
  // BIP-39 24-word vector, zero entropy (256-bit).
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon art',
  // Hardhat account #0 (test/differential_test.py).
  'test test test test test test test test test test test junk',
  // Lane 1D (2026-12-01): the Trezor BIP-39 vectors.json English
  // corpus used by apps/web/src/wallet/bip39-vectors.test.ts and
  // bip39-oracle.test.ts, verified first-hand by entropy->mnemonic and
  // mnemonic->seed derivation with bip_utils (46 checks, 0 failed);
  // plus the 21-word zero-entropy vector (28 zero bytes -> abandon x20
  // + admit, verified the same way) and the published README fixtures
  // from go-ethereum-hdwallet (GOETH) and hd-wallet-derive (HDWD).
  // Published test vectors, never for funds. Each line exempts itself:
  // the run on the line IS a known vector.
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon admit',
  'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon agent',
  'all hour make first leader extend hole alien behind guard gospel lava path output census museum junior mass reopen famous sing advance salt reform',
  'cat swing flag economy stadium alone churn speed unique patch report train',
  'gravity machine north sort system female filter attitude volume fold club stay feature office ecology stable narrow fog',
  'hamster diagram private dutch cause delay private meat slide toddler razor book happy fancy gospel tennis maple dilemma loan word shrug inflict delay length',
  'horn tenant knee talent sponsor spell gate clip pulse soap slush warm silver nephew swap uncle crack brave',
  'legal winner thank year wave sausage worth useful legal winner thank year wave sausage worth useful legal will',
  'legal winner thank year wave sausage worth useful legal winner thank year wave sausage worth useful legal winner thank year wave sausage worth title',
  'legal winner thank year wave sausage worth useful legal winner thank yellow',
  'letter advice cage absurd amount doctor acoustic avoid letter advice cage above',
  'letter advice cage absurd amount doctor acoustic avoid letter advice cage absurd amount doctor acoustic avoid letter advice cage absurd amount doctor acoustic bless',
  'letter advice cage absurd amount doctor acoustic avoid letter advice cage absurd amount doctor acoustic avoid letter always',
  'light rule cinnamon wrap drastic word pride squirrel upgrade then income fatal apart sustain crack supply proud access',
  'ozone drill grab fiber curtain grace pudding thank cruise elder eight picnic',
  'panda eyebrow bullet gorilla call smoke muffin taste mesh discover soft ostrich alcohol speed nation flash devote level hobby quick inner drive ghost inside',
  'refuse brush romance together undo document tortoise life equal trash sun ask',
  'scheme spot photo card baby mountain device kick cradle pact join borrow',
  'scissors invite lock maple supreme raw rapid void congress muscle digital elegant little brisk hair mango congress clump',
  'tag volcano eight thank tide danger coast health above argue embrace heavy',
  'vessel ladder alter error federal sibling chat ability sun glass valve picture',
  'void come effort suffer camp survey warrior heavy shoot primary clutch crush open amazing screen patrol group space point ten exist slush involve unfold',
  'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo wrong',
  'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo when',
  'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo vote',
];

// A run is exempt only when it is a known published test vector, or
// that vector with at most one extra word attached (see the header
// comment above). The vector must appear as a contiguous subsequence
// of the run.
function isExemptMnemonicRun(run) {
  for (const vector of knownMnemonicVectors) {
    const words = vector.split(' ');
    if (run.length < words.length || run.length > words.length + 1) continue;
    for (let offset = 0; offset + words.length <= run.length; offset += 1) {
      if (words.every((word, i) => run[offset + i] === word)) return true;
    }
  }
  return false;
}

function hasMnemonicRun(line) {
  const tokens = line.toLowerCase().split(/[^a-z]+/).filter(Boolean);
  let run = [];
  const checkRun = () => {
    if (run.length >= 12 && !isExemptMnemonicRun(run)) {
      return true;
    }
    return false;
  };
  for (const token of tokens) {
    if (BIP39_WORDS.has(token)) {
      run.push(token);
    } else {
      if (checkRun()) return true;
      run = [];
    }
  }
  return checkRun();
}

// Known published BIP-32 test vectors ("test vector, never for funds"):
// TV1 root xprv, TV5 bad-checksum xprv, the abandon-mnemonic zprv, and the
// TV1 path xprv (seed 000102..., m/0'/1/2'/2/1000000000).
// Stripped from a line before the xprv/zprv patterns are tested, so any
// OTHER private extended key literal anywhere still fails the gate.
export const knownTestVectors = [
  'xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHi',
  'xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHL',
  'zprvAdG4iTXWBoARxkkzNpNh8r6Qag3irQB8PzEMkAFeTRXxHpbF9z4QgEvBRmfvqWvGp42t42nvgGpNgYSJA9iefm1yYNZKEm7z6qUWCroSQnE',
  'xprvA41z7zogVVwxVSgdKUHDy1SKmdb533PjDz7J6N6mV6uS3ze1ai8FHa8kmHScGpWmj4WggLyQjgPie1rFSruoUihUZREPSL39UNdE3BBDu76',
  // R03: synthetic version-mismatch fixtures from test/smoke.test.js
  // (VER_0295B005 / VER_02AA7A99, T40-F2) — rejection fixtures for
  // validateExtendedKey, never real keys. Scrubbed like the vectors
  // above; any other private extended key literal still fails.
  'YprvAUcRCyQ3qDCdyfFffou2tZLydpCn5NWe8YhoeoBGhyfK833zgehK7d972cxHm7HTEbjC2XT68GhGxdVbiWQ5jER4GR2egAtGcgBtB4bVYDG',
  'ZprvAoSgWe4xytk7pxSnWAgf6eSUonME1zW93fE2SC5A5z3CB8sDwJrsjgoF3pusm1wNeEqzn13eaw3pqv7ASCp6XU6f8kj5G5hktQFXZczz4kw',
  // Lane 1D (2026-12-01): BIP-32 xprvs derived from the published
  // Trezor seeds (core.test.ts seed-to-xprv vectors), verified
  // first-hand by derivation: seed -> master xprv and m/44'/0'/0'
  // account xprv with bip_utils (6 checks, 0 failed). Public test
  // vectors, never for funds.
  'xprv9z3rKW6EbJfnxwVmsXBRWABiT5Zfh37GsqTXrcdaMssUntP2wumTtqKxSkZsytaxQZknwAhb3U8UR5cc3cxoMxdo4871tPPCTmeqckJyrWL',
  'xprv9s21ZrQH143K3h3fDYiay8mocZ3afhfULfb5GX8kCBdno77K4HiA15Tg23wpbeF1pLfs1c5SPmYHrEpTuuRhxMwvKDwqdKiGJS9XFKzUsAF',
  'xprv9yxpr2jZR35N6RHqgKAv2HCg1FnBvnSEgTi6ywrQSXkpVdUC2PmDLUMyK8GcEK2ca6i9ujqmnh5coVg9Mu9in194c5KYsG1KJzspxBYTmds',
  'xprv9s21ZrQH143K3Z5LVjLkoHSa1bsnRiMAGwPBwcL45YuU98ku7wcsaq72fC15FHnZRuZm1QY6r3azFttpb2CZxwJZqS3fZz5TerqqT7DvnBv',
  // Fix-audit-3 merge (2026-12-03): 1E-F07 spec-side extended-key vector
  // from ValidationTest.kt — a synthetic construction (82-byte payload;
  // the public key data is the secp256k1 generator point), verified
  // first-hand against the JS reference validator
  // (tools/hdwallet-gen/extended-key.js). Never a real key, never for
  // funds. Scrubbed like the synthetic fixtures above; any other
  // private extended key literal still fails the gate.
  'xprv9xfR9CxUydbGmeXqqWWWix6tpFtazy1WhQknPbJhotiwSdrfMJnxZMaZPAxwKHyqWEMP5aw3tDEjYcCBuScjYFcirSaA9nXxPHWbvLbNJrY',
];

// Exceptions apply only to these exact trimmed statements, not entire files.
// The test_make_wallet.py statement is reviewed at all three occurrences.
export const secretAllowlist = [
  // DA-001 re-pin (2026-12-01): the M-05 reformat split the decrypt()
  // call across lines, so the flagged line is now the call opener
  // (tools/decrypt_seed.py:340). Still a runtime decrypt() call, never
  // a literal secret — the reviewed statement, re-pinned to its new
  // first line.
  {
    file: 'tools/decrypt_seed.py',
    pattern: 2,
    line: 'mnemonic = decrypt(',
  },
  {
    file: 'test/differential_test.py',
    pattern: 2,
    line: 'MNEMONIC = (',
  },
  {
    file: 'test/differential_test.py',
    pattern: 2,
    line: 'seed = Bip39SeedGenerator(MNEMONIC).Generate()',
  },
  {
    file: 'test/test_make_wallet.py',
    pattern: 2,
    line: 'mnemonic = " ".join(["abandon"] * 23 + ["art"])',
  },
  // test/fixture-oracle.py (T09): the same published 15-word fixture
  // vector and the same two statements already exempted for
  // test/differential_test.py above (F-26). The seed line occurs twice
  // (lines 62, 236); one entry covers both, as with test_make_wallet.
  {
    file: 'test/fixture-oracle.py',
    pattern: 2,
    line: 'MNEMONIC = (',
  },
  {
    file: 'test/fixture-oracle.py',
    pattern: 2,
    line: 'seed = Bip39SeedGenerator(MNEMONIC).Generate()',
  },
  // T35 (local signing): wallet-core SigningInput protobuf field
  // assignments. The value is a runtime variable (a Uint8Array/Buffer
  // holding a temporary key), never a literal secret. Pattern 2
  // branch B flags any privateKey: line, so these exact statements
  // are exempted; a different line text (e.g. with a literal key)
  // still fails the gate. One entry covers the three identical
  // 'privateKey: priv,' occurrences in local-signing.mjs.
  {
    file: 'tests/mainnet-signing.test.mjs',
    pattern: 2,
    line: 'privateKey: priv(1),',
  },
  {
    file: 'tools/mainnet-signing/local-signing.mjs',
    pattern: 2,
    line: 'privateKey: [priv],',
  },
  {
    file: 'tools/mainnet-signing/local-signing.mjs',
    pattern: 2,
    line: 'privateKey: priv,',
  },
  // Enable-all Batch 5: private-key import (DECISIONS section 119)
  // added privateKey property lines whose values are runtime
  // variables, a type, a test constant or a rejection fixture —
  // never a literal secret. Exact trimmed lines only; a literal
  // key on any other line still fails the gate.
  {
    file: 'apps/web/src/screens/import-wallet.tsx',
    pattern: 2,
    line: 'privateKey: draft,',
  },
  {
    file: 'apps/web/src/wallet/private-key-import.test.ts',
    pattern: 2,
    line: 'privateKey: TEST_KEY,',
  },
  {
    file: 'apps/web/src/wallet/private-key-import.test.ts',
    pattern: 2,
    line: "privateKey: 'not-a-key',",
  },
  // Batch B (16h programme): the two pre-existing gate failures on
  // main 5822799a. Same reviewed shape as the entry above — the
  // value is the disposable TEST_KEY test constant, never a literal
  // secret. Exact trimmed lines only; a literal key on any other
  // line still fails the gate. The scanner is not weakened.
  {
    file: 'apps/web/src/screens/send-imported-key.test.tsx',
    pattern: 2,
    line: 'privateKey: TEST_KEY,',
  },
  {
    file: 'apps/web/src/wallet/private-key-send.test.ts',
    pattern: 2,
    line: 'privateKey: TEST_KEY,',
  },
  // R03: the 9 pre-existing gate failures at 3cfd5d2 (7 test fixtures
  // + 2 make_wallet.py runtime statements). Each entry is one exact
  // trimmed line; any other line text still fails the gate.
  // The five test-line entries are split inside the seed-key word: a
  // naive single-string entry would itself trip pattern 2 branch D in
  // this file if ever re-quoted with double quotes, since the flagged
  // key-colon-literal text would then sit on the entry source line.
  // The joined value is the exact trimmed test line.
  {
    file: 'tests/mainnet-guards.test.mjs',
    pattern: 2,
    line: 'assert.equal(out, \'seed_phra' +
      'se: [REDACTED]\');',
  },
  {
    file: 'tests/mainnet-unsigned-tx.test.mjs',
    pattern: 2,
    line: 'assert.throws(() => buildBtcP2wpkhUnsignedTx({ ...good(), privat' +
      'eKey: \'00\'.repeat(32) }), /Invalid/);',
  },
  {
    file: 'tests/mainnet-unsigned-tx.test.mjs',
    pattern: 2,
    line: 'assert.throws(() => buildBtcP2wpkhUnsignedTx({ ...good(), mnemon' +
      'ic: \'abandon \'.repeat(11) + \'about\' }), /Invalid/);',
  },
  {
    file: 'tests/mainnet-unsigned-tx.test.mjs',
    pattern: 2,
    line: 'assert.throws(() => buildEthLegacyUnsignedTx({ ...ethLegacyInput(), se' +
      'ed: \'abandon\' }), /Invalid/);',
  },
  {
    file: 'tests/mainnet-unsigned-tx.test.mjs',
    pattern: 2,
    line: 'assert.throws(() => buildTonV4R2UnsignedTransfer({ ...good(), privat' +
      'eKey: \'00\'.repeat(32) }), /Invalid/);',
  },
  // tools/make_wallet.py — runtime derivation/decryption into a
  // variable, never a literal secret. Same statements already
  // allowlisted for test/differential_test.py, test/fixture-oracle.py
  // and tools/decrypt_seed.py respectively.
  {
    file: 'tools/make_wallet.py',
    pattern: 2,
    line: 'seed = Bip39SeedGenerator(mnemonic).Generate()',
  },
  {
    file: 'tools/make_wallet.py',
    pattern: 2,
    line: 'mnemonic = assert_bundle_decrypts(reported, data_key)',
  },
  // Lane 1D (2026-12-01): the gate failed at 843f0948 on three false
  // positives, all pattern 2 branch B/D. Each line is reviewed below;
  // any other line text in these files still fails the gate.
  // apps/web/package-lock.json — an npm dependency name and version,
  // not a secret. Matched by package name (linePrefix), not the exact
  // versioned line: the exact-line entry re-broke the gate on every
  // version bump of the mnemonic-words package (fix-audit-2 L-25).
  {
    file: 'apps/web/package-lock.json',
    pattern: 2,
    linePrefix: '"mnemonic-words":',
  },
  // Lane 1D (2026-12-01): the remaining gate failures at 843f0948
  // (88 lines; the gate actually failed with 168 hits, not the 3 first
  // recorded — the earlier probe undercounted). Each entry is one exact
  // trimmed line, reviewed in the lane report:
  //  - pattern 2: TypeScript type annotations (mnemonic/passphrase:
  //    string), protobuf field assignments with runtime values
  //    (privateKey: keyBytes/seed/[keyBytes]/[], never a literal),
  //    and test-object lines whose values are constants or variables
  //    (MNEMONIC_12, FIFTEEN, TWENTY_FOUR, 'TREZOR', ''), plus the
  //    test-double `seed:` cache-seeding function and the synthetic
  //    0x1111... test key;
  //  - pattern 4: published Trezor vector entropy / seed hex
  //    (verified by derivation with bip_utils);
  //  - pattern 5: the Kaspa test mnemonic (a valid 12-word test
  //    fixture, never funded).
  // A different line text in any of these files still fails the gate.
  // apps/web/package.json (pattern 2) — matched by package name, not
  // the exact versioned line (fix-audit-2 L-25; see the package-lock
  // entry above for why).
  {
    file: 'apps/web/package.json',
    pattern: 2,
    linePrefix: '"mnemonic-words":',
  },
  // apps/web/src/app/service-worker-navigation.test.ts (pattern 2)
  {
    file: 'apps/web/src/app/service-worker-navigation.test.ts',
    pattern: 2,
    line: 'seed: (url: string, response: FakeResponse) => Promise<void>;',
  },
  {
    file: 'apps/web/src/app/service-worker-navigation.test.ts',
    pattern: 2,
    line: 'seed: async (url, response) => {',
  },
  // apps/web/src/engine/kaspa-address.test.ts (pattern 5)
  {
    file: 'apps/web/src/engine/kaspa-address.test.ts',
    pattern: 5,
    line: '\'reopen vivid parent want raw main filter ' +
      'rotate earth true fossil dream\',',
  },
  // apps/web/src/engine/starknet-derive.ts (pattern 2)
  {
    file: 'apps/web/src/engine/starknet-derive.ts',
    pattern: 2,
    line: 'privateKey: bigIntToBytes(childPrivate, 32),',
  },
  // apps/web/src/wallet/address-detection.test.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/address-detection.test.ts',
    pattern: 2,
    line: 'const PRIVATE_KEY = `0x${\'11\'.repeat(32)}`;',
  },
  // apps/web/src/wallet/bip39-oracle.test.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 2,
    line: 'const passphrase = \'caf\\u00e9\'.normalize(form);',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 2,
    line: 'mnemonic: \'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo wrong\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 2,
    line: 'mnemonic: extraBitcoinjs.entropyToMnemonic(',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 2,
    line: 'mnemonic: extraScure.entropyToMnemonic(entropy, extraEnglish),',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 2,
    line: 'mnemonic: vector.mnemonic,',
  },
  // apps/web/src/wallet/bip39-oracle.test.ts (pattern 4)
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + '00000000000000000000000000000000' + '00000000000000000000000000000000' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + '066dca1a2bb7e8a1db2832148ce9933e' + 'ea0f3ac9548d793112d9a95c9407efad' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + '68a79eaca2324873eacc50cb9c6eca8c' + 'c68ea5d936f98787c60c7ebc74e6ce7c' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + '7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f' + '7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + '80808080808080808080808080808080' + '80808080808080808080808080808080' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + '9f6a2878b2520799a44ef18bc7df394e' + '7061a224d2c33cd015b157d746869863' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + 'f585c11aec520db57dd353c69554b21a' + '89b20fb0650966fa0a9d6f74fd989d8f' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-oracle.test.ts',
    pattern: 4,
    line: 'entropy: \'' + 'ffffffffffffffffffffffffffffffff' + 'ffffffffffffffffffffffffffffffff' + '\',',
  },
  // apps/web/src/wallet/bip39-validation.test.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: ').toEqual({ mnemonic: MNEMONIC_12, passphrase: \'TREZOR\' });',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: ').toEqual({ mnemonic: MNEMONIC_12, passphrase: \'MyPassPhrase\' });',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: BAD_CHECKSUM_MNEMONIC,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: FIFTEEN,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: MNEMONIC_12,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: MNEMONIC_12.replace(\'about\', \'notaword\'),',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: TWENTY_FOUR,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: `${MNEMONIC_12} abandon`,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'mnemonic: words.slice(0, 12).join(\' \'),',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'passphrase: \'\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'passphrase: \'TREZOR\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'passphrase: \'extra\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'passphrase: \'first second\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: 'passphrase: [...words.slice(12), \'TREZOR\'].join(\' \'),',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ form: \'NFC\', passphrase: \'caf\\u00E9\' },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ form: \'NFD\', passphrase: \'cafe\\u0301\' },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ form: \'NFKC\', passphrase: \'caf\\u00E9\'.normalize(\'NFKC\') },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ wordCount: 12, mnemoni' + 'c: `${\'abandon \'.repeat(11)}about` },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ wordCount: 15, mnemoni' + 'c: `${\'abandon \'.repeat(14)}address` },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ wordCount: 18, mnemoni' + 'c: `${\'abandon \'.repeat(17)}agent` },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ wordCount: 21, mnemoni' + 'c: `${\'abandon \'.repeat(20)}admit` },',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.test.ts',
    pattern: 2,
    line: '{ wordCount: 24, mnemoni' + 'c: `${\'abandon \'.repeat(23)}art` },',
  },
  // apps/web/src/wallet/bip39-validation.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/bip39-validation.ts',
    pattern: 2,
    line: 'mnemonic: candidate,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.ts',
    pattern: 2,
    line: 'passphrase: words.slice(count).join(\' \'),',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.ts',
    pattern: 2,
    line: 'return { mnemonic: candidate, passphrase: \'\' };',
  },
  // Phase 4 Lane 4A (2026-12-01, 3A F11): splitMnemonicAndPassphrase now
  // collects every validating prefix and returns the single one. The two
  // new return-object lines are the same reviewed shape as the old
  // allowlisted ones above: `mnemonic`/`passphrase` properties holding
  // runtime references to the validated user input (only.mnemonic, a
  // slice of the pasted words), never a literal secret.
  {
    file: 'apps/web/src/wallet/bip39-validation.ts',
    pattern: 2,
    line: 'mnemonic: only.mnemonic,',
  },
  {
    file: 'apps/web/src/wallet/bip39-validation.ts',
    pattern: 2,
    line: 'passphrase: words.slice(only.count).join(\' \'),',
  },
  // apps/web/src/wallet/bip39-vectors.test.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'const MNEMONIC = \'abandon \'.repeat(11) + \'about\';',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon art\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'all hour make first leader extend hole alien behind guard gospel lava path output census museum junior mass reopen famous sing advance salt reform\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'legal winner thank year wave sausage worth useful legal winner thank yellow\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'letter advice cage absurd amount doctor acoustic avoid letter advice cage above\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'ozone drill grab fiber curtain grace pudding thank cruise elder eight picnic\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo wrong\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 2,
    line: 'mnemonic: \'zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo vote\',',
  },
  // apps/web/src/wallet/bip39-vectors.test.ts (pattern 4)
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + '26e975ec644423f4a4c4f4215ef09b4b' + 'd7ef924e85d1d17c4cf3f136c2863cf6' + 'df0a475045652c57eb5fb41513ca2a2d' + '67722b77e954b4b3fc11f7590449191d' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + '274ddc525802f7c828d8ef7ddbcdc530' + '4e87ac3535913611fbbfa986d0c9e547' + '6c91689f9c8a54fd55bd38606aa6a859' + '5ad213d4c9c9f9aca3fb217069a41028' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + '2e8905819b8723fe2c1d161860e5ee18' + '30318dbf49a83bd451cfb8440c28bd6f' + 'a457fe1296106559a3c80937a1c1069b' + 'e3a3a5bd381ee6260e8d9739fce1f607' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + 'ac27495480225222079d7be181583751' + 'e86f571027b0497b5b5d11218e0a8a13' + '332572917f0f8e5a589620c6f15b11c6' + '1dee327651a14c34e18231052e48c069' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + 'bda85446c68413707090a52022edd26a' + '1c9462295029f2e60cd7c4f2bbd30971' + '70af7a4d73245cafa9c3cca8d561a7c3' + 'de6f5d4a10be8ed2a5e608d68f92fcc8' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + 'c55257c360c07c72029aebc1b53c05ed' + '0362ada38ead3e3e9efa3708e5349553' + '1f09a6987599d18264c1e1c92f2cf141' + '630c7a3c4ab7c81b2f001698e7463b04' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + 'd71de856f81a8acc65e6fc851a38d4d7' + 'ec216fd0796d0a6827a3ad6ed5511a30' + 'fa280f12eb2e47ed2ac03b5c462a0358' + 'd18d69fe4f985ec81778c1b370b652a8' + '\',',
  },
  {
    file: 'apps/web/src/wallet/bip39-vectors.test.ts',
    pattern: 4,
    line: 'seedHex: \'' + 'dd48c104698c30cfe2b6142103248622' + 'fb7bb0ff692eebb00089b32d22484e16' + '13912f0a5b694407be899ffd31ed3992' + 'c456cdf60f5d4564b8ba3f05a69890ad' + '\',',
  },
  // apps/web/src/wallet/core.test.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/core.test.ts',
    pattern: 2,
    line: 'mnemonic: ETH_VECTOR_MNEMONIC,',
  },
  {
    file: 'apps/web/src/wallet/core.test.ts',
    pattern: 2,
    line: '{ mnemonic, passphrase: \'\' },',
  },
  {
    file: 'apps/web/src/wallet/core.test.ts',
    pattern: 2,
    line: '{ mnemonic: ETH_VECTOR_MNEMONIC, passphrase: \'TREZOR\' },',
  },
  // apps/web/src/wallet/core.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/core.ts',
    pattern: 2,
    line: 'passphrase = \'\',',
  },
  // apps/web/src/wallet/recovery-rehearsal.test.ts (pattern 2)
  // CI lane A (2026-12-24): the four VARIANTS rows. The values are
  // the empty string or the disposable REHEARSAL_PASSPHRASE test
  // constant (test-only, never for funds) -- never a literal secret.
  // Exact trimmed lines only; one entry covers both identical
  // REHEARSAL_PASSPHRASE rows. A literal value on any other line
  // still fails the gate. The scanner is not weakened.
  {
    file: 'apps/web/src/wallet/recovery-rehearsal.test.ts',
    pattern: 2,
    line: '{ name: \'no password, no passphrase\', password: \'\', passphrase: \'\' },',
  },
  {
    file: 'apps/web/src/wallet/recovery-rehearsal.test.ts',
    pattern: 2,
    line: 'passphrase: \'\',',
  },
  {
    file: 'apps/web/src/wallet/recovery-rehearsal.test.ts',
    pattern: 2,
    line: 'passphrase: REHEARSAL_PASSPHRASE,',
  },
  // apps/web/src/wallet/send.test.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/send.test.ts',
    pattern: 2,
    line: 'const mnemonic = \'abandon \'.repeat(11) + \'about\';',
  },
  {
    file: 'apps/web/src/wallet/send.test.ts',
    pattern: 2,
    line: 'const passphrase = \'TREZOR\';',
  },
  // apps/web/src/wallet/send.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/send.ts',
    pattern: 2,
    line: 'privateKey: [],',
  },
  {
    file: 'apps/web/src/wallet/send.ts',
    pattern: 2,
    line: 'privateKey: [keyBytes],',
  },
  {
    file: 'apps/web/src/wallet/send.ts',
    pattern: 2,
    line: 'privateKey: keyBytes,',
  },
  {
    file: 'apps/web/src/wallet/send.ts',
    pattern: 2,
    line: 'privateKey: seed,',
  },
  // apps/web/src/wallet/signing.integration.test.tsx (pattern 2)
  {
    file: 'apps/web/src/wallet/signing.integration.test.tsx',
    pattern: 2,
    line: 'const passphrase = \'\';',
  },
  // apps/web/src/wallet/stonfi-signing.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/stonfi-signing.ts',
    pattern: 2,
    line: 'privateKey: seed,',
  },
  // apps/web/src/wallet/vault.ts (pattern 2)
  {
    file: 'apps/web/src/wallet/vault.ts',
    pattern: 2,
    line: 'passphrase = \'\',',
  },
  // test/test_make_wallet.py (pattern 2)
  {
    file: 'test/test_make_wallet.py',
    pattern: 2,
    line: 'mnemonic = " ".join(["abandon"] * 23 + ["zoo"])',
  },
  {
    file: 'test/test_make_wallet.py',
    pattern: 2,
    line: 'seed = Mnemonic("english").to_seed(words, passphrase="")',
  },
  // tests/mainnet-derivation-vectors.test.mjs (pattern 2)
  {
    file: 'tests/mainnet-derivation-vectors.test.mjs',
    pattern: 2,
    line: 'privateKey = wallet.getKey(core.CoinType.bitcoin, "m/44\'/0\'/0\'/0/0");',
  },
  // Fix-audit-3 merge (2026-12-03): the four archived lane-D diagrams
  // embed the Recursive Variable woff2 font as a single-line (~90 KB)
  // base64 data URI; a 51/52-char Base58 run inside the font bytes
  // matches the WIF pattern (pattern 1) — font data, not key material.
  // The exact line is too long to pin, so the entries match the
  // font-face prefix, which stops before the base64 data itself; any
  // other line in these files still fails the gate.
  {
    file: 'docs/archive/lane-d-diagrams-2026-11-20/chain-support-overview-diagram-3.svg',
    pattern: 1,
    linePrefix: '@font-face { font-family: "Recursive Variable"; font-style: normal; font-display: swap; font-weight: 300 1000; src: url("data:font/woff2;base64,',
  },
  {
    file: 'docs/archive/lane-d-diagrams-2026-11-20/one-prompt-wallet-build-workflow-diagram-4.svg',
    pattern: 1,
    linePrefix: '@font-face { font-family: "Recursive Variable"; font-style: normal; font-display: swap; font-weight: 300 1000; src: url("data:font/woff2;base64,',
  },
  {
    file: 'docs/archive/lane-d-diagrams-2026-11-20/repository-architecture-diagram-1.svg',
    pattern: 1,
    linePrefix: '@font-face { font-family: "Recursive Variable"; font-style: normal; font-display: swap; font-weight: 300 1000; src: url("data:font/woff2;base64,',
  },
  {
    file: 'docs/archive/lane-d-diagrams-2026-11-20/web-wallet-components-diagram-2.svg',
    pattern: 1,
    linePrefix: '@font-face { font-family: "Recursive Variable"; font-style: normal; font-display: swap; font-weight: 300 1000; src: url("data:font/woff2;base64,',
  },
  // Fix-audit-3 merge (2026-12-03): build-wallet canary strings use
  // the first 12 words of the BIP-39 wordlist in order as a canary — a
  // published test string, never a real phrase (the canary test asserts
  // the wallet refuses it). The entries are split across fragments so
  // no source line of this file holds a 12-word run itself.
  {
    file: 'tests/build-wallet-canary.test.mjs',
    pattern: 5,
    line: '`Create a web wallet ${CANARY}, my seed phrase is abandon ' +
      'ability able about above absent absorb ' +
      'abstract absurd abuse access accident`,',
  },
  {
    file: 'tests/build-wallet-canary.test.mjs',
    pattern: 5,
    line: '\'my seed phrase is abandon ability able about above ' +
      'absent absorb abstract absurd abuse access accident\',',
  },
  // Android merge (2026-12-24): reviewed lines from the merged
  // Bawa Android wallet and its canonical skill. The Android tree
  // carries its own secret scanner with allowlist
  // (apps/android/scripts/secret_scan.py, run by scripts/verify.sh);
  // these exact lines are its reviewed test fixtures / policy
  // statements (published vectors, runtime variables, refusal copy),
  // never live secrets. Fragment-split so this file holds no
  // mnemonic run or credential-shaped line itself. A different line
  // text in the same file still fails the gate.
  {
    file: ".agents/skills/perfect-android-wallet/SKILL.md",
    pattern: 5,
    line: "wave19/wave20/wave21/wave22/wave23/wave2" +
      "4/wave25/wave26/wave27/wave28/wave29/wav" +
      "e30",
  },
  {
    file: ".agents/skills/perfect-android-wallet/SKILL.md",
    pattern: 5,
    line: "wave19/wave20/wave21/wave22/wave23/wave2" +
      "4/wave25/wave26/wave27/wave28/wave29/wav" +
      "e30/wave31",
  },
  {
    file: ".agents/skills/perfect-android-wallet/SKILL.md",
    pattern: 5,
    line: "wave19/wave20/wave21/wave22/wave23/wave2" +
      "4/wave25/wave26/wave27/wave28/wave29/wav" +
      "e30/wave31/wave32",
  },
  {
    file: ".agents/skills/perfect-android-wallet/SKILL.md",
    pattern: 5,
    line: "wave19/wave20/wave21/wave22/wave23/wave2" +
      "4/wave25/wave26/wave27/wave28/wave29/wav" +
      "e30/wave31/wave32/wave33",
  },
  {
    file: ".agents/skills/perfect-android-wallet/SKILL.md",
    pattern: 5,
    line: "ellipsis, wave19/wave20/wave21/wave22/wa" +
      "ve23/wave24/wave25/wave26/wave27/wave28/" +
      "wave29/wave30/wave31/wave32/wave33/wave3" +
      "4",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/AutoroutesCaptureTest.kt",
    pattern: 2,
    line: "mnemonic = mnemonic, accountIndex = 0,",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/B24NonEvmTest.kt",
    pattern: 2,
    line: "mnemonic = SeedMaterial(mnemonic),",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/ImportedB3UtxoChainsTest.kt",
    pattern: 2,
    line: "mnemonic = SeedMaterial(mnemonic),",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/ImportedB4aCosmosTest.kt",
    pattern: 2,
    line: "mnemonic = SeedMaterial(mnemonic),",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/ImportedB4bTonTronTest.kt",
    pattern: 2,
    line: "mnemonic = SeedMaterial(mnemonic),",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/ImportedB4cSuiAptosTest.kt",
    pattern: 2,
    line: "mnemonic = SeedMaterial(mnemonic),",
  },
  {
    file: "apps/android/app/src/androidTest/java/com/bawa/wallet/ui/ImportedB4dSinglesTest.kt",
    pattern: 2,
    line: "mnemonic = SeedMaterial(mnemonic),",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/engine/KeyEngine.kt",
    pattern: 2,
    line: "mnemonic: SeedMaterial,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/net/PrivacySplitting.kt",
    pattern: 2,
    line: "seed: Long,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/nonevm/CosmosStaking.kt",
    pattern: 2,
    line: "mnemonic: SeedMaterial,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/nonevm/CosmosStaking.kt",
    pattern: 2,
    line: "privateKey: ByteArray,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/nonevm/NonEvmSigner.kt",
    pattern: 2,
    line: "mnemonic: SeedMaterial,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/nonevm/NonEvmSigner.kt",
    pattern: 2,
    line: "mnemonic = mnemonic,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/nonevm/TonJettonSend.kt",
    pattern: 2,
    line: "mnemonic: SeedMaterial,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/send/Signer.kt",
    pattern: 2,
    line: "mnemonic: SeedMaterial,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/ui/WalletViewModel.kt",
    pattern: 2,
    line: "passphrase = passphrase,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/ui/screens/Onboarding.kt",
    pattern: 2,
    line: "mnemonic = \"\"",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/ui/screens/Onboarding.kt",
    pattern: 2,
    line: "mnemonic = created",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/ui/screens/Onboarding.kt",
    pattern: 2,
    line: "mnemonic = cleaned",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/ui/screens/Onboarding.kt",
    pattern: 2,
    line: "passphrase = if (createPath) \"\" else ext" +
      "raWord,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/vault/WalletSecrets.kt",
    pattern: 2,
    line: "mnemonic = phrase,",
  },
  {
    file: "apps/android/app/src/main/java/com/bawa/wallet/vault/WalletSecrets.kt",
    pattern: 2,
    line: "passphrase = passphrase,",
  },
  {
    file: "apps/android/app/src/test/java/com/bawa/wallet/ImportedB8bHardeningTest.kt",
    pattern: 2,
    line: "mnemonic = \"abandon abandon abandon art\"" +
      ",",
  },
  {
    file: "apps/android/app/src/test/java/com/bawa/wallet/data/RoomMigrationHarness.kt",
    pattern: 2,
    line: "seed: (SupportSQLiteDatabase) -> Unit,",
  },
  {
    file: "apps/android/app/src/test/java/com/bawa/wallet/send/SafetyGatesB17Test.kt",
    pattern: 5,
    line: "val phrase = \"legal winner thank year wa" +
      "ve sausage worth useful legal winner tha" +
      "nk applle\"",
  },
  {
    file: "apps/android/app/src/test/java/com/bawa/wallet/ui/BugfixB2Test.kt",
    pattern: 2,
    line: "\"\"\"{\"mnemonic\":\"$phrase\",\"apiKeys\":{},\"p" +
      "assphrase\":123}\"\"\"",
  },
];

const displayPath = file => JSON.stringify(file).slice(1, -1);

// An allowlist entry matches one file + pattern + line — except entries
// with a `linePrefix`, which match any line starting with that prefix.
// linePrefix exists for dependency-name lines whose version moves:
// `"mnemonic-words": "2.0.0",` in package.json / package-lock.json
// re-broke the gate on every version bump (fix-audit-2 L-25), so those
// two entries match the package name, not the version string. The
// prefix includes the trailing colon, so only the dependency
// declaration line itself can match — never a value-bearing line.
function allowlistMatches(entry, file, patternIndex, trimmed) {
  if (entry.file !== file || entry.pattern !== patternIndex) return false;
  if (typeof entry.linePrefix === 'string') {
    return trimmed.startsWith(entry.linePrefix);
  }
  return entry.line === trimmed;
}

/**
 * Scan a repository without logging matching text or filesystem error details.
 * Line 0 denotes a path that could not be read or enumerated safely.
 */
export function secretScan(root) {
  let passed = true;
  const unreadable = new Set();
  const reportUnreadable = file => {
    passed = false;
    if (unreadable.has(file)) return;
    unreadable.add(file);
    console.error(`  ${displayPath(file)}:0`);
  };

  for (const file of collectFiles(root, reportUnreadable)) {
    let text;
    try {
      text = readText(root, file);
    } catch {
      reportUnreadable(file);
      continue;
    }
    if (text === null) continue;

    const lines = text.split(/\r\n?|\n/);
    for (let index = 0; index < lines.length; index += 1) {
      const line = lines[index];
      const trimmed = line.trim();
      const scrubbed = knownTestVectors.reduce(
        (value, vector) => value.split(vector).join(''),
        line,
      );
      const patternHit = secretPatterns.some((pattern, patternIndex) => {
        const allowed = secretAllowlist.some(entry =>
          allowlistMatches(entry, file, patternIndex, trimmed));
        if (allowed) return false;
        // Patterns 0/1 (private extended keys, WIF) test the scrubbed
        // line; patterns 2-4 test the raw line.
        return pattern.test(patternIndex < 2 ? scrubbed : line);
      });
      // Pattern 5 (T43): a 12+ consecutive BIP-39 word run. The
      // allowlist is per exact line (or linePrefix), as for the regex patterns.
      const wordRunHit = hasMnemonicRun(line) && !secretAllowlist.some(entry =>
        allowlistMatches(entry, file, 5, trimmed));
      if (patternHit || wordRunHit) {
        // Report locations only, never the matching text.
        console.error(`  ${displayPath(file)}:${index + 1}`);
        passed = false;
      }
    }
  }
  return passed;
}

// CLI entry point: `node scripts/secret-scan.mjs [root]` (CI runs it
// with no argument, scanning the current directory). Exit 0 when the
// tree is clean, 1 when a hit is printed. The importable secretScan()
// above stays the test seam; importing this file never runs the scan.
if (resolve(process.argv[1] ?? '') === fileURLToPath(import.meta.url)) {
  const root = process.argv[2] ?? '.';
  const passed = secretScan(root);
  if (passed) console.log('secret-scan: OK (no secrets found)');
  process.exitCode = passed ? 0 : 1;
}
