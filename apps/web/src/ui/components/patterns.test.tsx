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
  copyFullValue,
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
    // Batch 10: full value is sr-only text, not aria-label on <code>.
    expect(div.querySelector("code")?.textContent).toContain(value);
    expect(div.textContent).toContain("Copy");
  });

  it("selection-copy of a shortened value carries the whole value (iter72)", async () => {
    const value = "0x1234567890abcdef1234567890abcdef12345678";
    const setData = vi.fn();
    const event = {
      preventDefault: vi.fn(),
      clipboardData: { setData },
    } as unknown as React.ClipboardEvent;
    copyFullValue(value)(event);
    expect(event.preventDefault).toHaveBeenCalledTimes(1);
    expect(setData).toHaveBeenCalledWith("text/plain", value);
    // The AddressField wires the same handler: a copy event on the
    // code element puts the full value, not the shortened form.
    const div = await mount(<AddressField value={value} />);
    const code = div.querySelector("code");
    const copyEvent = new Event("copy", { bubbles: true, cancelable: true });
    Object.defineProperty(copyEvent, "clipboardData", {
      value: { setData },
    });
    setData.mockClear();
    await act(async () => {
      code?.dispatchEvent(copyEvent);
    });
    expect(setData).toHaveBeenCalledWith("text/plain", value);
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

  it("segmented control Home/End jump to first/last enabled option (Batch 10)", async () => {
    const onChange = vi.fn();
    const div = await mount(
      <SegmentedControl
        ariaLabel="Asset view"
        value="tokens"
        onChange={onChange}
        options={[
          { value: "tokens", label: "Tokens" },
          { value: "nfts", label: "NFTs" },
          { value: "activity", label: "Activity", disabled: true },
        ]}
      />,
    );
    const buttons = div.querySelectorAll("button");
    await act(async () => {
      buttons[0]?.dispatchEvent(new KeyboardEvent("keydown", { key: "End", bubbles: true }));
    });
    expect(onChange).toHaveBeenCalledWith("nfts");
    await act(async () => {
      buttons[1]?.dispatchEvent(new KeyboardEvent("keydown", { key: "Home", bubbles: true }));
    });
    expect(onChange).toHaveBeenCalledWith("tokens");
  });

  it("password field merges caller aria-describedby and drops the hint id on error (Batch 10)", async () => {
    const div = await mount(
      <PasswordField
        id="vault-password"
        label="Vault password"
        hint="At least 8 characters."
        error="Password is required."
        aria-describedby="external-note"
      />,
    );
    expect(div.querySelector("input")?.getAttribute("aria-describedby")).toBe(
      "external-note vault-password-error",
    );
  });

  it("segmented control is one tab stop (iter71)", async () => {
    const div = await mount(
      <SegmentedControl
        ariaLabel="Asset view"
        value="nfts"
        onChange={() => {}}
        options={[
          { value: "tokens", label: "Tokens" },
          { value: "nfts", label: "NFTs" },
          { value: "activity", label: "Activity" },
        ]}
      />,
    );
    const buttons = div.querySelectorAll("button");
    expect(buttons[0]?.tabIndex).toBe(-1);
    expect(buttons[1]?.tabIndex).toBe(0);
    expect(buttons[2]?.tabIndex).toBe(-1);
  });

  it("password field warns when Caps Lock is on (iter71)", async () => {
    const div = await mount(
      <PasswordField id="vault-password" label="Vault password" />,
    );
    const input = div.querySelector("input");
    const key = (caps: boolean) => {
      const event = new KeyboardEvent("keydown", {
        key: "A",
        bubbles: true,
      });
      Object.defineProperty(event, "getModifierState", {
        value: (name: string) => caps && name === "CapsLock",
      });
      return event;
    };
    await act(async () => input?.dispatchEvent(key(true)));
    expect(div.textContent).toContain("Caps Lock is on.");
    expect(input?.getAttribute("aria-describedby")).toContain(
      "vault-password-caps-lock",
    );
    await act(async () => input?.dispatchEvent(key(false)));
    expect(div.textContent).not.toContain("Caps Lock is on.");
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
      (candidate) => candidate.textContent === "Retry",
    );
    await act(async () => button?.click());
    expect(retry).toHaveBeenCalledOnce();
  });
});
