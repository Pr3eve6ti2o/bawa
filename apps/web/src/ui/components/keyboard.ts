// Iter71: typing itself decides whether Bawa can be operated.
// No handler read isComposing, so an Enter that only confirms
// an IME candidate (CJK input) also picked a chain, ran a
// search, submitted an address or saved a rename, and an
// Escape that only cancels a composition also closed the
// dialog or sheet around the field. One shared check for
// native and React keyboard events; keyCode 229 is the legacy
// composition signal some browsers still send.

interface ComposingLike {
  isComposing?: boolean;
  keyCode?: number;
  nativeEvent?: { isComposing?: boolean; keyCode?: number };
}

export function isComposingKey(event: ComposingLike): boolean {
  if (event.isComposing === true || event.keyCode === 229) return true;
  const native = event.nativeEvent;
  return native?.isComposing === true || native?.keyCode === 229;
}

interface ModifierLike {
  getModifierState?: (key: 'CapsLock') => boolean;
  nativeEvent?: { getModifierState?: (key: 'CapsLock') => boolean };
}

/** Caps Lock state for a key event, or null when unreadable. */
export function capsLockState(event: ModifierLike): boolean | null {
  try {
    if (typeof event.getModifierState === 'function') {
      return event.getModifierState('CapsLock');
    }
    if (typeof event.nativeEvent?.getModifierState === 'function') {
      return event.nativeEvent.getModifierState('CapsLock');
    }
  } catch {
    return null;
  }
  return null;
}
