import { Link } from "react-router";
import { Button } from "../ui/components/button";
import { listImportedPrivateKeys } from "../wallet/private-key-import";

// Batch 4: one headline, one line, two equal actions. No hand-drawn
// hero, marker highlight or repeated card headlines; watch-only is a
// quiet tertiary link.
export function WelcomeScreen() {
  // Iteration 6: an imported private key alone is a real holding on
  // this device. The welcome screen must name it and point at
  // Wallets (Send/Remove live there) instead of reading as if
  // nothing was ever imported.
  const importedKeys = listImportedPrivateKeys();
  return (
    <section
      aria-labelledby="welcome-title"
      className="mx-auto flex min-h-[calc(100dvh-16rem)] w-full max-w-[480px] flex-col justify-between gap-6 pb-2 desktop:min-h-[calc(100dvh-12rem)] desktop:pb-0"
    >
      <div className="space-y-2 pt-4">
        <h1
          id="welcome-title"
          className="text-3xl font-bold leading-9 tracking-tight text-ink"
        >
          Welcome to Bawa
        </h1>
        <p className="text-base leading-6 text-muted-foreground">
          One recovery phrase for 95 chains. Keys stay on this
          device. No account and no reset — the phrase is the only
          way back.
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
          <Button asChild size="lg" className="w-full">
            <Link to="/create-wallet">Create a wallet</Link>
          </Button>
          <Button asChild variant="secondary" size="lg" className="w-full">
            <Link to="/import-wallet">Import a wallet</Link>
          </Button>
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
