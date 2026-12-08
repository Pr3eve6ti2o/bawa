import { useId, useMemo, useState, type FormEvent } from "react";
import { Link, useLocation, useNavigate } from 'react-router';
import { Button } from "../ui/components/button";
import {
  Card,
  CardContent,
  CardHeader,
} from "../ui/components/card";
import { Input } from "../ui/components/input";
import { Label } from "../ui/components/label";
import { BawaIcon } from "../ui/components/icons";
import {
  humanReasonMessage,
  useWallet,
} from '../state/wallet-context';

const RETURN_TO_KEY = "bawa-lock-return-to";
const VALIDATION_ORIGIN = "https://bawa.invalid";

// A redirect target must not contain a backslash, a C0 control character
// (U+0000–U+001F) or DEL (U+007F): any of them can smuggle a different
// destination past the origin check. Written as a character-code scan
// rather than a regex: the no-control-regex lint rule forbids control
// characters (and their escapes) in regular expressions.
function hasUnsafeRedirectChar(value: string): boolean {
  for (const ch of value) {
    const code = ch.charCodeAt(0);
    if (ch === "\\" || code <= 0x1f || code === 0x7f) return true;
  }
  return false;
}

function safeReturnTo(candidate: unknown): string | null {
  // React Router state may contain either a path or a Location-like object.
  if (
    typeof candidate === "object" &&
    candidate !== null &&
    "pathname" in candidate
  ) {
    if (typeof candidate.pathname !== "string") return null;

    const search =
      "search" in candidate && typeof candidate.search === "string"
        ? candidate.search
        : "";
    const hash =
      "hash" in candidate && typeof candidate.hash === "string"
        ? candidate.hash
        : "";

    candidate = `${candidate.pathname}${search}${hash}`;
  }

  if (
    typeof candidate !== "string" ||
    !candidate.startsWith("/") ||
    candidate.startsWith("//") ||
    hasUnsafeRedirectChar(candidate)
  ) {
    return null;
  }

  try {
    const url = new URL(candidate, VALIDATION_ORIGIN);
    const pathname = decodeURIComponent(url.pathname);

    if (
      url.origin !== VALIDATION_ORIGIN ||
      url.pathname.startsWith("//") ||
      pathname.startsWith("//") ||
      hasUnsafeRedirectChar(pathname) ||
      pathname.replace(/\/+$/, "").toLowerCase() === "/lock"
    ) {
      return null;
    }

    return `${url.pathname}${url.search}${url.hash}`;
  } catch {
    return null;
  }
}

function readStoredReturnTo(): string | null {
  try {
    return window.sessionStorage.getItem(RETURN_TO_KEY);
  } catch {
    return null;
  }
}

function vaultErrorMessage(error: unknown): string {
  const fallback = "Unable to unlock your wallet. Please try again.";
  // Phase 4 (3B F24): the raw unlock error never reaches the user —
  // adapter/indexer wording is mapped to the human message, and an
  // unmapped message falls back to the generic line.
  const map = (raw: string): string =>
    humanReasonMessage(raw, 'general') || fallback;
  if (typeof error === "string" && error) return map(error);

  if (typeof error === "object" && error !== null) {
    if (
      "message" in error &&
      typeof error.message === "string" &&
      error.message
    ) {
      return map(error.message);
    }

    if ("error" in error) {
      if (typeof error.error === "string" && error.error) {
        return map(error.error);
      }

      if (error.error instanceof Error && error.error.message) {
        return map(error.error.message);
      }
    }
  }

  return fallback;
}

function PadlockDoodle() {
  const sunClipId = `lock-sun-${useId().replace(/:/g, "")}`;

  return (
    <svg
      width={64}
      height={64}
      viewBox="0 0 64 64"
      className="text-ink"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
      style={{ display: "block", margin: "0 auto 0.75rem" }}
    >
      <defs>
        <clipPath id={sunClipId} clipPathUnits="userSpaceOnUse">
          <path
            d="M24 27.5 L23.5 19 C23 14 26.5 11 31.5 11.5 C36.5 11 40 14.5 39.5 20 L40 27.5 Z"
            fill="currentColor"
            stroke="none"
          />
        </clipPath>
      </defs>

      {/* Use the D1 Sun utility for the clipped fill, without duplicating its colour. */}
      <foreignObject
        x={0}
        y={0}
        width={64}
        height={64}
        clipPath={`url(#${sunClipId})`}
      >
        <div
          className="bg-sun"
          style={{ width: "100%", height: "100%" }}
        />
      </foreignObject>

      <path d="M19 28 L18.5 19 C18 11 24 6 31 7 C39 6.5 45 13 44 21 L44.5 28" />
      <path d="M16 28.5 L47 27.5 Q50 28 49.5 32 L50 50 Q49 54 45 53.5 L16 54.5 Q12 54 12.5 50 L12 32 Q12 28 16 28.5 Z" />
      <path d="M34 38.5 C34.4 42 28 42.2 28.4 38.3 C28.1 34.8 34 34.6 34 38.5 Z M31 41.5 L30.5 47" />
    </svg>
  );
}

// U2b (§5.9): the unlock error used to wear bg-coral — the primary
// button's colour, full-width and rounded — so a failure like
// "Please try again later." read as a second primary button. An error
// is a status message, not an action: plain destructive text, no
// background, no border, no button shape. (The message itself is the
// humanReasonMessage fallback, wallet-context.tsx — correct
// behaviour, only the presentation was wrong.)
function UnlockError({ message }: { message: string }) {
  return (
    <p
      id="lock-error"
      role="alert"
      className="text-base text-destructive"
      style={{ margin: 0, lineHeight: 1.5 }}
    >
      {message}
    </p>
  );
}

export function LockScreen() {
  const {
    unlockVault,
    vaultState,
    // Screens mocked in tests may omit this; only an explicit false
    // means "no password" — a password vault is the safe default.
    vaultHasPassword = true,
  } = useWallet();
  const location = useLocation();
  const navigate = useNavigate();

  const [password, setPassword] = useState("");
  // Deep Audit 2 (C U1): show/hide toggle for the unlock password,
  // so a mistyped password can be checked before submitting (the
  // API key section already has this pattern).
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [isUnlocking, setIsUnlocking] = useState(false);

  const noVault = vaultState === "no-vault";
  // A vault with no password never locks: there is no password to type
  // and no lock state. Landing here (e.g. a saved link) offers a plain
  // "open" step instead of a password form — and says so.
  const noPassword = !noVault && !vaultHasPassword;

  const returnTo = useMemo(() => {
    const state = location.state as { from?: unknown } | null;

    return (
      safeReturnTo(new URLSearchParams(location.search).get("from")) ??
      safeReturnTo(state?.from) ??
      safeReturnTo(readStoredReturnTo()) ??
      "/"
    );
  }, [location.search, location.state]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isUnlocking || noVault) return;

    setError(null);
    setIsUnlocking(true);

    try {
      // A passwordless vault opens with the empty password; a password
      // vault with the typed one.
      const result: unknown = await unlockVault(
        noPassword ? "" : password,
      );

      if (
        result === false ||
        (typeof result === "object" &&
          result !== null &&
          (("ok" in result && result.ok === false) ||
            ("success" in result && result.success === false)))
      ) {
        throw result;
      }

      try {
        window.sessionStorage.removeItem(RETURN_TO_KEY);
      } catch {
        // Unavailable session storage must not prevent successful navigation.
      }

      navigate(returnTo, { replace: true });
    } catch (failure) {
      setError(vaultErrorMessage(failure));
      setPassword("");
    } finally {
      setIsUnlocking(false);
    }
  }

  return (
    <div
      className="bg-paper text-ink"
      aria-labelledby="lock-title"
      style={{
        minHeight: "70vh",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        padding: "2rem 1rem",
        boxSizing: "border-box",
      }}
    >
      <Card
       
        style={{ width: "100%", maxWidth: "30rem", boxShadow: "none" }}
      >
        <CardHeader style={{ textAlign: "center" }}>
          <PadlockDoodle />
          {/* Deep-testing fixes (A-07): the page title is an h1 —
              CardTitle renders an h2, so the page had no h1. Same
              classes and inline style as CardTitle, so the look is
              unchanged. */}
          <h1
            id="lock-title"
            className="font-display text-base font-semibold leading-6 text-ink"
            style={{ fontSize: "2.25rem", lineHeight: 1.15 }}
          >
            {noVault
              ? "Set up your wallet"
              : noPassword
                ? "Open your wallet"
                : "Unlock your wallet"}
          </h1>
          <p style={{ lineHeight: 1.5 }}>
            {noVault
              ? 'No vault exists yet.'
              : noPassword
                ? 'This wallet has no password, so there is nothing to unlock. Anyone with this device can open it — set a password in Security settings to lock it.'
                : 'Locked means derived addresses are hidden and signing is unavailable. Watch-only remains usable.'}
          </p>
        </CardHeader>

        <CardContent style={{ display: "grid", gap: "1.25rem" }}>
          {noVault ? (
            <div style={{ display: "grid", gap: "0.75rem" }}>
              <Button asChild variant="primary" size="lg">
                <Link to="/create-wallet">Create a wallet</Link>
              </Button>
              <Button asChild variant="secondary" size="md">
                <Link to="/import-wallet">Import a wallet</Link>
              </Button>
            </div>
          ) : noPassword ? (
            <>
              <form
                onSubmit={handleSubmit}
                aria-busy={isUnlocking}
                style={{ display: "grid", gap: "1.25rem" }}
              >
                {error !== null && <UnlockError message={error} />}

                <Button
                  type="submit"
                  variant="primary"
                  size="md"
                  disabled={isUnlocking}
                >
                  {isUnlocking ? "Opening…" : "Open wallet"}
                </Button>
              </form>

              <p style={{ margin: 0, textAlign: "center", lineHeight: 1.5 }}>
                {/* Lane G1: this was the one sub-44px target in the lock
                    family (266x20). py-3.5 with -my-3.5 expands the
                    inline link's hit area without changing the line
                    height — the Lane 4B pattern. */}
                <Link
                  to="/security"
                  className="text-ink py-3.5 -my-3.5"
                  style={{
                    textDecoration: "underline",
                    textUnderlineOffset: "0.2em",
                  }}
                >
                  Set a password in Security settings
                </Link>
              </p>
            </>
          ) : (
            <>
              <form
                onSubmit={handleSubmit}
                aria-busy={isUnlocking}
                style={{ display: "grid", gap: "1.25rem" }}
              >
                <div style={{ display: "grid", gap: "0.5rem" }}>
                  <Label htmlFor="lock-password">Password</Label>
                  <div style={{ display: "flex", alignItems: "center", gap: "0.5rem" }}>
                    <Input
                      id="lock-password"
                      name="password"
                      type={showPassword ? "text" : "password"}
                      autoComplete="current-password"
                      value={password}
                      onChange={(event) =>
                        setPassword(event.currentTarget.value)
                      }
                      aria-describedby={error !== null ? "lock-error" : undefined}
                      disabled={isUnlocking}
                      required
                      autoFocus
                      className="min-w-0 flex-1"
                    />
                    <button
                      type="button"
                      aria-pressed={showPassword}
                      aria-label={showPassword ? "Hide password" : "Show password"}
                      title={showPassword ? "Hide password" : "Show password"}
                      onClick={() => setShowPassword((current) => !current)}
                      disabled={isUnlocking}
                      style={{
                        display: "flex",
                        minHeight: "44px",
                        minWidth: "44px",
                        alignItems: "center",
                        justifyContent: "center",
                        borderRadius: "10px",
                        border: "1px solid var(--bawa-ink)",
                        background: "var(--bawa-paper)",
                        color: "var(--bawa-ink)",
                      }}
                    >
                      {showPassword ? (
                        <BawaIcon name="eye-off" className="size-5" aria-hidden="true" />
                      ) : (
                        <BawaIcon name="eye" className="size-5" aria-hidden="true" />
                      )}
                    </button>
                  </div>
                </div>

                {error !== null && <UnlockError message={error} />}

                <Button
                  type="submit"
                  variant="primary"
                  size="md"
                  disabled={isUnlocking}
                >
                  {isUnlocking ? "Unlocking…" : "Unlock"}
                </Button>
              </form>

              <p style={{ margin: 0, textAlign: "center", lineHeight: 1.5 }}>
                {/* U2b (§5.9): forgetting the password does NOT restore
                    the wallet — there is no password recovery. Only the
                    seed phrase restores it (docs/vault-design.md). The
                    old link said "Forgotten password? Restore wallet",
                    which read as if forgetting the password restores
                    the wallet. */}
                A forgotten password cannot be recovered — only your seed
                phrase restores the wallet.{' '}
                <Link
                  to="/import-wallet"
                  className="text-ink py-3.5 -my-3.5"
                  style={{
                    textDecoration: "underline",
                    textUnderlineOffset: "0.2em",
                  }}
                >
                  Restore with your seed phrase
                </Link>
              </p>
            </>
          )}

        </CardContent>
      </Card>
    </div>
  );
}
