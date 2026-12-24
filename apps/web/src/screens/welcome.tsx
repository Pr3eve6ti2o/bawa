import { Link } from "react-router";
import { Button } from "../ui/components/button";
import { BawaIcon } from "../ui/components/icons";
import { listImportedPrivateKeys } from "../wallet/private-key-import";

// Owner 2026-12-24: text up, logo and description filling the page,
// buttons down — restoring the hero (wallet + coins logo, description)
// and the Create/Import card descriptions removed in the text diet,
// in the current clean style.
export function WelcomeScreen() {
  const importedKeys = listImportedPrivateKeys();
  return (
    <section
      aria-labelledby="welcome-title"
      className="mx-auto flex min-h-[calc(100dvh-16rem)] w-full max-w-[480px] flex-col justify-between gap-3 pb-2 desktop:min-h-[calc(100dvh-12rem)] desktop:pb-0"
    >
      <div className="space-y-2">
        <div aria-hidden="true" className="flex items-end gap-3 text-ink">
          <BawaIcon name="wallet" className="size-11" />
          <BawaIcon name="coins" className="size-8" />
        </div>
        <h1
          id="welcome-title"
          className="text-3xl font-bold leading-9 tracking-tight text-ink"
        >
          Welcome to Bawa
        </h1>
        <p className="text-base leading-6 text-muted-foreground">
          One recovery phrase for 95 chains. Keys stay on this
          device. No account, no reset.
        </p>
        <p className="text-base leading-6 text-muted-foreground">
          Real balances and live prices, receiving QR codes, and
          watch-only viewing.
        </p>
      </div>

      {importedKeys.length > 0 ? (
        <div className="space-y-2 rounded-flat-lg border border-ink bg-paper p-4">
          <p className="text-base font-semibold text-ink">
            Imported private key{importedKeys.length === 1 ? '' : 's'} on
            this device
          </p>
          {importedKeys.map((row) => (
            <p
              key={row.address}
              className="break-all font-mono text-xs text-muted-foreground"
            >
              {row.address}
            </p>
          ))}
          <p className="text-sm leading-5 text-muted-foreground">
            No recovery-phrase wallet yet. Send from the key, copy its
            address or remove it in Wallets.
          </p>
          <Button asChild variant="secondary" className="w-full">
            <Link to="/wallets">Open Wallets</Link>
          </Button>
        </div>
      ) : null}

      <div className="space-y-4">
        <div className="space-y-3">
          <div className="space-y-3 rounded-flat-lg border border-ink bg-paper p-3.5">
            <div className="space-y-1">
              <h2 className="text-base font-semibold text-ink">
                Create a wallet
              </h2>
              <p className="text-sm leading-5 text-muted-foreground">
                One phrase for 95 chains. Set a password, write down
                24 words — the only way back.
              </p>
            </div>
            <Button asChild size="lg" className="w-full">
              <Link to="/create-wallet">Create a wallet</Link>
            </Button>
          </div>
          <div className="space-y-3 rounded-flat-lg border border-ink bg-paper p-3.5">
            <div className="space-y-1">
              <h2 className="text-base font-semibold text-ink">
                Import a wallet
              </h2>
              <p className="text-sm leading-5 text-muted-foreground">
                Restore from a phrase, or watch any wallet from its
                public address.
              </p>
            </div>
            <Button asChild variant="secondary" size="lg" className="w-full">
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
          </div>
        </div>

        <p className="text-center text-sm leading-5 text-muted-foreground">
          <Link
            to="/import-wallet?mode=watch-only"
            className="font-medium text-ink underline underline-offset-4 py-3.5 -my-3.5"
          >
            Watch a wallet
          </Link>
          {' '}— see balances without keys.
        </p>
      </div>
    </section>
  );
}
