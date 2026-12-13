// Global test setup (blockers+reverify Batch 2, 2026-12-13).
// The rate-limit discipline modules keep per-host cooldowns in
// module state — correct in the app, but one test's simulated
// 429 must not block the next test's fetch to the same host.
// Reset every cooldown/coalescing registry before each case.
import { beforeEach } from 'vitest';
import { resetPriceFetchDisciplineForTests } from './wallet/price-helpers';
import { resetCrosscheckThrottleForTests } from './wallet/price-fallbacks';
import { resetHostCooldownsForTests } from './wallet/adapters/types';
import { resetBalanceFailureCooldownsForTests } from './wallet/adapters/evm';

beforeEach(() => {
  resetPriceFetchDisciplineForTests();
  resetCrosscheckThrottleForTests();
  resetHostCooldownsForTests();
  resetBalanceFailureCooldownsForTests();
});
