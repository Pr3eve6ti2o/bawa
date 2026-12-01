// @vitest-environment jsdom

import { afterEach, describe, expect, it } from "vitest";
import { createRoot } from "react-dom/client";
import { act } from "react-dom/test-utils";
import type { ReactElement } from "react";

import { Button } from "./button";

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

type MountedEntry = {
  root: ReturnType<typeof createRoot>;
  div: HTMLDivElement;
  previous: boolean | undefined;
};

const mountedEntries: MountedEntry[] = [];

async function mount(node: ReactElement): Promise<HTMLDivElement> {
  const div = document.createElement("div");
  document.body.appendChild(div);
  const root = createRoot(div);
  const previous = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  mountedEntries.push({ root, div, previous });
  await act(async () => {
    root.render(node);
  });
  return div;
}

afterEach(async () => {
  while (mountedEntries.length > 0) {
    const entry = mountedEntries.pop();
    if (!entry) break;
    try {
      await act(async () => {
        entry.root.unmount();
      });
    } finally {
      entry.div.remove();
      if (entry.previous === undefined) {
        delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
      } else {
        testGlobal.IS_REACT_ACT_ENVIRONMENT = entry.previous;
      }
    }
  }
});

describe("Button — S4 hover (UI/UX next-phase)", () => {
  it("hovers the primary fill one step darker with a plain hover: class", async () => {
    const div = await mount(<Button>Save</Button>);
    const button = div.querySelector("button");
    expect(button).not.toBeNull();
    // S4: --bawa-coral-dark #F76847, ink on it 4.74:1.
    expect(button?.className).toContain("hover:bg-coral-dark");
    expect(button?.className).toContain("bg-coral");
  });

  it("never uses enabled:hover: — :enabled never matches an <a>", async () => {
    // The first S4 form of the primary hover was
    // `enabled:hover:bg-coral-dark`, which reads fine on a <button>
    // and does nothing on a link: `:enabled` only matches form
    // controls. Button is used asChild on links across 12 screens
    // (Welcome CTA, Import, Receive, Lock, Swap, Send…), so that
    // form left every link-button with no hover at all — proven
    // live on the Welcome CTA (hover computed coral, not
    // coral-dark). The same applied to the secondary's
    // `enabled:hover:bg-sun`, which predated S4.
    const div = await mount(
      <Button asChild>
        <a href="/create-wallet">Create a wallet</a>
      </Button>,
    );
    const link = div.querySelector("a");
    expect(link).not.toBeNull();
    expect(link?.className).toContain("hover:bg-coral-dark");
    expect(link?.className).not.toContain("enabled:hover:bg-coral-dark");
    expect(link?.tagName).toBe("A");
  });

  it("hovers the secondary fill to sun with a plain hover: class", async () => {
    const div = await mount(<Button variant="secondary">Cancel</Button>);
    const button = div.querySelector("button");
    expect(button).not.toBeNull();
    expect(button?.className).toContain("hover:bg-sun");
    expect(button?.className).not.toContain("enabled:hover:bg-sun");
  });
});
