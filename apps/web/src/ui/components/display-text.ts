// Iter52: display text from links, providers and stored
// records was length-bounded but kept control,
// bidi-override/isolate and zero-width characters, so a
// label could visually reorder into a different claim or
// forge extra lines in plain-text output (the NFT metadata
// cleaner already strips this class). This leaf lives in
// ui because the toast store needs it and ui imports only
// ui; wallet/guards re-exports it for wallet callers.
// Right-to-left letters and the joiners U+200C/U+200D
// (meaningful in several scripts and emoji) are kept.

function isUnsafeDisplayCodePoint(code: number): boolean {
  return (
    code <= 0x1f ||
    (code >= 0x7f && code <= 0x9f) ||
    code === 0x061c ||
    code === 0x180e ||
    code === 0x200b ||
    code === 0x200e ||
    code === 0x200f ||
    (code >= 0x202a && code <= 0x202e) ||
    (code >= 0x2060 && code <= 0x2069) ||
    code === 0xfeff
  );
}

/** True when the text carries control/bidi/zero-width formatting. */
export function hasUnsafeDisplayText(value: string): boolean {
  for (const char of value) {
    if (isUnsafeDisplayCodePoint(char.codePointAt(0) as number)) return true;
  }
  return false;
}

/** Clean untrusted display text to one safe line, capped. */
export function cleanDisplayText(value: unknown, maxLength: number): string {
  if (typeof value !== 'string') return '';
  const bounded = value.length > 8192 ? value.slice(0, 8192) : value;
  let stripped = '';
  for (const char of bounded) {
    stripped += isUnsafeDisplayCodePoint(char.codePointAt(0) as number)
      ? ' '
      : char;
  }
  const cleaned = stripped.replace(/\s+/g, ' ').trim();
  return cleaned.length > maxLength
    ? cleaned.slice(0, maxLength).trimEnd()
    : cleaned;
}
