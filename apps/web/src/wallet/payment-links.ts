// Payment-request URIs (token gaps, item 3).
//
// One format per chain, each verified against its real spec — never
// invented:
// - BTC / LTC / DOGE: BIP-21 (https://bips.dev/21) —
//   bitcoin:<address>?amount=<decimal BTC>
// - EVM natives + ERC-20: EIP-681 (https://eips.ethereum.org/EIPS/eip-681) —
//   ethereum:<target>@<chainId>?value=<wei> for a native payment, or
//   ethereum:<tokenContract>@<chainId>/transfer?address=<to>&uint256=<base>
//   for a token payment. The chain id is always included (it defaults
//   to 1 when omitted, which would misroute a Base payment to Ethereum).
// - SOL: Solana Pay (solana-foundation/pay SPEC.md) —
//   solana:<recipient>?amount=<decimal SOL> (user units, never lamports)
//   for native SOL, or solana:<recipient>?amount=<decimal>&spl-token=<mint>
//   for an SPL token: the recipient stays the native SOL account (the
//   wallet derives the associated token account from recipient + mint),
//   and the amount is in decimal token units. Without spl-token the URL
//   is a native SOL transfer — a token amount without it would be paid
//   in SOL, so the token path must always carry the mint.
// - TON: ton://transfer/<address>?amount=<nanotons>
//   (https://docs.ton.org/onboarding/wallet-apps/deep-links;
//   1 TON = 10^9 nanotons) for native TON, or
//   ton://transfer/<address>?jetton=<jetton master>&amount=<base units>
//   for a Jetton (docs.ton.org deep links: the jetton parameter names
//   the Jetton master contract and the amount is then in the Jetton's
//   own smallest units, e.g. 1 USDT = 1,000,000 units at 6 decimals).
//   Without jetton the URL is a native TON transfer — a Jetton amount
//   without it would be paid in TON, so the token path must always
//   carry the master address.
// - TRON: there is NO bare payment-request URI standard. TronLink's
//   transfer deep link (tronlinkoutside://pull.activity?param={...}) is
//   a vendor dApp-callback link, not a payment request, so buildPaymentUri
//   refuses TRON rather than inventing a tron: URI. A TRON receive is
//   still shareable as a Bawa web link (buildBawaSendLink), which the
//   app's own Send screen prefills.
// - Starknet (allowlist expansion 2026-12-04): the same rule — no
//   payment-request URI standard exists, so buildPaymentUri refuses
//   rather than inventing a starknet: URI, and the payer page QR
//   falls back to the Bawa send link. The payer can still pay from
//   their own Starknet wallet using the address the page shows.
//
// Patterns mined (read-only web viewing, no code copied): MetaMask
// Mobile deeplinking docs — an EIP-681 link is parsed, the wallet
// switches to the requested chain, then opens its Send screen — and
// the erc681.org adoption audit — handlers route ethereum: URIs into
// the send flow and accept only a native payment or a transfer call;
// any other function name is rejected.
//
// The Bawa web link (/send?chain=&to=&amount=&token=) is the
// cross-wallet fallback: any wallet (or desktop browser) that opens it
// lands on this app's Send screen with chain, recipient, amount and
// token prefilled. The OS-level app chooser for bitcoin:/ethereum:
// links is platform behaviour outside this app; in-app, the Send
// screen's chain picker is the wallet chooser.
import { CHAINS, SUPPORTED_CHAINS, type ChainId } from './chains';
import {
  canonicalDecimalAmountText,
  decimalToBaseUnits,
} from './chain-amount-format';
import {
  DEFAULT_TOKENS,
  isValidTronAddress,
  validateEvmContractAddress,
  validateSolMintAddress,
  validateTonJettonAddress,
} from './tokens';
import { decodeBase58Check, decodeBtcBech32, isValidTestnetBtcAddress } from './devnet';
import {
  BECH32_CHARSET,
  BECH32_CONSTANT,
  BECH32M_CONSTANT,
  bech32Polymod,
  convertBits,
  crc16Xmodem,
  hrpExpand,
} from '../engine/address-codecs';
import { isValidKaspaAddress } from '../engine/kaspa-address';
import { isValidStarknetAddress } from '../engine/starknet-derive';
import { isValidProvenanceAddress } from '../engine/provenance-address';
import { sameContract } from './identity';

interface PaymentRequest {
  chain: ChainId;
  /** Recipient address (the token contract for an ERC-20 payment lives in tokenContract). */
  address: string;
  /** Decimal amount in user units (e.g. '0.5' BTC, '25' USDC). */
  amount?: string;
  /** ERC-20 contract / SPL mint / Jetton master when this pays a token
   * rather than the native coin. */
  tokenContract?: string;
  /** Decimals of tokenContract; required for a token payment. */
  tokenDecimals?: number;
  label?: string;
  message?: string;
  /**
   * A35: merchant reference / order id. Carried where the URI
   * standard supports it (Solana Pay memo, TON text comment,
   * BIP-21 message fallback) so the wallet shows which invoice
   * is being paid. EIP-681 has no label/reference field — the
   * payer page keeps the reference beside Open in wallet there.
   */
  reference?: string;
  /**
   * S6 devnet: build the URI for a devnet payment. BTC accepts the
   * testnet address forms (tb1 / m/n base58) and EVM eth uses the
   * Sepolia chain id (11155111); other chains keep their mainnet
   * behaviour (their devnet forms share the mainnet address shape).
   */
  /** B22: Solana Pay reference keys (repeatable), validated and carried for reconciliation. */
  references?: string[];
  /** B22: Solana Pay memo, carried verbatim (bounded). */
  memo?: string;
  /** B28: EIP-681 only — false when the URI named no @chain_id, so Send must confirm the chain with the payer. */
  chainIdExplicit?: boolean;
  devnet?: boolean;
}

type PaymentUriResult =
  | { ok: true; uri: string }
  | { ok: false; reason: string };

type ParsePaymentUriResult =
  | { ok: true; request: PaymentRequest }
  | { ok: false; reason: string };

const BIP21: Record<string, { chain: ChainId; decimals: number }> = {
  bitcoin: { chain: 'btc', decimals: 8 },
  litecoin: { chain: 'ltc', decimals: 8 },
  dogecoin: { chain: 'doge', decimals: 8 },
};

/** Exact decimal math: base units back to a decimal string, no floats. */
function baseUnitsToDecimal(value: string, decimals: number): string | null {
  // Iter51: bound the digit string before regex/slicing; a
  // uint256 is 78 digits, so 128 is generous headroom.
  if (value.length > 128 || !/^\d+$/.test(value)) return null;
  const padded = value.padStart(decimals + 1, '0');
  const whole = padded.slice(0, padded.length - decimals);
  const fraction = padded.slice(padded.length - decimals).replace(/0+$/, '');
  return fraction === '' ? whole : `${whole}.${fraction}`;
}

function isSupportedChain(value: string): value is ChainId {
  return (SUPPORTED_CHAINS as readonly string[]).includes(value);
}

// Payment-link address validation (L-15): a link or URI that carries
// a malformed recipient must be refused here, not prefilled into Send
// or shared as a QR. The checks are the same shapes validateRecipient
// enforces before signing, minus the live Wallet Core step: full
// checksums where a cheap pure validator exists (EVM checksum, TRON /
// SOL base58, TON CRC, BTC / LTC bech32 + base58check, DOGE
// base58check). Chains with no lightweight in-repo validator (the
// non-EVM, non-listed chains) accept any non-empty address here — the
// Send flow's validateRecipient is the enforcement there.
function isValidBech32Address(address: string, hrp: string): boolean {
  // Generic bech32 / bech32m verify, mirroring decodeBtcBech32 in
  // devnet.ts (which is bc/tb-only, so LTC needs its own hrp).
  if (address.length > 90) return false;
  if (/[a-z]/.test(address) && /[A-Z]/.test(address)) return false;
  const lower = address.toLowerCase();
  const separator = lower.lastIndexOf('1');
  if (separator < 1 || lower.length - separator - 1 < 6) return false;
  if (lower.slice(0, separator) !== hrp) return false;
  const dataPart = lower.slice(separator + 1);
  const data: number[] = [];
  for (const character of dataPart) {
    const value = BECH32_CHARSET.indexOf(character);
    if (value === -1) return false;
    data.push(value);
  }
  const polymod = bech32Polymod([...hrpExpand(hrp), ...data]);
  const witnessVersion = data[0]!;
  if (witnessVersion === 0 && polymod !== BECH32_CONSTANT) return false;
  if (witnessVersion === 1 && polymod !== BECH32M_CONSTANT) return false;
  if (witnessVersion !== 0 && witnessVersion !== 1) return false;
  const program = convertBits(data.slice(1, data.length - 6), 5, 8);
  if (program === null) return false;
  if (witnessVersion === 0 && program.length !== 20 && program.length !== 32) {
    return false;
  }
  if (witnessVersion === 1 && program.length !== 32) return false;
  return true;
}

function isValidTonFriendlyAddress(address: string): boolean {
  // TON user-friendly form (TEP-0002): 48 base64url chars decoding to
  // 36 bytes — flags 0x11 bounceable / 0x51 non-bounceable, workchain
  // 0x00 / 0xff, 32-byte hash, 2-byte CRC16-XMODEM. The raw form (0: +
  // 64 hex) is accepted as-is. Mirrors isValidTestnetTonAddress in
  // devnet.ts (testnet tags) for the mainnet tags, including the CRC.
  if (/^0:[0-9a-fA-F]{64}$/.test(address)) return true;
  if (!/^[A-Za-z0-9+/=_-]{48}$/.test(address)) return false;
  const standard = address.replace(/-/g, '+').replace(/_/g, '/');
  let binary: string;
  try {
    binary = globalThis.atob(standard);
  } catch {
    return false;
  }
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  if (bytes.length !== 36) return false;
  if (bytes[0] !== 0x11 && bytes[0] !== 0x51) return false;
  if (bytes[1] !== 0x00 && bytes[1] !== 0xff) return false;
  const storedCrc = (bytes[34]! << 8) | bytes[35]!;
  return crc16Xmodem(bytes.subarray(0, 34)) === storedCrc;
}

function isValidPaymentAddress(chain: ChainId, address: string, devnet = false): boolean {
  const value = address.trim();
  if (value === '') return false;
  if (chain === 'btc') {
    // Devnet BTC is a testnet address (tb1 / m/n base58) — the
    // mainnet forms must not validate there, and vice versa.
    if (devnet) return isValidTestnetBtcAddress(value);
    if (decodeBtcBech32(value)?.hrp === 'bc') return true;
    const decoded = decodeBase58Check(value);
    return decoded !== null && (decoded.version === 0x00 || decoded.version === 0x05);
  }
  if (chain === 'ltc') {
    if (isValidBech32Address(value, 'ltc')) return true;
    const decoded = decodeBase58Check(value);
    return decoded !== null && (decoded.version === 0x30 || decoded.version === 0x32);
  }
  if (chain === 'doge') {
    const decoded = decodeBase58Check(value);
    return decoded !== null && decoded.version === 0x1e;
  }
  if (chain === 'sol') return validateSolMintAddress(value).ok;
  if (chain === 'ton') return isValidTonFriendlyAddress(value);
  if (chain === 'trx') return isValidTronAddress(value);
  if (chain === 'kaspa') return isValidKaspaAddress(value);
  if (chain === 'starknet') return isValidStarknetAddress(value);
  // Iter16 matrix: Aptos/Sui/Provenance are payable, so a garbage
  // recipient must refuse here (build + send-link parse) instead of
  // the old any-non-empty fallthrough prefilling Send with it.
  // Shapes mirror payment-pages' link validators.
  if (chain === 'aptos') return /^0x[0-9a-fA-F]{1,64}$/.test(value);
  if (chain === 'sui') return /^0x[0-9a-fA-F]{64}$/.test(value);
  if (chain === 'provenance') return isValidProvenanceAddress(value);
  if (CHAINS[chain].evmChainId !== null) {
    // Iter16: Ronin's derived form is ronin:<40 hex>; it is the
    // same account as 0x<40 hex> and valid only on Ronin.
    if (chain === 'ronin' && /^ronin:[0-9a-fA-F]{40}$/.test(value)) {
      return validateEvmContractAddress(`0x${value.slice(6)}`).ok;
    }
    return validateEvmContractAddress(value).ok;
  }
  return true;
}

/**
 * A14: chain-format check for a token contract (EVM 0x address,
 * SPL mint, Jetton master, TRC-20 address; other chains keep
 * their own forms). Exported so link parse/build refuse a
 * contract the URI builder would refuse, instead of the payer
 * page silently degrading to a broken send link.
 */
export function isValidPaymentToken(chain: ChainId, token: string): boolean {
  const value = token.trim();
  if (value === '') return false;
  if (CHAINS[chain].evmChainId !== null) {
    return validateEvmContractAddress(value).ok;
  }
  if (chain === 'sol') return validateSolMintAddress(value).ok;
  if (chain === 'ton') return validateTonJettonAddress(value).ok;
  if (chain === 'trx') return isValidTronAddress(value);
  if (chain === 'starknet') return isValidStarknetAddress(value);
  if (chain === 'sui') return /^0x[0-9a-fA-F]{64}$/.test(value);
  if (chain === 'aptos') {
    return /^0x[0-9a-fA-F]{1,64}(::[A-Za-z_][A-Za-z0-9_]*::[A-Za-z_][A-Za-z0-9_]*)?$/.test(value);
  }
  return true;
}

/** Iter16: ronin:<hex> -> 0x<hex> for EIP-681 (same account). */
function normalizeEvmAddress(chain: ChainId, address: string): string {
  const value = address.trim();
  if (chain === 'ronin' && /^ronin:[0-9a-fA-F]{40}$/.test(value)) {
    return `0x${value.slice(6)}`;
  }
  return address;
}

function isValidLinkAmount(amount: string): boolean {
  // A positive decimal in user units: no exponent, no sign, no zero.
  // Iteration 38: positivity is read off the digit string
  // itself, bounded like the other amount parsers.
  // Number(amount) underflowed a positive amount with
  // hundreds of fractional digits to 0 (refusing the whole
  // link) and overflowed a hundreds-digit integer to
  // Infinity (passing it).
  if (amount.length > 1_000 || !/^\d+(\.\d+)?$/.test(amount)) {
    return false;
  }
  return /[1-9]/.test(amount);
}

function evmChainForId(chainId: number): ChainId | null {
  for (const chain of SUPPORTED_CHAINS) {
    if (CHAINS[chain].evmChainId === chainId) return chain;
  }
  return null;
}

function validAmount(amount: string, decimals: number): boolean {
  // Iter37: zero is not a payment amount (parseBawaSendLink already
  // refuses it); a zero-value URI or transfer request is refused
  // here too, at every layer that builds one.
  const baseUnits = decimalToBaseUnits(amount, decimals);
  return baseUnits !== null && baseUnits !== '0';
}

/**
 * A12: the largest base-unit amount a payment on this chain can
 * honestly name. Above it the QR is unpayable (wallets reject or
 * truncate) while the page still claimed "exact amount". Bounds are
 * the chain word size or supply where one exists (EVM/TRC-20/
 * Starknet uint256, Solana/Sui/Aptos u64, BTC/LTC supply, Jetton
 * varuint120) and a generous supply-multiple cap where supply is
 * uncapped (DOGE/TRX/TON native) — far above any real payment, far
 * below a crafted 90-digit amount. Token amounts on chains not
 * listed keep the uint256 bound.
 */
export function maxPaymentBaseUnits(
  chain: ChainId,
  tokenContract?: string,
): bigint {
  const uint256 = (1n << 256n) - 1n;
  const u64 = (1n << 64n) - 1n;
  if (tokenContract !== undefined) {
    if (chain === 'sol' || chain === 'sui' || chain === 'aptos') return u64;
    if (chain === 'ton') return (1n << 120n) - 1n;
    return uint256;
  }
  switch (chain) {
    case 'btc':
      return 21_000_000n * 100_000_000n;
    case 'ltc':
      return 84_000_000n * 100_000_000n;
    case 'doge':
      return 1_000_000_000_000n * 100_000_000n;
    case 'sol':
    case 'sui':
    case 'aptos':
      return u64;
    case 'ton':
      return 100_000_000_000n * 1_000_000_000n;
    case 'trx':
      return 1_000_000_000_000n * 1_000_000n;
    default:
      return uint256;
  }
}

/** A12: true when a base-unit amount is past the chain bound above. */
export function isPaymentAmountTooLarge(
  chain: ChainId,
  baseUnits: string,
  tokenContract?: string,
): boolean {
  if (!/^\d+$/.test(baseUnits)) return true;
  return BigInt(baseUnits) > maxPaymentBaseUnits(chain, tokenContract);
}

/**
 * A1: the amount as it may appear inside a URI or link — canonical
 * plain decimal, grouping stripped ("1,000.5" -> "1000.5"). Null
 * when the text is not a decimal amount at all.
 */
export function machineAmountText(amount: string): string | null {
  const canonical = canonicalDecimalAmountText(amount);
  if (canonical === null) return null;
  const [whole, fraction] = canonical.split('.');
  const wholePart = (whole ?? '').replace(/^0+(?=\d)/, '') || '0';
  const trimmedFraction = (fraction ?? '').replace(/0+$/, '');
  return trimmedFraction === '' ? wholePart : `${wholePart}.${trimmedFraction}`;
}

export function buildPaymentUri(request: PaymentRequest): PaymentUriResult {
  const { chain, address, tokenContract, tokenDecimals, label, message, reference, devnet } = request;
  // A1: a grouped display amount ("1,000.5") must never reach a URI
  // verbatim — BIP-21/Solana Pay amounts are plain decimals. The
  // canonical machine form is used from here on; an amount that is
  // not a decimal at all is refused by the per-chain checks below
  // (machineAmountText returns null and the raw text fails them).
  const amount =
    request.amount === undefined
      ? undefined
      : (machineAmountText(request.amount) ?? request.amount);
  // Iter16 decimals extremes: a fractional/NaN/huge tokenDecimals
  // silently corrupted base units (1.5 at decimals 1.5 -> uint256
  // 15) or made padEnd allocate without bound. Token decimals are
  // a u8 on every family here; refuse anything outside 0..255.
  if (
    tokenContract !== undefined &&
    tokenDecimals !== undefined &&
    (!Number.isSafeInteger(tokenDecimals) ||
      tokenDecimals < 0 ||
      tokenDecimals > 255)
  ) {
    return { ok: false, reason: `Invalid token decimals: ${tokenDecimals}` };
  }
  // A12: refuse an amount past the chain bound instead of emitting
  // an unpayable QR labelled exact. Decimals for the bound: the
  // token's when a token is named, else the chain's native count
  // for the URI-standard chains (EVM 18, BIP-21 8, SOL/TON 9).
  if (amount !== undefined) {
    const boundDecimals =
      tokenContract !== undefined
        ? tokenDecimals
        : chain === 'btc' || chain === 'ltc' || chain === 'doge'
          ? 8
          : chain === 'sol' || chain === 'ton'
            ? 9
            : CHAINS[chain].evmChainId !== null
              ? 18
              : undefined;
    if (boundDecimals !== undefined) {
      const baseUnits = decimalToBaseUnits(amount, boundDecimals);
      if (
        baseUnits !== null &&
        isPaymentAmountTooLarge(chain, baseUnits, tokenContract)
      ) {
        return {
          ok: false,
          reason: `Amount too large for ${chain}: ${amount.slice(0, 80)}`,
        };
      }
    }
  }
  if (address.trim() === '') return { ok: false, reason: 'Missing recipient address.' };
  if (!isValidPaymentAddress(chain, address, devnet === true)) {
    return { ok: false, reason: `Invalid ${chain} address: ${address.slice(0, 80)}` };
  }
  if (tokenContract !== undefined && !isValidPaymentToken(chain, tokenContract)) {
    return { ok: false, reason: `Invalid token contract for ${chain}: ${tokenContract.slice(0, 80)}` };
  }

  // BIP-21 (BTC, LTC, DOGE): amount stays a decimal string in the URI.
  if (chain === 'btc' || chain === 'ltc' || chain === 'doge') {
    if (amount !== undefined && !validAmount(amount, 8)) {
      return { ok: false, reason: `Invalid amount for ${chain}: ${amount.slice(0, 80)}` };
    }
    if ((label !== undefined && label.length > 500) || (message !== undefined && message.length > 500) || (reference !== undefined && reference.length > 500)) {
      return { ok: false, reason: 'The payment label or message is too long.' };
    }
    const scheme = chain === 'btc' ? 'bitcoin' : chain === 'ltc' ? 'litecoin' : 'dogecoin';
    const params = new URLSearchParams();
    if (amount !== undefined) params.set('amount', amount);
    if (label !== undefined) params.set('label', label);
    // A35: the reference rides as the message when no explicit
    // message was given, so the wallet names the invoice.
    const bipMessage = message ?? reference;
    if (bipMessage !== undefined) params.set('message', bipMessage);
    const query = params.toString();
    return { ok: true, uri: `${scheme}:${address}${query === '' ? '' : `?${query}`}` };
  }

  // EIP-681 (all EVM chains): native value in wei, token as transfer().
  // A35: EIP-681 defines no label/message/reference parameter, so
  // none is invented here — an unknown query key could make a
  // wallet refuse the URI. The page wording carries the
  // reference beside Open in wallet instead.
  // Devnet EVM is Sepolia only (chain id 11155111) — the other EVM
  // chains have no devnet, so a devnet request for them is refused
  // rather than emitting a mainnet chain id.
  if (CHAINS[chain].evmChainId !== null) {
    let chainId: number | null = CHAINS[chain].evmChainId as number;
    if (devnet === true) {
      chainId = chain === 'eth' ? 11155111 : null;
    }
    if (chainId === null) {
      return { ok: false, reason: `Devnet payments are only available on Sepolia, not ${chain}.` };
    }
    if (tokenContract !== undefined) {
      if (tokenDecimals === undefined) {
        return { ok: false, reason: 'Token decimals are required for a token payment.' };
      }
      if (amount === undefined) {
        return { ok: false, reason: 'An amount is required for a token payment.' };
      }
      const baseUnits = decimalToBaseUnits(amount, tokenDecimals);
      if (baseUnits === null || baseUnits === '0') {
        return { ok: false, reason: `Invalid amount for ${chain}: ${amount.slice(0, 80)}` };
      }
      return {
        ok: true,
        uri: `ethereum:${normalizeEvmAddress(chain, tokenContract)}@${chainId}/transfer?address=${normalizeEvmAddress(chain, address)}&uint256=${baseUnits}`,
      };
    }
    if (amount !== undefined && !validAmount(amount, 18)) {
      return { ok: false, reason: `Invalid amount for ${chain}: ${amount.slice(0, 80)}` };
    }
    const query = amount === undefined ? '' : `?value=${decimalToBaseUnits(amount, 18)}`;
    return { ok: true, uri: `ethereum:${normalizeEvmAddress(chain, address)}@${chainId}${query}` };
  }

  // Solana Pay: amount in SOL (user units), scientific notation refused.
  // An SPL token adds spl-token=<mint> (Solana Pay SPEC.md transfer
  // request): the recipient stays the native SOL account and the amount
  // is in decimal token units. The mint is mandatory for a token
  // payment — without it the URL would request native SOL.
  if (chain === 'sol') {
    if (tokenContract !== undefined) {
      if (tokenDecimals === undefined) {
        return { ok: false, reason: 'Token decimals are required for a token payment.' };
      }
      if (amount !== undefined && !validAmount(amount, tokenDecimals)) {
        return { ok: false, reason: `Invalid amount for sol: ${amount.slice(0, 80)}` };
      }
      const params = new URLSearchParams();
      if (amount !== undefined) params.set('amount', amount);
      params.set('spl-token', tokenContract);
      // A35: Solana Pay label/message/memo name the invoice in
      // the wallet before signing.
      if (label !== undefined && label.length <= 500) params.set('label', label);
      if (message !== undefined && message.length <= 500) params.set('message', message);
      if (reference !== undefined && reference.length <= 500) params.set('memo', reference);
      return { ok: true, uri: `solana:${address}?${params.toString()}` };
    }
    if (amount !== undefined && !validAmount(amount, 9)) {
      return { ok: false, reason: `Invalid amount for sol: ${amount.slice(0, 80)}` };
    }
    const params = new URLSearchParams();
    if (amount !== undefined) params.set('amount', amount);
    if (label !== undefined && label.length <= 500) params.set('label', label);
    if (message !== undefined && message.length <= 500) params.set('message', message);
    if (reference !== undefined && reference.length <= 500) params.set('memo', reference);
    const query = params.toString();
    return { ok: true, uri: `solana:${address}${query === '' ? '' : `?${query}`}` };
  }

  // TON: amount in nanotons (1 TON = 10^9 nanotons). A Jetton adds
  // jetton=<master> (docs.ton.org deep links) and the amount is then
  // in the Jetton's own smallest units (tokenDecimals), not nanotons.
  // The master is mandatory for a token payment — without it the URL
  // would request native TON.
  if (chain === 'ton') {
    if (tokenContract !== undefined) {
      if (tokenDecimals === undefined) {
        return { ok: false, reason: 'Token decimals are required for a token payment.' };
      }
      const params = new URLSearchParams();
      params.set('jetton', tokenContract);
      if (amount !== undefined) {
        const baseUnits = decimalToBaseUnits(amount, tokenDecimals);
        if (baseUnits === null || baseUnits === '0') {
          return { ok: false, reason: `Invalid amount for ton: ${amount.slice(0, 80)}` };
        }
        params.set('amount', baseUnits);
      }
      // A35: TON text comment names the invoice (label +
      // reference), bounded like the other standards.
      const tonText = [label, reference].filter(Boolean).join(' · ');
      if (tonText !== '' && tonText.length <= 500) params.set('text', tonText);
      return { ok: true, uri: `ton://transfer/${address}?${params.toString()}` };
    }
    if (amount !== undefined) {
      const nanotons = decimalToBaseUnits(amount, 9);
      if (nanotons === null || nanotons === '0') {
        return { ok: false, reason: `Invalid amount for ton: ${amount.slice(0, 80)}` };
      }
      const params = new URLSearchParams();
      params.set('amount', nanotons);
      const tonText = [label, reference].filter(Boolean).join(' · ');
      if (tonText !== '' && tonText.length <= 500) params.set('text', tonText);
      return { ok: true, uri: `ton://transfer/${address}?${params.toString()}` };
    }
    return { ok: true, uri: `ton://transfer/${address}` };
  }

  // TRON, Starknet, Aptos, Sui, Provenance (and any other
  // non-URI family) have no bare payment-request URI standard —
  // refuse, never invent, and name THIS chain (iter16: Aptos/Sui/
  // Provenance refusals used to say TRON). The payer page QR
  // falls back to the Bawa send link for all of them.
  return {
    ok: false,
    reason: `${CHAINS[chain].displayName} has no standard payment-request URI: share the Bawa web link instead.`,
  };
}

/**
 * B28/B22 strict query parsing for payment URIs: unknown keys,
 * duplicate singleton keys and BIP-21 `req-` required-parameter
 * keys are refused, never silently dropped — a parser that
 * ignores what another wallet honours is how a payment goes to
 * the wrong place or amount. `repeatable` keys (Solana Pay
 * reference) may repeat. Returns null on any violation.
 */
function strictPaymentParams(
  queryString: string,
  allowed: ReadonlySet<string>,
  repeatable: ReadonlySet<string> = new Set(),
): URLSearchParams | null {
  const params = new URLSearchParams(queryString);
  const seen = new Set<string>();
  for (const key of params.keys()) {
    if (key.startsWith('req-')) return null;
    if (!allowed.has(key)) return null;
    if (seen.has(key) && !repeatable.has(key)) return null;
    seen.add(key);
  }
  return params;
}

export function parsePaymentUri(
  uri: string,
  tokens = DEFAULT_TOKENS,
): ParsePaymentUriResult {
  const fail = (reason: string): ParsePaymentUriResult => ({ ok: false, reason });
  // Iter51: bound the raw URI before trim/lowercase/regex/
  // split/query parsing. 8192 is far above QR capacity and
  // any real payment URI; oversized fails, never truncates.
  if (uri.length > 8_192) return fail('This payment link is too long.');
  const trimmed = uri.trim();

  // TON deep link: ton://transfer/<address>?amount=<nanotons>
  // — or, for a Jetton, ?jetton=<master>&amount=<jetton base units>.
  if (trimmed.toLowerCase().startsWith('ton://transfer/')) {
    const rest = trimmed.slice('ton://transfer/'.length);
    const [address, queryString] = rest.split('?');
    if (!address || address.length > 512) return fail('Missing TON address.');
    // Iter16: a scanned QR with a bad-checksum recipient, a zero
    // amount or a past-bound amount must refuse here, not prefill
    // Send (the L-15 rule the send-link parser already follows).
    if (!isValidPaymentAddress('ton', address)) {
      return fail('Invalid TON address in the payment link.');
    }
    const params = strictPaymentParams(queryString ?? '', new Set(['amount', 'jetton', 'text']));
    if (params === null) return fail('Unsupported parameter in the payment link.');
    const amountRaw = params.get('amount');
    const jetton = params.get('jetton');
    if (jetton !== null && jetton.length > 512) {
      return fail('Unknown Jetton master in the payment link.');
    }
    if (jetton !== null) {
      const token = tokens.find(
        (candidate) =>
          candidate.chain === 'ton' &&
          sameContract('ton', candidate.contract, jetton),
      );
      if (token === undefined) {
        return fail('Unknown Jetton master in the payment link.');
      }
      if (amountRaw === null) {
        return {
          ok: true,
          request: {
            chain: 'ton',
            address,
            tokenContract: token.contract,
            tokenDecimals: token.decimals,
          },
        };
      }
      const amount = baseUnitsToDecimal(amountRaw, token.decimals);
      if (
        amount === null ||
        !/[1-9]/.test(amountRaw) ||
        isPaymentAmountTooLarge('ton', amountRaw, jetton)
      ) {
        return fail('Invalid Jetton amount.');
      }
      return {
        ok: true,
        request: {
          chain: 'ton',
          address,
          amount,
          tokenContract: token.contract,
          tokenDecimals: token.decimals,
        },
      };
    }
    const nanotons = amountRaw;
    if (nanotons === null) return { ok: true, request: { chain: 'ton', address } };
    const amount = baseUnitsToDecimal(nanotons, 9);
    if (
      amount === null ||
      !/[1-9]/.test(nanotons) ||
      isPaymentAmountTooLarge('ton', nanotons)
    ) {
      return fail('Invalid TON amount.');
    }
    return { ok: true, request: { chain: 'ton', address, amount } };
  }

  const schemeMatch = trimmed.match(/^([a-z0-9+.-]+):([\s\S]*)$/i);
  if (!schemeMatch) return fail('Not a payment URI.');
  const scheme = schemeMatch[1]!.toLowerCase();
  const rest = schemeMatch[2]!;

  // BIP-21: <scheme>:<address>[?amount=&label=&message=]
  if (scheme in BIP21) {
    const { chain, decimals } = BIP21[scheme]!;
    const [address, queryString] = rest.split('?');
    if (!address || address.length > 512) return fail('Missing address.');
    if (!isValidPaymentAddress(chain, address)) {
      return fail('Invalid address in the payment link.');
    }
    const params = strictPaymentParams(queryString ?? '', new Set(['amount', 'label', 'message']));
    if (params === null) return fail('Unsupported parameter in the payment link.');
    const amount = params.get('amount') ?? undefined;
    if (amount !== undefined && !validAmount(amount, decimals)) {
      return fail('Invalid amount.');
    }
    if (amount !== undefined) {
      const baseUnits = decimalToBaseUnits(amount, decimals);
      if (baseUnits === null || isPaymentAmountTooLarge(chain, baseUnits)) {
        return fail('Invalid amount.');
      }
    }
    const label = params.get('label') ?? undefined;
    const message = params.get('message') ?? undefined;
    if ((label?.length ?? 0) > 500 || (message?.length ?? 0) > 500) {
      return fail('Payment label is too long.');
    }
    return { ok: true, request: { chain, address, amount, label, message, reference: message } };
  }

  // Solana Pay: solana:<recipient>[?amount=&label=&message=&memo=]
  // — or, for an SPL token, ?amount=&spl-token=<mint>. The amount is
  // in decimal token units and the recipient is the native SOL account.
  if (scheme === 'solana') {
    const [address, queryString] = rest.split('?');
    if (!address || address.length > 512) return fail('Missing Solana address.');
    if (!isValidPaymentAddress('sol', address)) {
      return fail('Invalid Solana address in the payment link.');
    }
    const params = strictPaymentParams(
      queryString ?? '',
      new Set(['amount', 'spl-token', 'label', 'message', 'memo', 'reference']),
      new Set(['reference']),
    );
    if (params === null) return fail('Unsupported parameter in the Solana Pay link.');
    // B22: reference keys are reconciliation keys — validate and
    // carry them; label/message/memo are shown, never dropped.
    const references = params.getAll('reference');
    if (
      references.length > 10 ||
      references.some((ref) => ref.length > 512 || !isValidPaymentAddress('sol', ref))
    ) {
      return fail('Invalid reference in the Solana Pay link.');
    }
    const solLabel = params.get('label') ?? undefined;
    const solMessage = params.get('message') ?? undefined;
    const solMemo = params.get('memo') ?? undefined;
    if (
      (solLabel?.length ?? 0) > 500 ||
      (solMessage?.length ?? 0) > 500 ||
      (solMemo?.length ?? 0) > 500
    ) {
      return fail('Solana Pay label is too long.');
    }
    const solMeta = {
      label: solLabel,
      message: solMessage,
      memo: solMemo,
      reference: solMemo,
      references: references.length > 0 ? references : undefined,
    };
    const splToken = params.get('spl-token');
    if (splToken !== null && splToken.length > 512) {
      return fail('Unknown SPL token mint in the payment link.');
    }
    if (splToken !== null) {
      const token = tokens.find(
        (candidate) =>
          candidate.chain === 'sol' &&
          sameContract('sol', candidate.contract, splToken),
      );
      if (token !== undefined) {
        const amount = params.get('amount') ?? undefined;
        if (amount !== undefined && !validAmount(amount, token.decimals)) {
          return fail('Invalid SPL token amount.');
        }
        if (amount !== undefined) {
          const baseUnits = decimalToBaseUnits(amount, token.decimals);
          if (
            baseUnits === null ||
            isPaymentAmountTooLarge('sol', baseUnits, splToken)
          ) {
            return fail('Invalid SPL token amount.');
          }
        }
        return {
          ok: true,
          request: {
            chain: 'sol',
            address,
            amount,
            tokenContract: token.contract,
            tokenDecimals: token.decimals,
            ...solMeta,
          },
        };
      }
      // Solana Pay amounts are already decimal, so the mint lookup is
      // only validation: accept any well-formed mint (Lane B L18). The
      // amount cannot be range-checked without the token's decimals —
      // the send flow resolves them on-chain before building the
      // transfer, and the prefill names the token as not-yet-added.
      const mint = validateSolMintAddress(splToken);
      if (!mint.ok) {
        return fail('Unknown SPL token mint in the payment link.');
      }
      // Iter16: decimals are unknown, but the amount text itself
      // must still be a positive plain decimal — 'abc' or '0'
      // used to prefill Send verbatim.
      const unknownAmount = params.get('amount') ?? undefined;
      if (unknownAmount !== undefined && !isValidLinkAmount(unknownAmount)) {
        return fail('Invalid SPL token amount.');
      }
      return {
        ok: true,
        request: {
          chain: 'sol',
          address,
          amount: unknownAmount,
          tokenContract: mint.normalized,
          ...solMeta,
        },
      };
    }
    const amount = params.get('amount') ?? undefined;
    if (amount !== undefined && !validAmount(amount, 9)) {
      return fail('Invalid Solana Pay amount.');
    }
    if (amount !== undefined) {
      const baseUnits = decimalToBaseUnits(amount, 9);
      if (baseUnits === null || isPaymentAmountTooLarge('sol', baseUnits)) {
        return fail('Invalid Solana Pay amount.');
      }
    }
    return { ok: true, request: { chain: 'sol', address, amount, ...solMeta } };
  }

  // EIP-681: ethereum:[pay-]<target>@<chainId>[/<function>]?<params>
  if (scheme === 'ethereum') {
    const [beforeQuery, queryString] = rest.split('?');
    const params = strictPaymentParams(
      queryString ?? '',
      new Set(['value', 'address', 'uint256', 'gas', 'gasLimit', 'gasPrice']),
    );
    if (params === null) return fail('Unsupported parameter in the payment link.');
    const atIndex = beforeQuery!.indexOf('@');
    const targetPart = atIndex === -1 ? beforeQuery! : beforeQuery!.slice(0, atIndex);
    const afterAt = atIndex === -1 ? '' : beforeQuery!.slice(atIndex + 1);
    const [chainIdPart, functionName] = afterAt.split('/');
    // Strict decimal: Number() would accept hex (@0x89 -> 137, Polygon)
    // and scientific notation (@1e2 -> 100, Gnosis) as valid chain ids
    // (Lane B L17). The split always yields at least one element; the
    // ?? '' only satisfies noUncheckedIndexedAccess.
    const chainIdText = chainIdPart ?? '';
    if (chainIdText.length > 15 || (chainIdText !== '' && !/^\d+$/.test(chainIdText))) {
      return fail('Invalid EIP-681 chain id.');
    }
    // B28: no @chain_id is chain-ambiguous. It still parses (the
    // EIP-681 default is mainnet) but is flagged so Send confirms
    // the chain name and id with the payer before prefilling.
    const chainIdExplicit = chainIdText !== '';
    const chainId = chainIdText === '' ? 1 : Number(chainIdText);
    if (!Number.isInteger(chainId) || chainId <= 0) {
      return fail('Invalid EIP-681 chain id.');
    }
    const chain = evmChainForId(chainId);
    if (chain === null) return fail(`Unsupported EIP-681 chain id ${chainId}.`);
    const target = targetPart.replace(/^pay-/, '');
    if (target === '' || target.length > 512) return fail('Missing EIP-681 target.');
    if (!validateEvmContractAddress(target).ok) {
      return fail('Invalid EIP-681 target in the payment link.');
    }
    if (functionName !== undefined && functionName !== '') {
      // Only the transfer function is accepted (erc681.org audit pattern).
      if (functionName !== 'transfer') {
        return fail(`Unsupported EIP-681 function ${functionName.slice(0, 80)}.`);
      }
      const recipient = params.get('address');
      const uint256 = params.get('uint256');
      if (recipient === null || recipient.length > 512 || uint256 === null) {
        return fail('An ERC-20 transfer needs address and uint256.');
      }
      if (!validateEvmContractAddress(recipient).ok) {
        return fail('Invalid ERC-20 recipient in the payment link.');
      }
      const token = tokens.find(
        (candidate) =>
          candidate.chain === chain &&
          sameContract(chain, candidate.contract, target),
      );
      if (token === undefined) {
        return fail('Unknown token contract in the payment link.');
      }
      const amount = baseUnitsToDecimal(uint256, token.decimals);
      if (
        amount === null ||
        !/[1-9]/.test(uint256) ||
        isPaymentAmountTooLarge(chain, uint256, target)
      ) {
        return fail('Invalid ERC-20 amount.');
      }
      return {
        ok: true,
        request: {
          chain,
          address: recipient,
          amount,
          tokenContract: token.contract,
          tokenDecimals: token.decimals,
          ...(chainIdExplicit ? {} : { chainIdExplicit: false }),
        },
      };
    }
    const value = params.get('value');
    if (value === null) return { ok: true, request: { chain, address: target, ...(chainIdExplicit ? {} : { chainIdExplicit: false }) } };
    const amount = baseUnitsToDecimal(value, 18);
    if (
      amount === null ||
      !/[1-9]/.test(value) ||
      isPaymentAmountTooLarge(chain, value)
    ) {
      return fail('Invalid EIP-681 value.');
    }
    return { ok: true, request: { chain, address: target, amount, ...(chainIdExplicit ? {} : { chainIdExplicit: false }) } };
  }

  return fail(`Unsupported payment URI scheme ${scheme.slice(0, 80)}.`);
}

export interface BawaSendLinkParams {
  chain: ChainId;
  to: string;
  amount?: string;
  /** Token contract when the link pays a token rather than the native coin. */
  token?: string;
}

/**
 * The Bawa web deep link: opens this app's Send screen with the payment
 * prefilled. Works on desktop browsers too (no app install needed), and
 * covers chains with no payment-URI standard (TRON). The Send screen
 * parses it on mount (see send.tsx). The deployment subpath is kept
 * (see appBasePath): a link shared from the Pages preview reads
 * https://pr3eve6ti2o.github.io/bawa/send?... — without the /bawa/
 * prefix it points at the domain root and never reaches the app.
 */
/**
 * The deployment subpath (Vite `base`): '' at the domain root, '/bawa'
 * on the GitHub Pages project site. A shared link must keep it — a
 * link built from window.location.origin alone points at the domain
 * root and never reaches the app on a subpath deployment (the shared
 * link from the Pages preview was exactly that: /send?... with the
 * /bawa/ prefix missing). Read at call time so tests can stub
 * import.meta.env.BASE_URL.
 */
export function appBasePath(): string {
  const base = import.meta.env.BASE_URL ?? '/';
  if (base === '/') return '';
  return base.replace(/\/$/, '');
}

export function buildBawaSendLink(origin: string, params: BawaSendLinkParams): string {
  const query = new URLSearchParams();
  query.set('chain', params.chain);
  query.set('to', params.to);
  // Iter37: never emit an amount the parser refuses (zero, signed,
  // exponent) — dropping it keeps the recipient prefill instead of
  // losing the whole link to a null parse. A1: a grouped display
  // amount ("1,000.5") is canonicalised to "1000.5" instead of
  // being dropped — dropping it silently turned the TRON/Starknet
  // QR into a recipient-only link under an "exact amount" caption.
  if (params.amount !== undefined) {
    const machine = machineAmountText(params.amount);
    if (machine !== null && isValidLinkAmount(machine)) {
      query.set('amount', machine);
    }
  }
  if (params.token !== undefined) query.set('token', params.token);
  return `${origin.replace(/\/$/, '')}${appBasePath()}/send?${query.toString()}`;
}

export function parseBawaSendLink(
  search: string,
): BawaSendLinkParams | null {
  // Iter51: bound the raw query before parsing it whole.
  if (search.length > 4_096) return null;
  const params = new URLSearchParams(search.startsWith('?') ? search : `?${search}`);
  const chain = params.get('chain');
  const to = params.get('to');
  if (
    chain === null ||
    chain.length > 32 ||
    !isSupportedChain(chain) ||
    to === null ||
    to === '' ||
    to.length > 512
  ) {
    return null;
  }
  // The recipient, amount and token are validated here, not just
  // passed through: a hand-edited or stale link with a malformed
  // address, a non-decimal amount or a bad token contract parses to
  // null, so Send never prefills garbage. An ENS name is accepted as
  // the recipient on EVM chains, like validateRecipient accepts it —
  // the shape mirrors isEnsName in wallet/ens.ts (no import: ens.ts
  // is a network module); the Send flow resolves it before any send.
  // (L-15.)
  const toOk =
    isValidPaymentAddress(chain, to) ||
    (CHAINS[chain].evmChainId !== null &&
      /^[a-z0-9-]+(\.[a-z0-9-]+)*\.eth$/i.test(to));
  if (!toOk) return null;
  const amount = params.get('amount') ?? undefined;
  if (amount !== undefined && !isValidLinkAmount(amount)) return null;
  const token = params.get('token') ?? undefined;
  if (token !== undefined && (token.length > 512 || !isValidPaymentToken(chain, token))) return null;
  return { chain, to, amount, token };
}

// Pending send link (UI/UX round 2, deep-link fix): the payment a
// shared link asked for, kept across the cold-start gap.
//
// The Send screen parses the link from the URL on mount, but on a
// cold start the wallet may not exist yet (or the vault may be
// locked), so there is nothing to prefill into. The link is stored
// here so creating or importing a wallet — or unlocking — does not
// lose it: the Send screen resumes it on its next mount, and the
// create-wallet ready screen offers to continue straight to it.
//
// sessionStorage, not localStorage, so the intent dies with the tab
// (the lock-return-to precedent in app.tsx). The stored value is the
// raw query string, re-validated through parseBawaSendLink on read
// (chain, recipient format, amount, token contract), so a hand-edited
// or stale value can never inject an invalid link.
// All access is guarded: private-mode storage must never break Send.
const PENDING_SEND_LINK_KEY = 'bawa-pending-send-link';

export function savePendingSendLink(search: string): void {
  // Iter51: never store a link the parser would refuse whole.
  if (search.length > 4_096) return;
  try {
    sessionStorage.setItem(PENDING_SEND_LINK_KEY, search.replace(/^\?/, ''));
  } catch {
    // Storage unavailable — the link still applies from the URL.
  }
}

export function readPendingSendLinkSearch(): string | null {
  try {
    const stored = sessionStorage.getItem(PENDING_SEND_LINK_KEY);
    return stored !== null && stored.length > 4_096 ? null : stored;
  } catch {
    return null;
  }
}

export function readPendingSendLink(): BawaSendLinkParams | null {
  const search = readPendingSendLinkSearch();
  if (search === null || search === '') return null;
  return parseBawaSendLink(search);
}

export function clearPendingSendLink(): void {
  try {
    sessionStorage.removeItem(PENDING_SEND_LINK_KEY);
  } catch {
    // Nothing to clear.
  }
}

// QR as a shareable image (UI/UX fixes, item 4).
//
// Sharing used to send only the link + address text. The Receive
// screen's QR is an inline SVG (qrcode.react); this renders it to a
// PNG so the Web Share API can attach it as a file — the pattern
// MetaMask Mobile and BlueWallet use for "share my address" (a QR
// image, not a link). The paper background (#FFFDF7) is painted first
// so the ink modules stay scannable on any chat background, matching
// the on-screen QR surround.
//
// The render deps are injectable (the adapters' FetchTransport
// precedent): jsdom has no canvas and its Image never loads, so tests
// inject fakes; the production call site uses the browser globals.

interface QrRenderImage {
  onload: (() => void) | null;
  onerror: (() => void) | null;
  width: number;
  height: number;
  src: string;
}

interface QrRenderContext {
  fillStyle: string;
  strokeStyle?: string;
  lineWidth?: number;
  globalCompositeOperation?: string;
  fillRect(x: number, y: number, width: number, height: number): void;
  drawImage(
    image: QrRenderImage | QrRenderCanvas,
    x: number,
    y: number,
    width: number,
    height: number,
  ): void;
  // Text — only the card renderer needs these, so they stay optional
  // and the bare-QR fakes (which never draw text) keep compiling.
  font?: string;
  textAlign?: string;
  textBaseline?: string;
  fillText?: (text: string, x: number, y: number) => void;
  measureText?: (text: string) => { width: number };
  // Paths — only the card renderer needs these, for the same reason.
  beginPath?: () => void;
  moveTo?: (x: number, y: number) => void;
  lineTo?: (x: number, y: number) => void;
  arcTo?: (
    x1: number,
    y1: number,
    x2: number,
    y2: number,
    radius: number,
  ) => void;
  arc?: (
    x: number,
    y: number,
    radius: number,
    startAngle: number,
    endAngle: number,
  ) => void;
  closePath?: () => void;
  fill?: () => void;
  stroke?: () => void;
  save?: () => void;
  restore?: () => void;
  clip?: () => void;
  // Pixels — only the white-silhouette step needs these (template
  // A drops the logo's light background before recolouring it).
  getImageData?: (
    x: number,
    y: number,
    width: number,
    height: number,
  ) => { data: Uint8ClampedArray };
  putImageData?: (
    pixels: { data: Uint8ClampedArray },
    x: number,
    y: number,
  ) => void;
}

interface QrRenderCanvas {
  width: number;
  height: number;
  getContext(kind: '2d'): QrRenderContext | null;
  toBlob(callback: (blob: Blob | null) => void, type?: string): void;
}

export interface QrRenderDeps {
  createCanvas(): QrRenderCanvas;
  createImage(): QrRenderImage;
}

const QR_PAPER_COLOR = '#FFFDF7';

const browserQrRenderDeps: QrRenderDeps = {
  createCanvas: () =>
    document.createElement('canvas') as unknown as QrRenderCanvas,
  createImage: () => new Image() as unknown as QrRenderImage,
};

/** Loads one image URL, rejecting when it cannot load in time. */
async function loadQrImage(
  src: string,
  deps: QrRenderDeps,
  timeoutMs: number,
): Promise<QrRenderImage> {
  const image = deps.createImage();
  await new Promise<void>((resolve, reject) => {
    const timer = setTimeout(
      () => reject(new Error('The QR code image could not be loaded.')),
      timeoutMs,
    );
    image.onload = () => {
      clearTimeout(timer);
      resolve();
    };
    image.onerror = () => {
      clearTimeout(timer);
      reject(new Error('The QR code image could not be loaded.'));
    };
    image.src = src;
  });
  return image;
}

/**
 * Loads one image URL, or null when it cannot load in time. Logos on
 * the shared card are decorative — a missing logo must never block
 * the share, so the card draws without it.
 */
async function loadCardImageOrNull(
  src: string,
  deps: QrRenderDeps,
  timeoutMs: number,
): Promise<QrRenderImage | null> {
  try {
    return await loadQrImage(src, deps, timeoutMs);
  } catch {
    return null;
  }
}

/** canvas.toBlob as a promise: a null result (render failure) throws. */
async function canvasToPngBlob(canvas: QrRenderCanvas): Promise<Blob> {
  const blob = await new Promise<Blob | null>((resolve) => {
    canvas.toBlob((result) => resolve(result), 'image/png');
  });
  if (blob === null) {
    throw new Error('The QR code could not be rendered on this device.');
  }
  return blob;
}

/** Renders an SVG QR markup string to a PNG blob at the given pixel size. */
export async function qrSvgToPngBlob(
  svgMarkup: string,
  pixels = 512,
  deps: QrRenderDeps = browserQrRenderDeps,
): Promise<Blob> {
  if (
    typeof svgMarkup !== 'string' ||
    svgMarkup.trim() === '' ||
    !svgMarkup.includes('<svg')
  ) {
    throw new Error('Cannot share the QR code: no QR image was rendered.');
  }
  if (!Number.isSafeInteger(pixels) || pixels <= 0 || pixels > 4096) {
    throw new Error('Cannot share the QR code: invalid image size.');
  }
  const canvas = deps.createCanvas();
  canvas.width = pixels;
  canvas.height = pixels;
  const ctx = canvas.getContext('2d');
  if (ctx === null) {
    throw new Error('The QR code could not be rendered on this device.');
  }
  // A data URL, not a blob URL: an SVG loaded from a blob URL hangs
  // (neither onload nor onerror) in headless Chromium 1255 — proved
  // live 2026-11-23, where Share fell through to copying the link —
  // while the same SVG loads from a data URL. The 10 s timeout keeps
  // the share from hanging silently if a browser stalls the load.
  const svgUrl = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svgMarkup)}`;
  const image = await loadQrImage(svgUrl, deps, 10_000);
  ctx.fillStyle = QR_PAPER_COLOR;
  ctx.fillRect(0, 0, pixels, pixels);
  ctx.drawImage(image, 0, 0, pixels, pixels);
  return canvasToPngBlob(canvas);
}

/** Renders an SVG QR markup string to a PNG File ready for navigator.share. */
export async function qrSvgToPngFile(
  svgMarkup: string,
  fileName: string,
  pixels = 512,
  deps: QrRenderDeps = browserQrRenderDeps,
): Promise<File> {
  const blob = await qrSvgToPngBlob(svgMarkup, pixels, deps);
  return new File([blob], fileName, { type: 'image/png' });
}

// The QR card as a shareable image (UI/UX Round 2, item 1; QR-cards
// programme, Lane E, 2026-11-25).
//
// Sharing used to send a PARTIAL card: the PNG drew the QR tile,
// the amount, the address and the token label, but none of the
// header (logo circle + title + network subtitle), the "Receiving
// address" label, the footer, or any brand. The shared image is now
// the SAME card the screen shows, in the template the user picked —
// PNG parity first, template variants second.
//
// Templates (design/DESIGN.md in bawa-qr-cards): A "Dark Teal" (the
// showcase/share variant — inverted white-on-dark code, conditional
// on a phone decode test), B "Paper" (the default — Bawa's own clean
// light card, restyled flat in Lane B, 2026-11-28), C "Minimal Light"
// (the fallback), D "Poster / Brand" (the loud share variant). The
// templates are
// ORIGINAL designs informed by the Bitget/OKX patterns only: no
// competitor logo, colour-as-brand, cyan arrow, or "Deposit from
// Bitget Exchange" link is copied; the brand bar is Bawa's own
// wordmark. Template A deliberately has NO white ring in place of
// the bottom-right alignment pattern — Lane D proved first-hand that
// the ring alone breaks the repo's own jsQR decoder in every
// combination, so the alignment pattern stays a normal pattern.
//
// Geometry: every template is laid out in 390 px design units (the
// widths DESIGN.md specifies) and scaled by width/390, so the 640 px
// export and the 1080 px export are the same card at two sizes —
// never a reflowed one. Heights are computed from the wrapped
// subtitle and address, so a long non-EVM address grows the card
// instead of clipping. The layout is measured first and drawn
// second, on the same numbers.

export type QrCardTemplate = 'a' | 'b' | 'c' | 'd' | 'e' | 'f' | 'g';

interface QrCardTemplateMeta {
  id: QrCardTemplate;
  label: string;
  hint: string;
}

export const QR_CARD_TEMPLATES: readonly QrCardTemplateMeta[] = [
  { id: 'b', label: 'Paper', hint: 'Clean light card' },
  { id: 'a', label: 'Dark Teal', hint: 'Dark teal card' },
  { id: 'e', label: 'Sun', hint: 'Bright sun field' },
  { id: 'f', label: 'Ink', hint: 'Dark card, safe code' },
  { id: 'g', label: 'Ticket', hint: 'Two-tone ticket stub' },
  { id: 'c', label: 'Minimal', hint: 'Plain and quiet' },
  { id: 'd', label: 'Poster', hint: 'Bold, for sharing' },
];

/** The default template: B, Bawa's own system. */
export const DEFAULT_QR_CARD_TEMPLATE: QrCardTemplate = 'b';

/**
 * The QR itself per template: code size in design px (including its
 * 4-module quiet zone, as qrcode.react renders it), module colours,
 * and the centre-mark size. A is the only inverted code. The logo
 * sizes are the DESIGN.md caps — A 13%, B 20%, C 14%, D 19%, E 19%,
 * F 19%, G 20% of the code — and match the in-app card's
 * imageSettings exactly, so the PNG centre disc covers the
 * excavation hole the SVG already has.
 *
 * UX-major Lane 1 (2026-11-26): the codes grew toward Bitget's
 * 62%-of-card share (measured: Bitget 319 px = 62.3% of its card).
 * B/G 200 -> 216 (60% of the 360 card), C 216 -> 224, D 210 -> 222
 * (62%), E 210 -> 218, F 208 -> 216. A stays 218 (already 62%).
 * Every logo stays inside the 25% cap at error level H.
 *
 * QR-colour deep re-fix (D9, 2026-11-29): A's 218 is VERIFIED, not
 * changed — 218/352 = 61.9% of the PNG card (the PNG has no
 * separate tile; the QR sits on the card field), the same at the
 * 640 and 1080 exports because the PNG is one design scaled, never
 * reflowed. The D9 defect (79% at 390 vs 62% at 1280) is in-app
 * only: the in-app QR is a fixed 218 CSS px while its tile grows.
 * Raising the PNG size would also widen the SVG's 28-unit
 * excavation hole past the 28 px centre disc, so 218 stays.
 */
export const QR_CARD_TEMPLATE_QR: Record<
  QrCardTemplate,
  { size: number; fg: string; bg: string; logo: number }
> = {
  a: { size: 218, fg: '#FFFFFF', bg: '#011F29', logo: 28 },
  b: { size: 216, fg: '#2B2B2B', bg: '#FFFDF7', logo: 44 },
  c: { size: 224, fg: '#111111', bg: '#FFFFFF', logo: 32 },
  d: { size: 222, fg: '#2B2B2B', bg: '#FFFFFF', logo: 42 },
  e: { size: 218, fg: '#2B2B2B', bg: '#FFFFFF', logo: 42 },
  f: { size: 216, fg: '#2B2B2B', bg: '#FFFFFF', logo: 40 },
  g: { size: 216, fg: '#2B2B2B', bg: '#FFFDF7', logo: 44 },
};

/** The footer: Bawa's own words — share the card, keep the keys. */
export const QR_CARD_FOOTER = 'Share the card, keep the keys.';
/** Template C's instruction line, in Bawa's words. */
export const QR_CARD_SCAN_LINE =
  'Scan or share this QR code to receive crypto.';
/**
 * The Starknet receive-only warning, in full: a Starknet address is
 * a counterfactual Argent account, and this wallet cannot deploy it
 * yet — so funds sent here can only be recovered by deploying that
 * exact Argent account. ONE constant, used by the Receive details
 * step, the in-app QR card and the PNG exporter, so the wording
 * cannot drift between the three places. Never paraphrase or shorten
 * it: if it does not fit a template, that template is blocked, not
 * the text.
 */
export const STARKNET_RECEIVE_ONLY_WARNING =
  'This Starknet address is a counterfactual Argent account. Funds sent here can only be recovered by deploying that exact Argent account, and this wallet cannot deploy it yet — so this address is receive-only.';
/** The brand wordmark, drawn once per card, outside the functional area. */
const QR_CARD_BRAND = 'Bawa Wallet';

export interface QrCardPngDetails {
  /** e.g. '25 USDC', or 'Any amount' when no amount is set. */
  amountText: string;
  address: string;
  /** e.g. 'usdc (base)' — qrCardTokenLabel in screens/qr-card. */
  tokenLabel: string;
  /** e.g. 'Receive ETH' — qrCardTitle in screens/qr-card. */
  title: string;
  /** e.g. 'Only Ethereum network assets can be received here.' */
  subtitle: string;
  /** e.g. 'Ethereum' — bolded inside the subtitle. */
  networkName: string;
  /** e.g. 'USD Coin · Base' — tokens only, omitted for native coins. */
  subline?: string;
  /**
   * The Starknet receive-only warning (STARKNET_RECEIVE_ONLY_WARNING),
   * drawn after the subtitle and before the QR tile — the same place
   * the in-app card shows it. Omitted for every other chain.
   */
  warning?: string;
  /** Which template to draw; default 'b' (Paper). */
  template?: QrCardTemplate;
  /** Export width in px; default 640. The 1080 px share export is
   * the same card scaled, never a reflow. */
  width?: number;
  /** Bundled Trust Wallet logo URLs; either may be absent. */
  tokenLogoSrc?: string;
  chainLogoSrc?: string;
}

const QR_CARD_WIDTH = 640;
const QR_CARD_DESIGN_WIDTH = 390;
const QR_CARD_INK = '#2B2B2B';
const QR_CARD_CORAL = '#FF6B4A';
const QR_CARD_SUN = '#FFD93B';
/**
 * Template A's muted hairline teal (#2A4A52, the --qr-hairline-teal
 * token). QR-colour deep re-fix (D4, 2026-11-29): after the fix the
 * copy disc is Template A's ONLY coral accent. Lane C first painted
 * the centre disc and the brand mark in this teal; Lane D reconciled
 * the PNG to Lane B's in-app choice (2026-11-29) — a WHITE disc /
 * mark carrying a dark-teal #011F29 mark — so this token now colours
 * only the hairline rule. dE 19.47 vs the #011F29 field.
 */
const QR_CARD_HAIRLINE_TEAL = '#2A4A52';

/** One word of a subtitle, with whether the network name makes it bold. */
interface RichWord {
  text: string;
  bold: boolean;
}

function subtitleSegments(
  subtitle: string,
  networkName: string,
): { text: string; bold: boolean }[] {
  const at = networkName === '' ? -1 : subtitle.indexOf(networkName);
  if (at === -1) return [{ text: subtitle, bold: false }];
  const parts: { text: string; bold: boolean }[] = [];
  if (at > 0) parts.push({ text: subtitle.slice(0, at), bold: false });
  parts.push({ text: networkName, bold: true });
  if (at + networkName.length < subtitle.length) {
    parts.push({ text: subtitle.slice(at + networkName.length), bold: false });
  }
  return parts;
}

function richWords(
  segments: { text: string; bold: boolean }[],
): RichWord[] {
  const words: RichWord[] = [];
  for (const segment of segments) {
    for (const word of segment.text.split(' ')) {
      if (word !== '') words.push({ text: word, bold: segment.bold });
    }
  }
  return words;
}

/** The card context: a 2d context with the drawing methods the card
 * needs. The bare-QR fakes never draw a card, so these stay optional
 * on QrRenderContext and the card checks for them up front. */
interface CardContext extends QrRenderContext {
  font: string;
  textAlign: string;
  textBaseline: string;
  fillText: (text: string, x: number, y: number) => void;
  measureText: (text: string) => { width: number };
  beginPath: () => void;
  moveTo: (x: number, y: number) => void;
  lineTo: (x: number, y: number) => void;
  arcTo: (
    x1: number,
    y1: number,
    x2: number,
    y2: number,
    radius: number,
  ) => void;
  arc: (
    x: number,
    y: number,
    radius: number,
    startAngle: number,
    endAngle: number,
  ) => void;
  closePath: () => void;
  fill: () => void;
  stroke: () => void;
  save: () => void;
  restore: () => void;
  clip: () => void;
}

function requireCardContext(
  ctx: QrRenderContext | null,
): CardContext | null {
  if (
    ctx === null ||
    ctx.fillText === undefined ||
    ctx.measureText === undefined ||
    ctx.beginPath === undefined ||
    ctx.moveTo === undefined ||
    ctx.lineTo === undefined ||
    ctx.arcTo === undefined ||
    ctx.arc === undefined ||
    ctx.closePath === undefined ||
    ctx.fill === undefined ||
    ctx.stroke === undefined ||
    ctx.save === undefined ||
    ctx.restore === undefined ||
    ctx.clip === undefined
  ) {
    return null;
  }
  return ctx as CardContext;
}

/** Rounded-rectangle path (no fill/stroke — the caller chooses). */
function roundRectPath(
  ctx: CardContext,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
): void {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + w - r, y);
  ctx.arcTo(x + w, y, x + w, y + r, r);
  ctx.lineTo(x + w, y + h - r);
  ctx.arcTo(x + w, y + h, x + w - r, y + h, r);
  ctx.lineTo(x + r, y + h);
  ctx.arcTo(x, y + h, x, y + h - r, r);
  ctx.lineTo(x, y + r);
  ctx.arcTo(x, y, x + r, y, r);
  ctx.closePath();
}

function fillRoundRect(
  ctx: CardContext,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
  color: string,
): void {
  ctx.fillStyle = color;
  roundRectPath(ctx, x, y, w, h, r);
  ctx.fill();
}

function strokeRoundRect(
  ctx: CardContext,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
  color: string,
  width: number,
): void {
  ctx.strokeStyle = color;
  ctx.lineWidth = width;
  roundRectPath(ctx, x, y, w, h, r);
  ctx.stroke();
}

function fillCircle(
  ctx: CardContext,
  x: number,
  y: number,
  radius: number,
  color: string,
): void {
  ctx.fillStyle = color;
  ctx.beginPath();
  ctx.arc(x, y, radius, 0, Math.PI * 2);
  ctx.closePath();
  ctx.fill();
}

function strokeCircle(
  ctx: CardContext,
  x: number,
  y: number,
  radius: number,
  color: string,
  width: number,
): void {
  ctx.strokeStyle = color;
  ctx.lineWidth = width;
  ctx.beginPath();
  ctx.arc(x, y, radius, 0, Math.PI * 2);
  ctx.closePath();
  ctx.stroke();
}

function drawText(
  ctx: CardContext,
  text: string,
  x: number,
  y: number,
  font: string,
  color: string,
  align: CanvasTextAlign = 'center',
): void {
  ctx.font = font;
  ctx.textAlign = align;
  ctx.textBaseline = 'top';
  ctx.fillStyle = color;
  ctx.fillText(text, x, y);
}

function wrapRichWords(
  ctx: CardContext,
  words: RichWord[],
  font: string,
  boldFont: string,
  maxWidth: number,
): RichWord[][] {
  const lines: RichWord[][] = [];
  let line: RichWord[] = [];
  let lineWidth = 0;
  ctx.font = font;
  const spaceWidth = ctx.measureText(' ').width;
  for (const word of words) {
    ctx.font = word.bold ? boldFont : font;
    const wordWidth = ctx.measureText(word.text).width;
    if (line.length === 0) {
      line.push(word);
      lineWidth = wordWidth;
    } else if (lineWidth + spaceWidth + wordWidth <= maxWidth) {
      line.push(word);
      lineWidth += spaceWidth + wordWidth;
    } else {
      lines.push(line);
      line = [word];
      lineWidth = wordWidth;
    }
  }
  if (line.length > 0) lines.push(line);
  return lines;
}

function richLineWidth(
  ctx: CardContext,
  line: RichWord[],
  font: string,
  boldFont: string,
): number {
  let total = 0;
  ctx.font = font;
  const spaceWidth = ctx.measureText(' ').width;
  line.forEach((word, index) => {
    ctx.font = word.bold ? boldFont : font;
    total += ctx.measureText(word.text).width;
    if (index > 0) total += spaceWidth;
  });
  return total;
}

function drawRichLine(
  ctx: CardContext,
  line: RichWord[],
  x: number,
  y: number,
  font: string,
  boldFont: string,
  color: string,
  boldColor: string,
  align: CanvasTextAlign = 'center',
): void {
  ctx.font = font;
  const spaceWidth = ctx.measureText(' ').width;
  const total = richLineWidth(ctx, line, font, boldFont);
  let cursor = align === 'center' ? x - total / 2 : x;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'top';
  line.forEach((word, index) => {
    if (index > 0) cursor += spaceWidth;
    ctx.font = word.bold ? boldFont : font;
    ctx.fillStyle = word.bold ? boldColor : color;
    ctx.fillText(word.text, cursor, y);
    cursor += ctx.measureText(word.text).width;
  });
}

/**
 * One subtitle block: every wrapped line, centred or left-aligned,
 * network name bolded. Shared by all seven templates — the only
 * differences are the size, the colours and the alignment.
 */
function drawSubtitleBlock(
  ctx: CardContext,
  lines: RichWord[][],
  x: number,
  y: number,
  lineHeight: number,
  fontPx: number,
  color: string,
  boldColor: string,
  align: CanvasTextAlign = 'center',
): void {
  lines.forEach((line, index) => {
    drawRichLine(
      ctx,
      line,
      x,
      y + index * lineHeight,
      BODY_FONT(fontPx),
      BODY_FONT(fontPx, 700),
      color,
      boldColor,
      align,
    );
  });
}

/** The full address, one fillText per wrapped line. */
function drawAddressLines(
  ctx: CardContext,
  lines: string[],
  x: number,
  y: number,
  lineHeight: number,
  font: string,
  color: string,
  align: CanvasTextAlign = 'center',
): void {
  lines.forEach((line, index) => {
    drawText(ctx, line, x, y + index * lineHeight, font, color, align);
  });
}

/**
 * Template A's centre mark: the token logo redrawn as a silhouette
 * on an offscreen canvas (draw the logo, then fill with 'source-in'
 * so only the logo's own pixels take the fill colour). Lane D
 * reconcile (2026-11-29): the fill is the dark card field #011F29
 * on a WHITE disc, matching Lane B's in-app disc (useDiscLogoImage)
 * — the design's dark-teal ETH diamond on white, for any token.
 * Returns null when the offscreen canvas cannot do the composite,
 * and the caller then draws the logo as-is on the disc.
 *
 * The threshold: the repo's chain logos carry the glyph on a
 * near-white disc (luminance ~244) while the glyph itself is dark
 * (luminance <= ~131, measured on the ETH asset) — without dropping
 * the light background first, the silhouette is the whole disc, a
 * blank circle instead of the diamond. Pixels brighter than 160 go
 * transparent; the dark glyph stays and is then recoloured. A logo
 * whose glyph is itself light degrades to no mark rather than a
 * blank circle.
 */
function buildSilhouette(
  deps: QrRenderDeps,
  image: QrRenderImage,
  sizePx: number,
  fill: string,
): QrRenderCanvas | null {
  const off = deps.createCanvas();
  off.width = sizePx;
  off.height = sizePx;
  const octx = off.getContext('2d');
  if (octx === null || octx.globalCompositeOperation === undefined) {
    return null;
  }
  octx.drawImage(image, 0, 0, sizePx, sizePx);
  if (
    typeof octx.getImageData === 'function' &&
    typeof octx.putImageData === 'function'
  ) {
    const pixels = octx.getImageData(0, 0, sizePx, sizePx);
    const data = pixels.data;
    for (let i = 0; i < data.length; i += 4) {
      const luminance =
        0.2126 * (data[i] ?? 0) +
        0.7152 * (data[i + 1] ?? 0) +
        0.0722 * (data[i + 2] ?? 0);
      if (luminance > 160) data[i + 3] = 0;
    }
    octx.putImageData(pixels, 0, 0);
  }
  octx.globalCompositeOperation = 'source-in';
  octx.fillStyle = fill;
  octx.fillRect(0, 0, sizePx, sizePx);
  return off;
}

// ---- Per-template geometry (390 px design units, scaled by s) ----

interface QrCardGeometryBase {
  height: number;
  subtitleLines: RichWord[][];
  addressLines: string[];
  /**
   * The wrapped warning lines (details.warning, 13 px on a 19 px
   * rhythm), and the y of their first line — null when no warning
   * was passed, in which case every other row is exactly where it
   * was before the warning existed.
   */
  warningLines: RichWord[][];
  warningY: number | null;
}

interface QrCardGeometryA extends QrCardGeometryBase {
  template: 'a';
  logoY: number;
  titleY: number;
  subtitleY: number;
  cardY: number;
  cardH: number;
  bandH: number;
  qrX: number;
  qrY: number;
  amountY: number;
  labelY: number;
  addressY: number;
  /** Q1 (S2-18): the footer tagline, between the card and the brand
   * bar. The "Open the Bawa link ›" line that used to sit under it
   * is gone — plain text, not a link. */
  footerY: number;
  brandY: number;
  brandH: number;
}

interface QrCardGeometryB extends QrCardGeometryBase {
  template: 'b';
  cardX: number;
  cardY: number;
  cardW: number;
  cardH: number;
  logoY: number;
  titleY: number;
  subtitleY: number;
  tileX: number;
  tileY: number;
  tileSize: number;
  qrX: number;
  qrY: number;
  amountY: number;
  labelY: number;
  addressBoxY: number;
  addressBoxH: number;
  addressY: number;
  sublineY: number | null;
  footerY: number;
  ruleY: number;
  brandY: number;
}

interface QrCardGeometryC extends QrCardGeometryBase {
  template: 'c';
  logoY: number | null;
  titleY: number;
  noteY: number;
  qrX: number;
  qrY: number;
  instructionY: number;
  amountY: number;
  addressY: number;
  /** Q1 (S2-14): the footer tagline, below the address. The 'Copy'
   * text + underline that used to sit between them is gone — a
   * static image cannot copy anything. */
  footerY: number;
  wordmarkY: number;
}

interface QrCardGeometryE extends QrCardGeometryBase {
  template: 'e';
  logoY: number;
  titleY: number;
  subtitleY: number;
  tileX: number;
  tileY: number;
  tileSize: number;
  qrX: number;
  qrY: number;
  amountY: number;
  underlineY: number;
  stripY: number;
  stripH: number;
  addressY: number;
  /** Lane B: the footer tagline, between the address strip and the brand row. */
  footerY: number;
  brandY: number;
}

interface QrCardGeometryF extends QrCardGeometryBase {
  template: 'f';
  logoY: number;
  titleY: number;
  subtitleY: number;
  tileX: number;
  tileY: number;
  tileSize: number;
  qrX: number;
  qrY: number;
  amountY: number;
  underlineY: number;
  stripX: number;
  stripW: number;
  stripY: number;
  stripH: number;
  addressY: number;
  /** Lane B: the footer tagline, between the address strip and the brand row. */
  footerY: number;
  brandY: number;
}

interface QrCardGeometryG extends QrCardGeometryBase {
  template: 'g';
  cardX: number;
  cardY: number;
  cardW: number;
  cardH: number;
  logoY: number;
  titleY: number;
  subtitleY: number;
  tileX: number;
  tileY: number;
  tileSize: number;
  qrX: number;
  qrY: number;
  tearY: number;
  amountY: number;
  addressY: number;
  /** Q1 (S2-14): the footer tagline, below the address. The Copy
   * pill that used to sit between them is gone — a static image
   * cannot copy anything. */
  footerY: number;
  ruleY: number;
  brandY: number;
}

interface QrCardGeometryD extends QrCardGeometryBase {
  template: 'd';
  titleLines: RichWord[][];
  titleY: number;
  subtitleY: number;
  tileX: number;
  tileY: number;
  tileSize: number;
  qrX: number;
  qrY: number;
  amountY: number;
  underlineY: number;
  stripY: number;
  stripH: number;
  addressY: number;
  /** Lane B: the footer tagline, between the address strip and the brand row. */
  footerY: number;
  brandY: number;
}

type QrCardGeometry =
  | QrCardGeometryA
  | QrCardGeometryB
  | QrCardGeometryC
  | QrCardGeometryD
  | QrCardGeometryE
  | QrCardGeometryF
  | QrCardGeometryG;

const DISPLAY_FONT = (px: number, weight: number): string =>
  `${weight} ${px}px "Baloo 2", "Inter", system-ui, sans-serif`;
const BODY_FONT = (px: number, weight = 400): string =>
  `${weight} ${px}px Inter, system-ui, sans-serif`;
const MONO_FONT = (px: number, weight = 400): string =>
  `${weight} ${px}px ui-monospace, monospace`;

/**
 * Measures the card: wraps the subtitle (network name bolded) and
 * the address, and lays out every row. The draw step replays these
 * coordinates — one source of numbers, measured once.
 */
/**
 * The centred-card layout shared by E (Sun) and F (Ink): the same
 * skeleton, a different address width and strip. Returns the shared
 * rows; the caller adds its own strip/copy rows.
 */
function layoutCentredCard(
  template: 'e' | 'f',
  details: QrCardPngDetails,
  ctx: CardContext,
  s: number,
  subtitleLines: RichWord[][],
  addressMaxW: number,
  warningLines: RichWord[][],
): {
  logoY: number;
  titleY: number;
  subtitleY: number;
  warningLines: RichWord[][];
  warningY: number | null;
  tileX: number;
  tileY: number;
  tileSize: number;
  qrX: number;
  qrY: number;
  amountY: number;
  underlineY: number;
  stripY: number;
  stripH: number;
  addressY: number;
  /** Lane B: the footer tagline, between the strip and the brand row. */
  footerY: number;
  brandY: number;
  height: number;
  addressLines: string[];
} {
  const px = (v: number): number => Math.round(v * s);
  const qrSpec = QR_CARD_TEMPLATE_QR[template];
  const addressLines = splitAddressLines(details.address, px(addressMaxW), (text) => {
    // UX-major Lane 1: the strip address is 14 px (was 13) — Bitget
    // sets its address at 17 px bold; the strip split improves too
    // (42 chars: 35 + 7 instead of 38 + 4).
    ctx.font = MONO_FONT(px(14));
    return ctx.measureText(text).width;
  });
  const logoY = px(32);
  const titleY = px(32 + 96 + 20);
  const subtitleY = px(32 + 96 + 20 + 38 + 8);
  const tileSize = px(qrSpec.size + 48);
  const tileX = Math.round((px(390) - tileSize) / 2);
  // The warning sits between the subtitle and the tile, exactly as
  // in the in-app centred card — 20 px clear of the subtitle, 20 px
  // clear of the tile, against the 24 px gap the tile had before.
  const warnShift =
    warningLines.length === 0 ? 0 : px(warningLines.length * 19 + 16);
  const warningY =
    warningLines.length === 0
      ? null
      : subtitleY + px(subtitleLines.length * 22 + 20);
  const tileY = subtitleY + px(subtitleLines.length * 22 + 24) + warnShift;
  const qrX = tileX + px(24);
  const qrY = tileY + px(24);
  const amountY = tileY + tileSize + px(24);
  const underlineY = amountY + px(30 + 8);
  const stripY = underlineY + px(4 + 24);
  const stripH = px(16 + addressLines.length * 20 + 16);
  const addressY = stripY + px(16);
  // Lane B: the footer tagline takes its own 18 px line + 24 px
  // gap between the strip and the brand row — the card grows by
  // exactly that, and nothing above the strip moves.
  const footerY = stripY + stripH + px(24);
  const brandY = footerY + px(18 + 24);
  const height = brandY + px(36 + 24);
  return {
    logoY,
    titleY,
    subtitleY,
    warningLines,
    warningY,
    tileX,
    tileY,
    tileSize,
    qrX,
    qrY,
    amountY,
    underlineY,
    stripY,
    stripH,
    addressY,
    footerY,
    brandY,
    height,
    addressLines,
  };
}

function layoutQrCard(
  template: QrCardTemplate,
  details: QrCardPngDetails,
  ctx: CardContext,
  s: number,
  hasLogo: boolean,
): QrCardGeometry {
  const px = (v: number): number => Math.round(v * s);
  const subtitlePx =
    template === 'a' || template === 'd' || template === 'e' || template === 'f'
      ? 15
      : 14;
  const subtitleMaxW =
    template === 'a' || template === 'c' || template === 'e' || template === 'f'
      ? 340
      : template === 'd'
        ? 254
        : 320;
  const subtitleLines = wrapRichWords(
    ctx,
    richWords(subtitleSegments(details.subtitle, details.networkName)),
    BODY_FONT(px(subtitlePx)),
    BODY_FONT(px(subtitlePx), 700),
    px(subtitleMaxW),
  );

  /**
   * The warning block (details.warning — the Starknet receive-only
   * warning), measured once here: 13 px lines on a 19 px rhythm,
   * 20 px clear of the subtitle above and of the tile below (the
   * in-app card's gap-5; template C uses its own 24 px rhythm —
   * see its branch). The shift is the block height plus the two
   * gaps, less the gap the template already had between the
   * subtitle and the tile — so a card with no warning is laid out
   * exactly as before, and a card with one grows by the warning
   * alone. The draw step replays warningY; it never re-derives it.
   */
  const wrapWarning = (maxW: number): RichWord[][] =>
    details.warning === undefined
      ? []
      : wrapRichWords(
          ctx,
          richWords([{ text: details.warning, bold: false }]),
          BODY_FONT(px(13)),
          BODY_FONT(px(13), 700),
          px(maxW),
        );
  const warningLayout = (
    maxW: number,
    subtitleY: number,
    subtitleLineHeight: number,
    gapBefore: number,
  ): { lines: RichWord[][]; shift: number; y: number | null } => {
    const lines = wrapWarning(maxW);
    if (lines.length === 0) return { lines, shift: 0, y: null };
    return {
      lines,
      shift: px(lines.length * 19 + 40 - gapBefore),
      y: subtitleY + px(subtitleLines.length * subtitleLineHeight + 20),
    };
  };

  if (template === 'a') {
    const qrSpec = QR_CARD_TEMPLATE_QR.a;
    const addressLines = splitAddressLines(details.address, px(252), (text) => {
      ctx.font = MONO_FONT(px(17), 700);
      return ctx.measureText(text).width;
    });
    const bandH = px(36 + qrSpec.size + 20 + 28 + 24);
    const footerH = px(20 + 20 + 6 + addressLines.length * 24 + 20);
    const cardH = bandH + footerH;
    const warn = warningLayout(340, px(32 + 96 + 20 + 38 + 8), 22, 24);
    const cardY =
      px(32 + 96 + 20 + 38 + 8 + subtitleLines.length * 22 + 24) + warn.shift;
    // Q1 (S2-18): the footer tagline takes its own line below the
    // card (20 px gap, 18 px line) before the 24 px gap to the
    // brand bar. The link line that used to sit under it is gone,
    // so the card is 34 design px shorter than before.
    const footerY = cardY + cardH + px(20);
    const height = footerY + px(18 + 24 + 84);
    return {
      template: 'a',
      height,
      subtitleLines,
      addressLines,
      warningLines: warn.lines,
      warningY: warn.y,
      logoY: px(32),
      titleY: px(32 + 96 + 20),
      subtitleY: px(32 + 96 + 20 + 38 + 8),
      cardY,
      cardH,
      bandH,
      qrX: (px(390) - px(qrSpec.size)) / 2,
      qrY: cardY + px(36),
      amountY: cardY + px(36 + qrSpec.size + 20),
      labelY: cardY + bandH + px(20),
      addressY: cardY + bandH + px(20 + 20 + 6),
      footerY,
      brandY: height - px(84),
      brandH: px(84),
    };
  }

  if (template === 'c') {
    const qrSpec = QR_CARD_TEMPLATE_QR.c;
    const addressLines = splitAddressLines(details.address, px(320), (text) => {
      ctx.font = MONO_FONT(px(13));
      return ctx.measureText(text).width;
    });
    // UX-major Lane 1: one even 24 px rhythm down the whole card
    // (was 8/32/32/16/16/8/40 — the subtitle crowded the title and
    // the wordmark floated 40 px below Copy, which is why C read as
    // unfinished). Top and bottom pads are 24 px too.
    let y = px(24);
    const logoY = hasLogo ? y : null;
    if (hasLogo) y += px(40 + 24);
    const titleY = y;
    y += px(32 + 24);
    const noteY = y;
    y += px(subtitleLines.length * 20 + 24);
    // C's rhythm is one even 24 px — the warning takes its own
    // 24 px slot between the subtitle and the code, exactly as in-app.
    const warnLines = wrapWarning(340);
    const warningY = warnLines.length === 0 ? null : y;
    if (warnLines.length > 0) y += px(warnLines.length * 19 + 24);
    const qrY = y;
    const qrX = (px(390) - px(qrSpec.size)) / 2;
    y += px(qrSpec.size + 24);
    const instructionY = y;
    y += px(20 + 24);
    const amountY = y;
    y += px(20 + 24);
    const addressY = y;
    y += px(addressLines.length * 18 + 24);
    // Q1 (S2-14): the 'Copy' text + underline slot is gone — a
    // static image cannot copy anything — so the footer tagline
    // takes the next 24 px rhythm slot, and the card is 42 design
    // px shorter than before.
    const footerY = y;
    y += px(18 + 24);
    const wordmarkY = y;
    const height = y + px(18 + 24);
    return {
      template: 'c',
      height,
      subtitleLines,
      addressLines,
      warningLines: warnLines,
      warningY,
      logoY,
      titleY,
      noteY,
      qrX,
      qrY,
      instructionY,
      amountY,
      addressY,
      footerY,
      wordmarkY,
    };
  }

  if (template === 'd') {
    const qrSpec = QR_CARD_TEMPLATE_QR.d;
    const addressLines = splitAddressLines(details.address, px(262), (text) => {
      ctx.font = MONO_FONT(px(14));
      return ctx.measureText(text).width;
    });
    const titleLines = wrapRichWords(
      ctx,
      [{ text: details.title, bold: false }],
      DISPLAY_FONT(px(34), 800),
      DISPLAY_FONT(px(34), 800),
      px(254),
    );
    const headerH = Math.max(titleLines.length * 42, 72);
    const titleY = px(24);
    const subtitleY = titleY + px(headerH + 12);
    const warn = warningLayout(254, subtitleY, 22, 24);
    const tileY = subtitleY + px(subtitleLines.length * 22 + 24) + warn.shift;
    // UX-major Lane 1: the tile is the code + its 24 px padding each
    // side, exactly as the in-app tile (was a fixed 300 px, so the PNG
    // tile carried 45 px of padding against the in-app 24).
    const tileSize = px(qrSpec.size + 48);
    const tileX = Math.round((px(390) - tileSize) / 2);
    const qrX = tileX + Math.round((tileSize - px(qrSpec.size)) / 2);
    const qrY = tileY + Math.round((tileSize - px(qrSpec.size)) / 2);
    const amountY = tileY + tileSize + px(24);
    const underlineY = amountY + px(30 + 8);
    const stripY = underlineY + px(4 + 24);
    const stripH = px(16 + addressLines.length * 20 + 16);
    const addressY = stripY + px(16);
    // Lane B: the footer tagline takes its own 18 px line + 24 px
    // gap between the strip and the brand row.
    const footerY = stripY + stripH + px(24);
    const brandY = footerY + px(18 + 24);
    const height = brandY + px(36 + 24);
    return {
      template: 'd',
      height,
      subtitleLines,
      addressLines,
      warningLines: warn.lines,
      warningY: warn.y,
      titleLines,
      titleY,
      subtitleY,
      tileX,
      tileY,
      tileSize,
      qrX,
      qrY,
      amountY,
      underlineY,
      stripY,
      stripH,
      addressY,
      footerY,
      brandY,
    };
  }

  if (template === 'e') {
    const shared = layoutCentredCard(
      'e',
      details,
      ctx,
      s,
      subtitleLines,
      262,
      wrapWarning(340),
    );
    return {
      template: 'e',
      subtitleLines,
      ...shared,
    };
  }

  if (template === 'f') {
    const shared = layoutCentredCard(
      'f',
      details,
      ctx,
      s,
      subtitleLines,
      262,
      wrapWarning(340),
    );
    return {
      template: 'f',
      subtitleLines,
      ...shared,
      stripX: px(24),
      stripW: px(342),
    };
  }

  if (template === 'g') {
    const qrSpec = QR_CARD_TEMPLATE_QR.g;
    const addressLines = splitAddressLines(details.address, px(320), (text) => {
      // UX-major Lane 1: the stub address is 13 px (was 12).
      ctx.font = MONO_FONT(px(13));
      return ctx.measureText(text).width;
    });
    const cardX = px(15);
    const cardW = px(360);
    const cardY = px(24);
    // UX-major Lane 1: the tile padding is 16 px a side (was 8), so
    // the code breathes like Bitget's — tile = code + 32 + border 4.
    const tileSize = px(qrSpec.size + 32 + 4);
    const logoY = cardY + px(20);
    const titleY = cardY + px(20 + 64 + 20);
    const subtitleY = titleY + px(34 + 8);
    const tileX = cardX + Math.round((cardW - tileSize) / 2);
    const warn = warningLayout(320, subtitleY, 20, 20);
    const tileY = subtitleY + px(subtitleLines.length * 20 + 20) + warn.shift;
    const qrX = tileX + px(16 + 2);
    const qrY = tileY + px(16 + 2);
    const tearY = tileY + tileSize + px(24);
    const amountY = tearY + px(20);
    const addressY = amountY + px(28 + 12);
    // Q1 (S2-14): the Copy pill slot is gone — a static image
    // cannot copy anything — so the footer tagline takes the next
    // line under the address (16 px gap, 18 px line) before the
    // brand rule, and the card is 34 design px shorter than before.
    const footerY = addressY + px(addressLines.length * 18 + 16);
    const ruleY = footerY + px(18 + 12);
    const brandY = ruleY + px(2 + 12);
    const cardH = brandY + px(24 + 20) - cardY;
    const height = cardY + cardH + px(24);
    return {
      template: 'g',
      height,
      subtitleLines,
      addressLines,
      warningLines: warn.lines,
      warningY: warn.y,
      cardX,
      cardY,
      cardW,
      cardH,
      logoY,
      titleY,
      subtitleY,
      tileX,
      tileY,
      tileSize,
      qrX,
      qrY,
      tearY,
      amountY,
      addressY,
      footerY,
      ruleY,
      brandY,
    };
  }

  // Template B (default): Bawa's own paper card, respaced.
  const qrSpec = QR_CARD_TEMPLATE_QR.b;
  const addressLines = splitAddressLines(details.address, px(304), (text) => {
    // UX-major Lane 1: the address is 13 px (was 12) — Bitget sets
    // its address at 17 px bold; a 42-char address now wraps to
    // 2 lines here, as it already does in-app and on Bitget.
    ctx.font = MONO_FONT(px(13));
    return ctx.measureText(text).width;
  });
  const cardX = px(15);
  const cardW = px(360);
  const cardY = px(24);
  // UX-major Lane 1: the tile padding is 16 px a side (was 8), so the
  // code breathes like Bitget's — tile = code + 32 + border 4.
  const tileSize = px(qrSpec.size + 32 + 4);
  const addressBoxH = px(addressLines.length * 18 + 20);
  const warn = warningLayout(
    320,
    cardY + px(20 + 64 + 20 + 34 + 8),
    20,
    20,
  );
  let cardH =
    px(20 + 64 + 20 + 34 + 8 + subtitleLines.length * 20 + 20) +
    tileSize +
    px(4 + 20 + 28 + 20 + 24 + 8) +
    addressBoxH +
    px(20 + 20 + 20 + 2 + 12 + 24 + 20) +
    warn.shift;
  if (details.subline !== undefined) cardH += px(8 + 20);
  const height = cardY + cardH + px(24);
  const tileX = cardX + (cardW - tileSize) / 2;
  const tileY =
    cardY + px(20 + 64 + 20 + 34 + 8 + subtitleLines.length * 20 + 20) +
    warn.shift;
  const qrX = tileX + px(16 + 2);
  const qrY = tileY + px(16 + 2);
  const amountY = tileY + tileSize + px(4 + 20);
  const labelY = amountY + px(28 + 20);
  const addressBoxY = labelY + px(24 + 8);
  const addressY = addressBoxY + px(10);
  const sublineY =
    details.subline === undefined
      ? null
      : addressBoxY + addressBoxH + px(20 + 8);
  const footerY =
    addressBoxY +
    addressBoxH +
    px(20) +
    (details.subline === undefined ? 0 : px(8 + 20));
  const ruleY = footerY + px(20 + 20);
  const brandY = ruleY + px(2 + 12);
  return {
    template: 'b',
    height,
    subtitleLines,
    addressLines,
    warningLines: warn.lines,
    warningY: warn.y,
    cardX,
    cardY,
    cardW,
    cardH,
    logoY: cardY + px(20),
    titleY: cardY + px(20 + 64 + 20),
    subtitleY: cardY + px(20 + 64 + 20 + 34 + 8),
    tileX,
    tileY,
    tileSize,
    qrX,
    qrY,
    amountY,
    labelY,
    addressBoxY,
    addressBoxH,
    addressY,
    sublineY,
    footerY,
    ruleY,
    brandY,
  };
}

interface QrCardImages {
  qr: QrRenderImage;
  token: QrRenderImage | null;
  chain: QrRenderImage | null;
}

/** The centre mark: the asset's logo where the repo has one, else
 * the network's mark, else no mark at all — never a ticker badge. */
function centreMark(
  ctx: CardContext,
  deps: QrRenderDeps,
  images: QrCardImages,
  template: QrCardTemplate,
  cx: number,
  cy: number,
  s: number,
): void {
  const centre = images.token ?? images.chain;
  if (centre === null) return;
  const px = (v: number): number => Math.round(v * s);
  const logoPx = px(QR_CARD_TEMPLATE_QR[template].logo);
  if (template === 'a') {
    // QR-colour deep re-fix (D4): the centre disc is WHITE with a
    // dark-teal #011F29 silhouette — Lane D reconcile (2026-11-29)
    // to Lane B's in-app choice (useDiscLogoImage: white disc +
    // dark-teal diamond). The copy disc stays the card's single
    // coral accent. Dark on white is 17.08:1. The disc stays 28 px
    // so it still covers the excavation hole the SVG already has,
    // exactly as before.
    fillCircle(ctx, cx, cy, logoPx / 2, '#FFFFFF');
    const silhouette = buildSilhouette(
      deps,
      centre,
      Math.max(1, Math.round(logoPx)),
      '#011F29',
    );
    const markPx = logoPx * 0.64;
    if (silhouette !== null) {
      ctx.drawImage(silhouette, cx - markPx / 2, cy - markPx / 2, markPx, markPx);
    } else {
      ctx.drawImage(centre, cx - markPx / 2, cy - markPx / 2, markPx, markPx);
    }
    return;
  }
  // B, C, D: a white disc over the excavation hole, logo as-is.
  const discPx = logoPx + px(template === 'b' ? 12 : 8);
  fillCircle(ctx, cx, cy, discPx / 2, '#FFFFFF');
  ctx.drawImage(centre, cx - logoPx / 2, cy - logoPx / 2, logoPx, logoPx);
}

/**
 * The centred-card header shared by E and F: white logo disc + chain
 * badge, title, subtitle. Only the colours differ.
 */
function drawCentredHeader(
  ctx: CardContext,
  images: QrCardImages,
  g: {
    logoY: number;
    titleY: number;
    subtitleY: number;
    subtitleLines: RichWord[][];
  },
  details: QrCardPngDetails,
  width: number,
  s: number,
  titleColor: string,
  subtitleColor: string,
  boldColor: string,
): void {
  const px = (v: number): number => Math.round(v * s);
  const logoCx = width / 2;
  const logoCy = g.logoY + px(48);
  fillCircle(ctx, logoCx, logoCy, px(48), '#FFFFFF');
  if (images.token !== null) {
    ctx.drawImage(images.token, logoCx - px(32), logoCy - px(32), px(64), px(64));
  }
  if (images.chain !== null) {
    const badgeCx = logoCx + px(34);
    const badgeCy = logoCy + px(34);
    fillCircle(ctx, badgeCx, badgeCy, px(14), '#FFFFFF');
    ctx.drawImage(images.chain, badgeCx - px(10), badgeCy - px(10), px(20), px(20));
  }
  drawText(ctx, details.title, width / 2, g.titleY, BODY_FONT(px(30), 800), titleColor);
  drawSubtitleBlock(ctx, g.subtitleLines, width / 2, g.subtitleY, px(22), px(15), subtitleColor, boldColor);
}

function drawQrCard(
  ctx: CardContext,
  deps: QrRenderDeps,
  template: QrCardTemplate,
  details: QrCardPngDetails,
  geometry: QrCardGeometry,
  images: QrCardImages,
  width: number,
  s: number,
): void {
  const px = (v: number): number => Math.round(v * s);
  const qrSpec = QR_CARD_TEMPLATE_QR[template];
  const centre = images.token ?? images.chain;

  if (template === 'a') {
    const g = geometry as QrCardGeometryA;
    const page = '#023139';
    const card = '#011F29';
    const hairline = QR_CARD_HAIRLINE_TEAL;
    const muted = '#A7C4C1';
    ctx.fillStyle = page;
    ctx.fillRect(0, 0, width, g.height);
    // Header: white logo disc + chain badge.
    const logoCx = width / 2;
    const logoCy = g.logoY + px(48);
    fillCircle(ctx, logoCx, logoCy, px(48), '#FFFFFF');
    if (images.token !== null) {
      ctx.drawImage(images.token, logoCx - px(32), logoCy - px(32), px(64), px(64));
    }
    if (images.chain !== null) {
      const badgeCx = logoCx + px(34);
      const badgeCy = logoCy + px(34);
      fillCircle(ctx, badgeCx, badgeCy, px(14), '#FFFFFF');
      ctx.drawImage(images.chain, badgeCx - px(10), badgeCy - px(10), px(20), px(20));
    }
    drawText(ctx, details.title, width / 2, g.titleY, BODY_FONT(px(30), 800), '#FFFFFF');
    drawSubtitleBlock(ctx, g.subtitleLines, width / 2, g.subtitleY, px(22), px(15), muted, '#FFFFFF');
    // The Starknet receive-only warning: after the subtitle, before
    // the card — white, so it reads on the dark teal.
    if (g.warningY !== null) {
      drawSubtitleBlock(ctx, g.warningLines, width / 2, g.warningY, px(19), px(13), '#FFFFFF', '#FFFFFF');
    }
    // The card: ONE flat teal field. The QR sits directly on the
    // card field (Bitget structure); the address zone below is divided
    // from the QR zone by a 1px hairline rule, not a filled band. The
    // old stacked dark fills (dE 4-10 steps) read as a muddy gradient.
    // The hairline is painted inside the clip so it keeps the card's
    // round corners.
    const cardX = px(19);
    const cardW = px(352);
    ctx.save();
    roundRectPath(ctx, cardX, g.cardY, cardW, g.cardH, px(24));
    ctx.clip();
    ctx.fillStyle = card;
    ctx.fillRect(cardX, g.cardY, cardW, g.cardH);
    ctx.fillStyle = hairline;
    ctx.fillRect(cardX, g.cardY + g.bandH, cardW, px(1));
    ctx.restore();
    ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
    centreMark(ctx, deps, images, 'a', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
    drawText(ctx, details.amountText, width / 2, g.amountY, DISPLAY_FONT(px(20), 700), '#FFFFFF');
    drawText(ctx, 'Receiving address', cardX + px(20), g.labelY, BODY_FONT(px(14)), muted, 'left');
    drawAddressLines(ctx, g.addressLines, cardX + px(20), g.addressY, px(24), MONO_FONT(px(17), 700), '#FFFFFF', 'left');
    // Q1 (S2-14, S2-18): no Copy disc here any more — a static
    // image cannot copy anything — and no link line under the
    // tagline: plain text, not a link. The tagline is the last
    // line before the brand bar, and the PNG carries no coral
    // accent (in-app, the copy pill keeps it — D4).
    drawText(ctx, QR_CARD_FOOTER, width / 2, g.footerY, BODY_FONT(px(14)), muted);
    // Brand row: no slab - it sits on the card field, WHITE mark +
    // dark-teal B + white wordmark (D4: the mark is no longer coral
    // — the in-app copy pill is the single coral accent, and the
    // PNG draws no copy control; Lane D reconcile to Lane B's
    // in-app white square + dark-teal B). (Bitget's
    // black bar is full-bleed at the screen bottom, never a layer
    // inside the card.)
    // UX-major Lane 1: the mark is 48 px and the wordmark 24 px
    // (was 44/22) — Bitget's bar is a statement, not a footnote.
    ctx.fillStyle = card;
    ctx.fillRect(0, g.brandY, width, g.brandH);
    const brandFont = BODY_FONT(px(24), 800);
    ctx.font = brandFont;
    const brandW = ctx.measureText(QR_CARD_BRAND).width;
    const markPx = px(48);
    const groupW = markPx + px(16) + brandW;
    const groupX = (width - groupW) / 2;
    const markY = g.brandY + (g.brandH - markPx) / 2;
    fillRoundRect(ctx, groupX, markY, markPx, markPx, px(12), '#FFFFFF');
    drawText(ctx, 'B', groupX + markPx / 2, markY + markPx / 2 - px(11), DISPLAY_FONT(px(24), 800), '#011F29');
    drawText(ctx, QR_CARD_BRAND, groupX + markPx + px(16), g.brandY + g.brandH / 2 - px(11), brandFont, '#FFFFFF', 'left');
    return;
  }

  if (template === 'c') {
    const g = geometry as QrCardGeometryC;
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, width, g.height);
    if (centre !== null && g.logoY !== null) {
      ctx.drawImage(centre, width / 2 - px(20), g.logoY, px(40), px(40));
    }
    drawText(ctx, details.title, width / 2, g.titleY, BODY_FONT(px(28), 600), '#111111');
    drawSubtitleBlock(ctx, g.subtitleLines, width / 2, g.noteY, px(20), px(14), '#6B7280', '#111111');
    // The Starknet receive-only warning: after the subtitle, before
    // the code — near-black, so it reads on the plain white card.
    if (g.warningY !== null) {
      drawSubtitleBlock(ctx, g.warningLines, width / 2, g.warningY, px(19), px(13), '#111111', '#111111');
    }
    ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
    centreMark(ctx, deps, images, 'c', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
    drawText(ctx, QR_CARD_SCAN_LINE, width / 2, g.instructionY, BODY_FONT(px(14)), '#6B7280');
    // UX-major Lane 1: the amount is 16 px bold (was 15 semibold)
    // and the address 13 px (was 12) — C's quiet type now has the
    // same weight steps as the other templates.
    drawText(ctx, details.amountText, width / 2, g.amountY, BODY_FONT(px(16), 700), '#111111');
    drawAddressLines(ctx, g.addressLines, width / 2, g.addressY, px(18), MONO_FONT(px(13)), '#6B7280');
    // Q1 (S2-14): no 'Copy' text + underline here any more — a
    // static image cannot copy anything. The tagline follows the
    // address directly.
    drawText(ctx, QR_CARD_FOOTER, width / 2, g.footerY, BODY_FONT(px(14)), '#6B7280');
    // The wordmark is grey, not faint (was #9CA3AF): still quiet,
    // no longer invisible at a glance.
    drawText(ctx, 'Bawa', width / 2, g.wordmarkY, BODY_FONT(px(13), 600), '#6B7280');
    return;
  }

  if (template === 'd') {
    const g = geometry as QrCardGeometryD;
    ctx.fillStyle = QR_CARD_CORAL;
    ctx.fillRect(0, 0, width, g.height);
    // Header row: oversized title left, chain mark in a white disc right.
    const discCx = width - px(24 + 36);
    const discCy = g.titleY + px(36);
    fillCircle(ctx, discCx, discCy, px(36), '#FFFFFF');
    const headerLogo = images.chain ?? images.token;
    if (headerLogo !== null) {
      ctx.drawImage(headerLogo, discCx - px(28), discCy - px(28), px(56), px(56));
    }
    const titleLines = g.titleLines;
    titleLines.forEach((line, index) => {
      drawText(
        ctx,
        line.map((word) => word.text).join(' '),
        px(24),
        g.titleY + index * px(42),
        DISPLAY_FONT(px(34), 800),
        '#FFFFFF',
        'left',
      );
    });
    drawSubtitleBlock(ctx, g.subtitleLines, px(24), g.subtitleY, px(22), px(15), 'rgba(255,255,255,0.85)', '#FFFFFF', 'left');
    // The Starknet receive-only warning: after the subtitle, before
    // the tile — white, left-aligned like the subtitle, so it reads
    // on the coral.
    if (g.warningY !== null) {
      drawSubtitleBlock(ctx, g.warningLines, px(24), g.warningY, px(19), px(13), '#FFFFFF', '#FFFFFF', 'left');
    }
    // White QR tile.
    fillRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(24), '#FFFFFF');
    ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
    centreMark(ctx, deps, images, 'd', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
    drawText(ctx, details.amountText, px(24), g.amountY, DISPLAY_FONT(px(24), 700), '#FFFFFF', 'left');
    ctx.fillStyle = QR_CARD_SUN;
    ctx.fillRect(px(24), g.underlineY, px(48), px(4));
    // Address strip: ink, inset rounded panel — Lane B matches the
    // in-app card, whose strip is an inset panel now, not full-bleed.
    fillRoundRect(ctx, px(24), g.stripY, px(342), g.stripH, px(16), QR_CARD_INK);
    drawAddressLines(ctx, g.addressLines, px(40), g.addressY, px(20), MONO_FONT(px(14)), '#FFFFFF', 'left');
    // Q1 (S2-14): no copy glyph here any more — a static image
    // cannot copy anything.
    // Lane B: the footer tagline, between the strip and the brand row.
    drawText(ctx, QR_CARD_FOOTER, px(24), g.footerY, BODY_FONT(px(14)), '#FFFFFF', 'left');
    // Brand row, left-aligned.
    fillRoundRect(ctx, px(24), g.brandY, px(36), px(36), px(8), QR_CARD_INK);
    drawText(ctx, 'B', px(24 + 18), g.brandY + px(18) - px(10), DISPLAY_FONT(px(20), 800), '#FFFFFF');
    drawText(ctx, QR_CARD_BRAND, px(24 + 36 + 12), g.brandY + px(18) - px(11), DISPLAY_FONT(px(22), 800), '#FFFFFF', 'left');
    return;
  }

  if (template === 'e') {
    const g = geometry as QrCardGeometryE;
    ctx.fillStyle = QR_CARD_SUN;
    ctx.fillRect(0, 0, width, g.height);
    drawCentredHeader(ctx, images, g, details, width, s, QR_CARD_INK, QR_CARD_INK, QR_CARD_INK);
    // The Starknet receive-only warning: after the subtitle, before
    // the tile — ink, so it reads on the sun field.
    if (g.warningY !== null) {
      drawSubtitleBlock(ctx, g.warningLines, width / 2, g.warningY, px(19), px(13), QR_CARD_INK, QR_CARD_INK);
    }
    // White QR tile: flat, 24 px radius, 1 px hairline (Lane B —
    // the hard offset shadow and the 2 px ink frame are gone; the
    // shadow's rounded rect used to poke past the tile's corner as
    // a black tab, and the flat tile has nothing to poke).
    fillRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(24), '#FFFFFF');
    strokeRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(24), QR_CARD_INK, px(1));
    ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
    centreMark(ctx, deps, images, 'e', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
    drawText(ctx, details.amountText, width / 2, g.amountY, DISPLAY_FONT(px(22), 700), QR_CARD_INK);
    ctx.fillStyle = QR_CARD_CORAL;
    ctx.fillRect(width / 2 - px(24), g.underlineY, px(48), px(4));
    // Address strip: ink, inset rounded panel — Lane B matches the
    // in-app card, whose strip is an inset panel now, not full-bleed.
    fillRoundRect(ctx, px(24), g.stripY, px(342), g.stripH, px(16), QR_CARD_INK);
    drawAddressLines(ctx, g.addressLines, px(40), g.addressY, px(20), MONO_FONT(px(14)), '#FFFFFF', 'left');
    // Q1 (S2-14): no copy glyph here any more — a static image
    // cannot copy anything.
    // Lane B: the footer tagline, between the strip and the brand row.
    drawText(ctx, QR_CARD_FOOTER, width / 2, g.footerY, BODY_FONT(px(14)), QR_CARD_INK);
    // Brand row, left-aligned.
    fillRoundRect(ctx, px(24), g.brandY, px(36), px(36), px(8), QR_CARD_INK);
    drawText(ctx, 'B', px(24 + 18), g.brandY + px(18) - px(10), DISPLAY_FONT(px(20), 800), '#FFFFFF');
    drawText(ctx, QR_CARD_BRAND, px(24 + 36 + 12), g.brandY + px(18) - px(11), DISPLAY_FONT(px(22), 800), QR_CARD_INK, 'left');
    return;
  }

  if (template === 'f') {
    const g = geometry as QrCardGeometryF;
    ctx.fillStyle = QR_CARD_INK;
    ctx.fillRect(0, 0, width, g.height);
    drawCentredHeader(ctx, images, g, details, width, s, '#FFFFFF', '#9CA3AF', '#FFFFFF');
    // The Starknet receive-only warning: after the subtitle, before
    // the tile — white, so it reads on the ink field.
    if (g.warningY !== null) {
      drawSubtitleBlock(ctx, g.warningLines, width / 2, g.warningY, px(19), px(13), '#FFFFFF', '#FFFFFF');
    }
    // White QR tile — no border: white on ink is the edge.
    fillRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(24), '#FFFFFF');
    ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
    centreMark(ctx, deps, images, 'f', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
    drawText(ctx, details.amountText, width / 2, g.amountY, DISPLAY_FONT(px(22), 700), '#FFFFFF');
    ctx.fillStyle = QR_CARD_SUN;
    ctx.fillRect(width / 2 - px(24), g.underlineY, px(48), px(4));
    // Address strip: paper, rounded, copy mark at the right.
    fillRoundRect(ctx, g.stripX, g.stripY, g.stripW, g.stripH, px(12), QR_PAPER_COLOR);
    drawAddressLines(ctx, g.addressLines, g.stripX + px(16), g.addressY, px(20), MONO_FONT(px(14)), QR_CARD_INK, 'left');
    // Q1 (S2-14): no copy glyph here any more — a static image
    // cannot copy anything.
    // Lane B: the footer tagline, between the strip and the brand row.
    drawText(ctx, QR_CARD_FOOTER, width / 2, g.footerY, BODY_FONT(px(14)), '#9CA3AF');
    // Brand row: sun mark with an ink B, white wordmark.
    fillRoundRect(ctx, px(24), g.brandY, px(36), px(36), px(8), QR_CARD_SUN);
    drawText(ctx, 'B', px(24 + 18), g.brandY + px(18) - px(10), DISPLAY_FONT(px(20), 800), QR_CARD_INK);
    drawText(ctx, QR_CARD_BRAND, px(24 + 36 + 12), g.brandY + px(18) - px(11), DISPLAY_FONT(px(22), 800), '#FFFFFF', 'left');
    return;
  }

  if (template === 'g') {
    const g = geometry as QrCardGeometryG;
    ctx.fillStyle = QR_PAPER_COLOR;
    ctx.fillRect(0, 0, width, g.height);
    // The card: paper, 1 px hairline, 24 px clean radius (Lane B —
    // the dot-grid paper and the 2 px ink frame are gone).
    ctx.fillStyle = QR_PAPER_COLOR;
    roundRectPath(ctx, g.cardX, g.cardY, g.cardW, g.cardH, px(24));
    ctx.fill();
    // The sun zone: clipped to the card path so its square top corners
    // never poke past the card's rounded corners (as A's bands).
    ctx.save();
    roundRectPath(ctx, g.cardX, g.cardY, g.cardW, g.cardH, px(24));
    ctx.clip();
    ctx.fillStyle = QR_CARD_SUN;
    ctx.fillRect(g.cardX, g.tearY, g.cardW, g.cardY + g.cardH - g.tearY);
    ctx.restore();
    strokeRoundRect(ctx, g.cardX, g.cardY, g.cardW, g.cardH, px(24), QR_CARD_INK, px(1));
    // Header: logo circle + chain badge.
    const logoCx = width / 2;
    const logoCy = g.logoY + px(32);
    fillCircle(ctx, logoCx, logoCy, px(32), QR_PAPER_COLOR);
    strokeCircle(ctx, logoCx, logoCy, px(32), QR_CARD_INK, px(1));
    if (images.token !== null) {
      ctx.drawImage(images.token, logoCx - px(26), logoCy - px(26), px(52), px(52));
    }
    if (images.chain !== null) {
      const badgeCx = logoCx + px(23);
      const badgeCy = logoCy + px(23);
      fillCircle(ctx, badgeCx, badgeCy, px(12), QR_PAPER_COLOR);
      ctx.drawImage(images.chain, badgeCx - px(10), badgeCy - px(10), px(20), px(20));
    }
    drawText(ctx, details.title, width / 2, g.titleY, DISPLAY_FONT(px(28), 700), QR_CARD_INK);
    drawSubtitleBlock(ctx, g.subtitleLines, width / 2, g.subtitleY, px(20), px(14), QR_CARD_INK, QR_CARD_INK);
    // The Starknet receive-only warning: after the subtitle, before
    // the tile — ink, so it reads on the paper.
    if (g.warningY !== null) {
      drawSubtitleBlock(ctx, g.warningLines, width / 2, g.warningY, px(19), px(13), QR_CARD_INK, QR_CARD_INK);
    }
    // The tile: flat white, 20 px radius, 1 px hairline (Lane B —
    // the hard offset shadow and the 2 px ink frame are gone, as B).
    fillRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(20), '#FFFFFF');
    strokeRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(20), QR_CARD_INK, px(1));
    ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
    centreMark(ctx, deps, images, 'g', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
    // Tear line: dashed ink rule with punched notches on the card edges.
    // Dashes are drawn rects (the card context has no setLineDash).
    ctx.fillStyle = QR_CARD_INK;
    for (let x = g.cardX + px(12); x < g.cardX + g.cardW - px(12); x += px(14)) {
      ctx.fillRect(x, g.tearY, px(8), px(2));
    }
    fillCircle(ctx, g.cardX, g.tearY + px(1), px(8), QR_PAPER_COLOR);
    strokeCircle(ctx, g.cardX, g.tearY + px(1), px(8), QR_CARD_INK, px(1));
    fillCircle(ctx, g.cardX + g.cardW, g.tearY + px(1), px(8), QR_PAPER_COLOR);
    strokeCircle(ctx, g.cardX + g.cardW, g.tearY + px(1), px(8), QR_CARD_INK, px(1));
    drawText(ctx, details.amountText, width / 2, g.amountY, DISPLAY_FONT(px(22), 700), QR_CARD_INK);
    drawAddressLines(ctx, g.addressLines, width / 2, g.addressY, px(18), MONO_FONT(px(13)), QR_CARD_INK);
    // Q1 (S2-14): no Copy pill here any more — a static image
    // cannot copy anything. The tagline follows the address.
    drawText(ctx, QR_CARD_FOOTER, width / 2, g.footerY, BODY_FONT(px(13)), QR_CARD_INK);
    // Brand strip: ink rule, coral B mark, wordmark.
    // UX-major Lane 1: the mark is 28 px and the wordmark 18 px
    // (was 24/16) — the strip reads as a footer, not a footnote.
    ctx.fillStyle = QR_CARD_INK;
    ctx.fillRect(g.cardX + px(20), g.ruleY, g.cardW - px(40), px(1));
    const brandFont = DISPLAY_FONT(px(18), 700);
    ctx.font = brandFont;
    const brandW = ctx.measureText(QR_CARD_BRAND).width;
    const markPx = px(28);
    const groupW = markPx + px(8) + brandW;
    const groupX = (width - groupW) / 2;
    fillRoundRect(ctx, groupX, g.brandY, markPx, markPx, px(6), QR_CARD_CORAL);
    drawText(ctx, 'B', groupX + markPx / 2, g.brandY + markPx / 2 - px(8), DISPLAY_FONT(px(18), 700), '#FFFFFF');
    drawText(ctx, QR_CARD_BRAND, groupX + markPx + px(8), g.brandY + markPx / 2 - px(8), brandFont, QR_CARD_INK, 'left');
    return;
  }

  // Template B (default).
  const g = geometry as QrCardGeometryB;
  ctx.fillStyle = QR_PAPER_COLOR;
  ctx.fillRect(0, 0, width, g.height);
  // The card: paper, 1 px hairline, 24 px clean radius (Lane B —
  // the dot-grid paper and the 2 px ink frame are gone).
  ctx.fillStyle = QR_PAPER_COLOR;
  roundRectPath(ctx, g.cardX, g.cardY, g.cardW, g.cardH, px(24));
  ctx.fill();
  strokeRoundRect(ctx, g.cardX, g.cardY, g.cardW, g.cardH, px(24), QR_CARD_INK, px(1));
  // Header: logo circle + chain badge.
  const logoCx = width / 2;
  const logoCy = g.logoY + px(32);
  fillCircle(ctx, logoCx, logoCy, px(32), QR_PAPER_COLOR);
  strokeCircle(ctx, logoCx, logoCy, px(32), QR_CARD_INK, px(1));
  if (images.token !== null) {
    ctx.drawImage(images.token, logoCx - px(26), logoCy - px(26), px(52), px(52));
  }
  if (images.chain !== null) {
    const badgeCx = logoCx + px(23);
    const badgeCy = logoCy + px(23);
    fillCircle(ctx, badgeCx, badgeCy, px(12), QR_PAPER_COLOR);
    ctx.drawImage(images.chain, badgeCx - px(10), badgeCy - px(10), px(20), px(20));
  }
  drawText(ctx, details.title, width / 2, g.titleY, DISPLAY_FONT(px(28), 700), QR_CARD_INK);
  drawSubtitleBlock(ctx, g.subtitleLines, width / 2, g.subtitleY, px(20), px(14), QR_CARD_INK, QR_CARD_INK);
  // The Starknet receive-only warning: after the subtitle, before
  // the tile — ink, so it reads on the paper.
  if (g.warningY !== null) {
    drawSubtitleBlock(ctx, g.warningLines, width / 2, g.warningY, px(19), px(13), QR_CARD_INK, QR_CARD_INK);
  }
  // The tile: flat white, 20 px radius, 1 px hairline (Lane B —
  // the hard offset shadow and the 2 px ink frame are gone).
  fillRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(20), '#FFFFFF');
  strokeRoundRect(ctx, g.tileX, g.tileY, g.tileSize, g.tileSize, px(20), QR_CARD_INK, px(1));
  ctx.drawImage(images.qr, g.qrX, g.qrY, px(qrSpec.size), px(qrSpec.size));
  centreMark(ctx, deps, images, 'b', g.qrX + px(qrSpec.size) / 2, g.qrY + px(qrSpec.size) / 2, s);
  drawText(ctx, details.amountText, width / 2, g.amountY, DISPLAY_FONT(px(22), 700), QR_CARD_INK);
  // Address label row: the label alone now (Q1, S2-14 — the Copy
  // pill is gone: a static image cannot copy anything).
  drawText(ctx, 'Receiving address', g.cardX + px(20), g.labelY, BODY_FONT(px(14)), QR_CARD_INK, 'left');
  // Address box: hairline frame, full address, never truncated.
  strokeRoundRect(
    ctx,
    g.cardX + px(20),
    g.addressBoxY,
    g.cardW - px(40),
    g.addressBoxH,
    px(12),
    QR_CARD_INK,
    px(1),
  );
  drawAddressLines(ctx, g.addressLines, width / 2, g.addressY, px(18), MONO_FONT(px(13)), QR_CARD_INK);
  if (details.subline !== undefined && g.sublineY !== null) {
    drawText(ctx, details.subline, width / 2, g.sublineY, BODY_FONT(px(14)), QR_CARD_INK);
  }
  drawText(ctx, QR_CARD_FOOTER, width / 2, g.footerY, BODY_FONT(px(14)), QR_CARD_INK);
  // Brand strip: ink rule, coral B mark, wordmark.
  // UX-major Lane 1: the mark is 28 px and the wordmark 18 px
  // (was 24/16) — the strip reads as a footer, not a footnote.
  ctx.fillStyle = QR_CARD_INK;
  ctx.fillRect(g.cardX + px(20), g.ruleY, g.cardW - px(40), px(1));
  const brandFont = DISPLAY_FONT(px(18), 700);
  ctx.font = brandFont;
  const brandW = ctx.measureText(QR_CARD_BRAND).width;
  const markPx = px(28);
  const groupW = markPx + px(8) + brandW;
  const groupX = (width - groupW) / 2;
  fillRoundRect(ctx, groupX, g.brandY, markPx, markPx, px(6), QR_CARD_CORAL);
  drawText(ctx, 'B', groupX + markPx / 2, g.brandY + markPx / 2 - px(8), DISPLAY_FONT(px(18), 700), '#FFFFFF');
  drawText(ctx, QR_CARD_BRAND, groupX + markPx + px(8), g.brandY + markPx / 2 - px(8), brandFont, QR_CARD_INK, 'left');
}

/**
 * Split an address into balanced lines at clean boundaries (Lane B,
 * 2026-11-28) — the canvas twin of splitAddressLines in
 * screens/qr-card. The greedy wrap above fills each line to the
 * brim, so a 42-char address came out 41 + 1 and a long one 49 + 13;
 * the balanced split divides the address into equal lines instead
 * (42 chars in a 41-char width: 21 + 21, like the Bitget bar; 62
 * chars in a 49-char width: 31 + 31). The line count is the same as
 * the greedy wrap's — only the break points move — so no card grows
 * or shrinks from the switch. The measure is a mono advance: every
 * address here is drawn in MONO_FONT, so one character's width is
 * every character's width.
 */
export function splitAddressLines(
  address: string,
  maxWidth: number,
  measureWidth: (text: string) => number,
): string[] {
  if (address.length === 0) return [];
  const charWidth = measureWidth('0');
  if (charWidth <= 0) return [address];
  const perLine = Math.max(1, Math.floor(maxWidth / charWidth));
  const lineCount = Math.ceil(address.length / perLine);
  const chunk = Math.ceil(address.length / lineCount);
  const lines: string[] = [];
  for (let i = 0; i < address.length; i += chunk) {
    lines.push(address.slice(i, i + chunk));
  }
  return lines;
}

export async function qrCardToPngBlob(
  svgMarkup: string,
  details: QrCardPngDetails,
  deps: QrRenderDeps = browserQrRenderDeps,
): Promise<Blob> {
  if (
    typeof svgMarkup !== 'string' ||
    svgMarkup.trim() === '' ||
    !svgMarkup.includes('<svg')
  ) {
    throw new Error('Cannot share the QR code: no QR image was rendered.');
  }
  if (
    details.address.trim() === '' ||
    details.tokenLabel.trim() === '' ||
    details.title.trim() === '' ||
    details.subtitle.trim() === ''
  ) {
    throw new Error('Cannot share the QR card: the payment details are missing.');
  }
  const template = details.template ?? DEFAULT_QR_CARD_TEMPLATE;
  const width = details.width ?? QR_CARD_WIDTH;
  if (!Number.isSafeInteger(width) || width < 320 || width > 4096) {
    throw new Error('Cannot share the QR card: invalid image size.');
  }
  const canvas = deps.createCanvas();
  const measureCtx = requireCardContext(canvas.getContext('2d'));
  if (measureCtx === null) {
    throw new Error('The QR card cannot be drawn on this device.');
  }
  // The QR must load — a card without it is useless. Logos are
  // decorative and may fail (3 s each); the card draws without them.
  const svgUrl = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svgMarkup)}`;
  const qrImage = await loadQrImage(svgUrl, deps, 10_000);
  const tokenLogo =
    details.tokenLogoSrc === undefined
      ? null
      : await loadCardImageOrNull(details.tokenLogoSrc, deps, 3_000);
  const chainLogo =
    details.chainLogoSrc === undefined
      ? null
      : await loadCardImageOrNull(details.chainLogoSrc, deps, 3_000);
  // Q1 (S2-13): a native coin's header mark IS its chain's mark
  // (qrCardHeaderLogoFor resolves a native by chain id first), so
  // the badge would draw the same image twice — the double logo.
  // When both srcs are the same image and the token image loaded,
  // the chain image is dropped: every header draw keys its badge
  // off images.chain !== null, so one null covers all templates.
  // The token image must have loaded — if it failed, the chain
  // image still supplies the single header mark.
  const chainImage =
    tokenLogo !== null &&
    details.tokenLogoSrc !== undefined &&
    details.tokenLogoSrc === details.chainLogoSrc
      ? null
      : chainLogo;

  // Measure first: the canvas height depends on the wrapped subtitle
  // and address. The layout is the single source of row positions —
  // the draw step replays it, never re-derives it.
  const s = width / QR_CARD_DESIGN_WIDTH;
  const geometry = layoutQrCard(
    template,
    details,
    measureCtx,
    s,
    (tokenLogo ?? chainLogo) !== null,
  );

  canvas.width = width;
  canvas.height = Math.round(geometry.height);
  const ctx = requireCardContext(canvas.getContext('2d'));
  if (ctx === null) {
    throw new Error('The QR card cannot be drawn on this device.');
  }
  drawQrCard(ctx, deps, template, details, geometry, { qr: qrImage, token: tokenLogo, chain: chainImage }, width, s);

  return canvasToPngBlob(canvas);
}

/** Renders the QR card to a PNG File ready for navigator.share. */
export async function qrCardToPngFile(
  svgMarkup: string,
  details: QrCardPngDetails,
  fileName: string,
  deps: QrRenderDeps = browserQrRenderDeps,
): Promise<File> {
  const blob = await qrCardToPngBlob(svgMarkup, details, deps);
  return new File([blob], fileName, { type: 'image/png' });
}
