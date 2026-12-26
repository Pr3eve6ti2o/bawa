// Vault password choice at create/import (partial-b, 2026-12-25).
//
// Policy is unchanged and owner-set: a vault password is OPTIONAL
// (owner order 2026-11-28); when one is set it must be at least 8
// characters and match its repeat. What changes is the default:
// leaving both fields empty is no longer a silent default. The
// empty choice must be acknowledged explicitly, because a
// no-password vault derives its envelope key from the empty
// password — anyone who can open this browser profile, or copy
// its storage, can open the wallet and spend from it. Existing
// vaults are untouched: this helper runs only while a NEW vault
// is being created or imported, so it cannot lock anyone out of
// a wallet that already exists, with or without a password.

import { passwordRejectionReason } from './password-strength';

export const MIN_VAULT_PASSWORD_LENGTH = 8;

/** The acknowledgement shown beside the empty-password choice. */
export const NO_PASSWORD_ACKNOWLEDGEMENT =
  'I understand: without a password, anyone with this device or ' +
  'a copy of its browser storage can open this wallet and spend ' +
  'from it.';

export type VaultPasswordChoice =
  | { state: 'password-set' }
  | { state: 'no-password-acknowledged' }
  | { state: 'no-password-unacknowledged'; error: string }
  | { state: 'too-short'; error: string }
  | { state: 'mismatch'; error: string }
  | { state: 'rejected'; error: string };

/**
 * Decide whether a create/import password pair may proceed.
 * Both empty + acknowledged = proceed without a password.
 * Both empty + not acknowledged = blocked with the reason.
 * A set password keeps the existing length/match rules exactly.
 */
export function vaultPasswordChoice(
  password: string,
  confirmPassword: string,
  noPasswordAcknowledged: boolean,
): VaultPasswordChoice {
  if (password.length === 0 && confirmPassword.length === 0) {
    return noPasswordAcknowledged
      ? { state: 'no-password-acknowledged' }
      : {
          state: 'no-password-unacknowledged',
          error:
            'Set a password, or tick the box to continue without one.',
        };
  }
  if (password.length > 0 && password.length < MIN_VAULT_PASSWORD_LENGTH) {
    return {
      state: 'too-short',
      error: `Password must be at least ${MIN_VAULT_PASSWORD_LENGTH} characters, or leave both fields empty.`,
    };
  }
  const rejection = passwordRejectionReason(password);
  if (rejection !== null) {
    return { state: 'rejected', error: rejection };
  }
  if (password !== confirmPassword) {
    return { state: 'mismatch', error: 'Passwords do not match.' };
  }
  return { state: 'password-set' };
}

/** True when the pair is the (acknowledgement-gated) empty choice. */
export function isNoPasswordChoice(
  password: string,
  confirmPassword: string,
): boolean {
  return password.length === 0 && confirmPassword.length === 0;
}
