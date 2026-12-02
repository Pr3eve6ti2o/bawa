// C-M45: unit tests for the runner's CAPTCHA_TIMEOUT_MS parsing.
// Run: node --test captcha/run-captcha-check/timeout.test.ts
// (Node 22 strips the types; no dependencies to install.)
import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { parseTimeoutMs } from "./timeout.ts";

describe("parseTimeoutMs", () => {
  it("returns the default when unset or blank", () => {
    assert.equal(parseTimeoutMs(undefined), 90000);
    assert.equal(parseTimeoutMs(""), 90000);
    assert.equal(parseTimeoutMs(undefined, 5000), 5000);
  });

  it("parses a numeric value", () => {
    assert.equal(parseTimeoutMs("1000"), 1000);
    assert.equal(parseTimeoutMs("1500.5"), 1500.5);
  });

  it("rejects non-numeric, NaN, zero and negative values", () => {
    for (const bad of ["abc", "NaN", "Infinity", "0", "-1", "-5000"]) {
      assert.throws(
        () => parseTimeoutMs(bad),
        /CAPTCHA_TIMEOUT_MS must be a positive number/,
        `Expected ${JSON.stringify(bad)} to be rejected`,
      );
    }
  });
});
