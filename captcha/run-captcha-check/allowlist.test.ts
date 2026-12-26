// DA-158: unit tests for the runner's target allowlist.
// Run: node --test captcha/run-captcha-check/allowlist.test.ts
// (Node 22 strips the types; no dependencies to install.)
import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { checkOwnershipAttestation, checkTargetAllowed, parseAllowlist } from "./allowlist.ts";

describe("parseAllowlist", () => {
  it("returns an empty list when unset or blank", () => {
    assert.deepEqual(parseAllowlist(undefined), []);
    assert.deepEqual(parseAllowlist(""), []);
    assert.deepEqual(parseAllowlist("  ,  "), []);
  });

  it("normalises entries to https origins", () => {
    assert.deepEqual(parseAllowlist("https://example.com/"), ["https://example.com"]);
    assert.deepEqual(
      parseAllowlist("https://staging.example.com:8443/x"),
      ["https://staging.example.com:8443"],
    );
  });

  it("drops non-https and unparseable entries (fail closed)", () => {
    assert.deepEqual(parseAllowlist("http://other.com, example.org, https://a.com"), [
      "https://a.com",
    ]);
  });

  it("trims whitespace and drops empties", () => {
    assert.deepEqual(parseAllowlist("  https://a.com , , https://b.com "), [
      "https://a.com",
      "https://b.com",
    ]);
  });
});

describe("checkTargetAllowed", () => {
  const list = ["https://example.com"];

  it("allows an exact origin match", () => {
    assert.deepEqual(checkTargetAllowed("https://example.com/page?x=1", list), { ok: true });
  });

  it("refuses when no allowlist is set", () => {
    const result = checkTargetAllowed("https://example.com/page", []);
    assert.equal(result.ok, false);
    assert.match((result as { reason: string }).reason, /CAPTCHA_ALLOWLIST is not set/);
  });

  it("refuses a different origin", () => {
    assert.equal(checkTargetAllowed("https://evil.com/page", list).ok, false);
  });

  it("refuses suffix lookalikes", () => {
    assert.equal(checkTargetAllowed("https://example.com.evil.com/page", list).ok, false);
    assert.equal(checkTargetAllowed("https://notexample.com/page", list).ok, false);
    assert.equal(checkTargetAllowed("https://sub.example.com/page", list).ok, false);
  });

  it("refuses http", () => {
    assert.equal(checkTargetAllowed("http://example.com/page", list).ok, false);
  });

  it("refuses embedded credentials", () => {
    assert.equal(checkTargetAllowed("https://user:pass@example.com/page", list).ok, false);
  });

  it("refuses an unparseable URL", () => {
    assert.equal(checkTargetAllowed("not a url", list).ok, false);
  });

  it("treats a non-default port as a different origin", () => {
    assert.equal(checkTargetAllowed("https://example.com:8443/page", list).ok, false);
    assert.deepEqual(
      checkTargetAllowed("https://example.com:8443/page", ["https://example.com:8443"]),
      { ok: true },
    );
  });
});

describe("checkOwnershipAttestation", () => {
  it("accepts the exact attestation for the target origin", () => {
    assert.deepEqual(
      checkOwnershipAttestation(
        "https://example.com/challenge",
        "I own or have permission to test https://example.com",
      ),
      { ok: true },
    );
  });

  it("refuses a missing or other-origin attestation", () => {
    assert.equal(checkOwnershipAttestation("https://example.com/", undefined).ok, false);
    assert.equal(
      checkOwnershipAttestation(
        "https://example.com/",
        "I own or have permission to test https://other.example",
      ).ok,
      false,
    );
  });
});
