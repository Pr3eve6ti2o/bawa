import { useState } from 'react';
import { useWallet } from './wallet-context';

/**
 * Shared devnet-toggle state (Fix-all Lane H, item 12: jscpd pair
 * app.tsx NetworkModePill vs screens/devnet-setting.tsx DevnetSetting).
 * Both controls flip the same mode flag, the same in-flight flag
 * and the same
 * failure reporting — the header pill toggles, the Networks switch
 * sets a value, so the hook exposes one `toggle(enabled)` and each
 * caller passes its value.
 */
export function useDevnetToggle() {
  const { vaultState, devnetEnabled, setDevnetEnabled } = useWallet();
  const [isToggling, setIsToggling] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const hasVault = vaultState !== 'no-vault';
  // Blockers+reverify Batch 2 (2026-12-13): the toggle works with
  // no vault too. The mode is a persisted preference; with no
  // vault there is simply nothing to re-derive yet, and the
  // wallet created or imported next lands in the chosen mode.
  // Before this, tapping the Mainnet pill on a fresh install did
  // nothing at all while its label promised a switch.
  // Launch-loop-again iter10: flipping mainnet/devnet is a wallet
  // mutation, so a locked vault cannot do it. No vault still can:
  // the mode is then just a preference for the next wallet.
  const disabled = isToggling || vaultState === 'locked';

  async function toggle(enabled: boolean) {
    if (disabled) return;
    setActionError(null);
    setIsToggling(true);
    try {
      await setDevnetEnabled(enabled);
    } catch (error: unknown) {
      setActionError(error instanceof Error ? error.message : String(error));
    } finally {
      setIsToggling(false);
    }
  }

  return { devnetEnabled, hasVault, disabled, isToggling, actionError, toggle };
}
