// wallet-management.tsx — WalletManagementScreen: the Wallets screen.
//
// The vault (Backed up state), Create more accounts (1 / 10 / 50),
// Rename, and the imported watch-only wallets with their chain chips
// ("Watching this address on 64 chains" for an EVM address). Adding a
// watch-only address is detected per chain family and confirmed with
// the "Watch-only wallet added." toast.

import { useEffect, useState } from "react";
import { Link } from "react-router";
import type { WatchOnlyWallet } from "@bawa/contracts";
import { ensureAdapters, useWallet } from "../state/wallet-context";
import { accountPathFor, chainConfig, filterChains, hasExtendedPublicKeyAccount, pathFor, SUPPORTED_CHAINS, type ChainId } from "../wallet/chains";
import {
  CHAIN_DECIMALS,
  formatNativeWithSymbolCapped,
} from "../wallet/chain-amount-format";
import { accountName, displayAccountName } from "../wallet/account-names";
import {
  MAX_ACCOUNT_NAME_LENGTH,
  MAX_CREATE_AT_ONCE,
} from "../wallet/vault";
import { readBackupDone } from "../wallet/backup-state";
import {
  listImportedPrivateKeys,
  removeImportedPrivateKey,
  type SealedPrivateKey,
} from "../wallet/private-key-import";
import { watchOnlyValueKind } from "../engine/watch-only-families";
import { fiatValueForBalance, type PriceEntry } from "../wallet/prices";
import { useLivePrices } from "./use-live-prices";
import { isComposingKey } from "../ui/components/keyboard";
import { isDoubleTap } from "../ui/components/double-tap";
import { cleanDisplayText } from "../ui/components/display-text";
import { AddressIdenticon } from "../ui/components/address-identicon";
import { ChainLogo } from "./token-logo";
import { Button } from "../ui/components/button";
import { Card, CardContent, CardHeader, CardTitle } from "../ui/components/card";
import { CopyButton } from "../ui/components/copy-button";
import { copyTextToClipboard } from "../ui/components/copy-text";
import { Input } from "../ui/components/input";
import { Label } from "../ui/components/label";
import { EmptyState, PageHeader, StatusChip } from "../ui/components/patterns";

const chains = [
  { id: "btc", name: "Bitcoin" },
  { id: "eth", name: "Ethereum" },
  { id: "trx", name: "TRON" },
  { id: "ton", name: "TON" },
] as const;

// Token gaps, item 6 + item 8, extended by Lane C to all 95 registry
// chains: the WATCH-ONLY list used to cover 13 chains, so a watch-only
// wallet imported for any of the nine newer chains (e.g. Gnosis) was
// stored but invisible here. Fix-all Lane H, item 12 (jscpd family W):
// the watch-only and export lists were the same 95-chain literal
// twice — both now derive from SUPPORTED_CHAINS (same order, same
// display names, verified against chains.ts), so a new registry chain
// appears in both automatically. The vault section keeps the original
// four — its address list is out of this item's scope.
const watchChains = SUPPORTED_CHAINS.map((id) => ({ id, name: chainConfig(id).displayName }));

// Lane C (bot use case): every chain the vault can export an extended
// public key for, plus TON and SOL, which have no extended public key
// (fully hardened paths) — the address itself is what the bot uses.
// Same 95 as watchChains above — one list, not a second literal.
const exportChains: ReadonlyArray<{ id: ChainId; name: string }> = watchChains;

// Lane B (Finish the Product, 2026-11-23): the balance of a watched
// address, on its own row. balances[chain] is vault-shadowed —
// refreshBalances reads the vault address first — so a watch-only
// balance never reaches the asset rows while a vault exists. This row
// fetches the watched address directly (same adapter, same retry shape
// as the refresh path) so the screen's "can show their balances"
// sentence is true. Fetch-on-mount only: revisiting the screen
// re-fetches, matching the app's refresh-on-demand model.
// Watch-only display programme: the row's fiat value comes from the
// live price feed, passed in by the screen (one feed for the screen,
// not one per row).
function WatchOnlyBalance({
  chain,
  address,
  priceEntry,
}: {
  chain: ChainId;
  address: string;
  priceEntry: PriceEntry | undefined;
}) {
  const [balance, setBalance] = useState<
    'loading' | { value: string } | 'error' | 'unavailable'
  >('loading');
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let cancelled = false;
    setBalance('loading');
    void (async () => {
      try {
        const adapters = await ensureAdapters();
        const adapter = adapters.getAdapter(chain);
        if (!adapter) {
          if (!cancelled) setBalance('unavailable');
          return;
        }
        const result = await adapter.getBalance(address);
        if (cancelled) return;
        setBalance(
          result.status === 'ok'
            ? { value: result.data.valueBaseUnits }
            : 'error',
        );
      } catch {
        if (!cancelled) setBalance('error');
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [chain, address, attempt]);
  if (balance === 'loading') {
    return <p className="text-sm text-muted-foreground">Loading balance…</p>;
  }
  if (balance === 'unavailable') {
    return (
      <p className="text-sm text-muted-foreground">
        Balance unavailable for this chain.
      </p>
    );
  }
  if (balance === 'error') {
    return (
      <p className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
        <span>Balance unavailable.</span>
        <Button
          type="button"
          variant="secondary"
          size="sm"
          onClick={() => setAttempt((count) => count + 1)}
        >
          Retry
        </Button>
      </p>
    );
  }
  // Watch-only display programme: the fiat value beside the balance
  // (audit F8 — the rows showed balances with no fiat values). A
  // missing or stale price shows no fiat line, never a guessed $0.
  const fiatText = (() => {
    if (priceEntry === undefined) return undefined;
    const fiat = fiatValueForBalance(
      chain,
      { status: 'available', value: balance.value },
      priceEntry,
      Date.now(),
    );
    return fiat.kind === 'fiat' ? fiat.text : undefined;
  })();
  return (
    <p className="text-base font-medium">
      Balance:{' '}
      {/* Deep Audit 2 (U-AMT): list rows cap at 6 decimals — the
          exact formatter printed 17 significant digits here
          ("5.80602738123777884 ETH"). Full precision stays on the
          asset detail screen. */}
      {formatNativeWithSymbolCapped(
        balance.value,
        CHAIN_DECIMALS[chain],
        chainConfig(chain).symbol,
        6,
      )}
      {fiatText !== undefined ? ` · ${fiatText}` : ''}
    </p>
  );
}

// Iter57: the one whole-number grammar for the count and
// account/index fields — digits only, never Number()'s exponent
// or hex spellings, never empty-as-zero. -1 fails every range
// check the callers already run.
function parseWholeNumber(value: string): number {
  const trimmed = value.trim();
  if (!/^\d+$/.test(trimmed)) return -1;
  const parsed = Number(trimmed);
  return Number.isSafeInteger(parsed) ? parsed : -1;
}

export function WalletManagementScreen() {
  const {
    xpubs,
    addresses: addressesRaw,
    removeXpub,
    vaultAccount,
    setVaultAccount,
    vaultAddresses,
    vaultAccounts: vaultAccountsRaw,
    vaultAccountNames: vaultAccountNamesRaw,
    vaultPassphraseNeeded: vaultPassphraseNeededRaw,
    vaultState: vaultStateRaw,
    createVaultAccounts,
    selectVaultAccount,
    renameVaultAccount,
    deleteVaultAccount,
    exportAccountExtendedPublicKey,
  } = useWallet();
  // Older mocked contexts may not provide the new fields; default them
  // so the screen still renders.
  const addresses = addressesRaw ?? {};
  const hasWallets = watchChains.some(({ id }) => Boolean(xpubs[id]));
  // Older mocked contexts may not provide the new fields; default them
  // so the screen still renders.
  const vaultAccounts = vaultAccountsRaw ?? [];
  const vaultAccountNames = vaultAccountNamesRaw ?? {};
  const vaultPassphraseNeeded = vaultPassphraseNeededRaw ?? false;
  const hasVault = vaultAccounts.length > 0;
  // Deep Audit 2 (C-F8): a locked vault used to show four bare "–"
  // rows with nothing saying why. The locked line below names it,
  // matching the Activity pattern ("Locked. Unlock to see activity.").
  const isLocked = vaultStateRaw === 'locked';
  // S3-A (P1 item 8, F28): the backup-completion state — set when the
  // phrase is revealed on the Backup screen or a set of backup shares
  // is created. Read on mount; navigating back here re-reads it.
  const [backedUp] = useState(() => readBackupDone());
  // Blockers+reverify Batch 2 (2026-12-13): imported private
  // keys were invisible here — after import, Wallets said "No
  // wallet yet" and the keys listed only on the import screen.
  const [importedKeys, setImportedKeys] = useState<SealedPrivateKey[]>(
    () => listImportedPrivateKeys(),
  );

  // Vault account selection (Fix Lane 3 p14b). Inputs track the context
  // selection; Apply refuses non-empty invalid input with a message
  // (1B-F26) instead of silently applying 0 — an empty field still
  // means 0 — and re-derives.
  const [accountInput, setAccountInput] = useState(() =>
    String(vaultAccount.account),
  );
  const [indexInput, setIndexInput] = useState(() =>
    String(vaultAccount.index),
  );
  const [isDeriving, setIsDeriving] = useState(false);
  const [accountError, setAccountError] = useState<string | null>(null);

  // Lane C, item 8: bulk account creation and switching.
  const [countInput, setCountInput] = useState("1");
  const [isCreating, setIsCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [createSuccess, setCreateSuccess] = useState<string | null>(null);
  // Polish F2 (S3 W5): creating more than one account at once asks
  // first — one careless tap used to create 50 accounts, and removing
  // them is one-by-one. Two-tap arm, like Delete vault and the
  // address book's Remove (DESIGN-SYSTEM §6). A single account still
  // creates immediately; the arm clears when the count changes.
  const [confirmCreateCount, setConfirmCreateCount] = useState<number | null>(null);
  const [switchingAccount, setSwitchingAccount] = useState<number | null>(null);
  const [switchError, setSwitchError] = useState<string | null>(null);

  // Lane C (bot use case): extended public keys are shown only on
  // demand, one chain at a time, and only while the vault is unlocked.
  // They are public data, but they reveal every address, balance and
  // transaction — so they are never rendered unprompted and never stored.
  const [shownKeys, setShownKeys] = useState<Record<string, string>>({});
  // Lane 6 redesign: the export list below covers all 95 chains, so it
  // gets the same name/symbol/id search the Networks list uses.
  // Merge (Lane 5 + Lane 6): the search lives inside Lane 5's
  // disclosure below, so the 95-row list stays collapsed until asked
  // for and searchable once opened.
  const [exportQuery, setExportQuery] = useState("");
  const exportNeedle = exportQuery.trim();
  const exportVisible = (
    exportNeedle === ""
      ? exportChains.map(({ id }) => id)
      : filterChains(
          exportChains.map(({ id }) => id),
          exportNeedle,
        )
  ).map((id) => ({ id, name: chainConfig(id).displayName }));
  const [loadingKey, setLoadingKey] = useState<string | null>(null);
  // Iter57: a shown key belongs to the account it was shown for.
  // Switching, deleting the current account or applying another
  // account used to leave the previous account's key beside the
  // new account's derivation path, copyable as if it were current;
  // locking left it rendered too. Clear on either change.
  useEffect(() => {
    setShownKeys({});
    setCopiedChain(null);
  }, [vaultAccount.account, isLocked]);
  const [exportError, setExportError] = useState<string | null>(null);
  const [copiedChain, setCopiedChain] = useState<string | null>(null);
  // Lane 5: forgetting every stored key at once is destructive, so
  // it takes two taps like Delete vault (DESIGN-SYSTEM §6).
  const [forgetAllArmed, setForgetAllArmed] = useState(false);
  // Watch-only display programme: forgetting ONE watched wallet is
  // destructive too, so it takes two taps per card (same pattern).
  const [forgetWalletArmed, setForgetWalletArmed] = useState<string | null>(null);
  // 1B-F24: which watch-only cards have had their balance disclosure
  // opened. The per-chain rows mount (and fetch) only once opened —
  // a closed disclosure used to mount every row, so opening Wallets
  // with one watched 0x address fired up to 59 parallel getBalance
  // calls. Closing and reopening re-mounts the rows and re-fetches,
  // matching the screen's refresh-on-demand model.
  const [openBalances, setOpenBalances] = useState<Record<string, boolean>>({});
  // Batch 9: Advanced (addresses + 95-row key list) mounts only when
  // opened; closed it used to keep ~95 buttons in the DOM.
  const [advancedOpen, setAdvancedOpen] = useState(false);
  const [exportOpen, setExportOpen] = useState(false);
  const [createOpen, setCreateOpen] = useState(false);
  // Watch-only display programme: the live price feed for the rows'
  // fiat values (one feed for the screen, not one per row).
  const { pricesState } = useLivePrices();

  async function showExtendedKey(chain: ChainId) {
    if (loadingKey !== null || !exportAccountExtendedPublicKey) return;
    setExportError(null);
    setCopiedChain(null);
    setLoadingKey(chain);
    try {
      const key = await exportAccountExtendedPublicKey(chain);
      if (key === null) {
        setExportError(
          "Unlock your vault first — see security settings.",
        );
      } else {
        setShownKeys((previous) => ({ ...previous, [chain]: key }));
      }
    } catch (cause) {
      setExportError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setLoadingKey(null);
    }
  }

  async function copyExtendedKey(chain: ChainId) {
    const key = shownKeys[chain];
    if (!key) return;
    // Iter77: shared copy path with fallback (see dashboard).
    if (await copyTextToClipboard(key)) {
      setCopiedChain(chain);
      // Iter56: the confirmation resets after 2 s, like every
      // other copy button — it used to read Copied for good.
      window.setTimeout(() => {
        setCopiedChain((current) => (current === chain ? null : current));
      }, 2000);
    } else {
      setExportError("Unable to copy. Please copy it manually.");
    }
  }

  useEffect(() => {
    setAccountInput(String(vaultAccount.account));
    setIndexInput(String(vaultAccount.index));
  }, [vaultAccount.account, vaultAccount.index]);

  async function applyVaultAccount() {
    if (isDeriving) return;
    const parse = (value: string): number | null => {
      // Iter57: digits only. Number() also read 1e2 as 100 and
      // 0x10 as 16, and an emptied field silently applied 0.
      const trimmed = value.trim();
      if (!/^\d+$/.test(trimmed)) return null;
      const parsed = Number(trimmed);
      return Number.isSafeInteger(parsed) ? parsed : null;
    };
    const account = parse(accountInput);
    const index = parse(indexInput);
    // 1B-F26: a non-empty value that is not a whole number 0 or
    // higher is refused with a message — the old clamp silently
    // applied account 0 and hid the typo.
    if (account === null || index === null) {
      setAccountError(
        'Account and address number must be whole numbers 0 or higher. Nothing was changed.',
      );
      return;
    }
    setAccountInput(String(account));
    setIndexInput(String(index));
    setAccountError(null);
    setIsDeriving(true);
    try {
      await setVaultAccount(account, index);
    } catch (cause) {
      setAccountError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setIsDeriving(false);
    }
  }

  async function createAccounts(count: number) {
    // Launch-loop-again iter8: a locked vault must not create or
    // switch accounts — the lock screen promises addresses
    // hidden and signing off.
    if (isLocked || isCreating || !createVaultAccounts) return;
    if (!Number.isInteger(count) || count < 1 || count > MAX_CREATE_AT_ONCE) {
      setCreateSuccess(null);
      setCreateError(
        `Enter a number between 1 and ${MAX_CREATE_AT_ONCE}.`,
      );
      return;
    }
    setCreateError(null);
    setCreateSuccess(null);
    setIsCreating(true);
    try {
      const created = await createVaultAccounts(count);
      if (created.length === 0) {
        setCreateSuccess("No new accounts were created.");
      } else if (created.length === 1) {
        setCreateSuccess(`${accountName(created[0] as number)} created.`);
      } else {
        setCreateSuccess(
          `${accountName(created[0] as number)} to ${accountName(created[created.length - 1] as number)} created.`,
        );
      }
    } catch (cause) {
      setCreateError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setIsCreating(false);
    }
  }

  // Polish F2 (S3 W5): bulk create (more than one account) takes two
  // taps — the first arms the count, the second creates. An invalid
  // count errors at once, never arms.
  function requestCreateAccounts(
    count: number,
    event: { detail: number },
  ) {
    // Iter75: one double-tap created two single accounts (the
    // isCreating guard ends inside the gesture) and could
    // confirm a bulk create its first tap armed. The second
    // tap of a double-tap gesture does nothing here.
    if (isDoubleTap(event)) return;
    if (isCreating || !createVaultAccounts) return;
    if (
      !Number.isInteger(count) ||
      count < 1 ||
      count > MAX_CREATE_AT_ONCE
    ) {
      void createAccounts(count);
      return;
    }
    if (count === 1) {
      void createAccounts(1);
      return;
    }
    if (confirmCreateCount === count) {
      setConfirmCreateCount(null);
      void createAccounts(count);
      return;
    }
    setCreateError(null);
    setCreateSuccess(null);
    // Launch-loop-again iter15: one arm at a time on this screen —
    // arming a second confirm used to extend the first one's timer
    // and leave two destructive confirms live together.
    setArmedDeleteAccount(null);
    setForgetAllArmed(false);
    setForgetWalletArmed(null);
    setConfirmCreateCount(count);
  }

  async function switchToAccount(account: number) {
    if (isLocked || switchingAccount !== null || !selectVaultAccount) return;
    setSwitchError(null);
    setSwitchingAccount(account);
    try {
      await selectVaultAccount(account);
    } catch (cause) {
      setSwitchError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setSwitchingAccount(null);
    }
  }

  // Lane E, item 4a: rename and per-account delete. Rename is an inline
  // edit on the account row; a blank save clears the custom name back
  // to the default. Delete takes two taps like Delete vault and the
  // address book's Remove (DESIGN-SYSTEM §6): the first tap arms it,
  // the second deletes. Deleting the Current account moves Current to
  // the first remaining account; the only account has no Delete button
  // at all (removing it is what Delete vault is for).
  const [renamingAccount, setRenamingAccount] = useState<number | null>(null);
  const [renameInput, setRenameInput] = useState("");
  const [renameError, setRenameError] = useState<string | null>(null);
  const [armedDeleteAccount, setArmedDeleteAccount] = useState<number | null>(null);
  // Iter16: announce disarming too (see address book).
  const [armNote, setArmNote] = useState('');
  const [deletingAccount, setDeletingAccount] = useState<number | null>(null);
  const [deleteStatus, setDeleteStatus] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  // Launch-loop-again iter14: every armed two-tap confirm on this
  // screen (bulk create, account delete, forget wallet/all) disarms
  // on Escape and after 8 s, like the devnet pill — the create arm
  // used to survive its disclosure collapsing and reopening.
  useEffect(() => {
    if (
      confirmCreateCount === null &&
      armedDeleteAccount === null &&
      !forgetAllArmed &&
      forgetWalletArmed === null
    ) {
      return undefined;
    }
    const disarm = () => {
      setConfirmCreateCount(null);
      setArmedDeleteAccount(null);
      setForgetAllArmed(false);
      setForgetWalletArmed(null);
      setArmNote('Confirmation cancelled.');
    };
    const timer = window.setTimeout(disarm, 8000);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") disarm();
    };
    document.addEventListener("keydown", onKey);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener("keydown", onKey);
    };
  }, [confirmCreateCount, armedDeleteAccount, forgetAllArmed, forgetWalletArmed]);

  function startRename(account: number) {
    // Launch-loop-again iter10: rename/delete are wallet mutations;
    // a locked vault is read-only here too (Switch/Create already were).
    if (isLocked) return;
    setRenameError(null);
    setRenameInput(displayAccountName(account, vaultAccountNames));
    setRenamingAccount(account);
  }

  function saveRename() {
    if (isLocked || renamingAccount === null || !renameVaultAccount) return;
    const account = renamingAccount;
    // Iter76: a rename of only zero-width or bidi characters
    // silently fell back to the default name on display. Clean
    // it the same way display does, so an invisible rename
    // clears the custom name instead of storing a blank one.
    const trimmed = cleanDisplayText(renameInput, MAX_ACCOUNT_NAME_LENGTH);
    if (trimmed.length > MAX_ACCOUNT_NAME_LENGTH) {
      setRenameError(
        `Keep the name to ${MAX_ACCOUNT_NAME_LENGTH} characters or fewer.`,
      );
      return;
    }
    try {
      renameVaultAccount(account, trimmed);
    } catch (cause) {
      setRenameError(cause instanceof Error ? cause.message : String(cause));
      return;
    }
    setRenamingAccount(null);
    setRenameError(null);
  }

  async function deleteAccount(
    account: number,
    event: { detail: number },
  ) {
    if (isLocked || deletingAccount !== null || !deleteVaultAccount) return;
    // Iter75: a double-tap must not confirm the delete its
    // first tap armed (see double-tap).
    if (armedDeleteAccount === account && isDoubleTap(event)) return;
    if (armedDeleteAccount !== account) {
      setDeleteStatus(null);
      setDeleteError(null);
      // Iter15: one arm at a time (see create).
      setConfirmCreateCount(null);
      setForgetAllArmed(false);
      setForgetWalletArmed(null);
      setArmedDeleteAccount(account);
      return;
    }
    const wasCurrent = vaultAccount.account === account;
    const removedName = displayAccountName(account, vaultAccountNames);
    setArmedDeleteAccount(null);
    setDeleteError(null);
    setDeleteStatus(null);
    setDeletingAccount(account);
    try {
      const result = await deleteVaultAccount(account);
      if (!result.ok) {
        // Unreachable from this screen (the only account has no Delete
        // button), but the store refuses it — say so plainly.
        setDeleteError(
          "Delete the wallet in Security settings to remove it.",
        );
        return;
      }
      setDeleteStatus(
        wasCurrent
          ? `${removedName} deleted. Now on ${displayAccountName(result.current, vaultAccountNames)}.`
          : `${removedName} deleted.`,
      );
    } catch (cause) {
      setDeleteError(cause instanceof Error ? cause.message : String(cause));
    } finally {
      setDeletingAccount(null);
    }
  }

  return (
    // S1 (single-column stacked): the vault card, the imported list
    // (or the empty card), the note and the Forget-all button stack
    // full-width, one below another, at every width - no right rail.
    // The disclosure stays first, in reading order.
    <section className="space-y-4" aria-label="Wallets">
      <PageHeader title="Wallets" />
      {/* Launch-loop-again iter15: announce whichever confirm is
          armed; label changes alone are not reliably announced.
          Create already has its own status note. */}
      <span role="status" className="sr-only">
        {armedDeleteAccount !== null
          ? 'Delete account armed. Tap again to delete, or Keep to cancel.'
          : forgetWalletArmed !== null
            ? 'Forget this wallet armed. Tap again to forget, or Keep to cancel.'
            : forgetAllArmed
              ? 'Forget all stored keys armed. Tap again to forget, or Keep to cancel.'
              : armNote}
      </span>
      {!hasVault && !hasWallets && importedKeys.length === 0 ? (
        <EmptyState
          title="No wallet yet"
          action={
            <span className="flex flex-wrap justify-center gap-3">
              <Button type="button" size="lg" asChild>
                <Link to="/create-wallet">Create a wallet</Link>
              </Button>
              <Button type="button" variant="secondary" size="lg" asChild>
                <Link to="/import-wallet">Import a wallet</Link>
              </Button>
            </span>
          }
        />
      ) : null}
      {!hasVault && hasWallets ? (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-flat-lg border border-border bg-paper px-4 py-3">
          <p className="text-base font-medium text-ink">No wallet of your own yet</p>
          <span className="flex flex-wrap gap-2">
            <Button type="button" asChild>
              <Link to="/create-wallet">Create a wallet</Link>
            </Button>
            <Button type="button" variant="secondary" asChild>
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
          </span>
        </div>
      ) : null}
      {importedKeys.length > 0 ? (
        <Card>
          <CardHeader>
            <CardTitle>Imported private keys</CardTitle>
          </CardHeader>
          <CardContent className="space-y-3">
            {importedKeys.map((row) => (
              <div
                key={row.address}
                className="flex flex-wrap items-center gap-2 rounded-lg border p-3"
              >
                <span className="min-w-0 flex-1 break-all font-mono text-xs">
                  {row.address}
                </span>
                <CopyButton value={row.address} label="Copy address" />
                <Button type="button" asChild>
                  <Link to={`/send-imported-key?from=${row.address}`}>Send</Link>
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => {
                    if (removeImportedPrivateKey(row.address)) {
                      setImportedKeys(listImportedPrivateKeys());
                    }
                  }}
                >
                  Remove
                </Button>
              </div>
            ))}
            <p className="text-sm text-muted-foreground">
              Sealed under the password set at import. Send signs
              offline on EVM chains after a review.
            </p>
          </CardContent>
        </Card>
      ) : null}
      {hasVault ? (
      <Card>
        <CardHeader>
          {/* Polish F2 (S3 W1): this was "Your accounts", identical to
              the list heading directly below it — the card is the
              vault, so it says so. */}
          {/* S3-01: the vault card names what it is up front — the
              subtitle states the one-phrase model before any action,
              so the backup row and the explainer below read as parts
              of one vault, not three loose blocks. */}
          <CardTitle>Your wallet</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {/* S3-A (P1 item 8, F28): the backup-completion state on
              Wallets. Backed up shows a badge; otherwise the nudge
              links to the Backup screen. */}
          {/* S3-01: the backup state is a labelled status row, not a
              bare link or badge — the label names the thing at stake
              ("Recovery phrase"), the status/action sits beside it,
              and the nudge says why it matters. Copy stays honest:
              backed up means the phrase was revealed or shares were
              created (S3-A, F28); nothing claims more than that. */}
          {hasVault && (
            <div className="flex flex-wrap items-center gap-x-3 gap-y-2 rounded-flat border px-3 py-3">
              {backedUp ? (
                <StatusChip tone="success">Backup step done</StatusChip>
              ) : (
                <>
                  <StatusChip tone="warning">Backup not done</StatusChip>
                  <Link
                    to="/mnemonic-backup"
                    aria-label="Back up your recovery phrase"
                    className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
                  >
                    Back up
                  </Link>
                  <span className="text-sm text-muted-foreground">
                    Without it, no recovery.
                  </span>
                </>
              )}
            </div>
          )}
          {/* Lane 5: with no vault the actions come first — the
              explainer below is about a phrase the user does not have
              yet, and it used to push Create/Import under the bottom
              nav's edge on a phone. With a vault the explainer stays
              exactly where it was. */}
          {hasVault && (
          // Merge (Lane 5 + Lane 6): Lane 5 puts the actions first when
          // there is no vault; with a vault the explainer keeps Lane 6's
          // one-tap disclosure, so the words are unchanged and the
          // controls still come first.
          <details>
            <summary className="cursor-pointer text-sm font-semibold min-h-11 py-3.5">
              How accounts work
            </summary>
            {/* S3-01: the explainer was one long paragraph — same
                words, now three short paragraphs, so each idea lands
                on its own: one phrase holds every account; the
                multichain wallet vs the HD wallet; creating accounts
                never changes the ones you have. */}
            <div className="mt-2 space-y-2 text-sm text-muted-foreground">
              <p>
                Each account has its own addresses on every chain.
                Creating accounts never changes the ones you have, and
                your phrase never leaves this device.
              </p>
              <p>
                A different phrase is a different wallet — delete this
                vault first in{" "}
                <Link
                  to="/security"
                  className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
                >
                  Security settings
                </Link>
                .
              </p>
            </div>
          </details>
          )}

          {isLocked && hasVault && (
            <p className="text-sm text-muted-foreground">
              Locked.{" "}
              <Link
                to="/lock"
                className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
              >
                Unlock
              </Link>{" "}
              to create or switch accounts.
            </p>
          )}

          {vaultPassphraseNeeded && hasVault && (
            <p className="text-sm text-muted-foreground">
              BIP-39 passphrase wallet. Unlock with your passphrase to
              switch accounts —{" "}
              <Link
                to="/lock"
                className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
              >
                Unlock
              </Link>
              .
            </p>
          )}

          {hasVault && (
            <>
              <details
                open={createOpen}
                onToggle={(event) => setCreateOpen(event.currentTarget.open)}
              >
                <summary className="flex min-h-11 cursor-pointer list-none items-center justify-between gap-3 text-base font-semibold text-ink [&::-webkit-details-marker]:hidden">
                  <span>Create more accounts</span>
                  <span aria-hidden="true" className={(createOpen ? 'rotate-180 transition-transform' : 'transition-transform') + ' print:hidden'}>{'\u25be'}</span>
                </summary>
              {createOpen ? (
              <div className="space-y-3 pt-2">
                <div className="space-y-2">
                  <Label htmlFor="create-accounts-count">
                    New accounts
                  </Label>
                  <div className="flex flex-wrap items-center gap-3">
                    <Input
                      id="create-accounts-count"
                      onWheel={(event) => event.currentTarget.blur()}
                      type="number"
                      inputMode="numeric"
                      min={1}
                      max={MAX_CREATE_AT_ONCE}
                      step={1}
                      value={countInput}
                      onChange={(event) => {
                        setCountInput(event.target.value);
                        setConfirmCreateCount(null);
                        setCreateError(null);
                        setCreateSuccess(null);
                      }}
                      disabled={isLocked || isCreating}
                      width="sm"
                    />
                    {/* S3-02: the quick picks are 1 / 10 / 50, as the
                        owner screenshot showed — the "1" was missing,
                        so the only one-tap path was typing in the
                        box. A single account still creates at once,
                        with no confirm step (S3 W5). */}
                    <Button
                      type="button"
                      variant="secondary"
                      // 1B-F25: the accessible name starts with the
                      // visible label ("1"), so voice control
                      // ("Click 1") works.
                      // Lane G5 (F1): min-w-11 — pins the width at
                      // 44 px like the "10" and "50" buttons.
                      className="min-w-11"
                      aria-label="1 — create 1 account"
                      onClick={(event) => requestCreateAccounts(1, event)}
                      disabled={isLocked || isCreating || !createVaultAccounts}
                    >
                      1
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      // 1B-F25: the accessible name must start with the
                      // visible label ("10"), so voice control
                      // ("Click 10") works — the old "Create 10
                      // accounts" did not.
                      // Lane G5 (F1): min-w-11 -- the "10" label measured
                      // 41 px wide, under the 44 px touch rule.
                      className="min-w-11"
                      id="wallet-create-10"
                      aria-label={
                        confirmCreateCount === 10
                          ? 'Tap again to create 10'
                          : '10 — create 10 accounts'
                      }
                      onClick={(event) => requestCreateAccounts(10, event)}
                      disabled={isLocked || isCreating || !createVaultAccounts}
                    >
                      {confirmCreateCount === 10
                        ? "Tap again to create 10"
                        : "10"}
                    </Button>
                    <Button
                      type="button"
                      variant="secondary"
                      // 1B-F25: see the "10" button above.
                      // Lane G5 (F1): min-w-11 -- pins the width at 44 px
                      // like the "10" button (was exactly 44 px).
                      className="min-w-11"
                      id="wallet-create-50"
                      aria-label={
                        confirmCreateCount === 50
                          ? 'Tap again to create 50'
                          : '50 — create 50 accounts'
                      }
                      onClick={(event) => requestCreateAccounts(50, event)}
                      disabled={isLocked || isCreating || !createVaultAccounts}
                    >
                      {confirmCreateCount === 50
                        ? "Tap again to create 50"
                        : "50"}
                    </Button>
                    <Button
                      type="button"
                      id="wallet-create-custom"
                      onClick={(event) =>
                        requestCreateAccounts(
                          parseWholeNumber(countInput),
                          event,
                        )
                      }
                      disabled={isLocked || isCreating || !createVaultAccounts}
                    >
                      {isCreating
                        ? "Creating…"
                        : confirmCreateCount !== null &&
                            confirmCreateCount === parseWholeNumber(countInput)
                          ? `Tap again to create ${confirmCreateCount} account${confirmCreateCount === 1 ? '' : 's'}`
                          : "Create accounts"}
                    </Button>
                  </div>
                </div>
                {confirmCreateCount !== null && (
                  <p role="status" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
                    Extra accounts are deleted one by one.
                    <Button
                      type="button"
                      variant="secondary"
                      onClick={() => {
                        const armedId =
                          confirmCreateCount === 10
                            ? 'wallet-create-10'
                            : confirmCreateCount === 50
                              ? 'wallet-create-50'
                              : 'wallet-create-custom';
                        setConfirmCreateCount(null);
                        // Iter15: Cancel unmounts; return focus.
                        document.getElementById(armedId)?.focus();
                      }}
                    >
                      Cancel
                    </Button>
                  </p>
                )}
                {createError && (
                  <p role="alert" className="text-base text-destructive">
                    {createError}
                  </p>
                )}
                {createSuccess && (
                  <p role="status" className="text-sm text-muted-foreground">
                    {createSuccess}
                  </p>
                )}
              </div>
              ) : null}
              </details>

              <div className="space-y-3">
                <h2 className="font-semibold">Your accounts</h2>
                <ul className="space-y-2">
                  {vaultAccounts.map((account) => {
                    const isCurrent = vaultAccount.account === account;
                    // Launch-loop-again iter11: locked shows the
                    // default name, never a custom identifying name.
                    const displayName = isLocked
                      ? accountName(account)
                      : displayAccountName(account, vaultAccountNames);
                    const defaultName = accountName(account);
                    const isRenaming = renamingAccount === account;
                    const isDeleteArmed = armedDeleteAccount === account;
                    return (
                      <li
                        key={account}
                        // S3-02: the current account reads as current
                        // without reading the badge — a muted fill
                        // plus aria-current, so the distinction is
                        // not colour- or text-only.
                        aria-current={isCurrent ? true : undefined}
                        className={`flex flex-wrap items-center justify-between gap-3 rounded-flat border px-3 py-2${isCurrent ? " bg-muted" : ""}`}
                      >
                        {isRenaming ? (
                          <span className="flex min-w-0 flex-1 flex-wrap items-center gap-2">
                            <Label htmlFor={`rename-account-${account}`} className="sr-only">
                              {`Rename ${defaultName}`}
                            </Label>
                            <Input
                              id={`rename-account-${account}`}
                              value={renameInput}
                              maxLength={MAX_ACCOUNT_NAME_LENGTH}
                              onChange={(event) =>
                                setRenameInput(event.target.value)
                              }
                              onKeyDown={(event) => {
                                if (isComposingKey(event)) return;
                                if (event.key === "Enter") saveRename();
                                if (event.key === "Escape") {
                                  setRenamingAccount(null);
                                  setRenameError(null);
                                }
                              }}
                              autoFocus
                            />
                            {/* Iter64: maxLength truncated a
                                paste silently. */}
                            {renameInput.length >= MAX_ACCOUNT_NAME_LENGTH && (
                              <span className="text-sm text-muted-foreground">
                                {`Name is at the ${MAX_ACCOUNT_NAME_LENGTH}-character limit.`}
                              </span>
                            )}
                            <Button type="button" onClick={saveRename}>
                              Save name
                            </Button>
                            <Button
                              type="button"
                              variant="secondary"
                              onClick={() => {
                                setRenamingAccount(null);
                                setRenameError(null);
                              }}
                            >
                              Cancel
                            </Button>
                          </span>
                        ) : (
                          <>
                            <span className="flex items-center gap-2 text-base font-medium">
                              {displayName}
                            </span>
                            <span className="flex flex-wrap items-center gap-2">
                              {!isCurrent && (
                                <Button
                                  type="button"
                                  variant="secondary"
                                  aria-label={`Switch to ${displayName}`}
                                  onClick={() => void switchToAccount(account)}
                                  disabled={
                                    isLocked ||
                                    switchingAccount !== null ||
                                    !selectVaultAccount
                                  }
                                >
                                  {switchingAccount === account
                                    ? "Loading…"
                                    : "Switch"}
                                </Button>
                              )}
                              <details>
                                <summary
                                  className="flex min-h-11 cursor-pointer items-center px-2 text-sm font-semibold text-ink"
                                  aria-label={`Actions for ${displayName}`}
                                >
                                  Actions
                                </summary>
                                <span className="flex flex-wrap items-center gap-2 pt-2">
                              <Button
                                type="button"
                                variant="secondary"
                                onClick={() => startRename(account)}
                                disabled={
                                  isLocked ||
                                  renamingAccount !== null ||
                                  !renameVaultAccount
                                }
                              >
                                Rename
                              </Button>
                              {vaultAccounts.length > 1 && (
                                <>
                                <Button
                                  type="button"
                                  id={`wallet-delete-account-${account}`}
                                  variant={isDeleteArmed ? "destructive" : "secondary"}
                                  aria-label={isDeleteArmed ? `Tap again to delete ${displayName}` : `Delete ${displayName}`}
                                  onClick={(event) => void deleteAccount(account, event)}
                                  disabled={
                                    isLocked ||
                                    deletingAccount !== null ||
                                    !deleteVaultAccount
                                  }
                                >
                                  {deletingAccount === account
                                    ? "Deleting…"
                                    : isDeleteArmed
                                      ? "Tap again to delete"
                                      : "Delete"}
                                </Button>
                                {isDeleteArmed && (
                                  <Button
                                    type="button"
                                    variant="secondary"
                                    onClick={() => {
                                      setArmedDeleteAccount(null);
                                      setArmNote('Confirmation cancelled.');
                                      // Iter15: Keep unmounts; return focus.
                                      document.getElementById(`wallet-delete-account-${account}`,)?.focus();
                                    }}
                                  >
                                    Keep
                                  </Button>
                                )}
                                </>
                              )}
                                </span>
                              </details>
                            </span>
                          </>
                        )}
                      </li>
                    );
                  })}
                </ul>
                {vaultAccounts.length === 1 && (
                  <p className="text-sm text-muted-foreground">
                    Delete the wallet in{" "}
                    <Link
                      to="/security"
                      className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
                    >
                      Security settings
                    </Link>{" "}
                    to remove it.
                  </p>
                )}
                {switchError && (
                  <p role="alert" className="text-base text-destructive">
                    {switchError}
                  </p>
                )}
                {renameError && (
                  <p role="alert" className="text-base text-destructive">
                    {renameError}
                  </p>
                )}
                {deleteStatus && (
                  <p role="status" className="text-sm text-muted-foreground">
                    {deleteStatus}
                  </p>
                )}
                {deleteError && (
                  <p role="alert" className="text-base text-destructive">
                    {deleteError}
                  </p>
                )}
              </div>

              {/* Polish F2 (S3 W4, S4 I-25): plain-language labels —
                  "HD" is gone, each field carries a one-line hint
                  under the group — and the fields stack on a phone so
                  the label sits directly above its control, with one
                  Apply for both, said plainly. Side by side from sm
                  up, where it already read clearly. */}
              {/* Lane G: addresses and public keys are reference
                  material, not daily actions — they sit behind one
                  Advanced disclosure so accounts, create and
                  watch-only stay the visible page. Everything stays
                  reachable in one tap. */}
              <details
                className="rounded-flat-lg border border-border bg-paper p-4"
                open={advancedOpen}
                onToggle={(event) => setAdvancedOpen(event.currentTarget.open)}
              >
                <summary className="cursor-pointer text-base font-semibold text-ink min-h-11 py-3.5">
                  Advanced — addresses and public keys
                </summary>
                {advancedOpen && isLocked ? (
                <p className="pt-2 text-sm text-muted-foreground">
                  Locked —{' '}
                  <Link to="/lock" className="-mx-1 inline-flex min-h-11 items-center px-1 font-medium text-link underline underline-offset-4">
                    Unlock
                  </Link>{' '}
                  to see addresses and public keys.
                </p>
                ) : advancedOpen ? (
                <div className="space-y-3 pt-2">
              <div className="space-y-2">
                {/* S3-02: the number fields get a heading of their own
                    and a status line naming the account they show —
                    display name beside its 0-based number, so "0"
                    is never a guess: it is the first account, and
                    the first address for it (hint below, unchanged). */}
                <h2 className="font-semibold">Account and address numbers</h2>
                <div className="flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-end">
                  <div className="space-y-2">
                    <Label htmlFor="vault-account">Account</Label>
                    <Input
                      id="vault-account"
                      onWheel={(event) => event.currentTarget.blur()}
                      type="number"
                      inputMode="numeric"
                      min={0}
                      step={1}
                      value={accountInput}
                      onChange={(event) => { setAccountInput(event.target.value); setAccountError(null); }}
                      disabled={isDeriving}
                      width="sm"
                    />
                  </div>
                  <div className="space-y-2">
                    <Label htmlFor="vault-index">
                      Receiving address number
                    </Label>
                    <Input
                      id="vault-index"
                      onWheel={(event) => event.currentTarget.blur()}
                      type="number"
                      inputMode="numeric"
                      min={0}
                      step={1}
                      value={indexInput}
                      onChange={(event) => { setIndexInput(event.target.value); setAccountError(null); }}
                      disabled={isDeriving}
                      width="sm"
                    />
                  </div>
                  <Button
                    type="button"
                    onClick={() => void applyVaultAccount()}
                    disabled={isDeriving}
                  >
                    {isDeriving ? "Loading…" : "Apply"}
                  </Button>
                </div>
                <p className="text-sm text-muted-foreground">0 = first.</p>
              </div>
              {accountError && (
                <p role="alert" className="text-base text-destructive">
                  {accountError}
                </p>
              )}

              <h2 className="font-semibold">Addresses for this account</h2>
              {isLocked ? (
                <p className="text-sm text-muted-foreground">
                  Locked —{' '}
                  <Link to="/lock" className="-mx-1 inline-flex min-h-11 items-center px-1 font-medium text-link underline underline-offset-4">
                    Unlock
                  </Link>
                  .
                </p>
              ) : null}
              {/* S3-03: each chain is one full-width Row — logo +
                  name, mono address, copy button — grouped in a
                  bordered row instead of a bare definition list, so
                  the four chains scan as four equal rows and the
                  copy target is always beside its address. */}
              <ul className="space-y-2">
                {chains.map(({ id, name }) => {
                  const address = vaultAddresses[id]?.[0];
                  return (
                    <li
                      key={id}
                      className="flex flex-wrap items-center gap-x-3 gap-y-2 rounded-flat border px-3 py-3"
                    >
                      <span className="flex items-center gap-2 text-base font-semibold">
                        <ChainLogo chain={id} />
                        {name}
                      </span>
                      <code className="min-w-0 flex-1 basis-48 break-all text-sm">
                        {address ?? "—"}
                      </code>
                      {address !== undefined && (
                        <CopyButton
                          value={address}
                          label={`Copy ${name} address`}
                        />
                      )}
                    </li>
                  );
                })}
              </ul>
              <p className="text-sm text-muted-foreground">
                <Link
                  to="/assets"
                  className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
                >
                  All assets
                </Link>
              </p>
              {/* Bug-hunt v2 (V2): the address book had no entry point
                  on mobile — only the desktop sidebar linked it. This
                  is the one-tap path: header "Account 1 ›" → Wallets →
                  Address book. */}
              <p className="text-sm text-muted-foreground">
                <Link
                  to="/address-book"
                  className="font-medium text-link underline underline-offset-4 py-3.5 -my-3.5"
                >
                  Address book
                </Link>
              </p>

              <div className="space-y-3">
                <h2 className="font-semibold">
                  Public keys for your bot
                </h2>
                {/* Lane 5: the 95-row key list used to render in full
                    and make this page ~18,000 px tall on a phone,
                    burying the watch-only section below it. The keys
                    are a bot power feature; they collapse into a
                    disclosure. Everything inside is unchanged. */}
                <details
                  className="rounded-flat-lg border border-border bg-paper p-4"
                  open={exportOpen}
                  onToggle={(event) => setExportOpen(event.currentTarget.open)}
                >
                  <summary className="cursor-pointer text-base font-semibold text-ink min-h-11 py-3.5">
                    Show keys
                  </summary>
                  {exportOpen ? (
                  <>
                  {/* Polish F2 (S4 I-26): the explainer lived on the
                      main screen as a five-line wall; it now sits
                      inside this disclosure, same words, shown only to
                      someone opening the keys. */}
                  <p className="mt-3 text-sm text-muted-foreground">
                    A bot can derive receiving addresses and see balances
                    and history, but never spend. Share only with systems
                    you trust. Solana and TON: use the address itself.
                  </p>
                  {/* Merge (Lane 5 + Lane 6): Lane 6's search lives
                      inside Lane 5's disclosure, so the 95-row list is
                      collapsed until asked for and searchable once open. */}
                  <div className="mt-3 space-y-2">
                    <Label htmlFor="export-chain-search" className="sr-only">
                      Search chains
                    </Label>
                    <Input
                      id="export-chain-search"
                      type="search"
                      enterKeyHint="search"
                      placeholder="Name, symbol or chain ID"
                      value={exportQuery}
                      onChange={(event) => setExportQuery(event.target.value)}
                      autoComplete="off"
                    />
                  </div>
                  {exportVisible.length === 0 ? (
                    <p className="text-sm text-muted-foreground">
                      No chains match &ldquo;{exportNeedle}&rdquo;.
                    </p>
                  ) : (
                  <ul className="mt-3 space-y-2">
                  {exportVisible.map(({ id, name }) => {
                    // 1A-F36: only the xpub chains have an account
                    // path; every other chain (TON/SOL and the
                    // fully-hardened Ed25519 chains, Polkadot/Tezos/
                    // Hedera included) shows its address path, and
                    // accountPathFor throws for them, so it is only
                    // called for xpub chains below.
                    const isSingleAddress = id === "ton" || id === "sol" || !hasExtendedPublicKeyAccount(id);
                    const shown = shownKeys[id];
                    // TON/SOL have no xpub: the vault address itself
                    // is what the bot uses (and what gets the
                    // identicon, Lane P2-C M6).
                    const singleAddress = vaultAddresses[id]?.[0];
                    return (
                      <li
                        key={id}
                        className="space-y-2 rounded-flat border px-3 py-2"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-3">
                          <span className="flex items-center gap-2 text-base font-medium">
                            <ChainLogo chain={id} />
                            {name}
                          </span>
                          {!isSingleAddress && !shown && (
                            <Button
                              type="button"
                              variant="secondary"
                              onClick={() => void showExtendedKey(id)}
                              disabled={
                                loadingKey !== null ||
                                !exportAccountExtendedPublicKey
                              }
                            >
                              {loadingKey === id
                                ? "Loading…"
                                : "Show key"}
                            </Button>
                          )}
                          {!isSingleAddress && shown && (
                            <Button
                              type="button"
                              variant="secondary"
                              onClick={() => void copyExtendedKey(id)}
                            >
                              {copiedChain === id ? "Copied" : "Copy"}
                            </Button>
                          )}
                        </div>
                        <p className="text-sm text-muted-foreground">
                          <code>
                            {isSingleAddress
                              ? pathFor(id, vaultAccount.account, 0)
                              : accountPathFor(id, vaultAccount.account)}
                          </code>
                          {isSingleAddress
                            ? " — no extended public key. Use the address."
                            : " — bot derives receiving addresses from this path."}
                        </p>
                        {isSingleAddress ? (
                          singleAddress !== undefined ? (
                            <span className="flex items-center gap-2 rounded-flat bg-muted p-3">
                              {/* Lane P2-C (M6): TON/SOL have no xpub —
                                  the address itself is what the bot
                                  uses, so it gets its identicon. */}
                              <AddressIdenticon
                                address={singleAddress}
                                size={24}
                              />
                              <code className="min-w-0 flex-1 break-all text-sm text-balance">
                                {singleAddress}
                              </code>
                              {/* Polish F2 (S4 I-24): same copy
                                  affordance as the address list above. */}
                              <CopyButton
                                value={singleAddress}
                                label={`Copy ${name} address`}
                              />
                            </span>
                          ) : (
                            <code className="block break-all rounded-flat bg-muted p-3 text-sm">
                              —
                            </code>
                          )
                        ) : shown ? (
                          <code className="block break-all rounded-flat bg-muted p-3 text-sm text-balance">
                            {shown}
                          </code>
                        ) : null}
                      </li>
                    );
                  })}
                </ul>
                )}
                {exportError && (
                  <p role="alert" className="mt-3 text-base text-destructive">
                    {exportError}
                  </p>
                )}
                  </>
                  ) : null}
                </details>
              </div>
                </div>
                ) : null}
              </details>
            </>
          )}
        </CardContent>
      </Card>
      ) : null}

      {/* S1: watch-only wallets stack below the vault card in the
          single column at every width - no right rail. */}
      {hasWallets ? (
      <div className="space-y-4">
        <div className="space-y-4">
          <h2 className="font-semibold">Watch-only wallets</h2>
          <p className="text-sm text-muted-foreground">Cannot send.</p>
          {/* S1: the imported-wallet cards stack in one column at
              every width (space-y-4, no grid class). */}
          <ul className="space-y-4">
          {(() => {
            // Lane 5: one import is one card. A plain 0x address fans
            // out to 64 chains, and the old code rendered a full Card
            // per chain — one watched address was 59 cards tall, and
            // the section sat at y=17,628 on a 390 px phone. The group
            // keeps the same per-chain balance (same component, same
            // fetch) as one compact row each, with the same per-chain
            // "Forget stored key" control and the same truncated value.
            const groups: Record<
              string,
              { id: ChainId; name: string; wallet: WatchOnlyWallet }[]
            > = {};
            for (const { id, name } of watchChains) {
              const wallet = xpubs[id];
              if (!wallet) continue;
              (groups[wallet.xpub] ??= []).push({ id, name, wallet });
            }
            return Object.entries(groups).map(([value, entries]) => {
              const first = entries[0];
              if (first === undefined) return null;
              // The stored value keeps its 12+8 truncation (not the
              // shared 6+4 shortenAddress): the tests pin the longer
              // prefix, and a stored key needs more than 6 chars to
              // tell two imports apart.
              const shortXpub = `${value.slice(0, 12)}…${value.slice(-8)}`;
              return (
                <li key={value}>
                  <Card>
                    <CardHeader>
                      {/* Merge (Lane 5 + Lane 6): Lane 5's grouped card,
                          with Lane 6's Watch-only badge on the group, so
                          the label is visible without scrolling to the
                          section heading. */}
                      <div className="flex items-center gap-2">
                        <CardTitle>
                          {first.wallet.label || 'Unlabelled wallet'}
                        </CardTitle>
                      </div>
                    </CardHeader>
                    <CardContent className="space-y-3">
                      <span className="sr-only">
                        Stored public key or address:{' '}
                      </span>
                      {/* Lane P2-C (M6): the identicon pairs the stored
                          value — but only when it IS an address (a
                          plain-address import, or TON/SOL, whose
                          stored value is always the address). An
                          extended public key is not an address and
                          gets no identicon. */}
                      {watchOnlyValueKind(first.id, value) === 'address' ? (
                        <span className="flex items-start gap-2">
                          <AddressIdenticon address={value} size={24} />
                          <code className="min-w-0 flex-1 break-all text-sm">
                            {shortXpub}
                          </code>
                        </span>
                      ) : (
                        <code className="block break-all text-sm">
                          {shortXpub}
                        </code>
                      )}
                      {/* Watch-only display programme (audit F11): the
                          per-chain rows sit behind a disclosure — one
                          import used to be 59 rows tall — and the 59
                          per-chain "Forget stored key" buttons are
                          gone. Forgetting is one two-tap control per
                          card, below. 1B-F24: the rows render only
                          once the disclosure is opened, so a closed
                          disclosure fetches no balances. */}
                      <details
                        open={openBalances[value] === true}
                        onToggle={(event) => {
                          // Read open now: the updater below runs after
                          // the event, when currentTarget is null.
                          const isOpen = event.currentTarget.open;
                          setOpenBalances((prev) => ({
                            ...prev,
                            [value]: isOpen,
                          }));
                        }}
                      >
                        <summary className="cursor-pointer text-sm font-semibold min-h-11 py-3.5">
                          {`${entries.length} chain${entries.length === 1 ? '' : 's'} — show balances`}
                        </summary>
                        {openBalances[value] === true ? (
                        <ul className="mt-2 divide-y rounded-flat-sm border border-ink bg-paper">
                          {entries.map(({ id, name, wallet }) => {
                            // The watched address is the first derived
                            // address for the entry (for an address entry
                            // that IS the address; for an xpub entry its
                            // first derived address) — the same address
                            // the refresh path reads. Older mocked
                            // contexts may not provide addresses; fall
                            // back to the stored value.
                            const watchedAddress =
                              addresses[id]?.[0]?.address ?? wallet.xpub;
                            return (
                              <li
                                key={id}
                                className="px-3 py-2"
                              >
                                <div className="flex items-start gap-3">
                                  <ChainLogo chain={id} size={32} />
                                  <p className="min-w-0 flex-1 text-base font-semibold">
                                    {name}
                                  </p>
                                </div>
                                <div className="mt-1">
                                  <WatchOnlyBalance
                                    chain={id}
                                    address={watchedAddress}
                                    priceEntry={pricesState.entries[id]}
                                  />
                                </div>
                              </li>
                            );
                          })}
                        </ul>
                        ) : null}
                      </details>
                      <span className="flex flex-wrap gap-2">
                      <Button
                        type="button"
                        id={`wallet-forget-${value}`}
                        variant={forgetWalletArmed === value ? "destructive" : "secondary"}
                        onClick={(event) => {
                          if (
                            forgetWalletArmed === value &&
                            isDoubleTap(event)
                          ) {
                            return;
                          }
                          if (forgetWalletArmed !== value) {
                            // Iter15: one arm at a time (see create).
                            setConfirmCreateCount(null);
                            setArmedDeleteAccount(null);
                            setForgetAllArmed(false);
                            setForgetWalletArmed(value);
                            return;
                          }
                          for (const { id } of entries) removeXpub(id);
                          setForgetWalletArmed(null);
                        }}
                      >
                        {forgetWalletArmed === value
                          ? 'Tap again to forget this wallet'
                          : 'Forget this wallet'}
                      </Button>
                      {forgetWalletArmed === value && (
                        <Button
                          type="button"
                          variant="secondary"
                          onClick={() => {
                            setForgetWalletArmed(null);
                            setArmNote('Confirmation cancelled.');
                            // Iter15: Keep unmounts; return focus.
                            document.getElementById(`wallet-forget-${value}`)?.focus();
                          }}
                        >
                          Keep
                        </Button>
                      )}
                      </span>
                    </CardContent>
                  </Card>
                </li>
              );
            });
          })()}
          </ul>
        </div>
      {/* Polish F2 (S3 W3, S4 I-27): the footnote was a six-line wall
          restating the xpub paragraph; three short sentences now —
          what is stored, what is never stored, and the one caveat
          that matters (a copy cannot be revoked). */}
      <p className="text-sm text-muted-foreground">
        {
          "An extended public key lets its holder track this account's addresses, balances and history, but can never spend."
        }{' '}
        Only the public key is stored — no phrase or private key is
        stored. Forgetting cannot revoke a copy already taken.
      </p>

      {hasWallets && (
        <span className="flex flex-wrap gap-2">
        <Button
          type="button"
          id="wallet-forget-all"
          variant={forgetAllArmed ? "destructive" : "secondary"}
          onClick={(event) => {
            if (forgetAllArmed && isDoubleTap(event)) return;
            if (!forgetAllArmed) {
              // Iter15: one arm at a time (see create).
              setConfirmCreateCount(null);
              setArmedDeleteAccount(null);
              setForgetWalletArmed(null);
              setForgetAllArmed(true);
              return;
            }
            for (const { id } of watchChains) removeXpub(id);
            setForgetAllArmed(false);
          }}
        >
          {forgetAllArmed
            ? 'Tap again to forget all stored keys'
            : 'Forget all stored keys'}
        </Button>
        {forgetAllArmed && (
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              setForgetAllArmed(false);
              setArmNote('Confirmation cancelled.');
              // Iter15: Keep unmounts; return focus.
              document.getElementById('wallet-forget-all')?.focus();
            }}
          >
            Keep
          </Button>
        )}
        </span>
      )}
      </div>
      ) : null}
    </section>
  );
}
