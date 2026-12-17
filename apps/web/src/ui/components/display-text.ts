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

/**
 * Iter58: the first display characters of a label, whole.
 * charAt/slice split astral-plane letters and emoji into a
 * lone surrogate (a replacement glyph) and drop combining
 * marks from their base letter. A character here is one
 * code point plus any following combining marks or
 * variation selectors.
 */
export function firstDisplayCharacters(value: string, count: number): string {
  let out = '';
  let taken = 0;
  for (const char of value) {
    const code = char.codePointAt(0) as number;
    const joinsPrevious =
      taken > 0 &&
      (/\p{M}/u.test(char) || (code >= 0xfe00 && code <= 0xfe0f));
    if (!joinsPrevious) {
      if (taken >= count) break;
      taken += 1;
    }
    out += char;
  }
  return out;
}

function sliceWithoutSplittingPair(value: string, maxLength: number): string {
  const sliced = value.slice(0, maxLength);
  const last = sliced.charCodeAt(sliced.length - 1);
  return last >= 0xd800 && last <= 0xdbff ? sliced.slice(0, -1) : sliced;
}

/** Clean untrusted display text to one safe line, capped. */
export function cleanDisplayText(value: unknown, maxLength: number): string {
  if (typeof value !== 'string') return '';
  const bounded =
    value.length > 8192 ? sliceWithoutSplittingPair(value, 8192) : value;
  let stripped = '';
  for (const char of bounded) {
    stripped += isUnsafeDisplayCodePoint(char.codePointAt(0) as number)
      ? ' '
      : char;
  }
  const cleaned = stripped.replace(/\s+/g, ' ').trim();
  // Iter58: the cap never ends on half a surrogate pair.
  return cleaned.length > maxLength
    ? sliceWithoutSplittingPair(cleaned, maxLength).trimEnd()
    : cleaned;
}
