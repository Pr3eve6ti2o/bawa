import { Component, type ReactNode } from "react";
import { Button } from "../ui/components/button";
import { appBasePath } from "../wallet/payment-links";

interface ErrorBoundaryProps {
  children: ReactNode;
  fallbackTitle?: string;
  onError?: (error: { message: string }) => void;
}

interface ErrorBoundaryState {
  hasError: boolean;
}

const SAFE_ERROR_MESSAGE = "Something went wrong while displaying this page.";

// Boundaries catch render errors only, never async refresh failures —
// the refresh path has its own explicit failure state.
export class ErrorBoundary extends Component<
  ErrorBoundaryProps,
  ErrorBoundaryState
> {
  override state: ErrorBoundaryState = { hasError: false };

  static getDerivedStateFromError(_error: unknown): ErrorBoundaryState {
    return { hasError: true };
  }

  override componentDidCatch(_error: Error): void {
    // Even an error's message can hold wallet secrets, so report a fixed safe one.
    this.props.onError?.({ message: SAFE_ERROR_MESSAGE });
  }

  private readonly resetError = (): void => {
    this.setState({ hasError: false });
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
    const base = appBasePath();
    return (
      <div role="alert" className="mx-auto w-full max-w-2xl space-y-4 px-4 py-8">
        <h2>{this.props.fallbackTitle ?? "Something went wrong"}</h2>
        <p className="text-base text-muted-foreground">{SAFE_ERROR_MESSAGE}</p>
        <div className="flex flex-wrap gap-3">
          <Button type="button" onClick={this.resetError}>
            Try again
          </Button>
          <Button type="button" variant="secondary" asChild>
            <a href={base === "" ? "/" : `${base}/`}>Back to dashboard</a>
          </Button>
        </div>
      </div>
    );
  }
}
