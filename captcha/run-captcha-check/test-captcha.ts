// General captcha challenge-solving runner: completes (or bypasses) the captcha
// challenge on any website that asks for one (Cloudflare Turnstile and similar),
// using the vendored trawl Cloudflare solvers (../vendors/trawl/...) under patchright
// (a Playwright fork) + headless Chromium. It is read-only: it only interacts
// with the captcha challenge itself, never submits forms or clicks page action
// buttons, and never signs or sends a transaction.
//
// Run from captcha/:  npm install && npm run live-challenge
// Env:  CAPTCHA_URL     (required — the page that shows the captcha challenge;
//                     no default; the runner refuses to run without it)
//       CAPTCHA_ALLOWLIST (required — comma-separated origins the runner may
//                     target, e.g. CAPTCHA_ALLOWLIST=https://example.com.
//                     DA-158: the runner only targets sites the operator
//                     owns or has permission to test. A target whose origin
//                     is not allowlisted exactly is refused; with no
//                     allowlist the runner refuses every target.)
//       CAPTCHA_PROXY   (default http://127.0.0.1:3129; empty = direct egress)
//       CAPTCHA_TIMEOUT_MS (challenge wait budget, default 90000)
//
// Writes captcha-result.json + captcha-result.png into a timestamped
// runs/<timestamp>/ directory next to this file (1H-F05) — never next to
// this file, so a re-run cannot overwrite the committed 2026-11-17
// evidence files captcha-result.json / captcha-result.png.
// Exit 0 = ran to completion (outcome is in the JSON, not the exit code);
// exit 1 = CAPTCHA_URL is not set, or the target is not allowlisted (DA-158);
// exit 2 = the browser never reached the target (network failure, no challenge seen).

import { chromium } from "patchright";
import { CloudflareCapture } from "../vendors/trawl/packages/tiers/src/solvers/cloudflareCapture";
import { waitForChallengeResolution } from "../vendors/trawl/packages/tiers/src/utils/challengeWait";
import { solveTurnstile } from "../vendors/trawl/packages/tiers/src/solvers/turnstile";
import * as fs from "fs";
import * as path from "path";
import { fileURLToPath } from "url";
import { checkOwnershipAttestation, checkTargetAllowed, parseAllowlist } from "./allowlist";
import { parseTimeoutMs } from "./timeout";

// Results go into a timestamped run directory next to this script,
// wherever the command is run from (1H-F05, fix-audit-3 Lane F,
// 2026-12-02): every re-run writes captcha-result.json +
// captcha-result.png into runs/<ISO timestamp>/ and leaves the committed
// 2026-11-17 evidence files untouched. Run output is untracked — see
// .gitignore in this directory.
const OUT_DIR = path.join(
  fileURLToPath(new URL(".", import.meta.url)),
  "runs",
  new Date().toISOString().replace(/[:.]/g, "-"),
);
fs.mkdirSync(OUT_DIR, { recursive: true });

const TARGET = process.env.CAPTCHA_URL;
if (!TARGET) {
  console.error(
    "CAPTCHA_URL is not set. Set CAPTCHA_URL to the page that shows the captcha challenge, e.g. CAPTCHA_URL=https://example.com/page-with-captcha npm run live-challenge",
  );
  process.exit(1);
}
// DA-158: the target must be allowlisted by origin (exact match).
// The runner only targets sites the operator owns or has permission
// to test; with no allowlist it refuses every target.
const allowed = checkTargetAllowed(TARGET, parseAllowlist(process.env.CAPTCHA_ALLOWLIST));
const attested = allowed.ok
  ? checkOwnershipAttestation(TARGET, process.env.CAPTCHA_OWNERSHIP_ATTESTATION)
  : allowed;
if (!attested.ok) {
  console.error(
    "CAPTCHA_URL refused:",
    attested.reason,
    "\nSet CAPTCHA_ALLOWLIST to the origins you own or have permission to test, e.g. CAPTCHA_ALLOWLIST=https://example.com",
  );
  process.exit(1);
}
const PROXY = process.env.CAPTCHA_PROXY ?? "http://127.0.0.1:3129";
// C-M45: the timeout budget is validated, not merely Number()'d —
// a non-numeric CAPTCHA_TIMEOUT_MS used to become NaN and reach
// waitForChallengeResolution as a meaningless budget.
let TIMEOUT_MS: number;
try {
  TIMEOUT_MS = parseTimeoutMs(process.env.CAPTCHA_TIMEOUT_MS);
} catch (e) {
  console.error(
    "CAPTCHA_TIMEOUT_MS invalid:",
    e instanceof Error ? e.message : String(e),
  );
  process.exit(1);
}
const START = new Date().toISOString();
const log = (...a: unknown[]) => console.log(`[${new Date().toISOString()}]`, ...a);

(async () => {
  const browser = await chromium.launch({
    headless: true,
    // 1H-F04 (fix-audit-3 Lane F, 2026-12-02): --no-sandbox is required
    // in this environment — headless Chromium runs inside containers/VMs
    // without the user-namespace support the Chromium sandbox needs, and
    // the browser fails to launch with the sandbox on. The weakened
    // sandbox is accepted here because the runner only ever loads the
    // DA-158 allowlisted challenge page (one origin the operator owns or
    // has permission to test); run sandboxed where the host allows it.
    args: ["--no-sandbox", "--disable-dev-shm-usage"],
  });
  log("browser launched");
  try {
    const context = await browser.newContext({
      viewport: { width: 1280, height: 800 },
      // 1H-F03 (fix-audit-3 Lane F, 2026-12-02): the UA matches the
      // browser patchright 1.64.3 actually launches — its bundled
      // Chromium 156.0.8078.4. (Chrome/131 was the November 2024
      // release; a fixed old UA is itself a fingerprint signal.)
      // Re-check this when patchright is bumped; Chrome stable was 158
      // (158.0.8127.107) on 2026-12-02, so a newer bundled Chromium
      // will want a newer UA here.
      userAgent:
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36",
      ...(PROXY ? { proxy: { server: PROXY } } : {}),
      // DA-160: no ignoreHTTPSErrors — TLS verification stays on for
      // the session whose cf_clearance cookie is the prize; a MITM on
      // the proxy path must not be able to feed a forged challenge.
    });
    const page = await context.newPage();
    const capture = new CloudflareCapture();
    await capture.install(page);
    log("capture installed, goto", TARGET);
    await page
      .goto(TARGET, { waitUntil: "domcontentloaded", timeout: 60000 })
      .catch((e) => log("goto error:", String(e).slice(0, 200)));
    if (!page.url().startsWith(new URL(TARGET).origin)) {
      log(
        "NETWORK FAILURE: page did not reach target, url=",
        page.url(),
        "- aborting before solver runs (no challenge was observed)",
      );
      fs.writeFileSync(
        path.join(OUT_DIR, "captcha-result.json"),
        JSON.stringify(
          {
            started: START,
            finished: new Date().toISOString(),
            outcome: "network-failed",
            title: await page.title().catch(() => "?"),
            url: page.url(),
            cfClearance: false,
          },
          null,
          2,
        ),
      );
      process.exitCode = 2;
      return;
    }
    log("after goto: title=", JSON.stringify(await page.title().catch(() => "?")), "url=", page.url());
    const outcome = await waitForChallengeResolution(page, TIMEOUT_MS, TARGET);
    log("waitForChallengeResolution ->", outcome);
    const cookies = await context.cookies().catch(() => []);
    let clearance = cookies.find((c) => c.name === "cf_clearance");
    log("cf_clearance present:", !!clearance, clearance ? `domain=${clearance.domain}` : "");
    log("now: title=", JSON.stringify(await page.title().catch(() => "?")), "url=", page.url());
    if (outcome !== "ok") {
      const solved = await solveTurnstile(page, 30000).catch(() => false);
      log("solveTurnstile ->", solved);
      log("after turnstile: title=", JSON.stringify(await page.title().catch(() => "?")), "url=", page.url());
      // C-M45: the fallback can obtain the clearance cookie, so
      // re-read it — the first read above predates the fallback, and
      // the final report must reflect what the fallback achieved.
      const afterCookies = await context.cookies().catch(() => []);
      clearance = afterCookies.find((c) => c.name === "cf_clearance");
      log("cf_clearance present after turnstile:", !!clearance, clearance ? `domain=${clearance.domain}` : "");
    }
    // 1H-F01 (fix-audit-3 Lane F, 2026-12-02): re-read the cookies after
    // the turnstile leg — a successful solve sets cf_clearance after the
    // first read above, and the committed result must report the final
    // state, not the pre-solve one.
    const finalCookies = await context.cookies().catch(() => []);
    const finalClearance = finalCookies.find((c) => c.name === "cf_clearance");
    if (finalClearance) clearance = finalClearance;
    log("cf_clearance final:", !!clearance, clearance ? `domain=${clearance.domain}` : "");
    await page
      .screenshot({ path: path.join(OUT_DIR, "captcha-result.png"), fullPage: false })
      .catch((e) => log("screenshot error:", String(e).slice(0, 200)));
    fs.writeFileSync(
      path.join(OUT_DIR, "captcha-result.json"),
      JSON.stringify(
        {
          started: START,
          finished: new Date().toISOString(),
          outcome,
          title: await page.title().catch(() => "?"),
          url: page.url(),
          cfClearance: !!clearance,
        },
        null,
        2,
      ),
    );
    log("done. result written to", path.join(OUT_DIR, "captcha-result.json"), "+ captcha-result.png");
  } finally {
    await browser.close();
  }
})().catch((e) => {
  console.error("FATAL", e);
  process.exit(1);
});
