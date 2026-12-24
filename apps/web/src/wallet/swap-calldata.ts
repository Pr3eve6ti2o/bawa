// Swap calldata guard — Lane B, 2026-12-24.
//
// Router pinning (P2/P2.5) proves WHERE a swap transaction calls,
// not WHAT it asks that contract to do. Before this guard the
// calldata was provider-trusted whole: an empty `0x` payload (a
// plain native transfer to the router), a bare 4-byte selector, or
// an ERC-20 approve/transfer selector aimed at the router all
// passed the quote parsers and the execution normaliser.
//
// This guard decodes the parts of ABI calldata that are common to
// every legitimate LI.FI facet and Velora Augustus method without
// pretending to decode facet internals:
//   - a 4-byte selector plus at least one 32-byte argument word;
//   - never an ERC-20 approve/transfer/transferFrom/
//     increaseAllowance/permit selector (a swap router call is
//     none of those; approvals are built separately, exact-amount,
//     in swap-execution.ts);
//   - the reviewed source amount or the reviewed minimum-out
//     appears as an argument word (LI.FI BridgeData/SwapData and
//     Augustus methods all carry at least one of them), so a
//     payload built for a different amount is refused;
//   - when the recipient is an EVM address, it appears as an
//     argument word (BridgeData.receiver / Augustus receiver), so
//     a payload paying a stranger is refused. Cross-chain routes
//     to a non-EVM recipient cannot carry it as an EVM word and
//     skip only this one check.
// Facet-specific semantics (which pool, which bridge, fee splits)
// remain provider-trusted and disclosed; this guard bounds the
// payload to the reviewed amount and recipient.

/** ERC-20 / permit selectors a swap-router call must never carry. */
const FORBIDDEN_SELECTORS: ReadonlySet<string> = new Set([
  '095ea7b3', // approve(address,uint256)
  'a9059cbb', // transfer(address,uint256)
  '23b872dd', // transferFrom(address,address,uint256)
  '39509351', // increaseAllowance(address,uint256)
  'd505accf', // permit(address,address,uint256,uint256,uint8,bytes32,bytes32)
  '261a9f42', // permit(address,address,uint256,uint256,bytes) (DAI-style variants share the name; selector differs per token, this is the common one)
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
 * True when `data` is shaped like a real swap-router call and,
 * where expectations are given, is bound to the reviewed amount
 * and recipient. Fail-closed: anything unparseable is false.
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
  if (FORBIDDEN_SELECTORS.has(body.slice(0, 8))) return false;
  const words = swapCalldataWords(data);
  const amountWords = [
    expected.fromAmountBaseUnits,
    expected.toAmountMinBaseUnits,
    expected.toAmountBaseUnits,
  ]
    .map((amount) => (amount === undefined ? null : amountWord(amount)))
    .filter((word): word is string => word !== null);
  if (
    amountWords.length > 0 &&
    !amountWords.some((word) => words.includes(word))
  ) {
    return false;
  }
  const recipient = expected.recipient;
  if (
    recipient !== undefined &&
    /^0x[0-9a-fA-F]{40}$/.test(recipient) &&
    !words.includes(recipient.slice(2).toLowerCase().padStart(64, '0'))
  ) {
    return false;
  }
  return true;
}
