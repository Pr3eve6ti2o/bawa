import { describe, expect, it } from 'vitest';
import {
  MIN_VAULT_PASSWORD_LENGTH,
  NO_PASSWORD_ACKNOWLEDGEMENT,
  isNoPasswordChoice,
  vaultPasswordChoice,
} from './vault-password-choice';

describe('vaultPasswordChoice', () => {
  it('blocks the empty choice until it is acknowledged (no silent default)', () => {
    const blocked = vaultPasswordChoice('', '', false);
    expect(blocked.state).toBe('no-password-unacknowledged');
    if (blocked.state === 'no-password-unacknowledged') {
      expect(blocked.error).toContain('tick the box');
    }
    expect(vaultPasswordChoice('', '', true).state).toBe(
      'no-password-acknowledged',
    );
  });

  it('acknowledgement names the real risk: device or copied storage, spend', () => {
    expect(NO_PASSWORD_ACKNOWLEDGEMENT).toContain('anyone with this device');
    expect(NO_PASSWORD_ACKNOWLEDGEMENT).toContain('browser storage');
    expect(NO_PASSWORD_ACKNOWLEDGEMENT).toContain('spend');
  });

  it('a set password needs no acknowledgement and keeps the 8-character rule', () => {
    expect(MIN_VAULT_PASSWORD_LENGTH).toBe(8);
    expect(vaultPasswordChoice('1234567', '1234567', false).state).toBe(
      'too-short',
    );
    // A009: 12345678 is refused as a common password now.
    expect(vaultPasswordChoice('12345678', '12345678', false).state).toBe(
      'rejected',
    );
    // Acknowledging then typing a password is still just a password.
    expect(
      vaultPasswordChoice('correct horse', 'correct horse', true).state,
    ).toBe('password-set');
  });

  it('mismatch and one-sided empty are refused, never read as no-password', () => {
    expect(vaultPasswordChoice('correct horse', 'different horse', true).state)
      .toBe('mismatch');
    expect(vaultPasswordChoice('', 'correct horse', true).state).toBe(
      'mismatch',
    );
    expect(vaultPasswordChoice('correct horse', '', true).state).toBe(
      'mismatch',
    );
    expect(isNoPasswordChoice('', '')).toBe(true);
    expect(isNoPasswordChoice('', 'x')).toBe(false);
    expect(isNoPasswordChoice('x', '')).toBe(false);
  });
});
