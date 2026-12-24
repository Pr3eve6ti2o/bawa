// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type React from 'react';
import { CopyButton } from './copy-button';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};

async function mount(
  value: string,
  label = 'Copy address',
  extra: Partial<React.ComponentProps<typeof CopyButton>> = {},
) {
  const div = document.createElement('div');
  document.body.appendChild(div);
  const root = createRoot(div);
  const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
  testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  await act(async () => {
    root.render(<CopyButton value={value} label={label} {...extra} />);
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

describe('CopyButton', () => {
  it('copies the value and confirms naming the copied item', async () => {
    const writeText = vi.fn(async () => {});
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    const mounted = await mount('0xTestAddress');
    try {
      const button = mounted.div.querySelector('button');
      expect(button?.textContent).toBe('Copy');
      await act(async () => {
        button?.click();
      });
      expect(writeText).toHaveBeenCalledWith('0xTestAddress');
      expect(button?.textContent).toBe('Address copied');
      // C-15: the accessible name follows the visible label.
      expect(button?.getAttribute('aria-label')).toBe('Address copied');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says Copy failed when the clipboard rejects', async () => {
    const writeText = vi.fn(async () => {
      throw new Error('denied');
    });
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    const mounted = await mount('0xTestAddress');
    try {
      const button = mounted.div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      expect(button?.textContent).toBe('Copy failed');
      expect(button?.getAttribute('aria-label')).toBe('Copy failed');
    } finally {
      await mounted.cleanup();
    }
  });

  it('resets to Copy when the value changes', async () => {
    const writeText = vi.fn(async () => {});
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText },
      configurable: true,
    });
    const div = document.createElement('div');
    document.body.appendChild(div);
    const root = createRoot(div);
    const previousActEnvironment = testGlobal.IS_REACT_ACT_ENVIRONMENT;
    testGlobal.IS_REACT_ACT_ENVIRONMENT = true;
    try {
      await act(async () => {
        root.render(<CopyButton value="first" label="Copy address" />);
      });
      const button = div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      expect(button?.textContent).toBe('Address copied');
      await act(async () => {
        root.render(<CopyButton value="second" label="Copy address" />);
      });
      expect(button?.textContent).toBe('Copy');
    } finally {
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
    }
  });
});

describe('CopyButton DA-124 sensitive copies', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  function mockClipboard(overrides: {
    readText?: () => Promise<string>;
    writeText?: ReturnType<typeof vi.fn>;
  }) {
    const writeText = overrides.writeText ?? vi.fn(async () => {});
    const readText =
      overrides.readText ?? (async () => 'seed words here');
    Object.defineProperty(navigator, 'clipboard', {
      value: { writeText, readText },
      configurable: true,
    });
    return { writeText, readText };
  }

  it('clears the clipboard after the timeout when it still holds the value', async () => {
    const { writeText } = mockClipboard({});
    const mounted = await mount('seed words here', 'Copy all 24 words', {
      sensitive: true,
      clearAfterMs: 1000,
    });
    try {
      const button = mounted.div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      expect(writeText).toHaveBeenCalledTimes(1);
      expect(writeText).toHaveBeenCalledWith('seed words here');
      await act(async () => {
        await vi.advanceTimersByTimeAsync(1000);
      });
      expect(writeText).toHaveBeenCalledWith('');
      expect(writeText).toHaveBeenCalledTimes(2);
    } finally {
      await mounted.cleanup();
    }
  });

  it('leaves the clipboard alone when it holds something else', async () => {
    const { writeText } = mockClipboard({
      readText: async () => 'something the user copied later',
    });
    const mounted = await mount('seed words here', 'Copy all 24 words', {
      sensitive: true,
      clearAfterMs: 1000,
    });
    try {
      const button = mounted.div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      await act(async () => {
        await vi.advanceTimersByTimeAsync(5000);
      });
      expect(writeText).toHaveBeenCalledTimes(1);
      expect(writeText).not.toHaveBeenCalledWith('');
    } finally {
      await mounted.cleanup();
    }
  });

  it('clears best-effort when the clipboard cannot be read', async () => {
    const { writeText } = mockClipboard({
      readText: async () => {
        throw new Error('denied');
      },
    });
    const mounted = await mount('seed words here', 'Copy all 24 words', {
      sensitive: true,
      clearAfterMs: 1000,
    });
    try {
      const button = mounted.div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      await act(async () => {
        await vi.advanceTimersByTimeAsync(1000);
      });
      expect(writeText).toHaveBeenCalledWith('');
    } finally {
      await mounted.cleanup();
    }
  });

  it('never clears a non-sensitive copy', async () => {
    const { writeText } = mockClipboard({});
    const mounted = await mount('0xTestAddress', 'Copy address');
    try {
      const button = mounted.div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      await act(async () => {
        await vi.advanceTimersByTimeAsync(120_000);
      });
      expect(writeText).toHaveBeenCalledTimes(1);
      expect(writeText).not.toHaveBeenCalledWith('');
    } finally {
      await mounted.cleanup();
    }
  });

  it('says how long the copy lingers', async () => {
    mockClipboard({});
    const mounted = await mount('seed words here', 'Copy all 24 words', {
      sensitive: true,
    });
    try {
      const button = mounted.div.querySelector('button');
      await act(async () => {
        button?.click();
      });
      expect(button?.textContent).toBe('All 24 words copied — clears in 60 s');
      expect(button?.getAttribute('aria-label')).toBe('All 24 words copied — clears in 60 s');
    } finally {
      await mounted.cleanup();
    }
  });

  it('still clears after unmount (iter56)', async () => {
    const { writeText } = mockClipboard({});
    const mounted = await mount('seed words here', 'Copy all 24 words', {
      sensitive: true,
      clearAfterMs: 1000,
    });
    const button = mounted.div.querySelector('button');
    await act(async () => {
      button?.click();
    });
    await mounted.cleanup();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(5000);
    });
    expect(writeText).toHaveBeenCalledWith('');
    expect(writeText).toHaveBeenCalledTimes(2);
  });

  it('a newer non-sensitive copy supersedes the pending clear (iter56)', async () => {
    const { writeText } = mockClipboard({});
    const sensitive = await mount('seed words here', 'Copy all 24 words', {
      sensitive: true,
      clearAfterMs: 1000,
    });
    try {
      await act(async () => {
        sensitive.div.querySelector('button')?.click();
      });
      const plain = await mount('0xTestAddress', 'Copy address');
      try {
        await act(async () => {
          plain.div.querySelector('button')?.click();
        });
        await act(async () => {
          await vi.advanceTimersByTimeAsync(5000);
        });
        expect(writeText).toHaveBeenCalledWith('seed words here');
        expect(writeText).toHaveBeenCalledWith('0xTestAddress');
        expect(writeText).not.toHaveBeenCalledWith('');
      } finally {
        await plain.cleanup();
      }
    } finally {
      await sensitive.cleanup();
    }
  });
});
