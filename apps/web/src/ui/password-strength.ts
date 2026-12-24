// Password strength hint (claim-verify row 1.17, residuals triage
// 2026-12-24). Display only: this never blocks a password. The vault
// policy is fixed (password optional; at least 8 characters when set)
// and a hint must not quietly become a new policy. It exists because
// "12345678" passed the length check with no signal that it is weak,
// and the vault file can be attacked offline if the device storage is
// copied — length and unpredictability are what slow that down.

const COMMON = new Set([
  '12345678',
  '123456789',
  '1234567890',
  'password',
  'password1',
  'qwerty123',
  '11111111',
  '00000000',
  '87654321',
  'letmein1',
]);

export type PasswordStrength = 'empty' | 'weak' | 'fair' | 'strong';

export function passwordStrength(password: string): PasswordStrength {
  if (password.length === 0) return 'empty';
  const lower = password.toLowerCase();
  const classes =
    Number(/[a-z]/.test(password)) +
    Number(/[A-Z]/.test(password)) +
    Number(/[0-9]/.test(password)) +
    Number(/[^A-Za-z0-9]/.test(password));
  const repeated = /^(.)\1+$/.test(password);
  const sequential = '0123456789abcdefghijklmnopqrstuvwxyz'.includes(lower) ||
    '9876543210zyxwvutsrqponmlkjihgfedcba'.includes(lower);
  if (
    password.length < 12 ||
    COMMON.has(lower) ||
    repeated ||
    sequential ||
    classes < 2
  ) {
    return 'weak';
  }
  if (password.length < 16 && classes < 3) return 'fair';
  return 'strong';
}

/** One-line hint shown under a new-password field; null when empty. */
export function passwordStrengthHint(password: string): string | null {
  switch (passwordStrength(password)) {
    case 'empty':
      return null;
    case 'weak':
      return 'Weak — a longer password (12+ characters) is much harder to guess if this device is copied.';
    case 'fair':
      return 'Fair — longer is stronger; 16+ characters or a few random words is best.';
    case 'strong':
      return 'Strong.';
  }
}
