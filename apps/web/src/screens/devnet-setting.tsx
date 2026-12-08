import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { Label } from '../ui/components/label';
import { Switch } from '../ui/components/switch';
import { useDevnetToggle } from '../state/use-devnet-toggle';
import {
  DEVNET_CHAINS,
  DEVNET_CHAIN_CONFIGS,
} from '../wallet/devnet-endpoints';

// TEMPORARY devnet mode (owner order 2026-11-22): a switch on the
// Networks screen that moves the wallet onto the test networks.
// Mirrors AutoLockSetting: same Card/Switch shape, no password flow —
// the switch only flips the mode flag and re-derives the addresses.
// Test tokens have no value, and devnet can be switched off later without
// touching mainnet (see docs/DECISIONS.md). The chain list is the
// shared DEVNET_CHAINS from devnet-endpoints.ts — one source of truth,
// never a local copy (a local literal drifted once already).

export function DevnetSetting() {
  // Fix-all Lane H, item 12: shared with the header's NetworkModePill.
  const {
    devnetEnabled,
    hasVault,
    disabled: controlsDisabled,
    actionError,
    toggle,
  } = useDevnetToggle();

  async function handleToggle(enabled: boolean) {
    await toggle(enabled);
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Devnet test mode</CardTitle>
      </CardHeader>

      <CardContent className="space-y-4">
        <div className="flex items-center justify-between gap-4">
          <Label htmlFor="devnet-enabled" className="min-h-11">
            Devnet
          </Label>
          <Switch
            id="devnet-enabled"
            checked={devnetEnabled}
            onCheckedChange={(enabled) => {
              void handleToggle(enabled);
            }}
            disabled={controlsDisabled}
            aria-label="Devnet"
          />
        </div>

        {!hasVault && (
          <p className="text-base text-ink">
            No vault yet. Create or import a wallet first.
          </p>
        )}

        {hasVault && !devnetEnabled && (
          <p className="text-base text-ink">
            Devnet is off. The wallet uses mainnet.
          </p>
        )}

        {devnetEnabled && (
          <div className="space-y-3">
            <p className="text-base text-ink">
              Devnet is on. Test mode. The wallet connects to
              test networks only, with valueless test tokens. Devnet can be
              switched off anytime without touching mainnet.
            </p>
            <ul className="space-y-3">
              {DEVNET_CHAINS.map((chain) => (
                <li
                  key={chain}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-flat-lg border border-border bg-card p-3"
                >
                  <span>{DEVNET_CHAIN_CONFIGS[chain].devnetName}</span>
                  <span className="flex h-6 items-center rounded-flat-lg bg-panel-success-pill-bg px-3 text-xs font-bold text-panel-success-pill-text">
                    ACTIVE
                  </span>
                </li>
              ))}
            </ul>
          </div>
        )}

        {actionError && (
          <p role="alert" className="text-base text-destructive">
            {actionError}
          </p>
        )}
      </CardContent>
    </Card>
  );
}
