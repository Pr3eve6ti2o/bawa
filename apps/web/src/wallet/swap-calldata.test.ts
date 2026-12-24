// Lane B: swap calldata guard — selector shape, forbidden ERC-20
// selectors, and amount/recipient word binding.
import { describe, expect, it } from 'vitest';
import { isBoundSwapCalldata, swapCalldataWords } from './swap-calldata';

const word = (value: bigint | string): string =>
  typeof value === 'bigint'
    ? value.toString(16).padStart(64, '0')
    : value.replace(/^0x/, '').toLowerCase().padStart(64, '0');

const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const FROM_AMOUNT = '100000000000000000';
const TO_MIN = '166163059';
// A facet-shaped payload: selector + receiver word + amount word.
const GOOD = `0x736eac0b${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}`;

describe('isBoundSwapCalldata', () => {
  it('accepts a selector plus argument words bound to amount and recipient', () => {
    expect(
      isBoundSwapCalldata(GOOD, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: TO_MIN,
        recipient: RECIPIENT,
      }),
    ).toBe(true);
    expect(swapCalldataWords(GOOD)).toHaveLength(2);
  });

  it('accepts the minimum-out word when the source amount is absent', () => {
    const data = `0x736eac0b${word(RECIPIENT)}${word(BigInt(TO_MIN))}`;
    expect(
      isBoundSwapCalldata(data, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: TO_MIN,
        recipient: RECIPIENT,
      }),
    ).toBe(true);
  });

  it('refuses empty and selector-only payloads', () => {
    expect(isBoundSwapCalldata('0x')).toBe(false);
    expect(isBoundSwapCalldata('0xdeadbeef')).toBe(false);
    expect(isBoundSwapCalldata('0xdeadbeef00')).toBe(false);
    expect(isBoundSwapCalldata('not-hex')).toBe(false);
    expect(isBoundSwapCalldata(undefined)).toBe(false);
  });

  it('refuses ERC-20 approve/transfer selectors aimed at the router', () => {
    for (const selector of ['095ea7b3', 'a9059cbb', '23b872dd', '39509351']) {
      const data = `0x${selector}${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}`;
      expect(
        isBoundSwapCalldata(data, {
          fromAmountBaseUnits: FROM_AMOUNT,
          recipient: RECIPIENT,
        }),
      ).toBe(false);
    }
  });

  it('refuses a payload built for a different amount', () => {
    expect(
      isBoundSwapCalldata(GOOD, {
        fromAmountBaseUnits: '200000000000000000',
        toAmountMinBaseUnits: '1',
        recipient: RECIPIENT,
      }),
    ).toBe(false);
  });

  it('refuses a payload paying a stranger', () => {
    expect(
      isBoundSwapCalldata(GOOD, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: '0x1111111111111111111111111111111111111111',
      }),
    ).toBe(false);
  });

  it('skips the recipient word check for a non-EVM recipient', () => {
    expect(
      isBoundSwapCalldata(GOOD, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: '11111111111111111111111111111111',
      }),
    ).toBe(true);
  });
});
