// CAPTCHA_TIMEOUT_MS parsing for the captcha runner (C-M45).
// The raw env value is unvalidated text: Number("abc") is NaN, and a
// NaN, zero or negative budget passed to waitForChallengeResolution
// waits forever or not at all. Refuse those loudly instead of running
// with a meaningless budget.
export function parseTimeoutMs(raw: string | undefined, fallback = 90000): number {
  if (raw === undefined || raw === "") return fallback;
  const value = Number(raw);
  if (!Number.isFinite(value) || value <= 0) {
    throw new Error(
      `CAPTCHA_TIMEOUT_MS must be a positive number of milliseconds, got ${JSON.stringify(raw)}`,
    );
  }
  return value;
}
