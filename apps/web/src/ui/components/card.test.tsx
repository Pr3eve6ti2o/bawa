// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { createRoot } from "react-dom/client";
import { act } from "react-dom/test-utils";
import { Card, CardContent, CardHeader, CardTitle } from "./card";

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mountCard() {
  const div = document.createElement("div");
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(
      <Card>
        <CardHeader>
          <CardTitle>Title</CardTitle>
        </CardHeader>
        <CardContent>Body</CardContent>
      </Card>,
    );
  });
  return {
    div,
    cleanup: async () => {
      try {
        await act(async () => {
          root.unmount();
        });
      } finally {
        div.remove();
        if (previousActEnvironment === undefined) {
          delete testGlobal.IS_REACT_ACT_ENVIRONMENT;
        } else {
          testGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
        }
      }
    },
  };
}

describe("Card padding (1B-F05)", () => {
  it("carries exactly one horizontal padding layer — the Card's", async () => {
    const mounted = await mountCard();
    try {
      const card = mounted.div.querySelector('[data-slot="card"]');
      const header = mounted.div.querySelector(
        '[data-slot="card-header"]',
      );
      const content = mounted.div.querySelector(
        '[data-slot="card-content"]',
      );
      expect(card).not.toBeNull();
      expect(header).not.toBeNull();
      expect(content).not.toBeNull();
      // The stated rule (Lane T): one card padding — 16px mobile /
      // 24px desktop, all round — on the Card itself.
      expect(card?.className).toContain("p-4");
      expect(card?.className).toContain("desktop:p-6");
      // CardHeader / CardContent used to add px-4 desktop:px-6 on
      // top, giving a 32px mobile / 48px desktop inset. They add no
      // horizontal padding of their own now.
      expect(header?.className).not.toMatch(/px-\d/);
      expect(content?.className).not.toMatch(/px-\d/);
    } finally {
      await mounted.cleanup();
    }
  });
});
