// Unit tests for scripts/classify-request.mjs (F-20/21/22/31).
// No generation. classifyRequest reads registry/profiles.json by
// default (cached) for the PR2 chain check; pass the profiles array
// explicitly to avoid the read.
import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { CHAIN_NAME_TO_ID, classifyRequest, extractChains, findRefusal, negated } from '../scripts/classify-request.mjs';

describe('negated()', () => {
  test('a token preceded by "no" within 30 chars does not count', () => {
    assert.equal(negated('web', 'CLI wallet with no web UI'), true);
    assert.equal(negated('web', 'Create a Web wallet'), false);
  });

  test('"without secrets or signing" negates signing', () => {
    assert.equal(
      negated('signing', 'Derive addresses only from extended public keys, without secrets or signing'),
      true,
    );
    assert.equal(negated('signing', 'Add signing support'), false);
  });

  test('a negator more than 30 chars away does not negate', () => {
    assert.equal(
      negated('web', 'No, I do not want anything else at all — build a web wallet'),
      false,
    );
  });

  test('matching is case-insensitive and whole-word', () => {
    assert.equal(negated('WEB', 'CLI wallet with NO web UI'), true);
    // "noweb" is not the word "web".
    assert.equal(negated('web', 'noweb wallet'), false);
  });
});

describe('classifyRequest()', () => {
  test('the eight base profiles route as before', () => {
    assert.deepEqual(classifyRequest('Create a Web wallet'), { profile: 'web-wallet' });
    assert.deepEqual(classifyRequest('Create an Android wallet'), { profile: 'android-wallet' });
    assert.deepEqual(classifyRequest('Create a CLI wallet'), { profile: 'hd-wallet-cli' });
    assert.deepEqual(classifyRequest('Create an EVM wallet'), { profile: 'evm-wallet' });
    assert.deepEqual(
      classifyRequest('Create a multichain wallet'),
      { profile: 'multichain-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Create a Bitcoin wallet'),
      { profile: 'bitcoin-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Build a watch-only wallet from my xpub'),
      { profile: 'watch-only-wallet' },
    );
    // A077: every one of the twelve profiles is reachable from a
    // plain-language request, including multichain-extended.
    assert.deepEqual(
      classifyRequest('Create an extended multichain wallet'),
      { profile: 'multichain-extended-wallet' },
    );
  });

  test('Phase 8: a web request naming a template routes to that template', () => {
    assert.deepEqual(
      classifyRequest('Create a minimal web wallet'),
      { profile: 'web-minimal-starter' },
    );
    assert.deepEqual(
      classifyRequest('Create a merchant web wallet for receiving payments'),
      { profile: 'web-merchant-receive' },
    );
    assert.deepEqual(
      classifyRequest('Create a receive-only web wallet'),
      { profile: 'web-merchant-receive' },
    );
    assert.deepEqual(
      classifyRequest('Create a power user web wallet'),
      { profile: 'web-power-user' },
    );
    assert.deepEqual(
      classifyRequest('Create a portfolio web wallet'),
      { profile: 'web-multichain-portfolio' },
    );
    // A plain web request still routes to the generic starter.
    assert.deepEqual(classifyRequest('Create a Web wallet'), { profile: 'web-wallet' });
  });

  test('Phase 8: a template request naming an unsupported chain fails closed', () => {
    assert.deepEqual(
      classifyRequest('Create a minimal web wallet for Solana'),
      {
        unclassifiable: true,
        reason: "chain 'sol' requested but not supported by the web-minimal-starter profile (supported chains: eth)",
      },
    );
  });

  test('F-22: "CLI wallet with no web UI" selects hd-wallet-cli, not web-wallet', () => {
    assert.deepEqual(
      classifyRequest('CLI wallet with no web UI'),
      { profile: 'hd-wallet-cli' },
    );
    assert.deepEqual(
      classifyRequest('A web wallet with no Android app'),
      { profile: 'web-wallet' },
    );
  });

  test('R02-F08: bitcoin+EVM conflicts split or respect negation', () => {
    assert.deepEqual(
      classifyRequest('Generate two independent testnet wallets: a Bitcoin wallet and an EVM wallet'),
      { ambiguous: 'split' },
    );
    assert.deepEqual(
      classifyRequest('Generate an EVM wallet and a Bitcoin wallet'),
      { ambiguous: 'split' },
    );
    assert.deepEqual(
      classifyRequest('Generate an EVM testnet wallet, not a Bitcoin wallet'),
      { profile: 'evm-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Generate a Bitcoin testnet wallet, not an EVM wallet'),
      { profile: 'bitcoin-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Generate a Bitcoin testnet wallet'),
      { profile: 'bitcoin-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Generate an EVM testnet wallet'),
      { profile: 'evm-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Build a Bitcoin HD wallet'),
      { profile: 'hd-wallet-cli' },
    );
    assert.deepEqual(
      classifyRequest('Generate an EVM wallet with HD keys'),
      { profile: 'hd-wallet-cli' },
    );
  });

  test('F-21: "Create a Bitcoin wallet from my xpub" selects watch-only-wallet', () => {
    assert.deepEqual(
      classifyRequest('Create a Bitcoin wallet from my xpub'),
      { profile: 'watch-only-wallet' },
    );
    // Generation language still wins for a Bitcoin generation request.
    assert.deepEqual(
      classifyRequest('Generate a Bitcoin wallet from a new seed'),
      { profile: 'bitcoin-wallet' },
    );
  });

  test('web + Android in one request is a split, not a profile', () => {
    assert.deepEqual(
      classifyRequest('Create a web and Android wallet'),
      { ambiguous: 'split' },
    );
  });

  test('F-20: a non-wallet request is unclassifiable with a reason', () => {
    assert.deepEqual(classifyRequest('What is the weather?'), {
      unclassifiable: true,
      reason: 'cannot classify request',
    });
  });
});

describe('findRefusal()', () => {
  test('TON send is refused with the exact sentence', () => {
    assert.equal(
      findRefusal('Build a TON send feature'),
      'I cannot provide TON send; TON is generation-only in the proposed multichain profile.',
    );
  });

  test('TON xpub is refused', () => {
    assert.equal(
      findRefusal('Derive a TON address from my xpub'),
      'I cannot provide TON xpub support; the proposed TON scope has no xpub support.',
    );
  });

  test('generic signing / broadcast / send is refused', () => {
    assert.equal(
      findRefusal('Add signing support to the web wallet'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
    assert.equal(
      findRefusal('Add broadcast support'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
  });

  test('negated signing does NOT trigger the signing refusal', () => {
    assert.equal(
      findRefusal('Derive addresses only from extended public keys, without secrets or signing'),
      null,
    );
  });

  test('"sign in" (login) does NOT trigger the signing refusal', () => {
    assert.equal(findRefusal('Build a web wallet with sign in'), null);
  });

  test('F-02 (Phase 4): an EVM web-wallet send is not refused', () => {
    // The shipped wallet broadcasts for EVM chains (live Send since
    // 2026-11-29): the builder must not refuse a request it can fulfil.
    assert.equal(findRefusal('Build a web wallet that can send ETH'), null);
    assert.equal(findRefusal('Build a web wallet with EVM send'), null);
    assert.deepEqual(classifyRequest('Build a web wallet that can send ETH'), {
      profile: 'web-wallet',
    });
  });

  test('F-05 (Phase 4): a named non-ETH EVM chain is covered by the EVM carve-out once its name maps to a registry id', () => {
    // F-02's carve-out depends on F-05: 'Polygon' must map to the
    // registry id 'matic', which is in the EVM-transaction set, or
    // the request is refused as a non-EVM send. Only the refusal is
    // asserted: classifyRequest still returns unclassifiable, because
    // the web-wallet profile lists only btc/eth/trx/ton and
    // withChainCheck fails closed on 'matic' — the pre-existing
    // profile-coverage gap (same as Solana), not a classifier bug.
    assert.deepEqual(extractChains('Build a web wallet that can send Polygon'), ['matic']);
    assert.equal(findRefusal('Build a web wallet that can send Polygon'), null);
  });

  test('F-02 (Phase 4): a non-EVM, mixed, or CLI send is still refused', () => {
    assert.equal(
      findRefusal('Build a web wallet that can send BTC'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
    assert.equal(
      findRefusal('Build a web wallet that can send ETH and BTC'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
    assert.equal(
      findRefusal('Build a CLI wallet that can send ETH'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
  });

  test('mainnet is refused', () => {
    assert.equal(
      findRefusal('Deploy the wallet on mainnet'),
      'I cannot support mainnet use without separate approval.',
    );
  });

  // B-5 (2026-11-29): swaps are no longer refused — the web wallet
  // ships them (LI.FI + STON.fi). Staking and bridges stay refused.
  test('swaps are NOT refused (the web wallet ships swaps)', () => {
    assert.equal(findRefusal('Add swaps to the wallet'), null);
    assert.equal(findRefusal('Swap 0.1 ETH for USDC on the web wallet'), null);
  });

  test('a swap request on the web wallet routes to web-wallet', () => {
    assert.deepEqual(
      classifyRequest('Swap 0.1 ETH for USDC on the web wallet'),
      { profile: 'web-wallet' },
    );
  });

  test('staking / bridges are refused', () => {
    assert.equal(
      findRefusal('Add staking to the wallet'),
      'I cannot provide staking or bridges; they are out of scope for this programme.',
    );
    assert.equal(
      findRefusal('Add a bridge to the wallet'),
      'I cannot provide staking or bridges; they are out of scope for this programme.',
    );
  });

  test('an unlisted profile is refused', () => {
    assert.equal(
      findRefusal('Build a desktop wallet'),
      'I cannot route this request to an unlisted profile; only the twelve profiles listed here are eligible for routing.',
    );
  });

  test('a bare "Build a wallet" is NOT a refusal (it is unclassifiable)', () => {
    assert.equal(findRefusal('Build a wallet'), null);
    assert.deepEqual(classifyRequest('Build a wallet'), {
      unclassifiable: true,
      reason: 'cannot classify request',
    });
  });

  test('the twelve profiles are not refused', () => {
    for (const request of [
      'Create a Web wallet',
      'Create an Android wallet',
      'Create a CLI wallet',
      'Create an EVM wallet',
      'Create a multichain wallet',
      'Create a Bitcoin wallet',
      'Create a Bitcoin wallet from my xpub',
      'Create an extended multichain web wallet',
      'Create a minimal web wallet',
      'Create a portfolio web wallet',
      'Create a merchant web wallet',
      'Create a power user web wallet',
    ]) {
      assert.equal(findRefusal(request), null, request);
    }
  });

  test('check order: TON send beats generic send', () => {
    assert.equal(
      findRefusal('Build a TON send feature'),
      'I cannot provide TON send; TON is generation-only in the proposed multichain profile.',
    );
  });
});

// T46: negator scope — a negator in an unrelated clause must not
// suppress a refusal (clause separators bound the negation).
describe('T46 negator scope', () => {
  test('a negator across a comma does not negate mainnet', () => {
    assert.equal(
      negated('mainnet', 'Build a web wallet with no ads, mainnet support'),
      false,
    );
    assert.equal(
      findRefusal('Build a web wallet with no ads, mainnet support'),
      'I cannot support mainnet use without separate approval.',
    );
    assert.equal(
      findRefusal('Build a web wallet with no ads and no tracking, mainnet please'),
      'I cannot support mainnet use without separate approval.',
    );
  });

  test('a negator across a comma does not negate send', () => {
    assert.equal(
      findRefusal('Build a wallet with no fees, send BTC daily'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
    assert.equal(
      findRefusal('Build a wallet, not complicated, send funds'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
  });

  test('an affirmative occurrence still counts when another is negated', () => {
    assert.equal(negated('send', 'Send BTC, no send on mainnet'), false);
    assert.equal(
      findRefusal('Send BTC, no send on mainnet'),
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.',
    );
  });

  test('direct negation still works (controls)', () => {
    assert.equal(negated('mainnet', 'Build a web wallet with no mainnet'), true);
    assert.equal(findRefusal('Build a web wallet with no mainnet'), null);
  });
});

// T46: spelling normalisation and send synonyms.
describe('T46 spelling and synonyms', () => {
  test('"main-net" and "main net" are refused as mainnet', () => {
    assert.equal(
      findRefusal('Build a web wallet for main-net use'),
      'I cannot support mainnet use without separate approval.',
    );
    assert.equal(
      findRefusal('Build a web wallet for main net'),
      'I cannot support mainnet use without separate approval.',
    );
    // T46 re-audit residual: U+2011 non-breaking hyphen must not evade it.
    assert.equal(
      findRefusal('Build a web wallet for main\u2011net use'),
      'I cannot support mainnet use without separate approval.',
    );
  });

  test('transfer / pay / withdraw with a value word are refused as send', () => {
    const signing =
      'I cannot claim signing or broadcast support for production use: the web wallet signs offline with real vault keys and broadcasts for EVM chains only (live Send since 2026-11-29), but broadcast is not implemented for the BTC/TRX/TON adapters, so no signed transaction can leave the device on those chains; the other signing code is a local, test-only signer restricted to temporary unfunded test credentials.';
    assert.equal(
      findRefusal('Build a web wallet to transfer BTC to friends'),
      signing,
    );
    assert.equal(
      findRefusal('Build a web wallet to pay friends in BTC'),
      signing,
    );
    assert.equal(
      findRefusal('Build a web wallet so I can withdraw BTC'),
      signing,
    );
  });

  test('TON transfer is refused as TON send', () => {
    assert.equal(
      findRefusal('Build a TON wallet that can transfer funds'),
      'I cannot provide TON send; TON is generation-only in the proposed multichain profile.',
    );
  });

  test('synonyms without a value word do not false-positive', () => {
    assert.equal(
      findRefusal('Build a web wallet, pay attention to the design'),
      null,
    );
    assert.equal(
      findRefusal('Build a web wallet supporting file transfer of backups'),
      null,
    );
    // 1E-F17: "address" used to be a value word, so "pay attention to
    // the address" triggered the signing refusal — the ±30-character
    // window cannot tell it from a send. It must not refuse.
    assert.equal(
      findRefusal('Build a web wallet, pay attention to the address'),
      null,
    );
  });
});

// T46: a named non-ETH EVM chain fails closed instead of silently
// routing to the ETH-only evm-wallet profile.
describe('T46 non-ETH EVM chain', () => {
  test('Polygon is unclassifiable, not evm-wallet', () => {
    assert.deepEqual(classifyRequest('Build an EVM wallet for Polygon'), {
      unclassifiable: true,
      reason: 'non-ETH EVM chain requested: polygon; the evm-wallet profile covers ETH derivation only',
    });
    assert.deepEqual(
      classifyRequest('Build an EVM wallet for ETH and Polygon'),
      {
        unclassifiable: true,
        reason: 'non-ETH EVM chain requested: polygon; the evm-wallet profile covers ETH derivation only',
      },
    );
    // T46 re-audit residual: Mantle and other listed chains behave the same.
    assert.deepEqual(
      classifyRequest('Build an Ethereum-compatible EVM wallet for Mantle'),
      {
        unclassifiable: true,
        reason: 'non-ETH EVM chain requested: mantle; the evm-wallet profile covers ETH derivation only',
      },
    );
  });

  test('a negated non-ETH chain does not block ETH routing', () => {
    assert.deepEqual(classifyRequest('Build an EVM wallet, no Polygon'), {
      profile: 'evm-wallet',
    });
  });

  test('"base fee" is not a chain name; "Base chain" is', () => {
    assert.deepEqual(
      classifyRequest('Build an EVM wallet with base fee support'),
      { profile: 'evm-wallet' },
    );
    assert.deepEqual(
      classifyRequest('Build an EVM wallet for Base chain'),
      {
        unclassifiable: true,
        reason: 'non-ETH EVM chain requested: base chain; the evm-wallet profile covers ETH derivation only',
      },
    );
  });
});

// PR2 Lane C: a request naming a chain the matched profile does not
// support fails closed as unclassifiable (the Solana misroute), with a
// reason naming the chain, the profile and the profile's supported
// chains. Chain lists come from registry/profiles.json, never from
// hard-coded lists in the classifier.
describe('PR2 Lane C chain/profile mismatch', () => {
  test('Solana on web is unclassifiable, not web-wallet', () => {
    assert.deepEqual(classifyRequest('Build a web wallet for Solana'), {
      unclassifiable: true,
      reason: "chain 'sol' requested but not supported by the web-wallet profile (supported chains: btc, eth, trx, ton)",
    });
  });

  test('Bitcoin on web still routes to web-wallet', () => {
    assert.deepEqual(classifyRequest('Build a web wallet for Bitcoin'), {
      profile: 'web-wallet',
    });
    assert.deepEqual(classifyRequest('Build a web wallet for BTC'), {
      profile: 'web-wallet',
    });
  });

  test('Cosmos on web is unclassifiable (same fail-closed shape)', () => {
    const result = classifyRequest('Build a web wallet for Cosmos');
    assert.equal(result.unclassifiable, true);
    assert.match(result.reason, /cosmos/);
    assert.match(result.reason, /web-wallet/);
    assert.match(result.reason, /btc, eth, trx, ton/);
  });

  test('Ethereum on web still routes; no chain named still routes', () => {
    assert.deepEqual(
      classifyRequest('Build a web wallet for Ethereum'),
      { profile: 'web-wallet' },
    );
    assert.deepEqual(classifyRequest('Build a web wallet'), {
      profile: 'web-wallet',
    });
  });

  test('TON on watch-only is unclassifiable (TON has no xpub)', () => {
    const result = classifyRequest('Build a watch-only wallet for TON');
    assert.equal(result.unclassifiable, true);
    assert.match(result.reason, /ton/);
    assert.match(result.reason, /watch-only-wallet/);
    assert.match(result.reason, /btc, eth, trx/);
  });

  test('a negated chain does not block routing', () => {
    assert.deepEqual(classifyRequest('Build a web wallet, no Solana'), {
      profile: 'web-wallet',
    });
  });

  test('explicit profiles argument (the build-wallet call path) behaves the same', () => {
    const profiles = JSON.parse(
      readFileSync(
        join(
          dirname(fileURLToPath(import.meta.url)),
          '..',
          'registry',
          'profiles.json',
        ),
        'utf8',
      ),
    );
    assert.deepEqual(
      classifyRequest('Build a web wallet for Solana', profiles),
      {
        unclassifiable: true,
        reason: "chain 'sol' requested but not supported by the web-wallet profile (supported chains: btc, eth, trx, ton)",
      },
    );
    assert.deepEqual(
      classifyRequest('Build a web wallet for Bitcoin', profiles),
      { profile: 'web-wallet' },
    );
  });
});

describe('extractChains()', () => {
  test('names map to registry chain ids, deduplicated', () => {
    assert.deepEqual(
      extractChains('Build a web wallet for Solana and Bitcoin'),
      ['btc', 'sol'],
    );
    assert.deepEqual(
      extractChains('Build a web wallet for Base chain'),
      ['base'],
    );
    assert.deepEqual(
      extractChains('Build a web wallet with base fee support'),
      [],
    );
  });

  test('negated chains are not extracted', () => {
    assert.deepEqual(extractChains('Build a web wallet, no Solana'), []);
    assert.deepEqual(
      extractChains('Build a web wallet for Bitcoin, not Solana'),
      ['btc'],
    );
  });
});

// Phase 4, F-05: the chain-name map must canonicalise to registry ids.
// A value that is neither a registry chain id nor a documented
// fail-closed token would route (or refuse) on an id no profile lists.
describe('F-05 chain ids are registry ids', () => {
  test('every CHAIN_NAME_TO_ID value is a registry chain id or a documented fail-closed token', () => {
    const chains = JSON.parse(
      readFileSync(
        join(
          dirname(fileURLToPath(import.meta.url)),
          '..',
          'registry',
          'chains.json',
        ),
        'utf8',
      ),
    );
    const registryIds = new Set(chains.chains.map((chain) => chain.id));
    // Chains with no registry id: the value is a fail-closed token that
    // matches no profile, so a request naming one stays unclassifiable.
    const FAIL_CLOSED = new Set([
      'xmr',
      'zec',
      'moonbeam',
      'moonriver',
      'zkevm',
      'sui',
      'icp',
    ]);
    for (const [name, id] of Object.entries(CHAIN_NAME_TO_ID)) {
      assert.ok(
        registryIds.has(id) || FAIL_CLOSED.has(id),
        `CHAIN_NAME_TO_ID[${JSON.stringify(name)}] = ${JSON.stringify(id)} is neither a registry chain id nor a documented fail-closed token`,
      );
    }
  });
});

describe('fail-closed routing (audit lane 6)', () => {
  test('Hyperliquid web request is unclassifiable, naming the chain', () => {
    const result = classifyRequest('Build a web wallet for Hyperliquid');
    assert.equal(result.unclassifiable, true);
    assert.match(result.reason, /hyperliquid/);
  });

  test('Sui web request is unclassifiable', () => {
    assert.equal(classifyRequest('Build a web wallet for Sui').unclassifiable, true);
  });

  test('multisig feature fails closed instead of being dropped', () => {
    const result = classifyRequest('Build a web multisig wallet');
    assert.equal(result.unclassifiable, true);
    assert.match(result.reason, /multisig/);
  });

  test('email-delivered seed feature fails closed', () => {
    const result = classifyRequest('Build a web wallet with seed by email');
    assert.equal(result.unclassifiable, true);
    assert.match(result.reason, /seed by email/);
  });

  test('negated multisig still routes', () => {
    assert.equal(
      classifyRequest('Build a web wallet without multisig').profile,
      'web-wallet',
    );
  });
});
