// DA-158: the captcha runner only targets sites the operator owns or
// has permission to test.
//
// CAPTCHA_ALLOWLIST is a comma-separated list of origins, e.g.
// "https://example.com,https://staging.example.com". A target is
// allowed only when its origin matches an allowlisted origin exactly
// — no suffix or substring matching, so https://example.com.evil.com
// never matches https://example.com, and a non-default port is a
// different origin. The list is empty by default: with no allowlist
// the runner refuses every target. The operator sets it deliberately
// per run; there is no standing permission for any site.
//
// Pure functions, no side effects — unit-tested in allowlist.test.ts
// (node --test; Node 22 strips the types).

/**
 * Parses the allowlist env value into normalised https origins.
 * Entries that do not parse as https URLs are dropped — they can
 * never match a target, so a typo fails closed, not open.
 */
export function parseAllowlist(value: string | undefined): string[] {
  if (!value) return [];
  const origins: string[] = [];
  for (const entry of value.split(",")) {
    const trimmed = entry.trim();
    if (trimmed === "") continue;
    try {
      const url = new URL(trimmed);
      if (url.protocol === "https:") origins.push(url.origin);
    } catch {
      // Unparseable entry — dropped; it can never match.
    }
  }
  return origins;
}

export type TargetCheck = { ok: true } | { ok: false; reason: string };

/**
 * Checks a CAPTCHA_URL target against the allowlist. Refuses
 * unparseable URLs, non-https targets, targets with embedded
 * credentials, an empty allowlist, and any origin not listed.
 */
export function checkTargetAllowed(target: string, allowlist: string[]): TargetCheck {
  let url: URL;
  try {
    url = new URL(target);
  } catch {
    return { ok: false, reason: `CAPTCHA_URL does not parse as a URL: ${target}` };
  }
  if (url.protocol !== "https:") {
    return { ok: false, reason: "CAPTCHA_URL must use https" };
  }
  if (url.username !== "" || url.password !== "") {
    return { ok: false, reason: "CAPTCHA_URL must not contain credentials" };
  }
  if (allowlist.length === 0) {
    return {
      ok: false,
      reason:
        "CAPTCHA_ALLOWLIST is not set — the runner refuses every target until the operator allowlists the target origin",
    };
  }
  if (!allowlist.includes(url.origin)) {
    return {
      ok: false,
      reason: `target origin ${url.origin} is not in CAPTCHA_ALLOWLIST (${allowlist.join(", ")})`,
    };
  }
  return { ok: true };
}
