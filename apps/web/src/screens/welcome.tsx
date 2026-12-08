import { Link } from "react-router";
import { Button } from "../ui/components/button";
import { BawaIcon } from "../ui/components/icons";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "../ui/components/card";

// P0 (plan P0-4, Lane B B-2): one headline + one line + two cards. The
// intro essay (three paragraphs), the five-bullet "What this wallet
// does" list and the developer-facing guide paragraph are gone — the
// guide promo lives in docs, not on the wallet home. The mode note is
// gone too: the header pill already says Mainnet / Devnet test mode.
// What stays: the illustration (the style lane owns it), the two cards
// with shorter copy, and the "Watch a wallet" tertiary link.
export function WelcomeScreen() {
  // Deep Audit 5 (Lane F1, E-N9): the "Watch a wallet" link sat at
  // 812-860 under the sticky nav (content bottom 872 + chrome). The
  // chrome treatment (app.tsx) removes the scroll below the content;
  // these mobile-only cuts move the link itself above the nav top
  // (target ~756 @390). Desktop is untouched.
  return (
    <section aria-labelledby="welcome-title" className="mx-auto flex w-full max-w-[480px] flex-col space-y-8 max-desktop:space-y-6 max-desktop:pb-24 lg:max-w-none">
      {/* S1: the hero sits above the Create/Import cards in the single
          column at every width - no side-by-side columns. The
          hand-drawn border stays. */}
      <div className="flex flex-col justify-center rounded-bawa border-2 border-ink bg-paper p-7 text-ink max-desktop:p-4 desktop:p-8">
        <div aria-hidden="true" className="flex items-end gap-3 text-ink">
          <BawaIcon name="wallet" className="size-16 max-desktop:size-12" />
          <BawaIcon name="coins" className="size-10 max-desktop:size-8" />
        </div>
        <h1
          id="welcome-title"
          // S4: the Welcome hero KEEPS Baloo 2 — this screen owns the
          // comic fraction (brief: QR templates / Welcome / at most
          // one small brand touch per screen). The base h1 is Inter
          // since the S4 rescale, so the face is explicit here.
          className="mt-3 font-display text-title-lg font-bold tracking-tight text-ink max-desktop:mt-2"
        >
          Welcome to <span className="bawa-marker">Bawa</span>
        </h1>
        <p className="mt-2 max-w-xl text-base text-ink max-desktop:mt-1">
          One recovery phrase for 87 chains. Your keys never leave this device.
        </p>
      </div>

      <div className="grid gap-4 max-desktop:gap-3">
        <Card tone="card">
          <CardHeader className="px-6 pt-6 max-desktop:pt-4">
            <CardTitle>Create a wallet</CardTitle>
            <CardDescription>
              One phrase for 87 chains. Set a password, write down 24 words.
            </CardDescription>
          </CardHeader>
          <CardContent className="mt-auto px-6 pb-6 max-desktop:pb-4">
            <Button asChild size="lg" className="w-full">
              <Link to="/create-wallet">Create a wallet</Link>
            </Button>
          </CardContent>
        </Card>
        <Card tone="card">
          <CardHeader className="px-6 pt-6 max-desktop:pt-4">
            <CardTitle>Import a wallet</CardTitle>
            <CardDescription>
              Restore from a phrase, or watch any wallet from its public address.
            </CardDescription>
          </CardHeader>
          <CardContent className="mt-auto px-6 pb-6 max-desktop:pb-4">
            <Button asChild variant="secondary" size="md" className="w-full">
              <Link to="/import-wallet">Import a wallet</Link>
            </Button>
          </CardContent>
        </Card>
        {/* Lane 5: Watch-only is the tertiary entry (DESIGN-SYSTEM §6).
            It opens Import straight on the Watch-only tab, so a user
            who only wants to look never has to find the tab. */}
        <p className="px-2 text-center text-base leading-6 text-ink">
          Just want to look?{' '}
          <Link
            to="/import-wallet?mode=watch-only"
            className="font-medium underline underline-offset-4 py-3.5 -my-3.5"
          >
            Watch a wallet
          </Link>{' '}
          from its public address — no wallet needed.
        </p>
      </div>
    </section>
  );
}
