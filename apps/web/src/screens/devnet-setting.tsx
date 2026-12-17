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
import { Button } from '../ui/components/button';
import { useDevnetToggle } from '../state/use-devnet-toggle';
import {
  DEVNET_CHAINS,
  DEVNET_CHAIN_CONFIGS,
} from '../wallet/devnet-endpoints';
import { normalizeSearchText, searchTextMatches } from '../wallet/search';

// TEMPORARY devnet mode (owner order 2026-11-22): a switch on the
// Networks screen that moves the wallet onto the test networks.
// Mirrors AutoLockSetting: same Card/Switch shape, no password flow —
// the switch only flips the mode flag and re-derives the addresses.
// Test tokens have no value, and devnet can be switched off later without
// touching mainnet (see docs/DECISIONS.md). The chain list is the
// shared DEVNET_CHAINS from devnet-endpoints.ts — one source of truth,
// never a local copy (a local literal drifted once already).

/**
 * The test networks as a compact, searchable grid (Lane 3, 2026-12-14).
 * In devnet mode this grid is the Networks screen's main list: the
 * 95-chain mainnet toggle list used to stay on screen with the test
 * networks buried in a collapsed disclosure below it, so devnet mode
 * looked like mainnet. Now the grid replaces that list while devnet
 * is on — every test network visible without opening anything, two
 * columns on a phone, more as width allows. Search matches the
 * devnet name, the chain name, the symbol and the chain id.
 */
export function DevnetTestNetworkGrid() {
  const [query, setQuery] = useState('');
  const sorted = useMemo(
    () =>
      [...DEVNET_CHAINS].sort((a, b) =>
        DEVNET_CHAIN_CONFIGS[a].devnetName.localeCompare(
          DEVNET_CHAIN_CONFIGS[b].devnetName,
          'en-GB',
        ),
      ),
    [],
  );
  const visibleChains = useMemo(() => {
    if (normalizeSearchText(query) === '') return sorted;
    return sorted.filter((chain) => {
      const config = DEVNET_CHAIN_CONFIGS[chain];
      return (
        searchTextMatches(config.devnetName, query) ||
        searchTextMatches(config.displayName, query) ||
        searchTextMatches(config.symbol, query) ||
        searchTextMatches(chain, query)
      );
    });
  }, [query, sorted]);

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-base font-semibold text-ink">
          {`Test networks (${DEVNET_CHAINS.length})`}
        </h2>
        {query.trim() !== '' && (
          <span className="text-sm text-muted-foreground" role="status">
            {`${visibleChains.length} shown`}
          </span>
        )}
      </div>
      <div>
        <Label htmlFor="devnet-search" className="sr-only">
          Search test networks
        </Label>
        <Input
          id="devnet-search"
          type="search"
          enterKeyHint="search"
          aria-label="Search test networks"
          placeholder="Search test networks"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          autoComplete="off"
        />
      </div>
      {visibleChains.length === 0 ? (
        <div className="space-y-2">
          <p className="text-sm text-muted-foreground">
            No test networks match.
          </p>
          <Button
            type="button"
            variant="secondary"
            onClick={() => setQuery('')}
          >
            Clear search
          </Button>
        </div>
      ) : (
        <ul
          aria-label="Test network list"
          className="grid grid-cols-2 gap-2 sm:grid-cols-3 xl:grid-cols-4"
        >
          {visibleChains.map((chain) => {
            const config = DEVNET_CHAIN_CONFIGS[chain];
            return (
              <li
                key={chain}
                title={config.devnetName}
                className="flex min-h-11 items-center gap-2 rounded-flat border border-border bg-card px-2.5 py-2"
              >
                <span
                  aria-hidden="true"
                  className="inline-block h-2 w-2 shrink-0 rounded-full bg-sun"
                />
                <span className="min-w-0">
                  <span className="block break-words text-sm font-semibold leading-tight">
                    {config.devnetName}
                  </span>
                  <span className="block text-xs text-muted-foreground">
                    {config.symbol}
                  </span>
                </span>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

export function DevnetSetting() {
  // Fix-all Lane H, item 12: shared with the header's NetworkModePill.
  const {
    devnetEnabled,
    disabled: controlsDisabled,
    actionError,
    toggle,
  } = useDevnetToggle();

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
          aria-label="Devnet"
        />
      </CardHeader>

      <CardContent className="space-y-4">
        <p className="text-sm text-muted-foreground">
          {devnetEnabled
            ? 'Test networks only. Real balances are hidden while this is on. Test tokens have no value.'
            : 'Turn on to use test networks. Real balances are hidden while it is on.'}
        </p>

        {actionError && (
          <p role="alert" className="text-base text-destructive">
            {actionError}
          </p>
        )}
      </CardContent>
    </Card>
  );
}
