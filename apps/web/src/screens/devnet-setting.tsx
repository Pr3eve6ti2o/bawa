import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from '../ui/components/card';
import { useMemo, useState } from 'react';
import { Label } from '../ui/components/label';
import { Switch } from '../ui/components/switch';
import { Input } from '../ui/components/input';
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
    disabled: controlsDisabled,
    actionError,
    toggle,
  } = useDevnetToggle();

  const [listOpen, setListOpen] = useState(false);
  const [query, setQuery] = useState('');
  const visibleChains = useMemo(() => {
    const needle = query.trim().toLowerCase();
    if (needle === '') return DEVNET_CHAINS;
    return DEVNET_CHAINS.filter((chain) =>
      DEVNET_CHAIN_CONFIGS[chain].devnetName.toLowerCase().includes(needle),
    );
  }, [query]);
  async function handleToggle(enabled: boolean) {
    await toggle(enabled);
  }

  return (
    <Card>
      <CardHeader className="flex flex-row items-center justify-between gap-4">
        <CardTitle>Devnet test mode</CardTitle>
        <Label htmlFor="devnet-enabled" className="sr-only">
          Devnet
        </Label>
        <Switch
          id="devnet-enabled"
          checked={devnetEnabled}
          onCheckedChange={(enabled) => {
            void handleToggle(enabled);
          }}
          disabled={controlsDisabled}
          aria-label={`Devnet ${devnetEnabled ? "on" : "off"}`}
        />
      </CardHeader>

      <CardContent className="space-y-4">


        {devnetEnabled && (
          <div className="space-y-3">
            <p className="text-sm text-muted-foreground">
              Test tokens have no value.
            </p>
            <details
              open={listOpen}
              onToggle={(event) => setListOpen(event.currentTarget.open)}
            >
              <summary className="flex min-h-11 cursor-pointer items-center text-base font-semibold text-ink">
                {`Test networks (${DEVNET_CHAINS.length})`}
              </summary>
            {listOpen ? (
            <div className="space-y-3 pt-2">
              <Input
                type="search"
                aria-label="Search test networks"
                placeholder="Search test networks"
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                autoComplete="off"
              />
              {visibleChains.length === 0 ? (
                <p className="text-sm text-muted-foreground">
                  No test networks match.
                </p>
              ) : (
                <ul className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
                  {visibleChains.map((chain) => (
                    <li
                      key={chain}
                      className="flex min-h-11 items-center gap-2 rounded-flat border border-border bg-card px-3 py-2 text-sm font-medium"
                    >
                      <span
                        aria-hidden="true"
                        className="inline-block h-2 w-2 shrink-0 rounded-full bg-sun"
                      />
                      <span className="truncate">
                        {DEVNET_CHAIN_CONFIGS[chain].devnetName}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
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
