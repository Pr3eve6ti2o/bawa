/**
 * RPC provider quorum (audit B40, 2026-12-26).
 *
 * One provider can lie: a compromised or misconfigured endpoint can
 * report a balance that is not on chain, and chain-id verification
 * (runOnHealthyClient in adapters/evm.ts, rpc-probe.ts) only proves
 * the endpoint claims the right chain, not that its state answers
 * are honest. For a decision-relevant read — a native balance above
 * the threshold below — the wallet therefore asks up to three
 * independent endpoints and trusts only a value at least two of
 * them agree on (2-of-3). Below the threshold one chain-verified
 * endpoint answers as before, so empty and dust wallets pay no
 * extra requests.
 *
 * Outcomes are explicit, never a silent pick:
 * - `agreed`: two or more endpoints returned the same value.
 * - `single`: only one endpoint answered (or the value was below
 *   the threshold, so no second endpoint was asked). The caller
 *   keeps the source label, so a single-source value is never
 *   presented as quorum-checked.
 * - `disagreement`: two or more endpoints answered and no pair
 *   agrees. The caller must fail closed (show the read as
 *   unavailable) rather than display one provider's number.
 *
 * Known limits, stated plainly: endpoints at different block
 * heights can disagree honestly for a few seconds after a
 * transaction lands, which surfaces as a temporary unavailable
 * read, not a wrong number. Quorum multiplies requests to public
 * endpoints, so it is bounded to three endpoints and to reads
 * above the threshold; the privacy side of that trade is recorded
 * in docs/RPC-TRUST.md.
 */

/**
 * Native-balance threshold for quorum, in wei (0.01 of the native
 * coin). A heuristic, not a price: the adapter has no fiat price,
 * so the bound is in native units and is worth more on some chains
 * than others. It exists to keep empty/dust wallets on the
 * single-endpoint path; raise or lower it in one place here.
 */
export const QUORUM_BALANCE_THRESHOLD_WEI = 10_000_000_000_000_000n;

export type QuorumOutcome<T> =
  | { status: 'agreed'; value: T; agreeing: number; answered: number }
  | { status: 'single'; value: T; answered: number }
  | { status: 'disagreement'; answered: number };

/**
 * Decide a quorum from the values that answered. Pure: the caller
 * owns fetching, chain-id verification and error handling.
 */
export function decideQuorum<T>(
  values: readonly T[],
  equals: (a: T, b: T) => boolean = (a, b) => a === b,
): QuorumOutcome<T> {
  const first = values[0];
  if (first === undefined) {
    throw new Error('decideQuorum requires at least one value');
  }
  if (values.length === 1) {
    return { status: 'single', value: first, answered: 1 };
  }
  for (const candidate of values) {
    const agreeing = values.filter((value) =>
      equals(value, candidate),
    ).length;
    if (agreeing >= 2) {
      return {
        status: 'agreed',
        value: candidate,
        agreeing,
        answered: values.length,
      };
    }
  }
  return { status: 'disagreement', answered: values.length };
}

/**
 * Read with quorum. Readers are independent endpoints, tried in
 * order until one answers (failover); if that first value is above
 * the caller's threshold, up to two more readers are asked in
 * parallel and the answers are decided by decideQuorum. A reader
 * that throws (transport error, wrong chain id, lying-provider
 * chain mismatch) simply does not count as an answer. Throws the
 * last reader error when no endpoint answers at all.
 */
export async function quorumRead<T>(
  readers: readonly (() => Promise<T>)[],
  opts: {
    aboveThreshold: (value: T) => boolean;
    equals?: (a: T, b: T) => boolean;
    maxProviders?: number;
    extraTimeoutMs?: number;
  },
): Promise<QuorumOutcome<T>> {
  const maxProviders = opts.maxProviders ?? 3;
  let lastError: unknown = new Error('No RPC endpoints configured.');
  let firstIndex = -1;
  let firstValue: T | undefined;
  for (let index = 0; index < readers.length; index += 1) {
    const reader = readers[index];
    if (reader === undefined) continue;
    try {
      firstValue = await reader();
      firstIndex = index;
      break;
    } catch (error: unknown) {
      lastError = error;
    }
  }
  if (firstValue === undefined || firstIndex < 0) {
    throw lastError;
  }
  if (!opts.aboveThreshold(firstValue) || maxProviders < 2) {
    return { status: 'single', value: firstValue, answered: 1 };
  }
  const rest = readers
    .slice(firstIndex + 1)
    .slice(0, maxProviders - 1);
  if (rest.length === 0) {
    return { status: 'single', value: firstValue, answered: 1 };
  }
  // Extra readers are bounded: a hanging endpoint must not hold a
  // funded balance read hostage for the full transport timeout.
  // A reader that beats the bound counts as no answer; agreement
  // between any two answers resolves at once without waiting for
  // the slowest endpoint.
  const extraTimeoutMs = opts.extraTimeoutMs ?? 1_500;
  const values: T[] = [firstValue];
  await new Promise<void>((resolve) => {
    let pending = rest.length;
    const finishOne = (): void => {
      pending -= 1;
      if (pending <= 0 || decideQuorum(values, opts.equals).status === 'agreed') {
        resolve();
      }
    };
    for (const reader of rest) {
      let timer: ReturnType<typeof setTimeout> | undefined;
      const bounded = Promise.race([
        reader(),
        new Promise<never>((_resolve, reject) => {
          timer = setTimeout(
            () => reject(new Error('quorum reader timed out')),
            extraTimeoutMs,
          );
        }),
      ]);
      bounded
        .then((value) => {
          values.push(value);
        })
        .catch(() => undefined)
        .finally(() => {
          if (timer !== undefined) clearTimeout(timer);
          finishOne();
        });
    }
  });
  return decideQuorum(values, opts.equals);
}
