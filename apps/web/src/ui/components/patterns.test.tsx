// @vitest-environment jsdom

import { afterEach, describe, expect, it, vi } from "vitest";
import { createRoot } from "react-dom/client";
import { act } from "react-dom/test-utils";
import type { ReactElement } from "react";

import {
  AddressField,
  EmptyState,
  ErrorState,
  PageHeader,
  PasswordField,
  SegmentedControl,
  SettingsRow,
  SettingsSection,
  StatusChip,
  middleTruncate,
} from "./patterns";

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};
const mounted: Array<{ root: ReturnType<typeof createRoot>; div: HTMLDivElement }> = [];

async function mount(node: ReactElement): Promise<HTMLDivElement> {
  const div = document.createElement("div");
  document.body.appendChild(div);
  const root = createRoot(div);
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  mounted.push({ root, div });
  await act(async () => root.render(node));
  return div;
}

afterEach(async () => {
  while (mounted.length > 0) {
    const entry = mounted.pop();
    if (!entry) break;
    await act(async () => entry.root.unmount());
    entry.div.remove();
  }
});

describe("shared UI patterns", () => {
  it("renders a real page heading and one supporting line", async () => {
    const div = await mount(<PageHeader title="Security" description="Lock, backup and keys." />);
    expect(div.querySelector("h1")?.textContent).toBe("Security");
    expect(div.textContent).toContain("Lock, backup and keys.");
  });

  it("groups settings under a heading with status chips", async () => {
    const div = await mount(
      <SettingsSection title="Lock">
        <SettingsRow title="Auto-lock" status={<StatusChip tone="success">On</StatusChip>} />
      </SettingsSection>,
    );
    expect(div.querySelector("h2")?.textContent).toBe("Lock");
    expect(div.textContent).toContain("Auto-lock");
    expect(div.textContent).toContain("On");
  });

  it("segmented control reports selection and arrow-key movement", async () => {
    const onChange = vi.fn();
    const div = await mount(
      <SegmentedControl
        ariaLabel="Asset view"
        value="tokens"
        onChange={onChange}
        options={[
          { value: "tokens", label: "Tokens" },
          { value: "nfts", label: "NFTs" },
        ]}
      />,
    );
    const buttons = div.querySelectorAll("button");
    expect(buttons[0]?.getAttribute("aria-pressed")).toBe("true");
    await act(async () => {
      buttons[0]?.dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowRight", bubbles: true }));
    });
    expect(onChange).toHaveBeenCalledWith("nfts");
  });

  it("middle-truncates addresses while keeping the full value accessible", async () => {
    const value = "0x1234567890abcdef1234567890abcdef12345678";
    expect(middleTruncate(value)).toBe("0x12345678…12345678");
    const div = await mount(<AddressField value={value} />);
    expect(div.querySelector("code")?.getAttribute("aria-label")).toContain(value);
    expect(div.textContent).toContain("Copy");
  });

  it("password field toggles visibility and wires errors", async () => {
    const div = await mount(
      <PasswordField id="vault-password" label="Vault password" error="Password is required." />,
    );
    const input = div.querySelector("input");
    expect(input?.type).toBe("password");
    expect(input?.getAttribute("aria-describedby")).toBe("vault-password-error");
    const toggle = Array.from(div.querySelectorAll("button")).find(
      (button) => button.textContent === "Show",
    );
    await act(async () => toggle?.click());
    expect(div.querySelector("input")?.type).toBe("text");
  });

  it("empty and error states expose one clear action", async () => {
    const retry = vi.fn();
    const div = await mount(
      <>
        <EmptyState title="No NFTs yet" description="Received NFTs will appear here." />
        <ErrorState description="The network did not answer." onRetry={retry} />
      </>,
    );
    expect(div.textContent).toContain("No NFTs yet");
    const button = Array.from(div.querySelectorAll("button")).find(
      (candidate) => candidate.textContent === "Try again",
    );
    await act(async () => button?.click());
    expect(retry).toHaveBeenCalledOnce();
  });
});
