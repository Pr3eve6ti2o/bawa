// retry.ts — bounded retry with backoff for wallet operations.
//
// withRetry re-runs a fallible operation up to its attempt budget;
// classifyRetryableError decides whether an error is worth retrying
// (transient network / rate-limit failures yes, validation and
// signing failures no). RetryEvent reports each attempt, success and
// give-up to the caller; no retry runs forever or swallows the final
// error.

import { BawaError, WalletErrorCodes } from './errors';

export interface RetryEvent {
  kind: 'retry_attempt' | 'retry_success' | 'retry_give_up';
  operation: string;
  attempt: number;
  errorCode: number | null;
  delayMs: number;
}

interface RetryOptions {
  operation: string;
  maxAttempts?: number;
  totalBudgetMs?: number;
  baseDelayMs?: number;
  maxDelayMs?: number;
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
  random?: () => number;
  signal?: AbortSignal;
  onEvent?: (event: RetryEvent) => void;
}

export function classifyRetryableError(error: unknown): boolean {
  if (error instanceof BawaError) {
    switch (error.code) {
      case WalletErrorCodes.PROVIDER_NETWORK:
      case WalletErrorCodes.PROVIDER_TIMEOUT:
      case WalletErrorCodes.PROVIDER_RATE_LIMITED:
      case WalletErrorCodes.PROVIDER_UNAVAILABLE:
        return true;
      default:
        return false;
    }
  }

  if (!(error instanceof Error)) {
    return false;
  }

  return (
    /^HTTP (?:429|502|503|504)$/.test(error.message) ||
    error.message.startsWith('Network error: ')
  );
}

function emitRetryEvent(options: RetryOptions, event: RetryEvent): void {
  try {
    options.onEvent?.(event);
  } catch {
    // Event listeners must not alter retry outcomes.
  }
}

function throwIfAborted(signal?: AbortSignal): void {
  if (signal?.aborted) {
    throw signal.reason;
  }
}

function waitForRetry(
  delayMs: number,
  sleep: RetryOptions['sleep'],
  signal?: AbortSignal,
): Promise<void> {
  return new Promise<void>((resolve, reject) => {
    let timer: ReturnType<typeof setTimeout> | undefined;

    const cleanup = (): void => {
      signal?.removeEventListener('abort', onAbort);
      if (timer !== undefined) {
        clearTimeout(timer);
      }
    };

    const onAbort = (): void => {
      cleanup();
      reject(signal?.reason);
    };

    const onDone = (): void => {
      cleanup();
      resolve();
    };

    const onError = (error: unknown): void => {
      cleanup();
      reject(error);
    };

    signal?.addEventListener('abort', onAbort, { once: true });

    if (signal?.aborted) {
      onAbort();
      return;
    }

    try {
      if (sleep) {
        Promise.resolve(sleep(delayMs)).then(onDone, onError);
      } else {
        timer = setTimeout(onDone, delayMs);
      }
    } catch (error) {
      onError(error);
    }
  });
}

/** Retry read-only operations; never use for signing or broadcasting. */
export async function withRetry<T>(
  fn: () => Promise<T>,
  options: RetryOptions,
): Promise<T> {
  const signal = options.signal;
  throwIfAborted(signal);

  const maxAttempts = options.maxAttempts ?? 3;
  const totalBudgetMs = options.totalBudgetMs ?? 30000;
  const baseDelayMs = options.baseDelayMs ?? 200;
  const maxDelayMs = options.maxDelayMs ?? 5000;
  const now = options.now ?? Date.now;
  const random = options.random ?? Math.random;
  const startedAt = now();

  for (let attempt = 1; ; attempt += 1) {
    throwIfAborted(signal);

    let result: T;

    try {
      result = await fn();
    } catch (error) {
      throwIfAborted(signal);

      const errorCode = error instanceof BawaError ? error.code : null;
      const giveUp = (): never => {
        emitRetryEvent(options, {
          kind: 'retry_give_up',
          operation: options.operation,
          attempt,
          errorCode,
          delayMs: 0,
        });
        throw error;
      };

      if (!classifyRetryableError(error) || attempt >= maxAttempts) {
        giveUp();
      }

      const elapsedMs = now() - startedAt;
      if (elapsedMs > totalBudgetMs) {
        giveUp();
      }

      const context =
        error instanceof BawaError &&
        error.code === WalletErrorCodes.PROVIDER_RATE_LIMITED
          ? error.context
          : undefined;
      const retryAfterMs =
        typeof context === 'object' && context !== null
          ? (context as { retryAfterMs?: unknown }).retryAfterMs
          : undefined;
      const delayMs =
        typeof retryAfterMs === 'number'
          ? Math.min(maxDelayMs, retryAfterMs)
          : Math.min(maxDelayMs, random() * baseDelayMs * 2 ** (attempt - 1));

      if (elapsedMs + delayMs > totalBudgetMs) {
        giveUp();
      }

      emitRetryEvent(options, {
        kind: 'retry_attempt',
        operation: options.operation,
        attempt,
        errorCode,
        delayMs,
      });

      await waitForRetry(delayMs, options.sleep, signal);
      throwIfAborted(signal);

      // A timer or injected sleep may take longer than its requested delay.
      if (now() - startedAt > totalBudgetMs) {
        giveUp();
      }

      continue;
    }

    emitRetryEvent(options, {
      kind: 'retry_success',
      operation: options.operation,
      attempt,
      errorCode: null,
      delayMs: 0,
    });

    return result;
  }
}

