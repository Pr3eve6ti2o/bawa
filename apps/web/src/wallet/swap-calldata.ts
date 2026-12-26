// Swap calldata guard — Lane B, 2026-12-24.
//
// Router pinning (P2/P2.5) proves WHERE a swap transaction calls,
// not WHAT it asks that contract to do. Before this guard the
// calldata was provider-trusted whole: an empty `0x` payload (a
// plain native transfer to the router), a bare 4-byte selector, or
// an ERC-20 approve/transfer selector aimed at the router all
// passed the quote parsers and the execution normaliser.
//
// This guard checks the parts of ABI calldata that are common to
// every legitimate LI.FI facet and Velora Augustus method without
// pretending to decode facet internals:
//   - a 4-byte selector plus at least one 32-byte argument word;
//   - never an ERC-20 approve/transfer/transferFrom/
//     increaseAllowance/permit selector — at the top level OR
//     nested anywhere in the payload (H2 fix, 2026-12-24
//     reverify: LI.FI SwapData carries a nested callTo/callData,
//     and a nested approve/transfer is how a decoy payload would
//     drain; a legitimate nested DEX call is none of those, and
//     approvals are built separately, exact-amount, in
//     swap-execution.ts). The scan is a raw substring search, so
//     a coincidental 4-byte sequence inside an address/amount
//     word also refuses — fail-closed, probability negligible;
//   - the reviewed source amount or the reviewed minimum-out
//     appears as an argument word in the head region (first
//     HEAD_WORDS words; BridgeData/Augustus parameters live
//     there, dynamic tails do not count), so a payload built for
//     a different amount — or carrying the amount only as a
//     trailing decoy — is refused;
//   - when the recipient is an EVM address, it likewise appears
//     as a head argument word, in a different word than the
//     amount. Cross-chain routes to a non-EVM recipient cannot
//     carry it as an EVM word and skip only this one check.
// Honest limit (H2): this is a presence check, not a decode. It
// does not prove the amount/recipient words are the fields the
// facet will act on, and nested callTo targets with non-ERC-20
// selectors remain provider-trusted. Facet semantics (which
// pool, which bridge, fee splits) stay provider-trusted and
// disclosed; the guard refuses payloads that cannot be the
// reviewed swap, it does not certify the ones it passes.

/** ERC-20 / permit selectors a swap-router call must never carry. */
const FORBIDDEN_SELECTORS: ReadonlySet<string> = new Set([
  '095ea7b3', // approve(address,uint256)
  'a9059cbb', // transfer(address,uint256)
  '23b872dd', // transferFrom(address,address,uint256)
  '39509351', // increaseAllowance(address,uint256)
  'd505accf', // permit(address,address,uint256,uint256,uint8,bytes32,bytes32)
  '261a9f42', // permit(address,address,uint256,uint256,bytes) (DAI-style variants share the name; selector differs per token, this is the common one)
  // A031 (2026-12-26): approval-for-all and NFT transfer
  // selectors are the same drain shape as ERC-20 transferFrom
  // for collectibles, and Permit2 approve grants a standing
  // allowance through a different contract — none of them is
  // a swap facet call, at any nesting level.
  'a22cb465', // setApprovalForAll(address,bool)
  '42842e0e', // safeTransferFrom(address,address,uint256)
  'b88d4fde', // safeTransferFrom(address,address,uint256,bytes)
  '87517c45', // Permit2 approve(address,address,uint160,uint48)
  // A031 wave 2: burn and batch/multicall shapes are the
  // same drain class — a swap facet never burns the source
  // token, batch-transfers collectibles, or multicalls into
  // nested calls this guard cannot see.
  '42966c68', // burn(uint256)
  '79cc6790', // burnFrom(address,uint256)
  '2eb2a2d6', // safeBatchTransferFrom(address,address,uint256[],uint256[],bytes)
  'ac9650d8', // multicall(bytes[])
  '5ae401dc', // multicall(uint256,bytes[])
]);

export interface SwapCalldataExpectation {
  /** Reviewed source amount, base units (decimal string). */
  fromAmountBaseUnits?: string;
  /** Reviewed minimum received, base units (decimal string). */
  toAmountMinBaseUnits?: string;
  /** Quoted amount received, base units — some bridge facets carry this instead of the minimum. */
  toAmountBaseUnits?: string;
  /** Reviewed recipient; checked only when it is an EVM address. */
  recipient?: string;
}

function isHexData(value: unknown): value is string {
  return (
    typeof value === 'string' &&
    value.length <= 200_002 &&
    /^0x([0-9a-fA-F]{2})*$/.test(value)
  );
}

/** 32-byte argument words of ABI calldata, lowercase hex, selector excluded. */
export function swapCalldataWords(data: string): string[] {
  if (!isHexData(data)) return [];
  const body = data.slice(2).toLowerCase();
  const words: string[] = [];
  for (let offset = 8; offset + 64 <= body.length; offset += 64) {
    words.push(body.slice(offset, offset + 64));
  }
  return words;
}

function amountWord(amountBaseUnits: string): string | null {
  if (!/^\d+$/.test(amountBaseUnits) || amountBaseUnits.length > 78) {
    return null;
  }
  try {
    const value = BigInt(amountBaseUnits);
    if (value <= 0n || value >= 2n ** 256n) return null;
    return value.toString(16).padStart(64, '0');
  } catch {
    return null;
  }
}

/**
 * Argument words searched for the reviewed amount/recipient.
 * LI.FI BridgeData (receiver, minAmount) and Augustus method
 * parameters sit in the first ~16 words; 64 leaves generous room
 * for SwapData arrays while excluding dynamic tails, where a
 * decoy word would hide.
 */
export const SWAP_CALLDATA_HEAD_WORDS = 64;

/**
 * True when `data` is shaped like a real swap-router call, carries
 * no forbidden ERC-20 selector at any nesting level, and — where
 * expectations are given — carries the reviewed amount and
 * recipient as distinct head argument words. Presence check, not
 * a decode (see module note). Fail-closed: anything unparseable
 * is false.
 */
export function isBoundSwapCalldata(
  data: unknown,
  expected: SwapCalldataExpectation = {},
): boolean {
  if (!isHexData(data)) return false;
  const body = data.slice(2).toLowerCase();
  // Selector + at least one full argument word. Empty and
  // selector-only payloads are transfers/no-ops, never swaps.
  if (body.length < 8 + 64) return false;
  // Forbidden selector at the top level or nested in a
  // callData tail (any byte offset: nested calldata inside a
  // bytes argument is not word-aligned to the outer payload).
  for (const selector of FORBIDDEN_SELECTORS) {
    if (body.includes(selector)) return false;
  }
  const head = swapCalldataWords(data).slice(0, SWAP_CALLDATA_HEAD_WORDS);
  // A031 (2026-12-26): when the review names both the source
  // amount and a minimum/quoted received amount, BOTH must
  // appear, in distinct head words. Either-one presence let a
  // payload carrying only a decoy minimum (built for a
  // different source amount) or only the source amount (with
  // no minimum the facet enforces) pass. Captured LI.FI and
  // Velora payloads carry both words (see the captured-payload
  // tests), so requiring both refuses only payloads that
  // cannot be the reviewed swap.
  const fromWord =
    expected.fromAmountBaseUnits === undefined
      ? null
      : amountWord(expected.fromAmountBaseUnits);
  if (expected.fromAmountBaseUnits !== undefined && fromWord === null) {
    return false;
  }
  const receivedWords = [
    expected.toAmountMinBaseUnits,
    expected.toAmountBaseUnits,
  ]
    .map((amount) => (amount === undefined ? null : amountWord(amount)))
    .filter((word): word is string => word !== null);
  if (
    (expected.toAmountMinBaseUnits !== undefined ||
      expected.toAmountBaseUnits !== undefined) &&
    receivedWords.length === 0
  ) {
    return false;
  }
  const usedIndexes = new Set<number>();
  if (fromWord !== null) {
    const index = head.findIndex((word) => word === fromWord);
    if (index === -1) return false;
    usedIndexes.add(index);
  }
  if (receivedWords.length > 0) {
    const index = head.findIndex(
      (word, i) => receivedWords.includes(word) && !usedIndexes.has(i),
    );
    if (index === -1) return false;
    usedIndexes.add(index);
  }
  const recipient = expected.recipient;
  if (
    recipient !== undefined &&
    /^0x[0-9a-fA-F]{40}$/.test(recipient)
  ) {
    const recipientWord = recipient
      .slice(2)
      .toLowerCase()
      .padStart(64, '0');
    // A different word than the amount: one word cannot be both
    // the reviewed amount and the reviewed recipient.
    const recipientIndex = head.findIndex(
      (word, index) => word === recipientWord && !usedIndexes.has(index),
    );
    if (recipientIndex === -1) return false;
  } else if (recipient !== undefined) {
    // A031 (2026-12-26): a Solana-shaped recipient (base58,
    // 32 decoded bytes) is carried by bridge calldata as the
    // raw public key — require those bytes in the payload
    // instead of skipping the recipient check entirely.
    // Other non-EVM forms (BTC/TON) have no single raw-byte
    // encoding in EVM calldata and still skip only this check.
    const recipientBytes = decodeBase58(recipient);
    if (recipientBytes !== null && recipientBytes.length === 32) {
      const recipientHex = [...recipientBytes]
        .map((byte) => byte.toString(16).padStart(2, '0'))
        .join('');
      if (!body.includes(recipientHex)) return false;
    }
  }
  return true;
}

const BASE58_ALPHABET =
  '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';

/** Base58 decode, or null on a non-alphabet character. */
function decodeBase58(text: string): Uint8Array | null {
  if (text.length === 0 || text.length > 64) return null;
  const bytes: number[] = [0];
  for (const char of text) {
    const digit = BASE58_ALPHABET.indexOf(char);
    if (digit === -1) return null;
    let carry = digit;
    for (let i = 0; i < bytes.length; i += 1) {
      carry += 58 * (bytes[i] as number);
      bytes[i] = carry & 0xff;
      carry >>= 8;
    }
    while (carry > 0) {
      bytes.push(carry & 0xff);
      carry >>= 8;
    }
  }
  let leadingZeros = 0;
  while (leadingZeros < text.length && text[leadingZeros] === '1') {
    leadingZeros += 1;
  }
  const body =
    bytes.length === 1 && bytes[0] === 0 ? [] : bytes.reverse();
  return new Uint8Array([...new Array(leadingZeros).fill(0), ...body]);
}
