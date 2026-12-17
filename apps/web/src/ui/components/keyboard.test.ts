import { describe, expect, it } from 'vitest';
import { capsLockState, isComposingKey } from './keyboard';

describe('keyboard helpers (iter71)', () => {
  it('detects IME composition on native and React events', () => {
    expect(isComposingKey({ isComposing: true })).toBe(true);
    expect(isComposingKey({ keyCode: 229 })).toBe(true);
    expect(
      isComposingKey({ nativeEvent: { isComposing: true } }),
    ).toBe(true);
    expect(isComposingKey({ nativeEvent: { keyCode: 229 } })).toBe(true);
    expect(isComposingKey({ isComposing: false, keyCode: 13 })).toBe(false);
    expect(isComposingKey({})).toBe(false);
  });

  it('reads Caps Lock, or null when the browser cannot say', () => {
    expect(
      capsLockState({ getModifierState: (key) => key === 'CapsLock' }),
    ).toBe(true);
    expect(capsLockState({ getModifierState: () => false })).toBe(false);
    expect(
      capsLockState({
        nativeEvent: { getModifierState: () => true },
      }),
    ).toBe(true);
    expect(capsLockState({})).toBeNull();
    expect(
      capsLockState({
        getModifierState: () => {
          throw new Error('blocked');
        },
      }),
    ).toBeNull();
  });
});
