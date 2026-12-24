#!/usr/bin/env node
// build-wallet.mjs — the one-prompt workflow: classify a plain-language
// wallet request, generate a differentiated project for its profile,
// verify that project, and write a JSON report.
// Usage: node scripts/build-wallet.mjs "<request>" [--out <report-path>]
// Hand-applied by the coordinator from the prescribed design (acceptance
// programme, 2026-11-10): Astra stalled 3x on code prompts in this lane
// (a01, a01b, a02 — 3 x 600s kills, 0 output), so the coordinator wrote
// this rewrite directly and verified it first-hand, per the A-3 precedent.
// Acceptance fix (2026-11-10, Orion, first-hand): the CLI path never
// installed tools/hdwallet-gen dependencies, so the one-prompt command
// failed from a genuinely clean checkout (verify 0/3, exit 1). The setup
// step below installs them (F-18: npm ci unconditionally, so a
// partial/corrupt/wrong-version wallet-core dir cannot skip the install
// and get VERIFIED).
import { spawnSync } from 'node:child_process';
import { mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { classifyRequest, extractChains, findRefusal } from './classify-request.mjs';
import { classificationFailureCode, containsSecretInput, SECRET_INPUT_REFUSAL } from './request-safety.mjs';
import { computeVerification } from './build-verdict.mjs';
import { planFromNaturalLanguage } from './plan-build.mjs';
import { validateAll } from './validate-registry.mjs';

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const notes = [
  'broadcast is implemented for EVM chains only (live Send since 2026-11-29); the BTC/TRX/TON adapters still cannot broadcast',
  'prices come from the CoinGecko provider (ADR-0007)',
  'Android is the full Bawa wallet merged 2026-12-24 (apps/android, com.bawa.wallet, Trust Wallet Core 4.8.4 AAR); androidTest and funded mainnet proof are NOT-RUN for the merge, ZEC is receive-only and BTC broadcast is unproven',
  'a successful build on one platform does not imply success on the other',
];

// Platform-aware fallback for the registry's implemented/missing lists.
// Mirrors scripts/generate-project.mjs; retained because the schema does
// not require implemented/missing, so a future profile may still omit them.
const fallbackImplemented = {
  cli: ['Derivation primitives via the repository tools (see security notes)'],
  web: ['In-browser HD wallet creation (BIP-39 24 words, empty passphrase) with password-protected encrypted local vault (AES-256-GCM, PBKDF2 600k) and recovery confirmation reproducing identical addresses', 'Watch-only address derivation in the browser for BTC/ETH/TRX via wallet-core WASM', '23 screens with honest loading/empty/stale/locked/gate-failed/error states', 'Receive-QR display', 'Import of extended public keys only', 'Read-only mainnet balances and transaction history via per-chain adapters', 'Live prices via the CoinGecko provider (ADR-0007)', 'Offline send: transaction construction (plan-transfer) and local signing via wallet-core AnySigner for all four chains, with post-sign verification for BTC/ETH/TRX and inside the EVM signer (DA-012)', 'Mainnet broadcast for EVM chains (live Send since 2026-11-29, owner order; broadcastSigned submits through the EVM adapter and reports \'unsupported\' for the other chains)'],
  android: ['On-device create/import/restore with encrypted vault and biometric unlock', '49-screen custom Compose UI with live balances, prices and transaction history via keyless public providers', 'Send/swap with on-device signing; receive QR display plus QR scanner', '29 EVM built-ins plus custom networks and the non-EVM set in apps/android/README.md'],
};
const fallbackMissing = {
  cli: ['send', 'sign', 'broadcast', 'balances', 'prices', 'history'],
  web: ['broadcast for the BTC/TRX/TON adapters (EVM broadcast is implemented)'],
  android: ['ZEC send (receive-only)', 'proven BTC broadcast', 'funded mainnet proof for the 2026-12-24 merge', 'androidTest device/emulator run for the merge (NOT-RUN)'],
};

function usageError(message) {
  console.error('Usage: node scripts/build-wallet.mjs "<request>" [--out <report-path>]');
  if (message) console.error('build-wallet: ' + message);
  return 2;
}

function listFiles(dir, base) {
  const out = [];
  let entries;
  try {
    entries = readdirSync(dir);
  } catch (error) {
    // 1E-F20: the generated directory may not exist — generation can
    // fail before generate-project.mjs creates it — and this listing
    // feeds the report that records the failure. A missing directory
    // is an empty listing, not a throw: throwing here would crash the
    // run with a traceback and no JSON FAILED report at all. Other
    // read errors (a path blocked by a file, an unreadable directory)
    // still throw — they are real failures, not a missing directory.
    if (error?.code === 'ENOENT') return [];
    throw error;
  }
  for (const entry of entries) {
    const path = join(dir, entry);
    if (statSync(path).isDirectory()) out.push(...listFiles(path, base));
    else out.push(relative(base, path));
  }
  return out.sort();
}

function runStep(record, command, args, cwd) {
  let result;
  try {
    result = spawnSync(command, args, { cwd, stdio: 'inherit' });
  } catch (error) {
    result = { status: null, error };
  }
  record.exitCode = result.status ?? null;
  record.status = result.status === 0 && !result.error ? 'VERIFIED' : 'FAILED';
  if (result.error) {
    console.error(`build-wallet: could not run ${record.step} for ${record.platform}: ${result.error.message}`);
  }
  return record.status === 'VERIFIED';
}

function writeReport(report, outArg) {
  const generatedAt = new Date().toISOString();
  report.generatedAt = generatedAt;
  const reportPath = resolve(
    repoRoot,
    outArg ?? `reports/build-wallet-${generatedAt.replace(/[:.]/g, '-')}.json`,
  );
  mkdirSync(dirname(reportPath), { recursive: true });
  writeFileSync(reportPath, `${JSON.stringify(report, null, 2)}\n`, 'utf8');
  return reportPath;
}

function main() {
  const [request, ...args] = process.argv.slice(2);
  if (
    request === undefined ||
    (args.length !== 0 &&
      (args.length !== 2 || args[0] !== '--out' || !args[1]?.trim()))
  ) {
    return usageError();
  }
  const outArg = args.length === 2 ? args[1] : null;

  // 1E-F03: secret-input guard, before the F-31 refusal screen. A
  // request carrying secret material is refused with the fixed
  // sentence — the report never echoes any part of the request (the
  // raw `request` field was removed from all reports below), so a
  // pasted private key or seed phrase is never persisted to disk.
  if (containsSecretInput(request)) {
    const reportPath = writeReport(
      {
        profile: null,
        platforms: [],
        steps: [],
        generatedPath: null,
        generatedFiles: [],
        capabilities: { implemented: [], missing: [], chains: [] },
        verification: null,
        ambiguous: null,
        refusal: SECRET_INPUT_REFUSAL,
        notes,
      },
      outArg,
    );
    console.log(reportPath);
    console.log('build-wallet: REFUSED');
    return 2;
  }

  // F-31: refusal screen, before classification. A refusal is a JSON
  // report with the exact sentence from ai/request-routing.md, profile
  // null, exit 2.
  const refusal = findRefusal(request);
  if (refusal) {
    const reportPath = writeReport(
      {
        profile: null,
        platforms: [],
        steps: [],
        generatedPath: null,
        generatedFiles: [],
        capabilities: { implemented: [], missing: [], chains: [] },
        verification: null,
        ambiguous: null,
        refusal,
        notes,
      },
      outArg,
    );
    console.log(reportPath);
    console.log('build-wallet: REFUSED');
    return 2;
  }

  // T46: validate the registry before trusting it. A separate quality
  // gate does not protect a direct one-prompt invocation: fail closed.
  const registryCheck = validateAll(
    join(repoRoot, 'registry'),
    undefined,
    repoRoot,
  );
  if (registryCheck.errors.length > 0) {
    for (const error of registryCheck.errors) {
      console.error(`build-wallet: ${error}`);
    }
    return 1;
  }

  const profiles = JSON.parse(
    readFileSync(resolve(repoRoot, 'registry/profiles.json'), 'utf8'),
  );
  if (!Array.isArray(profiles)) {
    throw new Error('registry/profiles.json must contain a JSON array');
  }

  // Classification lives in scripts/classify-request.mjs (F-20/21/22).
  // The registry profiles are passed in so the classifier's chain
  // check (PR2 Lane C) can verify a named chain against the matched
  // profile's chains.
  const result = classifyRequest(request, profiles);
  let profileId = null;
  let ambiguous = null;
  if (result.profile) {
    profileId = result.profile;
  } else if (result.ambiguous) {
    ambiguous = result.ambiguous;
    console.error('build-wallet: split this request into one build per requested profile');
  } else {
    // F-20: an unclassifiable request gets a JSON report with the
    // failure reason (not bare stderr), exit 2.
    const reportPath = writeReport(
      {
        profile: null,
        platforms: [],
        steps: [],
        generatedPath: null,
        generatedFiles: [],
        capabilities: { implemented: [], missing: [], chains: [] },
        verification: null,
        ambiguous: null,
        classificationFailure: classificationFailureCode(result.reason),
        notes,
      },
      outArg,
    );
    console.log(reportPath);
    console.log('build-wallet: UNCLASSIFIABLE');
    return 2;
  }

  if (ambiguous) {
    const reportPath = writeReport(
      {
        profile: null,
        platforms: [],
        steps: [],
        generatedPath: null,
        generatedFiles: [],
        capabilities: { implemented: [], missing: [], chains: [] },
        verification: null,
        ambiguous,
        notes,
      },
      outArg,
    );
    console.log(reportPath);
    console.log('build-wallet: AMBIGUOUS');
    return 2;
  }

  const profile = profiles.find((entry) => entry?.id === profileId);
  if (!profile) {
    throw new Error(`profile not found in registry: ${profileId}`);
  }
  const platform = profile.platform;
  const generatedPath = join(repoRoot, 'generated', profileId);

  // Phase 4, F-11: the cli and web builds shell out to bare `npm`
  // (npm ci, npm run build, npx vitest) — the ambient Node is the
  // toolchain. Fail fast unless it is Node 22, the pinned major
// major (the web suite has pre-existing failures on Node 24). The
// same guard is duplicated inline in scripts/quality-gates.mjs and
// scripts/build-platforms.mjs — same regex form, keep all three in
// sync (scripts/setup.mjs, which used to carry it, was removed
// 2026-12-02 as dead code — 1E-F19). Android builds need no Node.
  if (platform !== 'android') {
    const nodeVersion = /^v(\d+)\.(\d+)\.(\d+)(?:[-+].*)?$/.exec(process.version);
    const nodeMajor = nodeVersion ? Number(nodeVersion[1]) : NaN;
    if (!(nodeMajor >= 22 && nodeMajor < 23)) {
      console.error(`build-wallet: Node.js ${process.version} — Node >=22 <23 is required (this build shells out to npm; the web suite has pre-existing failures on Node 24)`);
      return 1;
    }
  }

  // PR2 Lane C: planner gate. After classification succeeds and before
  // ANY generation step, prove the classified profile can build for the
  // chains named in the request. This is the second layer behind the
  // classifier's own chain check, and the one that catches the
  // documented misroute (docs/wallet-reference-map.md:156):
  // classifyRequest() routed "Build a web wallet for Solana" to the
  // web-wallet profile even though that starter has no Solana support.
  // A planner rejection fails closed: a JSON report (same shape as the
  // refusal/unclassifiable reports, with a `planRejection` field
  // carrying the planner's errors), exit 2, and nothing generated.
  const namedChains = extractChains(request);
  const planChains =
    namedChains.length > 0 ? namedChains : [...profile.chains];
  // A plain-language build request implies wallet creation. Creation is
  // the one operation the registry verifies for every chain on every
  // profile: derive is OPEN for TON in the registry, so requiring it
  // would newly reject valid TON and no-chain builds that the profile's
  // own chains list supports. The gate's job here is the chain/profile
  // misroute, which the planner's chain check covers for any operation
  // set; broadcast stays disabled and the mode stays opt-in-read-only.
  const planResult = planFromNaturalLanguage(
    profileId,
    planChains,
    ['create'],
    'opt-in-read-only',
    'disabled',
    join(repoRoot, 'registry'),
  );
  if (!planResult.ok) {
    const reportPath = writeReport(
      {
        profile: profileId,
        platforms: [],
        steps: [],
        generatedPath: null,
        generatedFiles: [],
        capabilities: { implemented: [], missing: [], chains: [] },
        verification: null,
        ambiguous: null,
        planRejection: {
          profile: profileId,
          chains: planChains,
          errors: planResult.errors,
        },
        notes,
      },
      outArg,
    );
    console.log(reportPath);
    console.log('build-wallet: PLAN REJECTED');
    return 2;
  }

  // Test-only hook (used by scripts/build-wallet.test.mjs): stop after
  // the planner gate passes, without generating. It exists so the gate
  // can be verified for valid requests without running the slow
  // generate + verify steps (npm ci / vite build / vitest / gradle).
  // Never set in production use.
  if (process.env.BUILD_WALLET_STOP_AFTER_PLAN === '1') {
    console.log(
      `build-wallet: PLAN OK ${profileId} ${planChains.join(',')}`,
    );
    return 0;
  }

  const steps = [];
  let blocked = false;

  // Generate.
  const generate = { step: 'generate', platform, status: 'NOT-RUN' };
  steps.push(generate);
  const generated = runStep(generate, process.execPath,
    ['scripts/generate-project.mjs', profileId, '--out', generatedPath, '--force'], repoRoot);
  if (!generated) blocked = true;

  // Verify inside the generated directory.
  if (!blocked && platform === 'cli') {
    // Setup: the verify step runs the repo engine tools, which need the
    // tools/hdwallet-gen dependencies installed. F-18: run npm ci
    // unconditionally — a partial/corrupt/wrong-version wallet-core dir
    // must not skip the install and get VERIFIED.
    const setup = { step: 'setup', platform, status: 'NOT-RUN' };
    steps.push(setup);
    const engineDir = join(repoRoot, 'tools', 'hdwallet-gen');
    if (!runStep(setup, 'npm', ['ci', '--no-audit', '--no-fund'], engineDir)) {
      blocked = true;
    }
    const verify = { step: 'verify', platform, status: 'NOT-RUN' };
    steps.push(verify);
    if (!blocked) runStep(verify, process.execPath, ['verify.mjs'], generatedPath);
  } else if (!blocked && platform === 'web') {
    for (const [step, command, stepArgs] of [
      // F-19: npm ci, not npm install — the lockfile is enforced.
      ['setup', 'npm', ['ci', '--no-audit', '--no-fund']],
      ['build', 'npm', ['run', 'build']], ['test', 'npx', ['vitest', 'run']],
    ]) {
      const record = { step, platform, status: 'NOT-RUN' };
      steps.push(record);
      if (blocked) continue;
      if (!runStep(record, command, stepArgs, generatedPath)) blocked = true;
    }
  } else if (!blocked && platform === 'android') {
    // Setup is an environment check only: it verifies, it does not build.
    const setup = { step: 'setup', platform, status: 'NOT-RUN' };
    steps.push(setup);
    if (!process.env.JAVA_HOME || !process.env.ANDROID_HOME) {
      setup.status = 'SKIPPED';
      setup.reason = 'JAVA_HOME or ANDROID_HOME is unset';
      blocked = true;
    } else {
      setup.status = 'VERIFIED';
    }
    const build = { step: 'build', platform, status: 'NOT-RUN' };
    steps.push(build);
    if (!blocked && !runStep(build, './gradlew', ['assembleDebug', '--console=plain', '-q'], generatedPath)) {
      blocked = true;
    }
    const test = { step: 'test', platform, status: 'NOT-RUN' };
    steps.push(test);
    if (!blocked) {
      runStep(test, './gradlew', ['testDebugUnitTest', '--console=plain', '-q'], generatedPath);
    }
  }

  const capabilities = {
    implemented: Array.isArray(profile.implemented) ? profile.implemented : fallbackImplemented[platform],
    missing: Array.isArray(profile.missing) ? profile.missing : fallbackMissing[platform],
    chains: profile.chains,
  };
  // W-14: the verdict is computed from the steps that actually ran,
  // never copied from the registry profile status. A FAILED build
  // (or a step that never ran) reports UNVERIFIED, not the profile's
  // STARTER_IMPLEMENTED_AND_VERIFIED label.
  const verification = computeVerification(steps, profile.status);
  const reportPath = writeReport(
    {
      profile: profile.id,
      platforms: [platform],
      steps,
      generatedPath,
      generatedFiles: listFiles(generatedPath, generatedPath),
      capabilities,
      verification,
      ambiguous: null,
      notes,
    },
    outArg,
  );

  const summaries = [platform].map((entry) => {
    const entries = steps.filter((step) => step.platform === entry);
    let status = 'NOT-RUN';
    if (entries.some((step) => step.status === 'FAILED')) status = 'FAILED';
    else if (entries.some((step) => step.status === 'SKIPPED')) status = 'SKIPPED';
    else if (entries.length > 0 && entries.every((step) => step.status === 'VERIFIED')) status = 'VERIFIED';
    return { platform: entry, status };
  });

  console.log(reportPath);
  console.log(
    `build-wallet: ${summaries.map(({ platform: p, status }) => `${status} ${p}`).join(', ')}`,
  );
  return summaries.every(({ status }) => status === 'VERIFIED') ? 0 : 1;
}

try {
  process.exitCode = main();
} catch (error) {
  console.error(
    `build-wallet: ${error instanceof Error ? error.message : String(error)}`,
  );
  process.exitCode = 1;
}
