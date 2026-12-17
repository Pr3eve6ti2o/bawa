/**
 * Account display names — pure helpers, no vault access.
 *
 * Moved out of wallet/vault.ts (held-items fix Lane 1, 2026-11-29):
 * the app shell (app/app.tsx) needs displayAccountName for the header,
 * and vault.ts is the vault-access boundary — app/ importing it widened
 * vault access (crypto-architecture test 7). These two functions are
 * pure (no storage, no secrets), so they live here; vault.ts imports
 * accountName back for renameAccountName.
 */
import { cleanDisplayText } from './guards';


/** "Account 1" for index 0, "Account 2" for index 1, and so on. */
export function accountName(account: number): string {
  if (!Number.isSafeInteger(account) || account < 0) {
    throw new RangeError('account must be a non-negative safe integer');
  }
  return `Account ${account + 1}`;
}

/**
 * The name an account shows in the UI: its custom name when one is
 * set, otherwise its default ("Account 1", "Account 2", …). Pure.
 */
export function displayAccountName(
  account: number,
  names: Readonly<Record<number, string>>,
): string {
  const custom = names[account];
  const cleaned = custom === undefined ? '' : cleanDisplayText(custom, 40);
  return cleaned !== '' ? cleaned : accountName(account);
}
