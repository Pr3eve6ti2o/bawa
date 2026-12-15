import { Link } from "react-router";
import { Button } from "../ui/components/button";

// Batch 4: one headline, one line, two equal actions. No hand-drawn
// hero, marker highlight or repeated card headlines; watch-only is a
// quiet tertiary link.
export function WelcomeScreen() {
  return (
    <section
      aria-labelledby="welcome-title"
      className="mx-auto flex w-full max-w-[480px] flex-col gap-6 max-desktop:pb-24"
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
    </section>
  );
}
