// Iter53: outbound URL integrity. Hrefs, popup navigation
// and auto-redirects were checked unevenly: some parse-and-
// validate, some only prefix-check (a credential URL passes
// an https:// prefix and an email regex), and a single-slash
// relative check without a backslash check resolves
// protocol-relative in browsers, which treat a backslash as
// a slash in special-scheme URLs. This leaf lives in ui
// because the toast store needs it and ui imports only ui;
// wallet/guards re-exports it for wallet callers.

/** Whitespace, backslash or control/DEL anywhere in a URL. */
export function hasUnsafeUrlChars(value: string): boolean {
  for (const char of value) {
    const code = char.codePointAt(0) as number;
    if (char === '\\' || code <= 0x20 || code === 0x7f) return true;
  }
  return false;
}

/**
 * True only for a bounded https URL with a host and no
 * embedded credentials or unsafe characters. A prefix check
 * is not enough: https://trusted.example@evil.example has
 * the prefix and goes to evil.example.
 */
export function isSafeHttpsUrl(value: unknown, maxLength = 2048): boolean {
  if (typeof value !== 'string' || value === '' || value.length > maxLength) {
    return false;
  }
  if (hasUnsafeUrlChars(value)) return false;
  try {
    const url = new URL(value);
    return (
      url.protocol === 'https:' &&
      url.hostname !== '' &&
      url.username === '' &&
      url.password === ''
    );
  } catch {
    return false;
  }
}
