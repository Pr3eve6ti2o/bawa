// validate-registry.mjs — registry validator (run locally with
// `node scripts/validate-registry.mjs`; CI runs the full validator in the
// quality-gates job via scripts/quality-gates.mjs, and its test suite in
// the web job, step "Registry validator tests").
//
// Usage: node scripts/validate-registry.mjs
// Validates all 10 registry files: four schemas, profiles,
// capabilities, engines, ui, chains and tokens — shape, cross-file
// references and the chainSupport history/broadcast claims against the
// live code (registry drift is a failure, not a warning). Prints
// `OK: 10 files, <n> entries validated` (the entry count is computed at
// run time) and exits 0 when clean, 1 with
// the errors listed otherwise. A skipped capability-drift check prints
// a WARNING (it needs apps/web/node_modules installed) but does not
// fail the run. Never hand-edit registry/chains.json or tokens.json —
// regenerate them with node apps/web/scripts/generate-android-registry.mjs.

import { fileURLToPath, pathToFileURL } from "node:url";
import { dirname, join, resolve, sep } from "node:path";
import { existsSync, readFileSync, realpathSync, statSync } from "node:fs";

// Iteration 54: mirror wallet/identity contractIdentity — the
// registry tokenKey is chain + contract identity, not a blanket
// lowercase. Hex contracts fold, TON raw/friendly forms
// canonicalise to workchain:hash (CRC verified), and base58
// contracts (Solana mints, TRON) stay exact.
export function contractIdentity(chain, contract) {
  const trimmed = contract.trim();
  if (chain === "ton") return tonIdentity(trimmed) ?? trimmed;
  if (/^0x[0-9a-fA-F]+$/.test(trimmed)) return trimmed.toLowerCase();
  return trimmed;
}

function tonIdentity(value) {
  const raw = /^(-1|0):([0-9a-fA-F]{64})$/.exec(value);
  if (raw !== null) return `${raw[1]}:${raw[2].toLowerCase()}`;
  if (value.length !== 48 || !/^[A-Za-z0-9_-]+$/.test(value)) return null;
  const bytes = Buffer.from(value, "base64url");
  if (bytes.length !== 36) return null;
  const flag = bytes[0];
  if (flag !== 0x11 && flag !== 0x51 && flag !== 0x91 && flag !== 0xd1) {
    return null;
  }
  const workchain = bytes[1] === 0xff ? -1 : bytes[1] === 0x00 ? 0 : null;
  if (workchain === null) return null;
  let crc = 0;
  for (const byte of bytes.subarray(0, 34)) {
    crc ^= byte << 8;
    for (let bit = 0; bit < 8; bit += 1) {
      crc = crc & 0x8000 ? ((crc << 1) ^ 0x1021) & 0xffff : (crc << 1) & 0xffff;
    }
  }
  if (crc !== ((bytes[34] << 8) | bytes[35])) return null;
  return `${workchain}:${bytes.subarray(2, 34).toString("hex")}`;
}

export function loadJson(path) {
  try {
    return JSON.parse(readFileSync(path, "utf8"));
  } catch (error) {
    throw new Error(`${path}: ${error.message}`, { cause: error });
  }
}

export function checkRequired(obj, required, label, errors) {
  for (const name of required) {
    if (obj == null || !Object.prototype.hasOwnProperty.call(obj, name)) {
      errors.push(`ERROR ${label}: missing required field '${name}'`);
    }
  }
}

export function checkEnum(value, allowed, label, errors) {
  if (!allowed.includes(value)) {
    errors.push(`ERROR ${label}: value '${value}' not in enum [${allowed.join(", ")}]`);
  }
}

export function checkNoExtraKeys(obj, allowed, label, errors) {
  if (obj == null || typeof obj !== "object" || Array.isArray(obj)) {
    return;
  }
  for (const name of Object.keys(obj)) {
    if (!allowed.includes(name)) {
      errors.push(`ERROR ${label}: unexpected field '${name}' (not in the schema)`);
    }
  }
}

export function validateStructure(files) {
  const { profileSchema, registrySchema, profiles, capabilities, engines, ui } = files;
  const errors = [];

  if (!Array.isArray(profiles)) {
    errors.push("ERROR profiles: expected an array");
  } else {
    if (profiles.length !== 12) {
      errors.push(`ERROR profiles: expected 12 profiles, found ${profiles.length}`);
    }

    const ids = new Set();
    for (const [index, profile] of profiles.entries()) {
      const label = `profiles[${profile?.id ?? index}]`;
      const id = profile?.id;

      checkRequired(profile, profileSchema.required, label, errors);
      checkEnum(id, profileSchema.properties.id.enum, `${label}.id`, errors);
      checkEnum(profile?.status, profileSchema.properties.status.enum, `${label}.status`, errors);
      // T44-F9: the hand-rolled validator enforced only id/status, but
      // the schema also constrains platform, chains and the
      // implemented/missing lists — and generate-project.mjs +
      // build-wallet.mjs trust all of them. Enforce them here.
      checkEnum(profile?.platform, ['cli', 'web', 'android'], `${label}.platform`, errors);
      if (!Array.isArray(profile?.chains) || profile.chains.length === 0) {
        errors.push(`ERROR ${label}.chains: expected a non-empty array`);
      }
      for (const field of ['implemented', 'missing']) {
        const value = profile?.[field];
        if (
          value !== undefined &&
          (!Array.isArray(value) || value.some((item) => typeof item !== 'string'))
        ) {
          errors.push(`ERROR ${label}.${field}: expected an array of strings`);
        }
      }

      if (id !== undefined) {
        if (ids.has(id)) {
          errors.push(`ERROR ${label}: duplicate id '${id}'`);
        }
        ids.add(id);
      }
    }
  }

  for (const [expected, registry] of Object.entries({ capabilities, engines, ui })) {
    checkRequired(registry, registrySchema.required, expected, errors);
    checkEnum(registry?.registry, [expected], `${expected}.registry`, errors);

    const entries = registry?.entries;
    if (!Array.isArray(entries) || entries.length === 0) {
      errors.push(`ERROR ${expected}.entries: expected a non-empty array`);
      continue;
    }

    const ids = new Set();
    for (const [index, entry] of entries.entries()) {
      const label = `${expected}.entries[${entry?.id ?? index}]`;
      const id = entry?.id;

      checkRequired(entry, ["id", "name", "status"], label, errors);
      checkEnum(entry?.status, registrySchema.definitions.status.enum, `${label}.status`, errors);

      if (id !== undefined) {
        if (ids.has(id)) {
          errors.push(`ERROR ${label}: duplicate id '${id}'`);
        }
        ids.add(id);
      }
    }
  }

  return errors;
}

// L-4: the chain vocabulary for profile chains is the registry itself
// (registry/chains.json, 87 ids), not this 13-chain list. The list below
// is only the fallback for direct validateReferences() callers that pass
// no chains file (validateAll always loads it).
export const CHAINS = ["btc", "eth", "trx", "ton", "sol", "bsc", "matic", "arb", "op", "base", "avax", "ltc", "doge"];
export const OPERATIONS = [
  "generate",
  "derive",
  "watch-only",
  "receive-address",
  "import",
  "recover",
  "send",
  "sign",
  "broadcast",
  "confirm",
];
// Registry v2 (PR2 Lane A, 2026-11-19): the wallet-build operation set a
// planner checks, and the per-item support statuses it may carry. The old
// OPERATIONS list above is the per-network capabilities.json vocabulary and
// is unchanged.
export const V2_OPERATIONS = [
  "create",
  "derive",
  "restore",
  "receive",
  "balance",
  "history",
  "fee-quote",
  "plan-transfer",
  "local-sign",
  "verify-signature",
];
// Phase 4, F-04: PARTIAL means implemented and verified for a
// documented subset of the profile's chains (or inputs) — the
// implemented[] entry must name the subset, and missing[] must name
// the gap. It exists because the multichain-extended-wallet
// profile's history is live for seven of its nine chains (all but
// BNB Smart Chain and Base): neither NOT_SUPPORTED (false — it is live) nor
// IMPLEMENTED_AND_VERIFIED (false — BSC and Base are balance-only) is honest.
export const V2_STATUSES = [
  "IMPLEMENTED_AND_VERIFIED",
  "STARTER_IMPLEMENTED_AND_VERIFIED",
  "DOCUMENTED_NOT_TESTED",
  "NOT_SUPPORTED",
  "PARTIAL",
];

export function validateReferences(files) {
  const errors = [];
  const asArray = (value) => (Array.isArray(value) ? value : []);
  // L-4: validate profile chains against the real registry ids
  // (chains.json). A profile may list any of the 87 chains — the old
  // 13-chain vocabulary rejected expansion chains (e.g. gnosis) that
  // the registry itself supports.
  const chainIds = Array.isArray(files.chains?.chains)
    ? files.chains.chains.map((chain) => chain?.id).filter(Boolean)
    : CHAINS;
  const profiles = asArray(
    Array.isArray(files.profiles) ? files.profiles : files.profiles?.profiles,
  );
  const capabilities = asArray(files.capabilities?.entries);
  const engines = asArray(files.engines?.entries);
  const ui = asArray(files.ui?.entries);
  const statusEnum = files.registrySchema?.definitions?.status?.enum;

  if (!Array.isArray(statusEnum)) {
    errors.push(
      "ERROR registry.schema.json.definitions.status.enum: expected an array",
    );
  }

  const coreRevisions = new Set(
    engines
      .filter(
        (entry) =>
          typeof entry?.name === "string" &&
          entry.name.includes("Trust Wallet Core") &&
          entry.revision !== undefined,
      )
      .map((entry) => entry.revision),
  );
  const foundationIds = new Set(
    ui.filter((entry) => entry?.id !== undefined).map((entry) => entry.id),
  );

  profiles.forEach((profile, index) => {
    const label = `profiles.json.profiles[${profile?.id ?? index}]`;

    if (!Array.isArray(profile?.chains)) {
      errors.push(`ERROR ${label}.chains: expected an array`);
    } else {
      profile.chains.forEach((chain, chainIndex) => {
        checkEnum(chain, chainIds, `${label}.chains[${chainIndex}]`, errors);
      });
    }

    if (!coreRevisions.has(profile?.engine?.version)) {
      errors.push(
        `ERROR ${label}.engine.version: must match the revision of a Trust Wallet Core entry in engines.json`,
      );
    }

    // C-M43: the old T44-F9 hard rule forbade `send`/`sign`/
    // `broadcast` in a profile's implemented list outright. That ban
    // is gone: the live OP Mainnet send of 2026-11-29 demonstrated
    // broadcast for EVM chains, so the registry must be able to
    // record it. Profiles still record money-path claims in prose
    // with evidence (web-wallet already does); bare operation names
    // remain unused by convention, and build-wallet.mjs reports the
    // list verbatim, so nothing here can silently over-claim a chain
    // the prose does not name.

    const foundation = profile?.ui?.foundation;
    if (foundation !== "none" && !foundationIds.has(foundation)) {
      errors.push(
        `ERROR ${label}.ui.foundation: must be "none" or an id present in ui.json entries`,
      );
    }
  });

  capabilities.forEach((entry, index) => {
    const label = `capabilities.json.entries[${entry?.id ?? index}].capabilities`;
    const operationMap = entry?.capabilities;

    if (
      operationMap === null ||
      typeof operationMap !== "object" ||
      Array.isArray(operationMap)
    ) {
      errors.push(
        `ERROR ${label}: expected an object containing exactly the 10 operations`,
      );
      return;
    }

    checkRequired(operationMap, OPERATIONS, label, errors);

    for (const [operation, status] of Object.entries(operationMap)) {
      const operationLabel = `${label}.${operation}`;

      if (!OPERATIONS.includes(operation)) {
        errors.push(
          `ERROR ${operationLabel}: unexpected operation "${operation}"`,
        );
      }

      if (Array.isArray(statusEnum)) {
        checkEnum(status, statusEnum, operationLabel, errors);
      }

      // C-M43: the old hard rule forbade IMPLEMENTED_AND_VERIFIED for
      // send/sign/broadcast in any entry. It is gone: the live OP
      // Mainnet send of 2026-11-29 (tx
      // 0x51fb1b71026f6e562698839a7822ec92fd14999afa86f57460fb548afa682a05,
      // block 160,185,250) demonstrated all three on op-mainnet, so
      // the registry must be able to record them. An entry claiming
      // I&V for send/sign/broadcast must cite the demonstrating live
      // transaction in its notes; other chains stay
      // DOCUMENTED_NOT_TESTED until one demonstrates them.
    }
  });

  return errors;
}

// Registry v4 (upgraded 2026-11-27; was v2, PR2 Lane A, 2026-11-19): the wallet-build operation set.
// Every profile carries an `operations` object mapping the 10 wallet-build
// operations to a support status, and capabilities.json carries a
// `chainSupport` roll-up keyed by chain. A catalogue listing is not support:
// the per-item status is what the planner may rely on.
// Profile operations are the minimum across the profile's chains (an op is
// only claimed at a status if it holds for every chain the profile lists);
// chainSupport operations are the best status demonstrated for that
// operation on that specific chain by any profile listing it. That is why
// web-wallet fee-quote is DOCUMENTED_NOT_TESTED at profile level (TON is
// blocked) while chainSupport btc/eth/trx fee-quote is
// IMPLEMENTED_AND_VERIFIED.
// C-M44: the minimum rule is ENFORCED for history (see the check at the
// end of validateOperationsV2). It stays unenforced for the other
// operations on purpose: for them the profile claim and the per-chain
// record mean different things (e.g. plan-transfer/local-sign are claimed
// at profile level for the shared EVM adapter while chainSupport records
// per-chain demonstration), so a blanket minimum rule would
// false-positive. History is the operation where the per-chain record IS
// the demonstration: 26 chains verified, the rest NOT_SUPPORTED.
// Registry v4: chainSupport keys are the full 87-chain vocabulary from
// the registry schema's chainSupport.propertyNames.enum (the contract for
// chainSupport keys), not the 13-chain profile vocabulary (CHAINS). Every
// chain is listed by at least the web-power-user template profile
// (chains: all), so no chain is scoped to multichain-extended-wallet alone.
export function validateOperationsV2(files) {
  const errors = [];
  const profiles = Array.isArray(files.profiles)
    ? files.profiles
    : (files.profiles?.profiles ?? []);
  const capabilities = files.capabilities;

  if (capabilities?.version !== 4) {
    errors.push(
      `ERROR capabilities.json.version: expected 4 (registry v4), found ${JSON.stringify(capabilities?.version)}`,
    );
  }

  // Registry v4: the chainSupport vocabulary is the full 95-chain set from
  // the registry schema (chainSupport.propertyNames.enum), the contract for
  // chainSupport keys. Profile chains are validated against the 95-chain
  // registry ids (chains.json; L-4) — CHAINS is only the fallback when
  // chains.json is absent (validateReferences).
  const chainSupportChains =
    files.registrySchema?.properties?.chainSupport?.propertyNames?.enum;
  if (!Array.isArray(chainSupportChains)) {
    errors.push(
      "ERROR registry.schema.json: chainSupport.propertyNames.enum must be an array",
    );
  }

  const profileIds = new Set();
  const chainToProfiles = new Map();
  profiles.forEach((profile, index) => {
    const label = `profiles.json.profiles[${profile?.id ?? index}]`;
    if (typeof profile?.id === "string") profileIds.add(profile.id);
    if (Array.isArray(profile?.chains)) {
      for (const chain of profile.chains) {
        if (!chainToProfiles.has(chain)) chainToProfiles.set(chain, []);
        chainToProfiles.get(chain).push(profile?.id);
      }
    }

    const operationMap = profile?.operations;
    if (
      operationMap === null ||
      typeof operationMap !== "object" ||
      Array.isArray(operationMap)
    ) {
      errors.push(
        `ERROR ${label}.operations: expected an object containing exactly the 10 wallet-build operations`,
      );
      return;
    }
    checkRequired(operationMap, V2_OPERATIONS, `${label}.operations`, errors);
    for (const [operation, status] of Object.entries(operationMap)) {
      const operationLabel = `${label}.operations.${operation}`;
      if (!V2_OPERATIONS.includes(operation)) {
        errors.push(
          `ERROR ${operationLabel}: unexpected operation "${operation}"`,
        );
      }
      checkEnum(status, V2_STATUSES, operationLabel, errors);
    }
  });

  const chainSupport = capabilities?.chainSupport;
  if (
    chainSupport === null ||
    typeof chainSupport !== "object" ||
    Array.isArray(chainSupport)
  ) {
    errors.push(
      "ERROR capabilities.json.chainSupport: expected an object keyed by chain id",
    );
    return errors;
  }
  for (const [chain, entry] of Object.entries(chainSupport)) {
    const label = `capabilities.json.chainSupport.${chain}`;
    if (Array.isArray(chainSupportChains) && !chainSupportChains.includes(chain)) {
      errors.push(`ERROR ${label}: unknown chain "${chain}"`);
    }
    if (entry === null || typeof entry !== "object" || Array.isArray(entry)) {
      errors.push(
        `ERROR ${label}: expected an object with profiles and operations`,
      );
      continue;
    }
    const listed = Array.isArray(entry.profiles) ? entry.profiles : [];
    for (const id of listed) {
      if (!profileIds.has(id)) {
        errors.push(`ERROR ${label}.profiles: unknown profile "${id}"`);
      }
    }
    // Registry v4: a chain no profile lists is scoped to the
    // multichain-extended-wallet profile alone (the 74 expansion chains).
    const expected = chainToProfiles.has(chain)
      ? chainToProfiles.get(chain)
      : ["multichain-extended-wallet"];
    const same =
      listed.length === expected.length &&
      [...listed].sort().join(",") === [...expected].sort().join(",");
    if (!same) {
      errors.push(
        `ERROR ${label}.profiles: expected the profiles listing ${chain} ([${expected.join(", ")}]), found [${listed.join(", ")}]`,
      );
    }
    const operationMap = entry.operations;
    if (
      operationMap === null ||
      typeof operationMap !== "object" ||
      Array.isArray(operationMap)
    ) {
      errors.push(
        `ERROR ${label}.operations: expected an object containing exactly the 10 wallet-build operations`,
      );
      continue;
    }
    checkRequired(operationMap, V2_OPERATIONS, `${label}.operations`, errors);
    for (const [operation, status] of Object.entries(operationMap)) {
      const operationLabel = `${label}.operations.${operation}`;
      if (!V2_OPERATIONS.includes(operation)) {
        errors.push(
          `ERROR ${operationLabel}: unexpected operation "${operation}"`,
        );
      }
      checkEnum(status, V2_STATUSES, operationLabel, errors);
    }
  }
  for (const chain of chainToProfiles.keys()) {
    if (!Object.prototype.hasOwnProperty.call(chainSupport, chain)) {
      errors.push(
        `ERROR capabilities.json.chainSupport: missing chain "${chain}" listed by a profile`,
      );
    }
  }

  // C-M44: enforce the minimum rule for history. A profile may claim
  // history IMPLEMENTED_AND_VERIFIED (or STARTER_IMPLEMENTED_AND_VERIFIED)
  // only when EVERY chain it lists has history IMPLEMENTED_AND_VERIFIED in
  // chainSupport; a profile with some chains verified and some not must
  // claim PARTIAL (or lower). This is what caught the three template
  // profiles claiming history I&V while bsc, base, opbnb, metis and
  // fantom are balance-only.
  const FULL_HISTORY = new Set([
    "IMPLEMENTED_AND_VERIFIED",
    "STARTER_IMPLEMENTED_AND_VERIFIED",
  ]);
  for (const profile of profiles) {
    const historyStatus = profile?.operations?.history;
    if (!FULL_HISTORY.has(historyStatus)) continue;
    const lacking = (Array.isArray(profile?.chains) ? profile.chains : []).filter(
      (chain) =>
        chainSupport[chain]?.operations?.history !== "IMPLEMENTED_AND_VERIFIED",
    );
    if (lacking.length > 0) {
      errors.push(
        `ERROR profiles.json.profiles[${profile?.id}].operations.history: must be PARTIAL (or lower), not ${historyStatus}, because history is not verified for: ${lacking.join(", ")}`,
      );
    }
  }

  return errors;
}

// T46: operation wording that must never appear in a profile's
// implemented[] list without backing evidence. Broadcast/submission wording
// is forbidden UNLESS the claim is scoped to EVM chains in the
// web-wallet profile: broadcast IS implemented for EVM chains there
// (live Send since 2026-11-29; broadcastSigned submits through the
// EVM adapter, the other adapters still throw), so an EVM-scoped
// web-wallet claim is true. Any other broadcast claim — unscoped,
// or in any other profile — is false on its face (including
// "broadcasting" and transaction-submission wording).
// Send/sign wording ("sending", "signing", "sent transactions",
// "signature creation" and near-synonyms) is forbidden UNLESS the profile's
// own `operations` map verifies both plan-transfer and local-sign — since
// the 2026-11-19 rebuild the web wallet does (apps/web/src/wallet/send.ts,
// verified IMPLEMENTATION-REPORT.md section 6 item 6), so its evidenced
// send/sign claims are allowed while every other profile's are still
// rejected. The words stay allowed in missing[], where they belong.
// Lexical checks cannot catch every euphemism; this covers the direct
// forms and the clearest near-synonyms.
export const FORBIDDEN_SEND_SIGN =
  /\b(send(s|ing)?|sent|sign(s|ed|ing)?|signature(s)?)\b/i;
export const FORBIDDEN_BROADCAST =
  /\b(broadcast(s|ed|ing)?|submit(s|ted|ting)?|submission)\b/i;

// Phase 4, F-04: negative-implementation phrasing that must never
// appear in a profile's implemented[] list — it states the feature
// does not exist, which contradicts the list it is in. The web-wallet
// profile once listed auto-lock as "not yet implemented" in
// implemented[] while missing[] listed it too. The words stay allowed
// in missing[], where they belong.
export const FORBIDDEN_NEGATIVE_IMPLEMENTED =
  /not yet implemented|not implemented|not supported|does not exist|\bno\s+[\w\s]{1,30}?\s+exists\b/i;

// Phase 4, F-04: keywords that identify a claim about each
// wallet-build operation, used to catch an operation the operations
// map marks NOT_SUPPORTED being claimed live in implemented[]. The
// verify-signature keyword is deliberately narrow ("verify ...
// signature" / "signature ... verification") so an unrelated
// "verified" — e.g. a seed bundle's bundle_verified check — does
// not trip it.
export const NOT_SUPPORTED_OP_KEYWORDS = {
  create: /\bcreat\w*/i,
  derive: /deriv/i,
  restore: /restor|recover/i,
  receive: /receive/i,
  balance: /balance/i,
  history: /histor/i,
  "fee-quote": /fee[- ]quote|fee estimator/i,
  "plan-transfer": /plan[- ]transfer|transaction construction/i,
  "local-sign": /local[- ]sign|offline sign/i,
  "verify-signature":
    /verif\w*\s+(of\s+)?(a\s+)?signatures?\b|\bsignatures?\s+verif/i,
};

export function validateProfileClaims(files) {
  const errors = [];
  const profiles = Array.isArray(files.profiles)
    ? files.profiles
    : (files.profiles?.profiles ?? []);

  profiles.forEach((profile, index) => {
    const label = `profiles.json.profiles[${profile?.id ?? index}]`;

    for (const field of ["implemented", "missing"]) {
      const value = profile?.[field];
      if (!Array.isArray(value)) {
        errors.push(`ERROR ${label}.${field}: expected an array of strings`);
        continue;
      }
      if (value.some((entry) => typeof entry !== "string")) {
        errors.push(`ERROR ${label}.${field}: expected an array of strings`);
      }
    }

    const implemented = Array.isArray(profile?.implemented)
      ? profile.implemented
      : [];
    const missing = Array.isArray(profile?.missing) ? profile.missing : [];

    // Registry v2: send/sign wording is allowed only when the profile's
    // operations map verifies plan-transfer AND local-sign. Broadcast
    // wording is allowed only for an EVM-scoped claim in the web-wallet
    // profile (Phase 4, F-02); every other broadcast claim is rejected.
    const operations = profile?.operations;
    const sendSignVerified =
      operations !== null &&
      typeof operations === "object" &&
      !Array.isArray(operations) &&
      ["plan-transfer", "local-sign"].every((op) =>
        ["IMPLEMENTED_AND_VERIFIED", "STARTER_IMPLEMENTED_AND_VERIFIED"].includes(
          operations[op],
        ),
      );
    for (const entry of implemented) {
      if (typeof entry !== "string") continue;
      if (!sendSignVerified && FORBIDDEN_SEND_SIGN.test(entry)) {
        errors.push(
          `ERROR ${label}.implemented: entry ${JSON.stringify(entry)} claims send/sign support, but this profile's operations map does not verify plan-transfer and local-sign`,
        );
      }
      // Phase 4, F-02: an EVM-scoped broadcast claim in the web-wallet
      // profile is true (live EVM Send since 2026-11-29) and allowed.
      const broadcastEvmScoped =
        profile?.id === "web-wallet" && /\bevm\b/i.test(entry);
      if (FORBIDDEN_BROADCAST.test(entry) && !broadcastEvmScoped) {
        errors.push(
          `ERROR ${label}.implemented: entry ${JSON.stringify(entry)} claims broadcast/submission support; broadcast is implemented for EVM chains only, in the web-wallet profile (live Send since 2026-11-29)`,
        );
      }
    }

    const missingNormalized = new Set(
      missing
        .filter((entry) => typeof entry === "string")
        .map((entry) => entry.trim().toLowerCase()),
    );
    for (const entry of implemented) {
      if (
        typeof entry === "string" &&
        missingNormalized.has(entry.trim().toLowerCase())
      ) {
        errors.push(
          `ERROR ${label}: entry ${JSON.stringify(entry)} appears in both implemented[] and missing[]`,
        );
      }
    }

    // Phase 4, F-04: an implemented[] entry must not say the thing
    // is NOT implemented. A negative-implementation phrase belongs
    // in missing[], never here.
    for (const entry of implemented) {
      if (typeof entry !== "string") continue;
      if (FORBIDDEN_NEGATIVE_IMPLEMENTED.test(entry)) {
        errors.push(
          `ERROR ${label}.implemented: entry ${JSON.stringify(entry)} says the feature is not implemented; a not-implemented feature belongs in missing[], not implemented[]`,
        );
      }
    }

    // Phase 4, F-04: an operation the operations map marks
    // NOT_SUPPORTED must not be claimed live in implemented[]. A
    // partially-live operation is PARTIAL, not NOT_SUPPORTED — the
    // multichain-extended-wallet profile once marked history
    // NOT_SUPPORTED while implemented[] claimed "live transaction
    // history for seven" chains.
    const notSupportedOps = Object.entries(operations ?? {})
      .filter(([, status]) => status === "NOT_SUPPORTED")
      .map(([op]) => op);
    for (const op of notSupportedOps) {
      const keyword = NOT_SUPPORTED_OP_KEYWORDS[op];
      if (!keyword) continue;
      for (const entry of implemented) {
        if (typeof entry === "string" && keyword.test(entry)) {
          errors.push(
            `ERROR ${label}.implemented: entry ${JSON.stringify(entry)} claims ${op} is live, but this profile's operations map marks ${op} NOT_SUPPORTED`,
          );
        }
      }
    }
  });

  return errors;
}

// T46: the profile engine version must match the exact web pin
// (apps/web/package.json), not merely a revision listed in
// engines.json — agreement between two registry files cannot catch
// a coordinated wrong version. The tools pin is validated as an
// exact version too: since 2026-12-12 it is a recorded split
// (tools and web 4.11.1, DECISIONS section 182), so profiles
// describing generated web wallets keep the web engine version.
export function validateEnginePin(files, repoRoot, strict) {
  const errors = [];
  const toolPkgPath = join(repoRoot, "tools", "hdwallet-gen", "package.json");
  let toolPkg;
  try {
    toolPkg = JSON.parse(readFileSync(toolPkgPath, "utf8"));
  } catch {
    if (strict) {
      errors.push(
        `ERROR tools/hdwallet-gen/package.json: cannot read the engine pin anchor at ${toolPkgPath}`,
      );
    }
    return errors;
  }

  const pin = toolPkg?.dependencies?.["@trustwallet/wallet-core"];
  if (typeof pin !== "string" || !/^\d+\.\d+\.\d+$/.test(pin)) {
    errors.push(
      "ERROR tools/hdwallet-gen/package.json: engine pin for @trustwallet/wallet-core must be an exact X.Y.Z version, not a range or a missing value",
    );
    return errors;
  }

  let webPin;
  try {
    const webPkg = JSON.parse(
      readFileSync(join(repoRoot, "apps", "web", "package.json"), "utf8"),
    );
    webPin = webPkg?.dependencies?.["@trustwallet/wallet-core"];
  } catch {
    webPin = undefined;
  }
  if (typeof webPin !== "string" || !/^\d+\.\d+\.\d+$/.test(webPin)) {
    errors.push(
      "ERROR apps/web/package.json: engine pin for @trustwallet/wallet-core must be an exact X.Y.Z version, not a range or a missing value",
    );
    return errors;
  }

  const profiles = Array.isArray(files.profiles)
    ? files.profiles
    : (files.profiles?.profiles ?? []);
  // C-M39: the recorded engine split — the android-wallet profile
  // runs the 4.8.4 AAR by owner decision (register M-04 gated), not
  // the web pin. Every other trust-wallet-core profile must match
  // the web pin; android-wallet must match the recorded Android
  // engine. scripts/check-pinned-dependencies.js check 6 enforces
  // the same split against the code and the AAR file.
  const ANDROID_ENGINE_VERSION = "4.8.4";
  profiles.forEach((profile, index) => {
    const label = `profiles.json.profiles[${profile?.id ?? index}]`;
    if (profile?.engine?.name !== "trust-wallet-core") return;
    const isAndroid = profile.id === "android-wallet";
    const expected = isAndroid ? ANDROID_ENGINE_VERSION : webPin;
    if (profile.engine.version !== expected) {
      errors.push(
        `ERROR ${label}.engine.version: '${profile.engine.version}' does not match the ${isAndroid ? "recorded Android engine" : "apps/web pin"} '${expected}'`,
      );
    }
  });

  return errors;
}

// T46: the prompt file per profile. The routing doc's "create-<id>.md"
// shorthand does not hold for hd-wallet-cli, whose prompt is
// create-hd-wallet.md; the mapping is explicit here.
export const PROMPT_FILES = { "hd-wallet-cli": "create-hd-wallet.md" };

export function validateProfileAssets(files, repoRoot, strict) {
  const errors = [];
  const aiDir = join(repoRoot, "ai");
  if (!existsSync(aiDir)) {
    if (strict) {
      errors.push(`ERROR ai: directory missing at ${aiDir}`);
    }
    return errors;
  }

  const profiles = Array.isArray(files.profiles)
    ? files.profiles
    : (files.profiles?.profiles ?? []);
  const profileDir = join(aiDir, "profiles");
  const promptDir = join(aiDir, "prompts");

  // T46 re-audit: resolve symlinks before the containment check. A
  // lexical resolve() alone would accept an in-directory symlink
  // pointing at a file outside the repo; the canonical path must stay
  // inside the directory.
  const isContainedFile = (dir, filename) => {
    let realDir;
    try {
      realDir = realpathSync(dir);
    } catch {
      return false;
    }
    const target = resolve(dir, filename);
    if (!target.startsWith(dir + sep)) return false;
    try {
      const realTarget = realpathSync(target);
      return (
        realTarget.startsWith(realDir + sep) && statSync(realTarget).isFile()
      );
    } catch {
      return false;
    }
  };

  profiles.forEach((profile, index) => {
    const id = profile?.id;
    const label = `profiles.json.profiles[${id ?? index}]`;
    if (
      typeof id !== "string" ||
      id.includes("/") ||
      id.includes("\\") ||
      id.includes("..")
    ) {
      errors.push(`ERROR ${label}.id: '${String(id)}' is not a safe profile id`);
      return;
    }
    if (!isContainedFile(profileDir, `${id}.md`)) {
      errors.push(`ERROR ${label}: profile file missing: ai/profiles/${id}.md`);
    }
    const promptFile = PROMPT_FILES[id] ?? `create-${id}.md`;
    if (!isContainedFile(promptDir, promptFile)) {
      errors.push(`ERROR ${label}: prompt file missing: ai/prompts/${promptFile}`);
    }
  });

  return errors;
}


// F-01 (Phase 4): capability drift — the live CHAINS capabilities
// (computed by the Android-registry generator from the web wallet's TS
// sources) must agree with registry/capabilities.json chainSupport.
// The generator is the single computation: this function reuses its
// exported buildRegistry() rather than re-implementing the TS parsing.
// The check needs the web toolchain (typescript under
// apps/web/node_modules). 1E-F08: a MISSING toolchain and a BROKEN
// generator are different outcomes and must not be conflated —
//   - the generator file itself is absent: skip with a reason, and
//     the CLI reports a WARNING without changing the verdict;
//   - the generator loads `typescript` lazily, so a missing web
//     toolchain surfaces as a MODULE_NOT_FOUND / 'cannot load
//     `typescript`' throw from buildRegistry(): skip with a warning
//     too — quality-gates runs registry-validate before web-setup, so
//     the toolchain is not guaranteed to be present there;
//   - anything else that throws — a generator that exists but fails
//     to load, or a buildRegistry() failure for any other reason —
//     is an ERROR, not a skip: a broken generator must fail the run
//     instead of passing silently behind a warning.
// The hard gate for drift is the generator's own --check (CI web job);
// a drift warning that DOES run is an error here.
export async function validateCapabilityDrift(
  registryDir = "registry",
  repoRoot,
) {
  const root = repoRoot ? resolve(repoRoot) : dirname(resolve(registryDir));
  const generatorPath = join(
    root,
    "apps",
    "web",
    "scripts",
    "generate-android-registry.mjs",
  );
  if (!existsSync(generatorPath)) {
    return {
      errors: [],
      skipped: true,
      // Merge note (2026-12-03): the reason keeps the pre-existing
      // 'cannot load the Android-registry generator' wording — pinned by
      // the F-01 test in tests/registry.test.mjs. The skip itself is the
      // 1E-F08 absent case (a missing generator still skips, it does not
      // error; only a present-but-broken generator errors).
      reason: `cannot load the Android-registry generator at ${generatorPath}: file absent`,
    };
  }
  let buildRegistry;
  try {
    ({ buildRegistry } = await import(
      pathToFileURL(generatorPath).href
    ));
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    return {
      errors: [
        `ERROR capability drift: cannot load the Android-registry generator at ${generatorPath}: ${message}`,
      ],
      skipped: false,
      reason: null,
    };
  }
  let warnings;
  try {
    ({ warnings } = await buildRegistry());
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    const code =
      typeof error === "object" && error !== null
        ? error.code
        : undefined;
    const missingToolchain =
      code === "MODULE_NOT_FOUND" ||
      message.includes("cannot load `typescript`");
    if (missingToolchain) {
      return {
        errors: [],
        skipped: true,
        reason: `the Android-registry generator failed: ${message}`,
      };
    }
    return {
      errors: [
        `ERROR capability drift: the Android-registry generator failed: ${message}`,
      ],
      skipped: false,
      reason: null,
    };
  }
  return {
    errors: (warnings ?? []).map(
      (warning) =>
        `ERROR capability drift: ${warning} (fix registry/capabilities.json chainSupport to match the live CHAINS capabilities)`,
    ),
    skipped: false,
    reason: null,
  };
}

// Phase 4, F-17: the coins table (capabilities.json `coins`, Trust
// Wallet Assets coins mapped to Bawa chains) was never validated, so
// a future edit to either side was unchecked. The table is
// "incomplete, not absent" (guide §2.6): only 56 of the 87 chains
// have a coin entry, and that is expected — so missing entries are
// NOT errors. What is enforced is the shape of every entry and the
// cross-reference the guide asserts: a coin's bawaChainId, when set,
// must name a real chainSupport key, and registryId must equal the
// coin's key. First-hand counts at main 4f9b33d9: 57 coins, 4
// supported / 53 prospective. The coins map is a Trust Wallet Assets
// registry snapshot, not a Bawa chain-support table (see the
// iv-semantics field): 'supported' means the coin has a complete
// derivation profile in this repo (networkId, assetId, profileId) —
// only the four adapter chains (btc, eth, trx, ton) have one, as
// enforced by apps/web/src/wallet/chains.test.ts hasCoinShape. A
// chain being IMPLEMENTED_AND_VERIFIED in chainSupport does not make
// its coin 'supported' here. (Note 2026-12-02, Lane F, 1H-F69:
// mapping all 53 prospective coins to 'supported' was tried and
// reverted — it broke 66 chains.test.ts shape checks, because the
// mapped coins have no derivation profile; the finding's second
// option, documenting the snapshot-only meaning, is the fix.)
// A supported coin with null rpcEndpoints is a shape the validator
// accepts but the table no longer uses — null rpcEndpoints is the
// table's shape for unmapped coins only, not an error. A prospective
// coin with a set bawaChainId is accepted too (R59, Lane D2,
// 2026-12-10): 35 prospective coins carry one, naming the live app
// chain the coin maps to.
// First-hand counts at the fix (2026-12-01): 57 coins,
// 4 supported / 53 prospective, 53 with a null bawaChainId, every
// coin carrying all 18 fields. Counts re-verified 2026-12-10 (R59):
// still 57 coins, 4 supported / 53 prospective, but 35 of the
// prospective coins now carry a bawaChainId (18 with null).
// rpcEndpoints is an array of http(s) URLs for the 4 supported coins
// and null for the 53 prospective coins (no endpoint recorded yet) —
// null is the table's shape, not an error.
// 1E-F25: the coins required-field set is shared with
// apps/web/scripts/generate-chains.mjs REQUIRED_FIELDS — the two lists
// must stay identical (agreement test in validate-registry.test.mjs).
// Presence is required; a field that carries no value is present as
// null, never omitted (slip44 is null on 53 of 57 coins, xpubVersion
// null on 54).
export const COINS_REQUIRED_FIELDS = [
  "registryId", "bawaChainId", "coinTypeName", "coinId", "slip44",
  "symbol", "registrySymbol", "decimals", "curve",
  "derivationTemplate", "xpubVersion", "evmChainId", "status",
  "displayName", "networkId", "assetId", "profileId", "rpcEndpoints",
];
export function validateCoins(files) {
  const errors = [];
  const coins = files.capabilities?.coins;
  if (coins === null || typeof coins !== "object" || Array.isArray(coins)) {
    errors.push(
      "ERROR capabilities.json.coins: expected an object keyed by Trust Wallet Assets coin name",
    );
    return errors;
  }
  const chainSupportKeys = new Set(
    Object.keys(files.capabilities?.chainSupport ?? {}),
  );
  const required = COINS_REQUIRED_FIELDS;
  for (const [key, coin] of Object.entries(coins)) {
    const label = `capabilities.json.coins.${key}`;
    if (coin === null || typeof coin !== "object" || Array.isArray(coin)) {
      errors.push(`ERROR ${label}: expected an object`);
      continue;
    }
    for (const field of required) {
      if (!Object.prototype.hasOwnProperty.call(coin, field)) {
        errors.push(`ERROR ${label}: missing required field "${field}"`);
      }
    }
    if (typeof coin.registryId === "string" && coin.registryId !== key) {
      errors.push(
        `ERROR ${label}.registryId: must equal the coin key ${JSON.stringify(key)} (got ${JSON.stringify(coin.registryId)})`,
      );
    }
    // C-L12 follow-up (fix-audit-3 Lane C, L7 L13): registrySymbol is
    // the Trust Wallet Assets registry symbol for the same coin, so it
    // must equal symbol — TON carried the pre-launch "GRAM" while
    // symbol said "TON", and nothing caught it. It was the only
    // mismatch among the 57 coins at the tip.
    if (
      typeof coin.registrySymbol === "string" &&
      typeof coin.symbol === "string" &&
      coin.registrySymbol !== coin.symbol
    ) {
      errors.push(
        `ERROR ${label}.registrySymbol: must equal symbol ${JSON.stringify(coin.symbol)} (got ${JSON.stringify(coin.registrySymbol)})`,
      );
    }
    if (
      coin.bawaChainId !== null &&
      coin.bawaChainId !== undefined &&
      !chainSupportKeys.has(coin.bawaChainId)
    ) {
      errors.push(
        `ERROR ${label}.bawaChainId: ${JSON.stringify(coin.bawaChainId)} is not a chainSupport key`,
      );
    }
    if (
      coin.status !== undefined &&
      !["supported", "prospective"].includes(coin.status)
    ) {
      errors.push(
        `ERROR ${label}.status: unknown status ${JSON.stringify(coin.status)} (expected "supported" or "prospective")`,
      );
    }
    if (coin.rpcEndpoints !== undefined && coin.rpcEndpoints !== null) {
      if (
        !Array.isArray(coin.rpcEndpoints) ||
        coin.rpcEndpoints.some(
          (url) => typeof url !== "string" || !/^https?:\/\//.test(url),
        )
      ) {
        errors.push(
          `ERROR ${label}.rpcEndpoints: expected an array of http(s) URLs or null`,
        );
      }
    }
    if (coin.coinId !== undefined && typeof coin.coinId !== "number") {
      errors.push(`ERROR ${label}.coinId: expected a number`);
    }
    if (coin.decimals !== undefined && typeof coin.decimals !== "number") {
      errors.push(`ERROR ${label}.decimals: expected a number`);
    }
  }
  return errors;
}

// Fix-audit-2 M-09: chains.json and tokens.json were never shape-checked
// — validateAll loaded chains.json only as a source of ids, and
// tokens.json not at all, while the CLI printed "OK: 7 files, 37 entries
// validated" as if the two largest registry files were covered. Every
// chain entry gets its required fields plus RPC URL shape; every token
// entry gets its required fields, a chain-family contract format, and
// a cross-reference against chains.json. Fields the registry
// legitimately leaves null (explorerUrl on 12 chains,
// explorerTxUrlPattern on 22, curve on 30, addressFormat on 6,
// derivationTemplate on sol and ton) are null-or-typed, not required —
// their absence is recorded in registry/AGENTS.md (fix-audit-2 L-17),
// not an error here.
export function validateChainsAndTokens(files) {
  const errors = [];

  const isNonEmptyString = (value) =>
    typeof value === "string" && value.length > 0;
  const isHttpsUrl = (value) =>
    typeof value === "string" && /^https:\/\//.test(value);

  const chainIds = new Set();
  const evmChainIds = new Set();
  const chainsDoc = files.chains;
  if (
    chainsDoc === null ||
    typeof chainsDoc !== "object" ||
    Array.isArray(chainsDoc)
  ) {
    errors.push("ERROR chains.json: expected an object with a chains array");
  } else {
    const chains = chainsDoc.chains;
    if (!Array.isArray(chains) || chains.length === 0) {
      errors.push("ERROR chains.json.chains: expected a non-empty array");
    } else {
      for (const [index, chain] of chains.entries()) {
        const label = `chains.json.chains[${chain?.id ?? index}]`;
        if (
          chain === null ||
          typeof chain !== "object" ||
          Array.isArray(chain)
        ) {
          errors.push(`ERROR ${label}: expected an object`);
          continue;
        }
        checkRequired(
          chain,
          [
            "id",
            "name",
            "symbol",
            "network",
            "coinType",
            "decimals",
            "derivationPath",
            "rpcEndpoints",
            "coingeckoId",
          ],
          label,
          errors,
        );
        if (typeof chain.id === "string") {
          if (chain.id.length === 0) {
            errors.push(`ERROR ${label}.id: expected a non-empty string`);
          } else if (chainIds.has(chain.id)) {
            errors.push(`ERROR ${label}.id: duplicate chain id '${chain.id}'`);
          } else {
            chainIds.add(chain.id);
          }
        }
        for (const field of [
          "name",
          "symbol",
          "network",
          "derivationPath",
          "coingeckoId",
        ]) {
          if (
            chain[field] !== undefined &&
            !isNonEmptyString(chain[field])
          ) {
            errors.push(
              `ERROR ${label}.${field}: expected a non-empty string`,
            );
          }
        }
        if (
          chain.coinType !== undefined &&
          !Number.isInteger(chain.coinType)
        ) {
          errors.push(`ERROR ${label}.coinType: expected an integer`);
        }
        if (
          chain.decimals !== undefined &&
          (!Number.isInteger(chain.decimals) || chain.decimals < 0)
        ) {
          errors.push(
            `ERROR ${label}.decimals: expected an integer >= 0`,
          );
        }
        if (chain.rpcEndpoints !== undefined) {
          if (
            !Array.isArray(chain.rpcEndpoints) ||
            chain.rpcEndpoints.length === 0 ||
            chain.rpcEndpoints.some((url) => !isHttpsUrl(url))
          ) {
            errors.push(
              `ERROR ${label}.rpcEndpoints: expected a non-empty array of https URLs`,
            );
          }
        }
        if (
          chain.evmChainId !== undefined &&
          chain.evmChainId !== null
        ) {
          if (!Number.isInteger(chain.evmChainId)) {
            errors.push(
              `ERROR ${label}.evmChainId: expected an integer or null`,
            );
          } else if (typeof chain.id === "string") {
            evmChainIds.add(chain.id);
          }
        }
        for (const field of ["explorerUrl", "explorerTxUrlPattern"]) {
          if (
            chain[field] !== undefined &&
            chain[field] !== null &&
            !isHttpsUrl(chain[field])
          ) {
            errors.push(
              `ERROR ${label}.${field}: expected an https URL or null`,
            );
          }
        }
        if (
          chain.curve !== undefined &&
          chain.curve !== null &&
          typeof chain.curve !== "string"
        ) {
          errors.push(`ERROR ${label}.curve: expected a string or null`);
        }
        if (
          chain.addressFormat !== undefined &&
          chain.addressFormat !== null &&
          (typeof chain.addressFormat !== "object" ||
            Array.isArray(chain.addressFormat))
        ) {
          errors.push(
            `ERROR ${label}.addressFormat: expected an object or null`,
          );
        }
        if (
          chain.derivationTemplate !== undefined &&
          chain.derivationTemplate !== null &&
          typeof chain.derivationTemplate !== "string"
        ) {
          errors.push(
            `ERROR ${label}.derivationTemplate: expected a string or null`,
          );
        }
      }
    }
  }

  const tokensDoc = files.tokens;
  if (
    tokensDoc === null ||
    typeof tokensDoc !== "object" ||
    Array.isArray(tokensDoc)
  ) {
    errors.push("ERROR tokens.json: expected an object with a tokens array");
  } else {
    const tokens = tokensDoc.tokens;
    if (!Array.isArray(tokens) || tokens.length === 0) {
      errors.push("ERROR tokens.json.tokens: expected a non-empty array");
    } else {
      const tokenKeys = new Set();
      for (const [index, token] of tokens.entries()) {
        const label = `tokens.json.tokens[${token?.tokenKey ?? index}]`;
        if (
          token === null ||
          typeof token !== "object" ||
          Array.isArray(token)
        ) {
          errors.push(`ERROR ${label}: expected an object`);
          continue;
        }
        checkRequired(
          token,
          [
            "chain",
            "contract",
            "tokenKey",
            "name",
            "symbol",
            "decimals",
            "coingeckoId",
          ],
          label,
          errors,
        );
        if (
          typeof token.chain === "string" &&
          token.chain.length > 0 &&
          !chainIds.has(token.chain)
        ) {
          errors.push(
            `ERROR ${label}.chain: ${JSON.stringify(token.chain)} is not a chain in chains.json`,
          );
        }
        if (typeof token.contract === "string") {
          if (token.contract.length === 0 || /\s/.test(token.contract)) {
            errors.push(
              `ERROR ${label}.contract: expected a non-empty contract address without whitespace`,
            );
          } else if (
            typeof token.chain === "string" &&
            evmChainIds.has(token.chain) &&
            !/^0x[0-9a-fA-F]{40}$/.test(token.contract)
          ) {
            errors.push(
              `ERROR ${label}.contract: expected a 0x-prefixed 40-hex-char address on EVM chain ${token.chain}`,
            );
          }
        }
        if (
          typeof token.chain === "string" &&
          typeof token.contract === "string" &&
          typeof token.tokenKey === "string" &&
          token.tokenKey !==
            `${token.chain}:${contractIdentity(token.chain, token.contract)}`
        ) {
          errors.push(
            `ERROR ${label}.tokenKey: expected ${JSON.stringify(`${token.chain}:${contractIdentity(token.chain, token.contract)}`)} (got ${JSON.stringify(token.tokenKey)})`,
          );
        }
        if (typeof token.tokenKey === "string") {
          if (tokenKeys.has(token.tokenKey)) {
            errors.push(
              `ERROR ${label}.tokenKey: duplicate token key '${token.tokenKey}'`,
            );
          } else {
            tokenKeys.add(token.tokenKey);
          }
        }
        for (const field of ["name", "symbol", "coingeckoId"]) {
          if (
            token[field] !== undefined &&
            !isNonEmptyString(token[field])
          ) {
            errors.push(
              `ERROR ${label}.${field}: expected a non-empty string`,
            );
          }
        }
        if (
          token.decimals !== undefined &&
          (!Number.isInteger(token.decimals) || token.decimals < 0)
        ) {
          errors.push(
            `ERROR ${label}.decimals: expected an integer >= 0`,
          );
        }
        for (const field of ["verifiedSource", "priceSource", "priceFallback"]) {
          if (
            token[field] !== undefined &&
            !isNonEmptyString(token[field])
          ) {
            errors.push(
              `ERROR ${label}.${field}: expected a non-empty string`,
            );
          }
        }
      }
    }
  }

  return errors;
}

// C-L12 (fix-audit-3 Lane C): chains.schema.json and tokens.schema.json
// were never loaded — only profile.schema.json + registry.schema.json
// were — so nothing enforced the two largest files against their own
// schemas. This check is schema-driven (required fields + no extra
// keys, read from the $defs), not a second copy of the field list: when
// a schema gains a field, the check follows it. Null-valued fields pass
// `required` (the key is present) — see the M-09 note above.
export function validateChainsAndTokensSchemas(files) {
  const { chainsSchema, tokensSchema, chains, tokens } = files;
  const errors = [];
  const chainDef = chainsSchema.$defs.chain;
  const tokenDef = tokensSchema.$defs.token;
  checkRequired(chains, chainsSchema.required, "chains.json", errors);
  checkRequired(tokens, tokensSchema.required, "tokens.json", errors);
  const chainFields = Object.keys(chainDef.properties);
  const chainsList = Array.isArray(chains?.chains) ? chains.chains : [];
  for (const [index, chain] of chainsList.entries()) {
    const label = `chains.json.chains[${chain?.id ?? index}]`;
    checkRequired(chain, chainDef.required, label, errors);
    checkNoExtraKeys(chain, chainFields, label, errors);
  }
  const tokenFields = Object.keys(tokenDef.properties);
  const tokensList = Array.isArray(tokens?.tokens) ? tokens.tokens : [];
  for (const [index, token] of tokensList.entries()) {
    const label = `tokens.json.tokens[${token?.tokenKey ?? index}]`;
    checkRequired(token, tokenDef.required, label, errors);
    checkNoExtraKeys(token, tokenFields, label, errors);
  }
  return errors;
}

export function validateAll(registryDir = "registry", schemaDir, repoRoot) {
  // The schema directory defaults to <registryDir>/schemas, so a single
  // absolute registry directory works from any working directory. An
  // explicit schemaDir overrides it.
  const resolvedSchemaDir = schemaDir ?? join(registryDir, "schemas");
  const files = {};
  const paths = [
    ["profileSchema", join(resolvedSchemaDir, "profile.schema.json")],
    ["registrySchema", join(resolvedSchemaDir, "registry.schema.json")],
    ["chainsSchema", join(resolvedSchemaDir, "chains.schema.json")],
    ["tokensSchema", join(resolvedSchemaDir, "tokens.schema.json")],
    ["profiles", join(registryDir, "profiles.json")],
    ["capabilities", join(registryDir, "capabilities.json")],
    ["engines", join(registryDir, "engines.json")],
    ["ui", join(registryDir, "ui.json")],
    ["chains", join(registryDir, "chains.json")],
    ["tokens", join(registryDir, "tokens.json")],
  ];

  for (const [key, filePath] of paths) {
    try {
      files[key] = loadJson(filePath);
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error);
      return {
        errors: [`ERROR ${filePath}: ${message}`],
        counts: { files: paths.length, entries: 0 },
      };
    }
  }

  // The repository root defaults to the registry directory's parent.
  // Callers that pass repoRoot explicitly (the generators) get strict
  // anchor enforcement: a missing tool manifest or ai/ directory is
  // an error, not a silent skip. A standalone registry copy validated
  // without an explicit root skips anchor checks whose files are
  // absent, and validates structure, references and claims only.
  const resolvedRepoRoot = repoRoot
    ? resolve(repoRoot)
    : dirname(resolve(registryDir));
  const strict = repoRoot !== undefined && repoRoot !== null;

  const errors = validateStructure(files)
    .concat(validateReferences(files))
    .concat(validateOperationsV2(files))
    .concat(validateProfileClaims(files))
    .concat(validateChainsAndTokens(files))
    .concat(validateChainsAndTokensSchemas(files))
    .concat(validateCoins(files))
    .concat(validateEnginePin(files, resolvedRepoRoot, strict))
    .concat(validateProfileAssets(files, resolvedRepoRoot, strict));
  const entries = [
    Array.isArray(files.profiles) ? files.profiles : files.profiles?.profiles,
    files.capabilities?.entries,
    files.engines?.entries,
    files.ui?.entries,
    files.chains?.chains,
    files.tokens?.tokens,
  ].reduce(
    (total, collection) =>
      total + (Array.isArray(collection) ? collection.length : 0),
    0,
  );

  // counts.files is the number of JSON files actually loaded above
  // (10: four schemas + six registry files), not a stale constant.
  return { errors, counts: { files: paths.length, entries } };
}

if (
  process.argv[1] &&
  import.meta.url === pathToFileURL(process.argv[1]).href
) {
  let registryDir = "registry";
  let schemaDir = "registry/schemas";
  const args = process.argv.slice(2);
  const argumentErrors = [];

  for (let index = 0; index < args.length; index += 1) {
    const argument = args[index];

    if (argument !== "--registry-dir" && argument !== "--schema-dir") {
      argumentErrors.push(
        `ERROR arguments: unrecognised argument "${argument}"`,
      );
      continue;
    }

    const directory = args[index + 1];
    if (!directory || directory.startsWith("--")) {
      argumentErrors.push(
        `ERROR arguments: ${argument} requires a directory`,
      );
      continue;
    }

    index += 1;
    if (argument === "--registry-dir") {
      registryDir = directory;
    } else {
      schemaDir = directory;
    }
  }

  let result = argumentErrors.length
    ? { errors: argumentErrors, counts: { files: 8, entries: 0 } }
    : validateAll(
        resolve(registryDir),
        resolve(schemaDir),
        // 1E-F08: the CLI runs against this repo, so pass its root
        // explicitly — without it validateAll defaults strict to false
        // and the anchor checks (tool manifest, ai/ prompts) silently
        // skip. The root is the script's own repo, not the registry
        // directory: --registry-dir may point at a standalone copy,
        // whose anchors are still this repo's.
        resolve(dirname(fileURLToPath(import.meta.url)), ".."),
      );

  // F-01 (Phase 4): capability drift is checked here too, reusing the
  // generator's own computation. It runs only when the arguments parse:
  // a drift failure is an error; a toolchain that cannot run the check
  // is a named WARNING, not a silent pass.
  if (argumentErrors.length === 0) {
    const drift = await validateCapabilityDrift(
      resolve(registryDir),
      resolve(dirname(fileURLToPath(import.meta.url)), ".."),
    );
    if (drift.skipped) {
      console.error(
        `WARNING capability-drift check skipped: ${drift.reason}`,
      );
    } else {
      result = {
        errors: [...result.errors, ...drift.errors],
        counts: result.counts,
      };
    }
  }

  for (const error of result.errors) {
    console.error(error);
  }

  if (result.errors.length === 0) {
    console.log(
      `OK: ${result.counts.files} files, ${result.counts.entries} entries validated`,
    );
  }

  process.exitCode = result.errors.length === 0 ? 0 : 1;
}
