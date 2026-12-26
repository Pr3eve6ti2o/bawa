/**
 * RPC quorum tests (audit B40): the lying-provider cases. A single
 * endpoint reporting a false balance must not win against two
 * honest endpoints, and total disagreement must fail closed
 * instead of picking a number.
 */
import { describe, expect, it, vi } from 'vitest';
import {
  QUORUM_BALANCE_THRESHOLD_WEI,
  decideQuorum,
  quorumRead,
} from './rpc-quorum';

const aboveThreshold = (value: bigint): boolean =>
  value >= QUORUM_BALANCE_THRESHOLD_WEI;

describe('decideQuorum', () => {
  it('agrees when two of three match', () => {
    expect(decideQuorum([5n, 9n, 5n])).toEqual({
      status: 'agreed',
      value: 5n,
      agreeing: 2,
      answered: 3,
    });
  });

  it('reports disagreement when no pair matches', () => {
    expect(decideQuorum([1n, 2n, 3n])).toEqual({
      status: 'disagreement',
      answered: 3,
    });
  });

  it('reports single for one answer', () => {
    expect(decideQuorum([7n])).toEqual({
      status: 'single',
      value: 7n,
      answered: 1,
    });
  });
});

describe('quorumRead', () => {
  it('does not ask a second endpoint below the threshold', async () => {
    const second = vi.fn(async () => 0n);
    const outcome = await quorumRead([async () => 0n, second], {
      aboveThreshold,
    });
    expect(outcome).toEqual({ status: 'single', value: 0n, answered: 1 });
    expect(second).not.toHaveBeenCalled();
  });

  it('outvotes a lying first provider above the threshold', async () => {
    const honest = 2n * QUORUM_BALANCE_THRESHOLD_WEI;
    const lying = 999n * QUORUM_BALANCE_THRESHOLD_WEI;
    const outcome = await quorumRead(
      [async () => lying, async () => honest, async () => honest],
      { aboveThreshold },
    );
    expect(outcome).toEqual({
      status: 'agreed',
      value: honest,
      agreeing: 2,
      answered: 3,
    });
  });

  it('fails closed on total disagreement above the threshold', async () => {
    const outcome = await quorumRead(
      [
        async () => QUORUM_BALANCE_THRESHOLD_WEI,
        async () => 2n * QUORUM_BALANCE_THRESHOLD_WEI,
        async () => 3n * QUORUM_BALANCE_THRESHOLD_WEI,
      ],
      { aboveThreshold },
    );
    expect(outcome.status).toBe('disagreement');
  });

  it('excludes a provider that fails chain verification', async () => {
    const honest = 2n * QUORUM_BALANCE_THRESHOLD_WEI;
    const outcome = await quorumRead(
      [
        async () => honest,
        async () => {
          throw new Error('Network identity mismatch');
        },
        async () => honest,
      ],
      { aboveThreshold },
    );
    expect(outcome).toEqual({
      status: 'agreed',
      value: honest,
      agreeing: 2,
      answered: 2,
    });
  });

  it('fails over to the next endpoint for the first answer', async () => {
    const outcome = await quorumRead(
      [
        async () => {
          throw new Error('transport down');
        },
        async () => 0n,
      ],
      { aboveThreshold },
    );
    expect(outcome).toEqual({ status: 'single', value: 0n, answered: 1 });
  });

  it('throws when no endpoint answers', async () => {
    await expect(
      quorumRead(
        [
          async () => {
            throw new Error('down');
          },
        ],
        { aboveThreshold },
      ),
    ).rejects.toThrow('down');
  });

  it('never asks more than three providers', async () => {
    const readers = Array.from({ length: 6 }, () =>
      vi.fn(async () => QUORUM_BALANCE_THRESHOLD_WEI),
    );
    const outcome = await quorumRead(readers, { aboveThreshold });
    expect(outcome.status).toBe('agreed');
    const calls = readers.reduce(
      (total, reader) => total + reader.mock.calls.length,
      0,
    );
    expect(calls).toBe(3);
  });
});
