// env-file.js — the one shared .env parser for the Bawa tools.
//
// Both readers of a wallet .env file use these rules, so a file one tool
// writes is read back identically by the other:
//   * `KEY=value`, with an optional `export ` prefix (make_wallet.py has
//     always accepted `export`; compare.js used to silently skip it, so
//     an exported xpub read back as "missing" — M-01).
//   * A value may be wrapped in matching single or double quotes; the
//     quotes are stripped, not kept (a kept quote made the Base58 check
//     reject a present key — M-01). Double-quoted values unescape `\"`
//     and `\\`; single-quoted values are literal.
//   * Blank lines and `#` comment lines are skipped. Lines that look
//     like assignments but are indented, or have whitespace before `=`,
//     are refused loudly (the same hazard as F-06/T44-F19 in
//     compare.js: a silently skipped replacement leaves a stale key in
//     force while the operator believes the rotation applied).
//   * Anything else is ignored, exactly as before: compare.js only
//     reads the XPUB_* keys, and unrelated lines are not its business.
//
// tools/make_wallet.py carries the same rules in Python
// (parse_env_text); the two implementations are tested against the same
// fixture cases in test/smoke.test.js and test/test_make_wallet.py.
// The parser returns entries in file order ({key, value, line}); the
// caller applies its own per-key checks (value length, duplicates).
"use strict";

const MAX_LINE_CHARS = 1024;

// Parse .env text into assignment entries. Throws Error on the first
// malformed assignment-looking line, with the line number.
function parseEnvText(text) {
  const entries = [];
  // 1E-F31: split on Python str.splitlines() boundaries — \r\n, \r,
  // \n plus \v \f \x1c-\x1e \x85 \u2028 \u2029 — so this parser and
  // make_wallet.py parse_env_text read the same file identically.
  // The old split (/\r\n|\n/) kept a lone \r inside the line, and the
  // assignment regex then matched nothing: a lone-CR file (classic-Mac
  // line endings) parsed as zero entries here while Python saw every
  // line. \r\n is tried first so a CRLF pair is one break, not two
  // (two breaks would shift every later line number by one).
  // The \x1c-\x1e separators are supplied via String.fromCharCode:
  // a regex literal holding them trips no-control-regex, and an
  // eslint-disable comment is forbidden by the floor guard.
  const lines = String(text).split(
    new RegExp(
      `\\r\\n|[\\n\\r\\v\\f\\x85\\u2028\\u2029${String.fromCharCode(0x1c, 0x1d, 0x1e)}]`
    )
  );
  for (let index = 0; index < lines.length; index += 1) {
    const line = lines[index];
    const lineNo = index + 1;
    if (line.length > MAX_LINE_CHARS) {
      throw new Error(
        `env file line ${lineNo} exceeds ${MAX_LINE_CHARS} characters`
      );
    }
    if (line.trim() === "" || line.trimStart().startsWith("#")) {
      continue;
    }
    const trimmed = line.trimStart();
    if (trimmed !== line && /^(?:export\s+)?[A-Z_]+=/.test(trimmed)) {
      throw new Error(
        `env file line ${lineNo} assignment for ${assignmentName(trimmed)} is indented; assignments must start at column 0`
      );
    }
    if (/^(?:export\s+)?[A-Z_]+[ \t]+=/.test(line)) {
      throw new Error(
        `env file line ${lineNo} assignment for ${assignmentName(line)} has whitespace before '='; use KEY=value`
      );
    }
    const m = line.match(/^(?:export\s+)?([A-Z_]+)=(.*)$/);
    if (!m) {
      continue;
    }
    entries.push({ key: m[1], value: unquoteValue(m[2]), line: lineNo });
  }
  return entries;
}

function assignmentName(line) {
  const m = line.match(/^(?:export\s+)?([A-Z_]+)/);
  return m ? m[1] : "?";
}

// Strip one pair of matching surrounding quotes. An unquoted value is
// trimmed; a quoted value keeps its inner content exactly (including
// leading/trailing spaces inside the quotes).
function unquoteValue(raw) {
  const value = raw.trim();
  if (value.length >= 2) {
    const first = value[0];
    const last = value[value.length - 1];
    if ((first === '"' || first === "'") && first === last) {
      const inner = value.slice(1, -1);
      if (first === '"') {
        return inner.replace(/\\(.)/g, "$1");
      }
      return inner;
    }
  }
  return value;
}

// Convenience: entries collapsed into a KEY -> value map. Later entries
// overwrite earlier ones; callers that must refuse duplicates check the
// entries list themselves.
function parseEnvMap(text) {
  const values = Object.create(null);
  for (const entry of parseEnvText(text)) {
    values[entry.key] = entry.value;
  }
  return values;
}

module.exports = { parseEnvText, parseEnvMap, unquoteValue, MAX_LINE_CHARS };
