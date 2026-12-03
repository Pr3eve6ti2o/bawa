// T35 mainnet local-signing tests (T1–T14, preflight spec section 4).
//
// All signing fixtures use temporary keys created by the module itself
// (createTemporaryKey: fresh CSPRNG bytes per run, DA-010). No key is
// ever written to disk, printed, or logged. The keys are test-only and
// must never be funded. priv(n) below survives ONLY for pure-function
// uses that never sign through the module (a direct wallet-core
// negative test, the redaction fixture, ecdsa pubkey derivation).
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, test } from 'node:test';
import { buildBtcP2wpkhUnsignedTx, buildEth1559UnsignedTx, buildTonV4R2UnsignedTransfer, buildTronMainnetUnsignedTransfer } from '../tools/mainnet-tx/unsigned-tx.mjs';
import { containsSecret, guardedLog, redactText } from '../tools/mainnet-guards/mainnet-guards.mjs';
import {
  assertNoNetworkCapability,
  bigIntToMinimalBytes,
  createTemporaryKey,
  destroyTemporaryKey,
  buildEvidenceRecord,
  bytesToHex,
  decodeBech32P2wpkh,
  encodeBech32,
  hash160,
  hexToBytes,
  loadWalletCore,
  NETWORK_IMPORT_RE,
  NETWORK_REQUIRE_RE,
  parseBtcSignedTx,
  parseEthSignedTx,
  parseTonBoc,
  PreflightError,
  privateKeyToPublicKey,
  publicKeyToEthAddress,
  publicKeyToTronAddress,
  rlpEncode,
  runPreflight,
  SEND_EXPORT_RE,
  SEND_FUNCTION_RE,
  signBtc,
  signEth,
  signTon,
  signTron,
  SOCKET_RE,
  temporaryKeyPublicKey,
  temporaryKeyPublicKeyEd25519,
  tonAddressToHash,
  tonHashToFriendlyAddress,
  tronRefBlockHash,
  tronBlockHeaderForRefBlockId,
  verifyBtc,
  verifyEth,
  verifyTon,
  verifyTron,
} from '../tools/mainnet-signing/local-signing.mjs';
import * as localSigning from '../tools/mainnet-signing/local-signing.mjs';

function priv(n) {
  // Pure-function fixture only (see the file header): never passed to a
  // sign function — the sign functions refuse raw key bytes (DA-010).
  const b = Buffer.alloc(32);
  b[31] = n;
  return b;
}

// DA-010: the signing fixtures' keys. Fresh CSPRNG bytes per run,
// created by the module itself; the fixture addresses below are derived
// from their public keys, so the signers' ownership checks still pass.
const KEY1 = createTemporaryKey();
const KEY2 = createTemporaryKey();
const KEY3 = createTemporaryKey();

const tmpIsolationDir = mkdtempSync(join(tmpdir(), 't35-isolation-'));
function isolation(overrides = {}) {
  return {
    dir: tmpIsolationDir,
    assertIsolated: () => true,
    credentialKind: 'temporary-unfunded',
    ...overrides,
  };
}

// --- Fixture keys and addresses (derived with the module's own helpers) ---
const btcPub0 = temporaryKeyPublicKey(KEY1, true);
const btcPub1 = temporaryKeyPublicKey(KEY2, true);
const btcPub2 = temporaryKeyPublicKey(KEY3, true);
const BTC_A0 = encodeBech32('bc', hash160(btcPub0));
const BTC_A1 = encodeBech32('bc', hash160(btcPub1));
const BTC_AC = encodeBech32('bc', hash160(btcPub2));
const BTC_SCRIPT0 = `0014${bytesToHex(hash160(btcPub0))}`;
const BTC_TXID = Buffer.from([...Array(32).keys()]).toString('hex');
const ETH_SENDER = publicKeyToEthAddress(temporaryKeyPublicKey(KEY1, false));
const ETH_DEAD = '0x000000000000000000000000000000000000dEaD';
const TRON_OWNER = publicKeyToTronAddress(temporaryKeyPublicKey(KEY1, false));
const TRON_TO = publicKeyToTronAddress(temporaryKeyPublicKey(KEY2, false));
const TRON_REF_BLOCK_ID = '11'.repeat(32);
const { core, TW } = await loadWalletCore();
const tonEdPub = core.PublicKey.createWithData(await temporaryKeyPublicKeyEd25519(KEY1), core.PublicKeyType.ed25519);
const TON_PUB_HEX = bytesToHex(tonEdPub.data());
const TON_SENDER = tonHashToFriendlyAddress(core.AnyAddress.createWithPublicKey(tonEdPub, core.CoinType.ton).data());
// The TON destination is key 2's derived address, NOT the all-zero
// address UQAA...JKZ used by the earlier fixture: the wallet-core
// signer encodes an all-zero destination hash as addr_none (the
// transfer then has no destination), so the all-zero fixture cannot
// be signed. Any non-zero valid mainnet address works.
const tonEdPub2 = core.PublicKey.createWithData(await temporaryKeyPublicKeyEd25519(KEY2), core.PublicKeyType.ed25519);
const TON_DEST = tonHashToFriendlyAddress(core.AnyAddress.createWithPublicKey(tonEdPub2, core.CoinType.ton).data());

function btcUnsigned(changeAddress = BTC_AC) {
  return buildBtcP2wpkhUnsignedTx({
    utxos: [{ txid: BTC_TXID, vout: 0, valueSats: '30000', scriptPubKey: BTC_SCRIPT0 }],
    toAddress: BTC_A1,
    amountSats: '20000',
    feeSats: '200',
    maxFeeSats: '200',
    changeAddress,
  });
}

function btcApproval(overrides = {}) {
  return {
    network: 'bitcoin-mainnet',
    toAddress: BTC_A1,
    amountSats: '20000',
    maxFeeSats: '200',
    changeAddress: BTC_AC,
    byteFee: 1,
    changePubkeyHex: bytesToHex(btcPub2),
    ...overrides,
  };
}

function ethUnsigned() {
  return buildEth1559UnsignedTx({
    chainId: 1,
    nonce: '0',
    to: ETH_DEAD,
    valueWei: '1000000000000000',
    gasLimit: '21000',
    maxPriorityFeePerGasWei: '1000000000',
    maxFeePerGasWei: '20000000000',
    data: '0x',
  });
}

function ethApproval(overrides = {}) {
  return {
    network: 'ethereum-mainnet',
    chainId: 1,
    to: ETH_DEAD,
    valueWei: '1000000000000000',
    gasLimit: '21000',
    maxFeePerGasWei: '20000000000',
    maxPriorityFeePerGasWei: '1000000000',
    maxFeeWei: '420000000000000',
    nonce: '0',
    expectedSender: ETH_SENDER,
    data: '0x',
    ...overrides,
  };
}

function tronUnsigned() {
  return buildTronMainnetUnsignedTransfer({
    ownerAddress: TRON_OWNER,
    toAddress: TRON_TO,
    amountSun: '1000000',
    refBlockId: TRON_REF_BLOCK_ID,
    timestampMs: '1700000000000',
    expirationMs: '1700003600000',
    feeLimitSun: '0',
  });
}

function tronApproval(overrides = {}) {
  return {
    network: 'tron-mainnet',
    ownerAddress: TRON_OWNER,
    toAddress: TRON_TO,
    amountSun: '1000000',
    maxFeeSun: '0',
    refBlockId: TRON_REF_BLOCK_ID,
    timestampMs: '1700000000000',
    expirationMs: '1700003600000',
    ...overrides,
  };
}

function tonUnsigned() {
  return buildTonV4R2UnsignedTransfer({
    sender: TON_SENDER,
    destination: TON_DEST,
    amountNano: '50000000',
    seqno: 1,
    validUntil: 2000000000,
  });
}

function tonApproval(overrides = {}) {
  return {
    network: 'ton-mainnet',
    sender: TON_SENDER,
    destination: TON_DEST,
    amountNano: '50000000',
    seqno: 1,
    validUntil: 2000000000,
    mode: 3,
    publicKeyHex: TON_PUB_HEX,
    ...overrides,
  };
}

function assertPreflightThrows(fn, checkId) {
  let caught = null;
  try {
    fn();
  } catch (error) {
    caught = error;
  }
  assert.ok(caught instanceof PreflightError, `expected a PreflightError, got ${caught}`);
  assert.equal(caught.checkId, checkId, `expected check ${checkId}, got ${caught.checkId}: ${caught.message}`);
}

describe('T35 mainnet local signing', () => {
  test('T1 BTC happy path: fixture signs, verifies, preflight 11/11 pass', async () => {
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    const signed = await signBtc(unsigned, approval, KEY1, isolation());
    assert.equal(signed.network, 'bitcoin-mainnet');
    assert.equal(signed.feeSats, '141');
    assert.equal(signed.outputs[0].valueSats, '20000');
    assert.equal(signed.outputs[1].valueSats, '9859');
    assert.equal(signed.outputs[1].address, BTC_AC);
    assert.equal(signed.verification.valid, true);
    assert.equal(signed.verification.method, 'bip143-ecdsa');
    // Documented deviation: wallet-core emits version 1, the T33
    // unsigned artifact is version 2; the signature is valid for the
    // signed transaction as-is.
    assert.equal(signed.verification.version, 1);
    assert.equal(signed.verification.versionDeviation, true);
    assert.equal(signed.preflight.passed, true);
    assert.equal(signed.preflight.checks.length, 11);
    assert.ok(signed.preflight.checks.every((c) => c.pass === true));
    const again = verifyBtc(signed, unsigned, approval);
    assert.equal(again.valid, true);
    const parsed = parseBtcSignedTx(signed.signedTxHex);
    // Wallet-core emits version 1 (see the versionDeviation note
    // above); the T33 unsigned artifact is version 2.
    assert.equal(parsed.version, 1);
    assert.equal(parsed.locktime, 0);
    assert.equal(parsed.witnesses.length, 1);
    assert.equal(parsed.witnesses[0].length, 2);
  });

  test('T2 ETH happy path: fixture signs, ecrecover matches expected sender, preflight 11/11 pass', async () => {
    const unsigned = ethUnsigned();
    const approval = ethApproval();
    const signed = await signEth(unsigned, approval, KEY1, isolation());
    assert.equal(signed.network, 'ethereum-mainnet');
    assert.ok(signed.encoded.startsWith('0x02'));
    // yParity is 0 or 1 depending on the key's recovery id (the retired
    // deterministic key always gave 0; a fresh temporary key gives either).
    assert.ok(signed.v === 0 || signed.v === 1, `expected yParity 0 or 1, got ${signed.v}`);
    assert.equal(signed.verification.valid, true);
    assert.equal(signed.verification.method, 'ecrecover');
    assert.equal(signed.verification.sender.toLowerCase(), ETH_SENDER.toLowerCase());
    assert.equal(signed.preflight.passed, true);
    assert.equal(signed.preflight.checks.length, 11);
    const again = verifyEth(signed, unsigned, approval);
    assert.equal(again.valid, true);
    assert.equal(again.sender.toLowerCase(), ETH_SENDER.toLowerCase());
    const parsed = parseEthSignedTx(signed.encoded);
    assert.equal(parsed.yParity, BigInt(signed.v));
    assert.equal(parsed.chainId, 1n);
    assert.equal(parsed.amount, 1000000000000000n);
    assert.equal(parsed.gasLimit, 21000n);
  });

  test('T3 TRON happy path: fixture signs, recovery matches owner, txID recompute matches, preflight 11/11 pass', async () => {
    const unsigned = tronUnsigned();
    const approval = tronApproval();
    const signed = await signTron(unsigned, approval, KEY1, isolation());
    assert.equal(signed.network, 'tron-mainnet');
    assert.equal(signed.signature.length, 130);
    assert.equal(signed.verification.valid, true);
    assert.equal(signed.verification.method, 'secp256k1-recovery');
    assert.equal(signed.verification.ownerAddress, TRON_OWNER);
    assert.equal(signed.verification.toAddress, TRON_TO);
    assert.equal(signed.verification.refBlockBytes, '1111');
    // Signer-derived ref_block_hash: SHA-256(BlockHeader) bytes 8-15.
    const expectedHash = bytesToHex(tronRefBlockHash(tronBlockHeaderForRefBlockId(TRON_REF_BLOCK_ID), TW));
    assert.equal(signed.verification.refBlockHash, expectedHash);
    // Documented deviation: the signed ref_block_hash differs from the
    // T33 fixture value (raw refBlockId bytes 8-15).
    assert.equal(signed.verification.refBlockHashDeviation, true);
    assert.notEqual(signed.verification.refBlockHash, '1111111111111111');
    assert.equal(signed.preflight.passed, true);
    assert.equal(signed.preflight.checks.length, 11);
    const again = verifyTron(signed, unsigned, approval);
    assert.equal(again.valid, true);
    assert.equal(again.txID, signed.txID);
  });

  test('T4 TON happy path: fixture signs, Ed25519 verifies, normalised hash matches T33 signing hash, preflight 11/11 pass', async () => {
    const unsigned = tonUnsigned();
    const approval = tonApproval();
    const signed = await signTon(unsigned, approval, KEY1, isolation());
    assert.equal(signed.network, 'ton-mainnet');
    assert.ok(signed.signedBocBase64.startsWith('te6'));
    assert.equal(signed.verification.valid, true);
    assert.equal(signed.verification.method, 'ed25519');
    // The signer attaches an empty body cell (hasBody 1) where T33
    // stores no body (hasBody 0), so the signer's own signing hash is
    // not the T33 hash. The Ed25519 signature verifies against the
    // signer's hash, and the NORMALISED hash (empty-body encoding
    // removed) equals the T33 signing hash exactly.
    assert.equal(signed.verification.signingHashDeviation, true);
    assert.equal(signed.verification.normalizedSigningHash, Buffer.from(unsigned.signingHashBase64, 'base64').toString('hex'));
    assert.equal(signed.verification.sender, TON_SENDER);
    assert.equal(signed.preflight.passed, true);
    assert.equal(signed.preflight.checks.length, 11);
    const again = verifyTon(signed, unsigned, approval);
    assert.equal(again.valid, true);
  });

  test('F-03 (Phase 4): a non-bounceable TON artifact fails verification — the verifier only approves bounceable transfers', async () => {
    const nonBounceable = buildTonV4R2UnsignedTransfer({
      sender: TON_SENDER,
      destination: TON_DEST,
      amountNano: '50000000',
      seqno: 1,
      validUntil: 2000000000,
      bounce: false,
    });
    const signed = await signTon(tonUnsigned(), tonApproval(), KEY1, isolation());
    const result = verifyTon(signed, nonBounceable, tonApproval());
    assert.equal(result.valid, false);
    assert.match(result.reason, /bounce is not 1/);
  });

  test('T5 tampered payload after approval: tampering fails preflight, no signed artifact returned', async () => {
    const unsigned = ethUnsigned();
    const approval = ethApproval();
    const signed = await signEth(unsigned, approval, KEY1, isolation());
    const fields = parseEthSignedTx(signed.encoded);
    const retamper = (mutate) => {
      const list = [
        bigIntToMinimalBytes(fields.chainId),
        bigIntToMinimalBytes(fields.nonce),
        bigIntToMinimalBytes(fields.maxPriorityFeePerGas),
        bigIntToMinimalBytes(fields.maxFeePerGas),
        bigIntToMinimalBytes(fields.gasLimit),
        fields.to,
        bigIntToMinimalBytes(fields.amount),
        fields.data,
        [],
        bigIntToMinimalBytes(fields.yParity),
        bigIntToMinimalBytes(fields.r),
        bigIntToMinimalBytes(fields.s),
      ];
      mutate(list);
      return { ...signed, encoded: `0x02${rlpEncode(list).toString('hex')}` };
    };
    // Amount tampering is caught even earlier, by check 4 (AMOUNT).
    assertPreflightThrows(
      () => runPreflight('ethereum-mainnet', retamper((list) => { list[6] = bigIntToMinimalBytes(fields.amount + 1n); }), unsigned, approval, isolation()),
      4,
    );
    // An access-list entry is not covered by checks 2-8, so it reaches
    // check 9 (SIGNED-MATCHES-APPROVED), which re-decodes the envelope
    // and compares every field with the approved request.
    assertPreflightThrows(
      () => runPreflight('ethereum-mainnet', retamper((list) => { list[8] = [[hexToBytes('000000000000000000000000000000000000dead', 'eth dead'), []]]; }), unsigned, approval, isolation()),
      9,
    );
  });

  test('T6 wrong chainId: ETH approval chainId 1 vs signed envelope chainId 11155111 fails check 2', async () => {
    const unsigned = ethUnsigned();
    const approval = ethApproval();
    const input = TW.Ethereum.Proto.SigningInput.encode({
      chainId: bigIntToMinimalBytes(11155111n),
      nonce: bigIntToMinimalBytes(0n),
      txMode: 1,
      gasLimit: bigIntToMinimalBytes(21000n),
      maxInclusionFeePerGas: bigIntToMinimalBytes(1000000000n),
      maxFeePerGas: bigIntToMinimalBytes(20000000000n),
      toAddress: ETH_DEAD,
      privateKey: priv(1),
      transaction: {
        transfer: { amount: bigIntToMinimalBytes(1000000000000000n), data: new Uint8Array([]) },
      },
    }).finish();
    const out = TW.Ethereum.Proto.SigningOutput.decode(core.AnySigner.sign(input, core.CoinType.ethereum));
    assert.equal(out.error, 0);
    const sepoliaSigned = {
      network: 'ethereum-mainnet',
      encoded: `0x${Buffer.from(out.encoded).toString('hex')}`,
      v: Number(out.v?.[0] ?? 0),
      r: bytesToHex(out.r ?? new Uint8Array([])),
      s: bytesToHex(out.s ?? new Uint8Array([])),
    };
    assert.equal(parseEthSignedTx(sepoliaSigned.encoded).chainId, 11155111n);
    assertPreflightThrows(
      () => runPreflight('ethereum-mainnet', sepoliaSigned, unsigned, approval, isolation()),
      2,
    );
  });

  test('T7 wrong network: BTC testnet address in approval fails check 2', async () => {
    const unsigned = btcUnsigned();
    const signed = await signBtc(unsigned, btcApproval(), KEY1, isolation());
    const testnetAddress = encodeBech32('tb', hash160(btcPub1));
    assertPreflightThrows(
      () => runPreflight('bitcoin-mainnet', signed, unsigned, btcApproval({ toAddress: testnetAddress }), isolation()),
      2,
    );
    await assert.rejects(
      () => signBtc(unsigned, btcApproval({ toAddress: testnetAddress }), KEY1, isolation()),
      /mainnet hrp bc/,
    );
  });

  test('T8 fee overrun: BTC fee above approved maxFee fails check 5', async () => {
    const unsigned = btcUnsigned();
    await assert.rejects(
      () => signBtc(unsigned, btcApproval({ maxFeeSats: '100' }), KEY1, isolation()),
      (error) => error instanceof PreflightError && error.checkId === 5,
    );
  });

  test('T9 unreviewed change: BTC change address not the approved one fails check 6', async () => {
    const unsigned = btcUnsigned(BTC_A1);
    await assert.rejects(
      () => signBtc(unsigned, btcApproval(), KEY1, isolation()),
      (error) => error instanceof PreflightError && error.checkId === 6,
    );
  });

  test('T9b (L7 L19): a signed TRON artifact cannot be verified without the TW encoder — check 2 fails closed', async () => {
    const unsigned = tronUnsigned();
    const approval = tronApproval();
    const signed = await signTron(unsigned, approval, KEY1, isolation());
    assertPreflightThrows(
      () => runPreflight('tron-mainnet', signed, unsigned, approval, isolation()),
      2,
    );
    // With the encoder supplied, the same artifact passes.
    const { TW } = await loadWalletCore();
    assert.equal(runPreflight('tron-mainnet', signed, unsigned, approval, isolation(), { TW }).passed, true);
  });

  test('T10 broadcast-attempt refusal: no broadcast entry, no network tokens in module source', () => {
    assert.equal(localSigning.broadcast, undefined);
    assert.equal(localSigning.sendRawTransaction, undefined);
    assert.equal(localSigning.sendTransaction, undefined);
    assert.equal(localSigning.submit, undefined);
    assert.equal(localSigning.publish, undefined);
    assert.equal(assertNoNetworkCapability(), true);
    const modulePath = new URL('../tools/mainnet-signing/local-signing.mjs', import.meta.url);
    const source = readFileSync(modulePath, 'utf8');
    // Phase 4, F-21: the no-network property is a property of the CODE,
    // so the patterns run over the comment/string-stripped source — a
    // comment mentioning fetch( must not fail this test.
    const code = localSigning.stripNonCode(source);
    // L7 L19: the patterns are the module's own exported constants, so
    // this test can never drift from the runtime self-scan again.
    assert.ok(!NETWORK_IMPORT_RE.test(code), 'module has a network import');
    assert.ok(!NETWORK_REQUIRE_RE.test(code), 'module has a network require');
    assert.ok(!/\bfetch\s*\(/.test(code), 'module calls fetch');
    assert.ok(!SOCKET_RE.test(code), 'module references a socket');
    assert.ok(!SEND_FUNCTION_RE.test(code), 'module defines a send function');
    assert.ok(!SEND_EXPORT_RE.test(code), 'module exports a send entry');
  });

  test('T10b (L7 L19): the widened self-scan patterns catch the gaps the narrow ones missed', () => {
    // node:http2 / node:tls / bare https imports and requires.
    assert.ok(NETWORK_IMPORT_RE.test(`import x from 'node:http2';`));
    assert.ok(NETWORK_IMPORT_RE.test(`import x from 'node:tls';`));
    assert.ok(NETWORK_IMPORT_RE.test(`import x from 'https';`));
    assert.ok(NETWORK_REQUIRE_RE.test(`require('node:http2')`));
    assert.ok(NETWORK_REQUIRE_RE.test(`require('https')`));
    // Any identifier ending in the socket word, not just the web one.
    assert.ok(SOCKET_RE.test('const s = new WebSocket(url);'));
    assert.ok(SOCKET_RE.test('const s = new net.Socket();'));
    assert.ok(SOCKET_RE.test('const s = new Socket();'));
    // sendTransaction and bare send definitions and exports.
    assert.ok(SEND_FUNCTION_RE.test('export async function sendTransaction(tx) {}'));
    assert.ok(SEND_FUNCTION_RE.test('function send(tx) {}'));
    assert.ok(SEND_EXPORT_RE.test('export const send = () => {};'));
    // The patterns do not fire on innocent code.
    assert.ok(!NETWORK_IMPORT_RE.test(`import x from 'node:fs';`));
    assert.ok(!SOCKET_RE.test('const socketless = 1;'));
    assert.ok(!SEND_FUNCTION_RE.test('function sender(tx) {}'));
  });

  test('T10c (1E-F50): the self-scan runs over the module source and finds no network capability', () => {
    // 1E-F50: the scan itself runs here, not copies of its patterns, so the
    // patterns cannot drift from the gate again; import specifiers are
    // preserved by the stripper, so the import patterns are live, not
    // vacuous (the old copies asserted nothing — every string literal
    // was blanked before the patterns ran).
    const modulePath = new URL('../tools/mainnet-signing/local-signing.mjs', import.meta.url);
    const source = readFileSync(modulePath, 'utf8');
    assert.deepEqual(localSigning.scanSourceForNetworkCapability(source), []);
  });

  test('1E-F50: each sign function zeroes its temporary-key copy in a finally', () => {
    // requireTemporaryKey returns a fresh copy of the key bytes; the
    // copy must not linger until GC. Each exported sign function
    // delegates to an inner signer and zeroes the copy in a finally —
    // success or failure. The stored handle bytes are untouched; the
    // caller destroys the handle with destroyTemporaryKey when done.
    const modulePath = join(dirname(fileURLToPath(import.meta.url)), '..', 'tools', 'mainnet-signing', 'local-signing.mjs');
    const source = readFileSync(modulePath, 'utf8');
    for (const fn of ['signBtc', 'signEth', 'signTron', 'signTon']) {
      assert.ok(source.includes(`${fn}WithKey`), `${fn} delegates to an inner signer`);
    }
    const fills = source.match(/finally\s*\{\s*priv\.fill\(0\);\s*\}/g) || [];
    assert.equal(fills.length, 4);
  });

  test('check 11 (1E-F50): the self-scan sees network imports — bare specifier, http2, dynamic import', () => {
    const { scanSourceForNetworkCapability } = localSigning;
    // Each of these must trip the scan. The old patterns only matched
    // node:-prefixed static imports — and even those were dead, because
    // stripNonCode blanks every string literal before the patterns run.
    const bad = [
      [`import { get } from 'node:https';`, 'network import'],
      [`import { get } from 'https';`, 'network import'],
      [`import 'node:http2';`, 'network import'],
      [`import 'https';`, 'network import'],
      [`const h2 = require('node:http2');`, 'network require'],
      [`const h2 = require('http2');`, 'network require'],
      [`const m = await import('node:https');`, 'network dynamic import'],
      [`const m = await import('https');`, 'network dynamic import'],
      [`const m = await import('node:http2');`, 'network dynamic import'],
    ];
    for (const [src, hit] of bad) {
      assert.ok(scanSourceForNetworkCapability(src).includes(hit), src);
    }
    const good = [
      `import { readFileSync } from 'node:fs';`,
      `import { createHash } from 'node:crypto';`,
      `const fs = require('node:fs');`,
      `// import { get } from 'node:https';\nconst a = 1;`,
      `/* import { get } from 'node:https'; */\nconst a = 1;`,
      `const s = "import { get } from 'node:https';";`,
      `const s = 'call fetch( now';`,
      `const a = 1; // fetch( here`,
    ];
    for (const src of good) {
      assert.deepEqual(scanSourceForNetworkCapability(src), [], src);
    }
  });

  test('T11 secret redaction: a log line with a planted key and mnemonic is redacted by T25 patterns', async () => {
    const keyHex = bytesToHex(priv(1));
    const words = `${Array(11).fill('abandon').join(' ')} about`;
    const line = `privateKey: '${keyHex}' mnemonic: ${words}`;
    assert.equal(containsSecret(line), true);
    const redacted = redactText(line);
    assert.ok(!redacted.includes(keyHex), 'redacted line still contains the key');
    assert.ok(!redacted.includes('abandon'), 'redacted line still contains the mnemonic');
    assert.ok(redacted.includes('[REDACTED]'));
    let captured = '';
    const count = guardedLog((text) => {
      captured = text;
    }, line);
    assert.ok(count > 0);
    assert.ok(!captured.includes(keyHex));
    const unsigned = btcUnsigned();
    const signed = await signBtc(unsigned, btcApproval(), KEY1, isolation());
    const record = buildEvidenceRecord('bitcoin-mainnet', unsigned, signed, btcApproval(), signed.preflight, signed.verification);
    assert.equal(containsSecret(JSON.stringify(record)), false);
    assert.equal(record.checks.length, 11);
  });

  test('T12 isolation gate: signing without an isolation handle, or with a revoked/expired handle, throws', async () => {
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    await assert.rejects(() => signBtc(unsigned, approval, KEY1, undefined), /Isolation required/);
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY1, isolation({ revoked: true })),
      /revoked/,
    );
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY1, isolation({ assertIsolated: () => false })),
      /did not confirm isolation/,
    );
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY1, isolation({ expiresAt: Date.now() - 1000 })),
      /expired/,
    );
  });

  test('T12b isolation gate (Phase 4, F-20): a handle that omits credentialKind, or names a non-absolute or missing dir, throws', async () => {
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY1, isolation({ credentialKind: undefined })),
      /temporary-unfunded/,
    );
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY1, isolation({ dir: 'relative/path' })),
      /absolute/,
    );
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY1, isolation({ dir: '/nonexistent/isolation-dir' })),
      /does not exist/,
    );
  });

  test('stripNonCode (Phase 4, F-21): a fetch( mention in a comment or string is stripped; a real call and a ${} call survive', () => {
    const { stripNonCode } = localSigning;
    assert.equal(stripNonCode('const x = 1; // call fetch( here\nfetch(url);').includes('fetch('), true);
    assert.ok(!stripNonCode('// call fetch( here\nconst x = 1;').includes('fetch('));
    assert.ok(!stripNonCode('const s = "call fetch( now";').includes('fetch('));
    assert.ok(!stripNonCode("const s = 'call fetch( now';").includes('fetch('));
    assert.ok(!stripNonCode('/* multi\nfetch( line */\nconst x = 1;').includes('fetch('));
    assert.ok(stripNonCode('`result: ${fetch(url)}`').includes('fetch('));
    assert.ok(stripNonCode('const a = `text fetch( here`;').includes('fetch(') === false);
    // Newlines are preserved, so ^-anchored patterns still see line starts.
    assert.equal(stripNonCode('a\n// c\nb').split('\n').length, 3);
  });

  test('T13 negative verification: corrupt one signature byte per chain, check 10 fails', async () => {
    const flipHexChar = (hex, index) => {
      const chars = hex.split('');
      chars[index] = chars[index] === '0' ? '1' : '0';
      return chars.join('');
    };
    // BTC: flip one hex digit inside the witness DER signature — in s's
    // last value byte (second-to-last byte of the witness item; the last
    // byte is the sighash flag). Flipping r's first byte can make a
    // sign-padded r non-minimal, which fails check 9 instead of 10 for
    // about half of keys; an s-value flip keeps DER intact so the
    // corruption must surface at ECDSA verification (check 10).
    const btcUnsignedFixture = btcUnsigned();
    const btcSigned = await signBtc(btcUnsignedFixture, btcApproval(), KEY1, isolation());
    const btcParsed = parseBtcSignedTx(btcSigned.signedTxHex);
    const sigHex = bytesToHex(btcParsed.witnesses[0][0]);
    const badBtcHex = btcSigned.signedTxHex.replace(sigHex, flipHexChar(sigHex, sigHex.length - 4));
    assert.equal(verifyBtc({ ...btcSigned, signedTxHex: badBtcHex }, btcUnsignedFixture, btcApproval()).valid, false);
    assertPreflightThrows(
      () => runPreflight('bitcoin-mainnet', { ...btcSigned, signedTxHex: badBtcHex }, btcUnsignedFixture, btcApproval(), isolation()),
      10,
    );
    // ETH: flip one hex digit inside s.
    const ethSigned = await signEth(ethUnsigned(), ethApproval(), KEY1, isolation());
    const ethFields = parseEthSignedTx(ethSigned.encoded);
    const badS = flipHexChar(bytesToHex(bigIntToMinimalBytes(ethFields.s)), 0);
    const badEthList = [
      bigIntToMinimalBytes(ethFields.chainId),
      bigIntToMinimalBytes(ethFields.nonce),
      bigIntToMinimalBytes(ethFields.maxPriorityFeePerGas),
      bigIntToMinimalBytes(ethFields.maxFeePerGas),
      bigIntToMinimalBytes(ethFields.gasLimit),
      ethFields.to,
      bigIntToMinimalBytes(ethFields.amount),
      ethFields.data,
      [],
      bigIntToMinimalBytes(ethFields.yParity),
      bigIntToMinimalBytes(ethFields.r),
      hexToBytes(badS, 'eth s'),
    ];
    const badEth = { ...ethSigned, encoded: `0x02${rlpEncode(badEthList).toString('hex')}` };
    assert.equal(verifyEth(badEth, ethUnsigned(), ethApproval()).valid, false);
    assertPreflightThrows(
      () => runPreflight('ethereum-mainnet', badEth, ethUnsigned(), ethApproval(), isolation()),
      10,
    );
    // TRON: flip one hex digit inside the 65-byte signature.
    const tronSigned = await signTron(tronUnsigned(), tronApproval(), KEY1, isolation());
    const badTronHex = tronSigned.signedTransactionHex.replace(tronSigned.signature, flipHexChar(tronSigned.signature, 10));
    assert.equal(
      verifyTron({ ...tronSigned, signedTransactionHex: badTronHex }, tronUnsigned(), tronApproval()).valid,
      false,
    );
    // TON: flip one byte of the signed BOC at the body cell data offset.
    const tonSigned = await signTon(tonUnsigned(), tonApproval(), KEY1, isolation());
    const tonBytes = Buffer.from(tonSigned.signedBocBase64, 'base64');
    const tonParsed = parseTonBoc(tonSigned.signedBocBase64);
    const envelope = tonParsed.cells[tonParsed.rootIndex];
    const bodyCell = tonParsed.cells[envelope.refs[envelope.refs.length - 1]];
    const badTonBytes = Buffer.from(tonBytes);
    badTonBytes[bodyCell.dataByteOffset] ^= 0x01;
    const badTon = { ...tonSigned, signedBocBase64: badTonBytes.toString('base64') };
    assert.equal(verifyTon(badTon, tonUnsigned(), tonApproval()).valid, false);
  });

  test('T14 determinism: same fixture + same key signs to identical bytes twice; different key fails the sender check', async () => {
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    const first = await signBtc(unsigned, approval, KEY1, isolation());
    const second = await signBtc(unsigned, approval, KEY1, isolation());
    assert.equal(first.signedTxHex, second.signedTxHex);
    assert.equal(first.txid, second.txid);
    await assert.rejects(
      () => signBtc(unsigned, approval, KEY2, isolation()),
      (error) => error instanceof PreflightError && error.checkId === 10,
    );
  });
});

describe('T35 fixture sanity', () => {
  // DA-010: the fixture keys are fresh temporary keys per run, so no
  // address can be pinned to a probe value. Assert derivation
  // consistency instead: every fixture address decodes back to the
  // hash / public key it was derived from.
  test('derived fixture addresses are consistent with their keys', () => {
    assert.equal(
      decodeBech32P2wpkh(BTC_A0).toString('hex'),
      bytesToHex(hash160(btcPub0)),
    );
    assert.equal(
      decodeBech32P2wpkh(BTC_A1).toString('hex'),
      bytesToHex(hash160(btcPub1)),
    );
    assert.equal(
      decodeBech32P2wpkh(BTC_AC).toString('hex'),
      bytesToHex(hash160(btcPub2)),
    );
    assert.equal(
      ETH_SENDER,
      publicKeyToEthAddress(temporaryKeyPublicKey(KEY1, false)),
    );
    assert.equal(
      TRON_OWNER,
      publicKeyToTronAddress(temporaryKeyPublicKey(KEY1, false)),
    );
    assert.equal(
      TRON_TO,
      publicKeyToTronAddress(temporaryKeyPublicKey(KEY2, false)),
    );
    assert.equal(TON_SENDER.slice(0, 2), 'UQ');
    assert.equal(tonAddressToHash(TON_SENDER, 'ton sender').length, 32);
  });
});

describe('R02-F12 signing strictness', () => {
  test('rejects noncanonical 65-byte public keys', () => {
    const P = 0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2Fn;
    const N = 0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141n;
    function modPow(base, exponent, modulus) {
      let result = 1n;
      base %= modulus;
      while (exponent > 0n) {
        if (exponent & 1n) result = (result * base) % modulus;
        base = (base * base) % modulus;
        exponent >>= 1n;
      }
      return result;
    }
    const x = P + 1n;
    const y = modPow(8n, (P + 1n) / 4n, P);
    const aliasKey = Buffer.concat([
      Buffer.from([0x04]),
      Buffer.from(x.toString(16).padStart(64, '0'), 'hex'),
      Buffer.from(y.toString(16).padStart(64, '0'), 'hex'),
    ]);
    assert.equal(localSigning.ecdsaVerify(Buffer.alloc(32), (P + 1n) % N, (P + 1n) % N, aliasKey), false);
  });

  test('rejects non-32-byte digests', () => {
    const pubkey = privateKeyToPublicKey(priv(1), true);
    assert.equal(localSigning.ecdsaVerify(Buffer.alloc(33), 1n, 1n, pubkey), false);
    assert.equal(localSigning.ecdsaRecover(Buffer.alloc(33), 1n, 1n, 0), null);
  });

  test('rejects non-BigInt r without throwing', () => {
    const pubkey = privateKeyToPublicKey(priv(1), true);
    assert.equal(localSigning.ecdsaVerify(Buffer.alloc(32), Buffer.from([1]), 1n, pubkey), false);
    assert.equal(localSigning.ecdsaVerify(Buffer.alloc(32), 1.5, 1n, pubkey), false);
    assert.equal(localSigning.ecdsaRecover(Buffer.alloc(32), Buffer.from([1]), 1n, 0), null);
  });

  test('rejects a DER negative r in a BTC witness signature', async () => {
    // Only KEY1 owns the fixture prevout (BTC_A0); the other keys fail
    // preflight 10. Whether r is sign-padded (DER 30 45 02 21 00...)
    // depends on the signature, so search amounts until one signs with
    // a padded r (about half of signatures pad; the old 20004-sat
    // variant was the padded one for the retired deterministic key).
    let btcUnsignedFixture;
    let btcApproval20004;
    let btcSigned;
    let btcParsed;
    for (let amount = 20000; amount < 20064; amount += 1) {
      const candidate = buildBtcP2wpkhUnsignedTx({
        utxos: [{ txid: BTC_TXID, vout: 0, valueSats: '30000', scriptPubKey: BTC_SCRIPT0 }],
        toAddress: BTC_A1,
        amountSats: String(amount),
        feeSats: '200',
        maxFeeSats: '200',
        changeAddress: BTC_AC,
      });
      const approval = btcApproval({ amountSats: String(amount) });
      const signed = await signBtc(candidate, approval, KEY1, isolation());
      const parsed = parseBtcSignedTx(signed.signedTxHex);
      if (parsed.witnesses[0][0][4] === 0x00) {
        btcUnsignedFixture = candidate;
        btcApproval20004 = approval;
        btcSigned = signed;
        btcParsed = parsed;
        break;
      }
    }
    assert.ok(btcSigned, 'no sign-padded r found in 64 amounts');
    assert.equal(verifyBtc(btcSigned, btcUnsignedFixture, btcApproval20004).valid, true);

    const signature = btcParsed.witnesses[0][0];
    const sigHex = bytesToHex(signature);
    const badSignature = Buffer.concat([signature.subarray(0, 4), signature.subarray(5)]);
    badSignature[1] -= 1;
    badSignature[3] -= 1;
    const sigLengthHex = signature.length.toString(16).padStart(2, '0');
    const badSigLengthHex = badSignature.length.toString(16).padStart(2, '0');
    // Keep the CompactSize witness-item length in sync with the shortened DER signature.
    const badBtcHex = btcSigned.signedTxHex
      .replace(`${sigLengthHex}${sigHex}`, `${badSigLengthHex}${sigHex}`)
      .replace(sigHex, bytesToHex(badSignature));
    const result = verifyBtc({ ...btcSigned, signedTxHex: badBtcHex }, btcUnsignedFixture, btcApproval20004);
    assert.equal(result.valid, false);
    assert.match(result.reason, /negative r/);
  });
});

describe('DA-010 temporary-key proof', () => {
  test('signing refuses raw 32-byte key material, even a valid secp key', async () => {
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    await assert.rejects(
      () => signBtc(unsigned, approval, priv(1), isolation()),
      /not a temporary key/,
    );
    await assert.rejects(
      () => signEth(ethUnsigned(), ethApproval(), Buffer.alloc(32, 1), isolation()),
      /not a temporary key/,
    );
  });

  test('signing refuses a forged handle that merely claims the kind', async () => {
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    const forged = Object.freeze({ kind: 'temporary-unfunded', createdAt: Date.now() });
    await assert.rejects(
      () => signBtc(unsigned, approval, forged, isolation()),
      /not a temporary key/,
    );
  });

  test('two temporary keys are distinct keys, and a destroyed key refuses to sign', async () => {
    const keyA = createTemporaryKey();
    const keyB = createTemporaryKey();
    assert.notEqual(
      bytesToHex(temporaryKeyPublicKey(keyA, true)),
      bytesToHex(temporaryKeyPublicKey(keyB, true)),
    );
    destroyTemporaryKey(keyA);
    const unsigned = btcUnsigned();
    const approval = btcApproval();
    await assert.rejects(
      () => signBtc(unsigned, approval, keyA, isolation()),
      /destroyed/,
    );
    destroyTemporaryKey(keyB);
  });

  test('a temporary key exposes no secret bytes on the handle', () => {
    const key = createTemporaryKey();
    const values = [
      ...Object.values(key),
      ...Object.getOwnPropertyNames(key).map((n) => key[n]),
    ];
    for (const value of values) {
      assert.equal(value instanceof Uint8Array, false, 'handle leaks key bytes');
    }
    assert.equal(key.kind, 'temporary-unfunded');
    destroyTemporaryKey(key);
  });
});
