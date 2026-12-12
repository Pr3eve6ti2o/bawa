import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { useState } from 'react';
import { Label } from '../ui/components/label';
import { StatusChip } from '../ui/components/patterns';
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

  const [listOpen, setListOpen] = useState(false);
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
            aria-label={controlsDisabled ? "Devnet unavailable: create or import a wallet first" : `Devnet ${devnetEnabled ? "on" : "off"}`}
          />
        </div>

        {!hasVault ? (
          <p className="text-sm text-muted-foreground">
            Create or import a wallet first.
          </p>
        ) : !devnetEnabled ? (
          <p className="text-sm text-muted-foreground">Off — using mainnet.</p>
        ) : null}

        {devnetEnabled && (
          <div className="space-y-3">
            <p className="text-sm text-muted-foreground">
              Test networks only; test tokens have no value. Mainnet is
              untouched.
            </p>
            <details
              open={listOpen}
              onToggle={(event) => setListOpen(event.currentTarget.open)}
            >
              <summary className="flex min-h-11 cursor-pointer items-center text-base font-semibold text-ink">
                {`Test networks (${DEVNET_CHAINS.length})`}
              </summary>
            {listOpen ? (
            <ul className="space-y-2 pt-2">
              {DEVNET_CHAINS.map((chain) => (
                <li
                  key={chain}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-flat-lg border border-border bg-card p-3"
                >
                  <span>{DEVNET_CHAIN_CONFIGS[chain].devnetName}</span>
                  <StatusChip tone="success">Active</StatusChip>
                </li>
              ))}
            </ul>
            ) : null}
            </details>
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
