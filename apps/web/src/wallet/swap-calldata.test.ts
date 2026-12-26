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
      isBoundSwapCalldata(`${GOOD}${word(BigInt(TO_MIN))}`, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: TO_MIN,
        recipient: RECIPIENT,
      }),
    ).toBe(true);
    expect(swapCalldataWords(GOOD)).toHaveLength(2);
  });

  it('A031: refuses when only one of source/minimum words is present', () => {
    const minOnly = `0x736eac0b${word(RECIPIENT)}${word(BigInt(TO_MIN))}`;
    expect(
      isBoundSwapCalldata(minOnly, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: TO_MIN,
        recipient: RECIPIENT,
      }),
    ).toBe(false);
    const fromOnly = `0x736eac0b${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}`;
    expect(
      isBoundSwapCalldata(fromOnly, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: TO_MIN,
        recipient: RECIPIENT,
      }),
    ).toBe(false);
    const both = `0x736eac0b${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}${word(BigInt(TO_MIN))}`;
    expect(
      isBoundSwapCalldata(both, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: TO_MIN,
        recipient: RECIPIENT,
      }),
    ).toBe(true);
  });

  it('A031: refuses setApprovalForAll / safeTransferFrom / Permit2 selectors, nested too', () => {
    for (const selector of ['a22cb465', '42842e0e', 'b88d4fde', '87517c45']) {
      const data = `0x736eac0b${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}${selector}${word(RECIPIENT)}`;
      expect(
        isBoundSwapCalldata(data, {
          fromAmountBaseUnits: FROM_AMOUNT,
          recipient: RECIPIENT,
        }),
        selector,
      ).toBe(false);
    }
  });

  it('A031 wave 2: refuses burn / batch-transfer / multicall selectors, nested too', () => {
    for (const selector of [
      '42966c68',
      '79cc6790',
      '2eb2a2d6',
      'ac9650d8',
      '5ae401dc',
    ]) {
      const data = `0x736eac0b${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}${selector}${word(RECIPIENT)}`;
      expect(
        isBoundSwapCalldata(data, {
          fromAmountBaseUnits: FROM_AMOUNT,
          recipient: RECIPIENT,
        }),
        selector,
      ).toBe(false);
    }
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

  it('A031: a Solana-shaped recipient must appear as raw bytes', () => {
    // 32 x '1' is the all-zero public key; its 32 raw bytes
    // are one zero word.
    const withRecipient = `${GOOD}${word(0n)}`;
    expect(
      isBoundSwapCalldata(withRecipient, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: '11111111111111111111111111111111',
      }),
    ).toBe(true);
    expect(
      isBoundSwapCalldata(GOOD, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: '11111111111111111111111111111111',
      }),
    ).toBe(false);
  });

  it('H2: refuses a nested ERC-20 drain hiding behind decoy words', () => {
    // Reviewed recipient + amount present as decoys, then a nested
    // transferFrom(stranger) in a callData-style tail — word-aligned
    // and byte-shifted variants both refuse.
    const nested =
      '23b872dd' + word(RECIPIENT) + word('1111111111111111111111111111111111111111') + word(BigInt(FROM_AMOUNT));
    expect(
      isBoundSwapCalldata(GOOD + nested, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: RECIPIENT,
      }),
    ).toBe(false);
    expect(
      isBoundSwapCalldata(GOOD + 'ab' + nested, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: RECIPIENT,
      }),
    ).toBe(false);
    for (const selector of ['095ea7b3', 'a9059cbb', '39509351', 'd505accf']) {
      expect(
        isBoundSwapCalldata(GOOD + selector + word(RECIPIENT), {
          fromAmountBaseUnits: FROM_AMOUNT,
          recipient: RECIPIENT,
        }),
        selector,
      ).toBe(false);
    }
  });

  it('H2: amount/recipient only in the dynamic tail do not count', () => {
    const filler = word(0n).repeat(64);
    const tailDecoy = `0x736eac0b${filler}${word(RECIPIENT)}${word(BigInt(FROM_AMOUNT))}`;
    expect(
      isBoundSwapCalldata(tailDecoy, {
        fromAmountBaseUnits: FROM_AMOUNT,
        recipient: RECIPIENT,
      }),
    ).toBe(false);
  });

  it('H2: one word cannot satisfy both amount and recipient', () => {
    const recipientAsAmount = BigInt(RECIPIENT).toString();
    const data = `0x736eac0b${word(RECIPIENT)}`;
    expect(
      isBoundSwapCalldata(data, {
        fromAmountBaseUnits: recipientAsAmount,
        recipient: RECIPIENT,
      }),
    ).toBe(false);
  });
});

describe('captured provider payloads (2026-12-24, live APIs, test address)', () => {
  it('accepts a captured LI.FI ETH->USDC quote payload', () => {
    // li.quest/v1/quote, 0.1 ETH -> USDC, recipient = RECIPIENT;
    // toAmountMin 156318131 at capture. Selector 0x736eac0b.
    const data = '0x736eac0bc97bd093eff788f7968cdbba37f3fcc83df8b8742c8eabf2fe14aa21e627798800000000000000000000000000000000000000000000000000000000000000c000000000000000000000000000000000000000000000000000000000000000e0000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e00000000000000000000000000000000000000000000000000000000095139b300000000000000000000000000000000000000000000000000000000000001200000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000230780000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000002000000000000000000000000000000000000000000000000000000000000004000000000000000000000000000000000000000000000000000000000000001e0000000000000000000000000de2b920506ee931a6a2abdf566526220214fbbae000000000000000000000000de2b920506ee931a6a2abdf566526220214fbbae00000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000016345785d8a000000000000000000000000000000000000000000000000000000000000000000e0000000000000000000000000000000000000000000000000000000000000000100000000000000000000000000000000000000000000000000000000000000840e8ae67f00000000000000000000000000000000000000000000000000000000000000200000000000000000000000000000000000000000000000000000000000000001000000000000000000000000c06ebbefd94032b85424d51906e2a335efae264b0000000000000000000000000000000000000000000000000000e35fa931a00000000000000000000000000000000000000000000000000000000000000000000000000000000000a929c559e5e6537359680f39cb4e3708e1a14dd1000000000000000000000000a929c559e5e6537359680f39cb4e3708e1a14dd10000000000000000000000000000000000000000000000000000000000000000000000000000000000000000a0b86991c6218b36c1d19d4a2e9eb0ce3606eb4800000000000000000000000000000000000000000000000001626218b458600000000000000000000000000000000000000000000000000000000000000000e0000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000ad3f0bde25c8c0939e398d2c31b0757d009222de99c6e461d3de15000000000000000001626218b4586000000000000000000000000000095139b404939e398d2c31b0757d009222de99c6e461d3de151231deb6f5749ef6ce6943a275a1d3e7486f4eaeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeea0b86991c6218b36c1d19d4a2e9eb0ce3606eb480604fc1710f75f88ba00110204f7fc09042d16bd130103fd011400050205f7fc01ff00000000000000000000000000000000000000';
    expect(
      isBoundSwapCalldata(data, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountMinBaseUnits: '156318131',
        recipient: RECIPIENT,
      }),
    ).toBe(true);
  });

  it('accepts a captured Velora ETH->USDC build payload', () => {
    // api.velora.xyz prices + transactions/1, 0.1 ETH -> USDC,
    // receiver = RECIPIENT; destAmount 158177699 at capture.
    // Selector 0x876a02f6 (AugustusSwapper).
    const data = '0x876a02f6000000000000000000000000000000000000000000000000000000000000006045a6e007c874ffc6321d6fb90eac272dd6864bfa10000000000000000000000100000000000000000000000000000000000000000000000000000000000001e0000000000000000000000000eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee000000000000000000000000a0b86991c6218b36c1d19d4a2e9eb0ce3606eb48000000000000000000000000000000000000000000000000016345785d8a0000000000000000000000000000000000000000000000000000000000000961883a00000000000000000000000000000000000000000000000000000000096d99a30cd49d10e1c64627acb22a4e9f00e9bc00000000000000000000000001976d34000000000000000000000000742d35cc6634c0532925a3b844bc454e4438f44e00000000000000000000000000000000000000000000000000000000000001000000000000000000000000000000000000000000000000000000000000000060000000000000000000000000a0b86991c6218b36c1d19d4a2e9eb0ce3606eb48000000000000000000000000c02aaa39b223fe8d0a0e5c4f27ead9083c756cc200000000000000000000000000000000000000000000000000000000000001f40000000000000000000000000000000000000000000000000000000000000000';
    expect(
      isBoundSwapCalldata(data, {
        fromAmountBaseUnits: FROM_AMOUNT,
        toAmountBaseUnits: '158177699',
        recipient: RECIPIENT,
      }),
    ).toBe(true);
  });
});
