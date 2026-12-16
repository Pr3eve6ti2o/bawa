import { Component, type ReactNode } from "react";
import { Button } from "../ui/components/button";
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "../ui/components/card";
import { appBasePath } from "../wallet/payment-links";

interface ErrorBoundaryProps {
  children: ReactNode;
  fallbackTitle?: string;
  onError?: (error: { message: string }) => void;
}

interface ErrorBoundaryState {
  hasError: boolean;
  chunkError: boolean;
}

// Launch-loop-again iter20: a lazy route chunk that fails to load
// (offline first visit to an unvisited route — the service worker
// precaches only the boot path — or a stale tab whose chunk was
// replaced by a republish) rejects the React.lazy promise, and
// React caches that rejection: the old Retry reset remounted the
// same poisoned lazy and crashed again even back online. Chunk
// failures therefore get their own copy and a Retry that reloads
// the page, which fetches a fresh shell and fresh chunks.
export function isChunkLoadError(error: unknown): boolean {
  const message =
    error instanceof Error
      ? error.message
      : typeof error === "string"
        ? error
        : "";
  return /failed to fetch dynamically imported module|importing a module script failed|chunkloaderror|loading chunk|dynamically imported module/i.test(
    message,
  );
}

const CHUNK_ERROR_MESSAGE =
  "This page could not load. You may be offline, or a newer version of Bawa is available. Your keys and funds are unaffected, and nothing was sent. Reconnect, then retry.";

const SAFE_ERROR_MESSAGE = "Something went wrong while displaying this page. Your keys and funds are unaffected, and nothing was sent.";

// Boundaries catch render errors only, never async refresh failures —
// the refresh path has its own explicit failure state.
export class ErrorBoundary extends Component<
  ErrorBoundaryProps,
  ErrorBoundaryState
> {
  override state: ErrorBoundaryState = { hasError: false, chunkError: false };

  static getDerivedStateFromError(error: unknown): ErrorBoundaryState {
    return { hasError: true, chunkError: isChunkLoadError(error) };
  }

  override componentDidCatch(_error: Error): void {
    // Even an error's message can hold wallet secrets, so report a fixed safe one.
    this.props.onError?.({ message: SAFE_ERROR_MESSAGE });
  }

  private readonly resetError = (): void => {
    if (this.state.chunkError) {
      window.location.reload();
      return;
    }
    this.setState({ hasError: false, chunkError: false });
  };

  override render(): ReactNode {
    if (!this.state.hasError) {
      return this.props.children;
    }

    // L-8: the fallback used to be raw unstyled markup with "Try
    // again" as the only escape — a deterministically crashing screen
    // looped (try, crash, try) with no way out. The app Button (44 px,
    // on-brand) plus a Back to dashboard link, so a crashing screen
    // always has an exit. The link is a plain anchor, not a router
    // Link: the fallback must not depend on the router tree that just
    // crashed. The base path keeps it inside the app on GitHub Pages.
    // Lane G1: the fallback is a centred card now — the lock screen's
    // treatment for a system state. The message stays a plain <p>
    // (the test asserts it) and the title stays an h2 (CardTitle).
    const base = appBasePath();
    return (
      <div
        role="alert"
        className="bg-paper text-ink"
        aria-labelledby="error-boundary-title"
        style={{
          minHeight: "70vh",
          display: "flex",
          alignItems: "center",
          justifyContent: "center",
          padding: "2rem 1rem",
          boxSizing: "border-box",
        }}
      >
        <Card style={{ width: "100%", maxWidth: "30rem", boxShadow: "none" }}>
          <CardHeader style={{ textAlign: "center" }}>
            <CardTitle
              id="error-boundary-title"
              className="font-display"
              style={{ fontSize: "2.25rem", lineHeight: 1.15 }}
            >
              {this.state.chunkError
                ? "This page could not load"
                : (this.props.fallbackTitle ?? "Something went wrong")}
            </CardTitle>
            <p style={{ lineHeight: 1.5 }}>
              {this.state.chunkError ? CHUNK_ERROR_MESSAGE : SAFE_ERROR_MESSAGE}
            </p>
          </CardHeader>
          <CardContent style={{ display: "grid", gap: "1.25rem" }}>
            <Button type="button" onClick={this.resetError}>
              Retry
            </Button>
            <Button type="button" variant="secondary" asChild>
              <a href={base === "" ? "/" : `${base}/`}>Back to dashboard</a>
            </Button>
          </CardContent>
        </Card>
      </div>
    );
  }
}
