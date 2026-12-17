// @vitest-environment jsdom

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import type { ReactElement } from 'react';
import {
  QrScanner,
  decodeQrImageData,
  decodeQrImageFile,
  scaledQrDimensions,
} from './qr-scanner';

// QR modules for the bare address 0x742d35Cc6634C0532925a3b844Bc454e4438f44e
// (error correction M, version 3, 29 x 29), generated with the `qrcode`
// package. Stored as rows so the test needs no QR generator dependency.
const MODULE_ROWS = [
  '11111110110011110111101111111',
  '10000010001001010111101000001',
  '10111010010110000000101011101',
  '10111010100111101110001011101',
  '10111010101001100011101011101',
  '10000010101001001001101000001',
  '11111110101010101010101111111',
  '00000000101111110001000000000',
  '11101010111010001101111111001',
  '11000000001111110010001000010',
  '10011111010010111100111000101',
  '11100000101001001111000101111',
  '11011011110010000010010010111',
  '00101000110010100111100011001',
  '10010010010111101110111011010',
  '11111000001000100010001000100',
  '00010011111011011101101010000',
  '00100101010111001010001011011',
  '10100111110111001100101110110',
  '11110001100011101011111011010',
  '01001110010101111100111111111',
  '00000000111111000011100010001',
  '11111110000011110111101010110',
  '10000010001000010100100010111',
  '10111010110101010101111110101',
  '10111010010001110111001000010',
  '10111010111001110011110001011',
  '10000010111101101100111100100',
  '11111110100011111010100000110',
];

const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

function paintQrPixels(scale = 8, quietZone = 4): {
  data: Uint8ClampedArray;
  width: number;
  height: number;
} {
  const modules = MODULE_ROWS.length;
  const side = (modules + quietZone * 2) * scale;
  const data = new Uint8ClampedArray(side * side * 4);
  for (let y = 0; y < side; y++) {
    for (let x = 0; x < side; x++) {
      const moduleX = Math.floor(x / scale) - quietZone;
      const moduleY = Math.floor(y / scale) - quietZone;
      const row =
        moduleY >= 0 && moduleY < modules ? MODULE_ROWS[moduleY] : undefined;
      const dark =
        row !== undefined &&
        moduleX >= 0 &&
        moduleX < modules &&
        row[moduleX] === '1';
      const offset = (y * side + x) * 4;
      const value = dark ? 0 : 255;
      data[offset] = value;
      data[offset + 1] = value;
      data[offset + 2] = value;
      data[offset + 3] = 255;
    }
  }
  return { data, width: side, height: side };
}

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
  const div = document.createElement('div');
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
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

// 1A-F49: decoder-load failure. This describe runs before any decode
// in this file: the decoder cache is cold, so the failing mock is
// actually consulted. (If it moves after a decode test, the warm cache
// makes the upload test fail loudly instead of passing vacuously.)
describe('decoder load failure (1A-F49)', () => {
  afterEach(() => {
    // The throwing mock must not leak into the tests after this
    // describe: doUnmock it (the non-hoisted unmock — vi.unmock in
    // a hook is hoisted to module top and never runs here) and clear
    // the module cache so the next dynamic import of jsqr loads the
    // real module again. (Re-registering a doMock alone does not
    // invalidate the cached mocked module.)
    vi.doUnmock('jsqr');
    vi.resetModules();
  });

  it('rejects with a decoder-load error and retries the load on the next call', async () => {
    vi.resetModules();
    let attempts = 0;
    vi.doMock('jsqr', async () => {
      attempts += 1;
      if (attempts === 1) throw new Error('chunk failed');
      return vi.importActual('jsqr');
    });
    const fresh = await import('./qr-scanner');
    const blank = new Uint8ClampedArray(200 * 200 * 4).fill(255);
    await expect(
      fresh.decodeQrImageData(blank, 200, 200),
    ).rejects.toThrow('could not be loaded');
    expect(attempts).toBe(1);
    // The failed load is not cached: the next call re-imports jsqr.
    await expect(
      fresh.decodeQrImageData(blank, 200, 200),
    ).resolves.toBeNull();
    expect(attempts).toBe(2);
  });

  it('decodeQrImageFile throws the decoder-load error instead of returning null', async () => {
    vi.resetModules();
    vi.doMock('jsqr', () => {
      throw new Error('chunk failed');
    });
    const fresh = await import('./qr-scanner');
    const file = new File(['x'], 'qr.png', { type: 'image/png' });
    await expect(fresh.decodeQrImageFile(file)).rejects.toThrow(
      'could not be loaded',
    );
  });

  it('shows a decoder-load failure distinctly on upload, not "no QR code found"', async () => {
    vi.doMock('jsqr', () => {
      throw new Error('chunk failed');
    });
    const onScan = vi.fn();
    const container = await mount(
      <QrScanner onScan={onScan} onCancel={() => undefined} />,
    );
    const input = container.querySelector(
      'input[type="file"]',
    ) as HTMLInputElement;
    const file = new File(['not-an-image'], 'qr.png', {
      type: 'image/png',
    });
    Object.defineProperty(input, 'files', {
      value: [file],
      configurable: true,
    });
    await act(async () => {
      input.dispatchEvent(new Event('change', { bubbles: true }));
      // The decoder load goes through a dynamic import, which can
      // take more than one tick to fail — poll for the message.
      for (
        let i = 0;
        i < 50 &&
        !container.textContent?.includes('The QR decoder could not load.');
        i += 1
      ) {
        await new Promise((resolve) => setTimeout(resolve, 10));
      }
    });
    expect(container.textContent).toContain(
      'The QR decoder could not load.',
    );
    expect(container.textContent).not.toContain('No QR code found');
    expect(onScan).not.toHaveBeenCalled();
  });
});

describe('scaledQrDimensions (iter22)', () => {
  it('caps the longest edge and keeps the aspect ratio', () => {
    expect(scaledQrDimensions(20000, 20000)).toEqual({
      width: 2048,
      height: 2048,
    });
    expect(scaledQrDimensions(8000, 4000)).toEqual({
      width: 2048,
      height: 1024,
    });
  });

  it('leaves small images untouched', () => {
    expect(scaledQrDimensions(800, 600)).toEqual({ width: 800, height: 600 });
    expect(scaledQrDimensions(0, 0)).toEqual({ width: 0, height: 0 });
  });
});

describe('decodeQrImageData', () => {
  it('decodes a painted QR code to the bare address', async () => {
    const { data, width, height } = paintQrPixels();
    await expect(decodeQrImageData(data, width, height)).resolves.toBe(
      RECIPIENT,
    );
  });

  it('returns null for a blank image', async () => {
    const blank = new Uint8ClampedArray(200 * 200 * 4).fill(255);
    await expect(decodeQrImageData(blank, 200, 200)).resolves.toBeNull();
  });
});

describe('QrScanner upload fallback', () => {
  it('shows the camera failure and the upload input when no camera exists', async () => {
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    expect(container.textContent).toContain(
      'Camera is not available in this browser.',
    );
    expect(
      container.querySelector('input[type="file"]'),
    ).not.toBeNull();
    expect(container.textContent).toContain('Upload a QR image');
  });

  it('reports an undecodable image instead of closing', async () => {
    // jsdom has no 2d canvas context, so any image decodes to null —
    // the path under test is the upload wiring and the message.
    vi.stubGlobal(
      'createImageBitmap',
      async () => ({ width: 10, height: 10, close: () => undefined }),
    );
    const onScan = vi.fn();
    const container = await mount(
      <QrScanner onScan={onScan} onCancel={() => undefined} />,
    );
    const input = container.querySelector(
      'input[type="file"]',
    ) as HTMLInputElement;
    const file = new File(['not-an-image'], 'qr.png', {
      type: 'image/png',
    });
    Object.defineProperty(input, 'files', {
      value: [file],
      configurable: true,
    });
    await act(async () => {
      input.dispatchEvent(new Event('change', { bubbles: true }));
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
    expect(container.textContent).toContain(
      'No QR code found in that image. Try another image.',
    );
    expect(onScan).not.toHaveBeenCalled();
  });

  // Lane B C1: the same file can be re-selected after a failed decode.
  // jsdom fires change events on dispatch whatever the value, so the
  // re-selection itself cannot be observed here; what this pins is
  // that each selection runs the decode (createImageBitmap once per
  // selection) and that the input is reset afterwards — the reset is
  // what lets a real browser fire the second change event at all.
  it('lets the same file be re-selected after a failed decode', async () => {
    const createImageBitmap = vi.fn(
      async () => ({ width: 10, height: 10, close: () => undefined }),
    );
    vi.stubGlobal('createImageBitmap', createImageBitmap);
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    const input = container.querySelector(
      'input[type="file"]',
    ) as HTMLInputElement;
    const file = new File(['not-an-image'], 'qr.png', {
      type: 'image/png',
    });
    Object.defineProperty(input, 'files', {
      value: [file],
      configurable: true,
    });
    const select = async (): Promise<void> => {
      await act(async () => {
        input.dispatchEvent(new Event('change', { bubbles: true }));
        await new Promise((resolve) => setTimeout(resolve, 0));
      });
    };
    await select();
    await select();
    expect(createImageBitmap).toHaveBeenCalledTimes(2);
    expect(input.value).toBe('');
  });

  it('decodeQrImageFile returns null when the bitmap cannot be drawn', async () => {
    vi.stubGlobal(
      'createImageBitmap',
      async () => ({ width: 10, height: 10, close: () => undefined }),
    );
    const file = new File(['x'], 'qr.png', { type: 'image/png' });
    await expect(decodeQrImageFile(file)).resolves.toBeNull();
  });
});

describe('QrScanner scan frame (Send-fix Lane A)', () => {
  const originalMediaDevices = Object.getOwnPropertyDescriptor(
    window.navigator,
    'mediaDevices',
  );
  const originalPlay = HTMLVideoElement.prototype.play;

  function stubCamera(getUserMedia: unknown): void {
    Object.defineProperty(window.navigator, 'mediaDevices', {
      value: { getUserMedia },
      configurable: true,
    });
  }

  function restoreCamera(): void {
    if (originalMediaDevices === undefined) {
      delete (window.navigator as { mediaDevices?: unknown }).mediaDevices;
    } else {
      Object.defineProperty(
        window.navigator,
        'mediaDevices',
        originalMediaDevices,
      );
    }
  }

  function fakeStream(): MediaStream {
    return { getTracks: () => [] } as unknown as MediaStream;
  }

  async function flush(): Promise<void> {
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
  }

  async function waitForText(
    container: HTMLDivElement,
    text: string,
  ): Promise<void> {
    const start = Date.now();
    while (Date.now() - start < 5000) {
      if (container.textContent?.includes(text)) return;
      await flush();
    }
    throw new Error('timed out waiting for text: ' + text);
  }

  beforeEach(() => {
    vi.spyOn(HTMLVideoElement.prototype, 'play').mockResolvedValue(
      undefined,
    );
  });

  afterEach(() => {
    restoreCamera();
    HTMLVideoElement.prototype.play = originalPlay;
  });

  it('renders no video element when no camera exists — an unavailable panel instead', async () => {
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'Camera unavailable');
    expect(container.querySelector('video')).toBeNull();
    expect(
      container.querySelector('[data-testid="qr-scanner-unavailable"]'),
    ).not.toBeNull();
    expect(container.textContent).toContain(
      'Camera is not available in this browser.',
    );
    expect(
      container.querySelector('input[type="file"]'),
    ).not.toBeNull();
    expect(container.textContent).toContain('Upload a QR image');
  });

  it('renders no video element when the camera is denied', async () => {
    stubCamera(
      vi.fn(async () => {
        throw new DOMException('denied', 'NotAllowedError');
      }),
    );
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'Camera access was denied.');
    expect(container.querySelector('video')).toBeNull();
    expect(container.textContent).toContain('Camera unavailable');
    expect(
      container.querySelector('input[type="file"]'),
    ).not.toBeNull();
  });

  it('renders a capped square scan frame with four corner marks when the camera starts', async () => {
    stubCamera(vi.fn(async () => fakeStream()));
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'Point the camera at a QR code');
    expect(container.querySelector('video')).not.toBeNull();
    const frame = container.querySelector(
      '[data-testid="qr-scan-frame"]',
    ) as HTMLElement | null;
    expect(frame).not.toBeNull();
    expect(frame?.className).toContain('max-w-[280px]');
    expect(frame?.className).toContain('aspect-square');
    expect(
      container.querySelectorAll('[data-testid="scan-corner"]').length,
    ).toBe(4);
    expect(
      container.querySelector('[data-testid="qr-scanner-unavailable"]'),
    ).toBeNull();
  });
});

describe('QrScanner camera start (Lane 7)', () => {
  const originalMediaDevices = Object.getOwnPropertyDescriptor(
    window.navigator,
    'mediaDevices',
  );
  const originalPlay = HTMLVideoElement.prototype.play;

  function stubCamera(getUserMedia: unknown): void {
    Object.defineProperty(window.navigator, 'mediaDevices', {
      value: { getUserMedia },
      configurable: true,
    });
  }

  function restoreCamera(): void {
    if (originalMediaDevices === undefined) {
      delete (window.navigator as { mediaDevices?: unknown }).mediaDevices;
    } else {
      Object.defineProperty(
        window.navigator,
        'mediaDevices',
        originalMediaDevices,
      );
    }
  }

  function fakeStream(): MediaStream {
    return { getTracks: () => [] } as unknown as MediaStream;
  }

  async function flush(): Promise<void> {
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
    });
  }

  async function waitForText(
    container: HTMLDivElement,
    text: string,
  ): Promise<void> {
    const start = Date.now();
    while (Date.now() - start < 5000) {
      if (container.textContent?.includes(text)) return;
      await flush();
    }
    throw new Error('timed out waiting for text: ' + text);
  }

  async function waitForCalls(
    mock: ReturnType<typeof vi.fn>,
    count: number,
  ): Promise<void> {
    const start = Date.now();
    while (Date.now() - start < 5000) {
      if (mock.mock.calls.length >= count) return;
      await flush();
    }
    throw new Error('timed out waiting for ' + count + ' getUserMedia calls');
  }

  beforeEach(() => {
    vi.spyOn(HTMLVideoElement.prototype, 'play').mockResolvedValue(
      undefined,
    );
  });

  afterEach(() => {
    restoreCamera();
    HTMLVideoElement.prototype.play = originalPlay;
  });

  it('retries with any camera when the rear-camera request is over-constrained', async () => {
    const getUserMedia = vi.fn(async (constraints: unknown) => {
      const video = (constraints as { video?: unknown } | undefined)?.video;
      if (
        typeof video === 'object' &&
        video !== null &&
        'facingMode' in video
      ) {
        throw new DOMException('no rear camera', 'OverconstrainedError');
      }
      return fakeStream();
    });
    stubCamera(getUserMedia);
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForCalls(getUserMedia, 2);
    expect(getUserMedia).toHaveBeenNthCalledWith(1, {
      video: { facingMode: 'environment' },
    });
    expect(getUserMedia).toHaveBeenNthCalledWith(2, { video: true });
    expect(container.textContent).not.toContain('Camera access was denied');
    expect(container.textContent).not.toContain('No camera was found');
    expect(container.textContent).toContain('Point the camera at a QR code');
  });

  it('says the camera was denied and points at the upload fallback, without retrying', async () => {
    const getUserMedia = vi.fn(async () => {
      throw new DOMException('denied', 'NotAllowedError');
    });
    stubCamera(getUserMedia);
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'Camera access was denied.');
    expect(getUserMedia).toHaveBeenCalledTimes(1);
    expect(container.textContent).toContain('upload a QR image instead');
    expect(container.querySelector('input[type="file"]')).not.toBeNull();
  });

  it('says no camera was found after the fallback attempt fails', async () => {
    const getUserMedia = vi.fn(async () => {
      throw new DOMException('none', 'NotFoundError');
    });
    stubCamera(getUserMedia);
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'No camera was found on this device.');
    expect(getUserMedia).toHaveBeenCalledTimes(2);
    expect(container.textContent).toContain('Upload a QR image instead');
  });

  it('surfaces a preview failure instead of waiting silently', async () => {
    stubCamera(vi.fn(async () => fakeStream()));
    vi.spyOn(HTMLVideoElement.prototype, 'play').mockRejectedValue(
      new Error('play failed'),
    );
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'The camera preview could not start.');
    expect(container.textContent).toContain('Upload a QR image instead');
  });

  // Lane B L20: the stream is live but no preview will ever play — the
  // tracks must stop here, not stay on until the panel unmounts.
  it('stops the camera tracks when the preview fails to play', async () => {
    const stop = vi.fn();
    stubCamera(
      vi.fn(
        async () =>
          ({ getTracks: () => [{ stop }] }) as unknown as MediaStream,
      ),
    );
    vi.spyOn(HTMLVideoElement.prototype, 'play').mockRejectedValue(
      new Error('play failed'),
    );
    const container = await mount(
      <QrScanner onScan={() => undefined} onCancel={() => undefined} />,
    );
    await waitForText(container, 'The camera preview could not start.');
    expect(stop).toHaveBeenCalledTimes(1);
  });
});

describe('iter51 qr bounds', () => {
  it('rejects invalid scaled dimensions', () => {
    expect(scaledQrDimensions(Number.NaN, 100)).toEqual({ width: 0, height: 0 });
    expect(scaledQrDimensions(3840, 2160)).toEqual({ width: 2048, height: 1152 });
    expect(scaledQrDimensions(100, 100, Number.NaN)).toEqual({ width: 100, height: 100 });
  });
  it('rejects invalid frames before decoding', async () => {
    await expect(decodeQrImageData(new Uint8ClampedArray(4), 0, 1)).resolves.toBeNull();
    await expect(decodeQrImageData(new Uint8ClampedArray(4), 100, 100)).resolves.toBeNull();
    await expect(decodeQrImageData(new Uint8ClampedArray(4), 1.5, 1)).resolves.toBeNull();
  });
  it('enforces the upload cap inside the file decoder', async () => {
    const file = { size: 21 * 1024 * 1024 } as File;
    await expect(decodeQrImageFile(file)).resolves.toBeNull();
  });
});
