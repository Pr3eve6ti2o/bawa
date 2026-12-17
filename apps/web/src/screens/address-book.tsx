// Address book screen (UX-major Lane 5): save, label and manage the
// addresses you send to often, one entry per chain, and pick a saved
// label in Send instead of pasting the address again.
//
// Storage is local only (./address-book.ts, key bawa:address-book:v1):
// labels and public addresses, never secrets, never sent anywhere.
// Entries are only added here, by the user typing or pasting them —
// nothing is ever added from history or from a payment without being
// asked. Every saved address is validated for its chain before it is
// stored (the same validator Send uses), so a saved entry is a
// sendable entry; Send still re-validates when it is picked.
import { useMemo, useRef, useState, type FormEvent, useEffect } from 'react';
import { Link } from 'react-router';
import { useWallet } from '../state/wallet-context';
import { Button } from '../ui/components/button';
import { isDoubleTap } from '../ui/components/double-tap';
import { cleanDisplayText } from '../ui/components/display-text';
import { Card, CardContent, CardHeader, CardTitle } from '../ui/components/card';
import { CopyButton } from '../ui/components/copy-button';
import { AddressIdenticon } from '../ui/components/address-identicon';
import { Input } from '../ui/components/input';
import { Label } from '../ui/components/label';
import { EmptyState, PageHeader, copyFullValue, middleTruncate } from '../ui/components/patterns';
import { ChainSearchSelect, readLastUsedChain } from './chain-search-select';
import { ChainLogo } from './token-logo';
import { chainConfig, SUPPORTED_CHAINS, type ChainId } from '../wallet/chains';
import { validateRecipient } from '../wallet/send';
import { isEvmTxChain } from '../engine/watch-only-families';
import { sameAddress } from '../wallet/identity';
import { identifierSearchMatches, normalizeSearchText, searchTextMatches } from '../wallet/search';
import {
  ADDRESS_BOOK_KEY,
  MAX_ADDRESS_BOOK_ENTRIES,
  mergeAddressBookEntries,
  newAddressBookId,
  readAddressBook,
  writeAddressBook,
  type AddressBookEntry,
} from '../wallet/address-book';

const RECENT_KEY = 'bawa:address-book-recent-chains';

export function AddressBookScreen() {
  // Launch-loop-again iter9: while locked the book is read-only
  // and its entries stay hidden — a device holder must not be
  // able to add a lookalike contact for a later send.
  const { vaultState, enabledChains, setChainEnabled, devnetEnabled } = useWallet();
  const isLocked = vaultState === 'locked';
  const [entries, setEntries] = useState<AddressBookEntry[]>(() => readAddressBook());
  // Launch-loop-again iter10: the typed label/address survive
  // in-app navigation (sessionStorage, cleared while locked).
  const [label, setLabel] = useState(() => {
    // Iter43: a crafted draft could put a number or object
    // into string state and break trim/rendering later.
    // Iter48: bound the raw draft before parsing it.
    try {
      const raw = sessionStorage.getItem('bawa:address-book-draft') ?? '{}';
      if (raw.length > 4_096) return '';
      const value: unknown = JSON.parse(raw).label;
      return typeof value === 'string' && value.length <= 80 ? value : '';
    } catch { return ''; }
  });
  // P1 (Lane S1): the chain starts at the last-used chain.
  const [chain, setChain] = useState<ChainId>(() => readLastUsedChain(SUPPORTED_CHAINS) ?? 'eth');
  const [address, setAddress] = useState(() => {
    try {
      const raw = sessionStorage.getItem('bawa:address-book-draft') ?? '{}';
      if (raw.length > 4_096) return '';
      const value: unknown = JSON.parse(raw).address;
      return typeof value === 'string' && value.length <= 256 ? value : '';
    } catch { return ''; }
  });
  const [editingId, setEditingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  // L-1: which field the error is about — aria-invalid must follow
  // the field, not the form's single error state (an empty-label or
  // max-entries error is not an address error). null = the error is
  // about neither field (e.g. the book is full).
  const [errorField, setErrorField] = useState<'label' | 'address' | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [confirmDeleteId, setConfirmDeleteId] = useState<string | null>(null);
  // Iter16: disarming (Escape, Keep, timeout) is announced too —
  // the armed message must not just vanish for screen readers.
  const [armNote, setArmNote] = useState('');
  // Launch-loop-again iter14: an armed two-tap confirm disarms on
  // Escape and after 8 s, like the devnet pill — a stray later tap
  // must never complete a destructive action armed minutes ago.
  useEffect(() => {
    if (confirmDeleteId === null) return undefined;
    const disarm = () => {
      setConfirmDeleteId(null);
      setArmNote('Remove cancelled.');
    };
    const timer = window.setTimeout(disarm, 8000);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') disarm();
    };
    document.addEventListener('keydown', onKey);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener('keydown', onKey);
    };
  }, [confirmDeleteId]);
  // Repo-survey follow-through Lane 3: search — a book of up to 100
  // entries is not scannable by eye. Matches the label or the
  // address, case-insensitively; an address fragment works too, so
  // pasting the tail of an address finds its entry.
  const [query, setQuery] = useState('');
  useEffect(() => {
    try {
      if (label === '' && address === '') sessionStorage.removeItem('bawa:address-book-draft');
      else sessionStorage.setItem('bawa:address-book-draft', JSON.stringify({ label, address }));
    } catch { /* storage unavailable */ }
  }, [label, address]);
  const visibleEntries = useMemo(() => {
    if (normalizeSearchText(query) === '') return entries;
    // Iter55: the label matches as text, the address as an
    // identifier — a case-variant Solana fragment no longer
    // finds a different saved address.
    return entries.filter(
      (entry) =>
        searchTextMatches(entry.label, query) ||
        identifierSearchMatches(entry.address, query),
    );
  }, [entries, query]);

  function resetForm() {
    setLabel('');
    // C-4: keep the last-used chain — re-picking it after every save
    // was pure friction when adding several addresses on one chain.
    setAddress('');
    setEditingId(null);
  }

  // Iter23: ids kept only in this session because a write was
  // refused (quota). They merge into the next write; every other
  // session entry that storage no longer holds was deleted in
  // another tab and must not be resurrected by a stale save.
  const sessionOnlyIds = useRef<ReadonlySet<string>>(new Set());
  const mergedEntries = () =>
    mergeAddressBookEntries(
      entries.filter((entry) => sessionOnlyIds.current.has(entry.id)),
      readAddressBook(),
    );

  // Iter23: apply the change to the merged stored+session list,
  // never to this tab's possibly stale in-memory list alone.
  function persist(
    update: (current: AddressBookEntry[]) => AddressBookEntry[],
  ): boolean {
    const stored = readAddressBook();
    const next = update(
      mergeAddressBookEntries(
        entries.filter((entry) => sessionOnlyIds.current.has(entry.id)),
        stored,
      ),
    );
    setEntries(next);
    const saved = writeAddressBook(next);
    const storedIds = new Set(stored.map((entry) => entry.id));
    sessionOnlyIds.current = saved
      ? new Set()
      : new Set(
          next
            .filter((entry) => !storedIds.has(entry.id))
            .map((entry) => entry.id),
        );
    return saved;
  }

  // Iter23: follow other tabs — an entry saved or removed there
  // shows here without a reload (and a stale list cannot be the
  // base of the next save).
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key === ADDRESS_BOOK_KEY) {
        setEntries((session) =>
          mergeAddressBookEntries(
            session.filter((entry) =>
              sessionOnlyIds.current.has(entry.id),
            ),
            readAddressBook(),
          ),
        );
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);

  async function handleSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isLocked) return;
    if (isSaving) return;
    // Iter76: a label of only zero-width characters saved as a
    // blank entry, and bidi overrides could reorder the name
    // in the Send picker. The same display cleaner that guards
    // stored and provider text (iter52) now guards the typed
    // label, so what is saved is what is shown.
    const cleanLabel = cleanDisplayText(label, 80);
    const cleanAddress = address.trim();
    if (cleanLabel.length === 0) {
      setError('Add a label.');
      setErrorField('label');
      setNote(null);
      return;
    }
    if (cleanAddress.length === 0) {
      setError('Enter an address.');
      setErrorField('address');
      setNote(null);
      return;
    }
    if (
      editingId === null &&
      mergedEntries().length >= MAX_ADDRESS_BOOK_ENTRIES
    ) {
      setError('Address book full (' + MAX_ADDRESS_BOOK_ENTRIES + '). Remove one first.');
      setErrorField(null);
      setNote(null);
      return;
    }
    setError(null);
    setErrorField(null);
    setNote(null);
    setIsSaving(true);
    try {
      const result = await validateRecipient(chain, cleanAddress);
      if (!result.ok) {
        setError(result.reason);
        setErrorField('address');
        return;
      }
      // P2-A, M1: the address book shares the Send recipient field —
      // a `.eth` name validates to its address, and the book saves
      // the resolved address, never the name. The note says which
      // address was saved, so a name does not silently become a
      // different-looking entry.
      const addressToSave = result.resolvedAddress ?? cleanAddress;
      // L-2: the same chain + address must not be saved twice — the
      // Send picker would show the same address twice with no way to
      // tell them apart. Iteration 54: identity is spelling-aware
      // (hex/bech32/TON forms fold, base58 stays exact), not
      // EVM-only. The entry being edited is excluded, so saving
      // its own unchanged address is not a duplicate.
      const duplicate = mergedEntries().find(
        (entry) =>
          entry.id !== editingId &&
          entry.chain === chain &&
          sameAddress(chain, entry.address, addressToSave),
      );
      if (duplicate !== undefined) {
        setError(
          'That address is already saved as "' + duplicate.label + '".',
        );
        setErrorField('address');
        return;
      }
      // Iter76: two entries may share a label (Alice at two
      // addresses), but the save now says so — the Send picker
      // shows the address beside the label, and the user should
      // know to check it.
      const duplicateLabel = mergedEntries().some(
        (entry) =>
          entry.id !== editingId &&
          entry.label.toLowerCase() === cleanLabel.toLowerCase(),
      );
      const duplicateLabelNote = duplicateLabel
        ? ' Another saved address uses this label — check the address before sending.'
        : '';
      if (editingId !== null) {
        const saved = persist((current) =>
          current.map((entry) =>
            entry.id === editingId
              ? { id: entry.id, label: cleanLabel, address: addressToSave, chain }
              : entry,
          ),
        );
        setNote(
          saved
            ? cleanLabel + ' saved.' + duplicateLabelNote
            : cleanLabel +
                ' not saved on this device — storage is full or blocked. Kept for this session only.',
        );
      } else {
        const entry: AddressBookEntry = {
          id: newAddressBookId(),
          label: cleanLabel,
          address: addressToSave,
          chain,
        };
        const saved = persist((current) => [...current, entry]);
        setNote(
          !saved
            ? cleanLabel +
                ' not saved on this device — storage is full or blocked. Kept for this session only.'
            : result.resolvedAddress !== undefined
              ? cleanLabel + ' saved as ' + addressToSave + '.' + duplicateLabelNote
              : cleanLabel + ' saved.' + duplicateLabelNote,
        );
      }
      resetForm();
    } finally {
      setIsSaving(false);
    }
  }

  function handleEdit(entry: AddressBookEntry) {
    if (isLocked) return;
    setLabel(entry.label);
    setChain(entry.chain);
    setAddress(entry.address);
    setEditingId(entry.id);
    setError(null);
    setNote(null);
    setConfirmDeleteId(null);
  }

  function handleDelete(
    entry: AddressBookEntry,
    event: { detail: number },
  ) {
    if (isLocked) return;
    // Iter75: the second tap of one double-tap gesture must not
    // confirm the remove it just armed (see double-tap).
    if (confirmDeleteId === entry.id && isDoubleTap(event)) return;
    if (confirmDeleteId !== entry.id) {
      setArmNote('');
      setConfirmDeleteId(entry.id);
      return;
    }
    const saved = persist((current) =>
      current.filter((candidate) => candidate.id !== entry.id),
    );
    setConfirmDeleteId(null);
    setArmNote('');
    setNote(
      saved
        ? entry.label + ' removed.'
        : entry.label +
            ' removed for this session only — storage is full or blocked, so it may return after reload.',
    );
    // Launch-loop-again iter15: the row unmounts; move focus to
    // the form instead of dropping it to the page body.
    document.getElementById('address-book-save')?.focus();
    if (editingId === entry.id) resetForm();
  }

  // Deep Audit 5 (Lane F1, E-N9): the "Go to Send" link sat at
  // 811-855 under the sticky nav (content bottom 872 + chrome). The
  // chrome treatment (app.tsx) removes the scroll below the content;
  // these mobile-only cuts move the link itself above the nav top
  // (target ~755 @390). Desktop is untouched.
  return (
    <section className="space-y-4 max-desktop:pb-24" aria-label="Address book">
      <PageHeader title="Address book" />
      {isLocked && (
        <p className="text-sm text-muted-foreground">
          Locked. <Link to="/lock" className="-mx-1 inline-flex min-h-11 items-center px-1 font-medium text-ink underline underline-offset-4">Unlock</Link> to
          see or change your address book.
        </p>
      )}

      {/* Iter20: locked shows the locked copy and the locked list
          only, like Networks — not the full form disabled. */}
      {!isLocked && (
      <Card className="max-desktop:p-3">
        {editingId !== null && (
          <CardHeader>
            <CardTitle>Edit address</CardTitle>
          </CardHeader>
        )}
        <CardContent>
          <form onSubmit={(event) => void handleSave(event)} className="space-y-4 max-desktop:space-y-3">
            <div className="space-y-2 max-desktop:space-y-1">
              <Label htmlFor="address-book-label" className="sr-only">Label</Label>
              <Input
                id="address-book-label"
                className="max-desktop:h-11"
                type="text"
                // Polish F2 (S3 A1, S4 I-28): the "For example: " prefix
                // pushed the placeholder past the field at phone widths
                // and clipped it mid-word. The examples alone fit.
                placeholder="Label"
                value={label}
                disabled={isLocked}
                maxLength={80}
                onChange={(event) => { setLabel(event.target.value); setError(null); setErrorField(null); setNote(null); }}
                autoComplete="off"
                // L-1: only the field the error is about is marked.
                aria-invalid={errorField === 'label'}
                aria-describedby={errorField === 'label' ? 'address-book-error' : undefined}
              />
              {/* Iter17: maxLength silently truncated a pasted long
                  label; name the limit once it is reached. */}
              {label.length >= 80 && (
                <p className="text-sm text-muted-foreground">
                  Label is at the 80-character limit.
                </p>
              )}
            </div>
            <ChainSearchSelect
              chains={SUPPORTED_CHAINS}
              value={chain}
              onChange={(next) => { setChain(next); setError(null); setErrorField(null); setNote(null); }}
              id="address-book-chain"
              recentKey={RECENT_KEY}
              hideLabel
              disabled={isLocked}
            />
            {!devnetEnabled && enabledChains !== undefined && !enabledChains.includes(chain) && (
              <p role="note" className="text-sm text-ink">
                {chainConfig(chain).displayName} is off in Networks, so its balance stays
                hidden on Home and Assets.{' '}
                <button
                  type="button"
                  className="font-medium text-link underline underline-offset-4"
                  disabled={isLocked}
                  onClick={() => setChainEnabled(chain, true)}
                >
                  Turn {chainConfig(chain).displayName} on
                </button>
              </p>
            )}
            <div className="space-y-2 max-desktop:space-y-1">
              <Label htmlFor="address-book-address" className="sr-only">Address</Label>
              <Input
                id="address-book-address"
                className="max-desktop:h-11"
                type="text"
                // Polish F2 (S3 A1, S4 I-28): "Enter an Ethereum address
                // or .eth name" clipped mid-word at phone widths. The
                // chain is already named by the selector above, so the
                // placeholder only needs the shape of what to type.
                placeholder={
                  isEvmTxChain(chain)
                    ? 'Address or .eth name'
                    : chainConfig(chain).displayName + ' address'
                }
                value={address}
                disabled={isLocked}
                onChange={(event) => { setAddress(event.target.value); setError(null); setErrorField(null); setNote(null); }}
                autoComplete="off"
                // L-1: only the field the error is about is marked.
                aria-invalid={errorField === 'address'}
                aria-describedby={errorField === 'address' ? 'address-book-error' : undefined}
              />
            </div>
            {error !== null && (
              <p id="address-book-error" role="alert" className="text-base text-destructive">
                {error}
              </p>
            )}
            {note !== null && (
              // Lane G6 (F2): break-words, not break-all — the note is
              // prose ("… saved to your address book.") and break-all
              // splits words mid-word at 390px; the sibling alerts
              // note showed the same split live. break-words still
              // breaks an overlong token if one ever appears.
              <p role="status" className="break-words text-sm text-muted-foreground">
                {note}
              </p>
            )}
            {/* Launch-loop-again iter15: announce the armed remove. */}
            <span role="status" className="sr-only">
              {confirmDeleteId !== null
                ? 'Remove armed. Tap again to remove, or Keep to cancel.'
                : armNote}
            </span>
            <div className="flex flex-wrap gap-2">
              <Button type="submit" id="address-book-save" size="md" disabled={isSaving || isLocked}>
                {isSaving ? 'Loading…' : editingId === null ? 'Save address' : 'Save changes'}
              </Button>
              {editingId !== null && (
                <Button type="button" variant="secondary" size="md" onClick={resetForm}>
                  Cancel
                </Button>
              )}
            </div>
          </form>
        </CardContent>
      </Card>
      )}

      <div className="space-y-3 max-desktop:space-y-2">
        <h2 className="font-semibold">
          Saved {!isLocked && entries.length > 0 ? '(' + entries.length + ')' : ''}
        </h2>
        {isLocked ? (
          <EmptyState title="Locked" description="Unlock to see saved addresses." />
        ) : entries.length === 0 ? (
          <EmptyState title="No addresses yet" />
        ) : (
          <>
            <div role="search" aria-label="Search saved addresses">
              <Input
                type="search"
                enterKeyHint="search"
                aria-label="Search saved addresses"
                placeholder="Search name or address"
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                autoComplete="off"
              />
            </div>
            {visibleEntries.length === 0 ? (
              <EmptyState
                title="No match"
                action={
                  <Button type="button" variant="secondary" onClick={() => setQuery('')}>
                    Clear search
                  </Button>
                }
              />
            ) : (
              <ul className="space-y-3">
                {visibleEntries.map((entry) => (
                  <li key={entry.id}>
                    <Card>
                      <CardContent className="space-y-2">
                        <span className="flex flex-wrap items-center gap-2">
                          <ChainLogo chain={entry.chain} size={32} />
                          <span className="min-w-0 flex-1">
                            <span className="block font-semibold [overflow-wrap:anywhere]">
                              {entry.label}
                              <span className="font-normal text-muted-foreground">
                                {' · ' + chainConfig(entry.chain).displayName}
                              </span>
                            </span>
                          </span>
                          <CopyButton value={entry.address} label={'Copy ' + entry.label + ' address'} />
                        </span>
                        <span className="flex items-center gap-2 rounded-flat bg-muted p-3">
                          {/* Lane P2-C (M6): the identicon pairs the saved
                              address — the entry is recognisable at a
                              glance, not just by reading hex. */}
                          <AddressIdenticon address={entry.address} size={24} />
                          <code
                            className="min-w-0 flex-1 truncate text-sm"
                            title={entry.address}
                            onCopy={copyFullValue(entry.address)}
                          >
                            <span aria-hidden="true" className="print:hidden">{middleTruncate(entry.address, 12, 8)}</span>
                            {/* Iter72: aria-label on <code> is not
                                reliably announced (the AddressField
                                note); the full value is sr-only
                                text, and selection-copy carries it
                                whole instead of the shortened form. */}
                            <span className="sr-only bawa-print-full">{`Address: ${entry.address}`}</span>
                          </code>
                        </span>
                        <span className="flex flex-wrap gap-2">
                          <Button type="button" variant="secondary" disabled={isLocked} onClick={() => handleEdit(entry)}>
                            Edit
                          </Button>
                          <Button
                            type="button"
                            id={`address-book-remove-${entry.id}`}
                            disabled={isLocked}
                            variant={confirmDeleteId === entry.id ? 'destructive' : 'secondary'}
                            aria-label={confirmDeleteId === entry.id ? `Tap again to remove ${entry.label}` : `Remove ${entry.label}`}
                            onClick={(event) => handleDelete(entry, event)}
                          >
                            {confirmDeleteId === entry.id ? 'Tap again to remove' : 'Remove'}
                          </Button>
                          {confirmDeleteId === entry.id && (
                            <Button
                              type="button"
                              variant="secondary"
                              onClick={() => {
                                setConfirmDeleteId(null);
                                setArmNote('Remove cancelled.');
                                // Iter15: Keep unmounts; return focus
                                // to the Remove button it belongs to.
                                document.getElementById(`address-book-remove-${entry.id}`)?.focus();
                              }}
                            >
                              Keep
                            </Button>
                          )}
                        </span>
                      </CardContent>
                    </Card>
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
      </div>
    </section>
  );
}
