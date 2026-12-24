import { describe, expect, it } from 'vitest';
import { passwordStrength, passwordStrengthHint } from './password-strength';

describe('passwordStrength (row 1.17 hint, display only)', () => {
  it('empty is its own state, with no hint', () => {
    expect(passwordStrength('')).toBe('empty');
    expect(passwordStrengthHint('')).toBeNull();
  });

  it('the row 1.17 example 12345678 is weak', () => {
    expect(passwordStrength('12345678')).toBe('weak');
    expect(passwordStrengthHint('12345678')).toContain('Weak');
  });

  it('common, repeated and sequential passwords are weak at any length', () => {
    expect(passwordStrength('password1')).toBe('weak');
    expect(passwordStrength('aaaaaaaaaaaa')).toBe('weak');
    expect(passwordStrength('abcdefghijkl')).toBe('weak');
  });

  it('a 12+ mixed password is at least fair, 16+ is strong', () => {
    expect(passwordStrength('correcthorse99')).toBe('fair');
    expect(passwordStrength('correct-Horse9-battery')).toBe('strong');
    expect(passwordStrengthHint('correct-Horse9-battery')).toBe('Strong.');
  });
});
