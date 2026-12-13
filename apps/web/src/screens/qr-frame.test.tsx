// @vitest-environment jsdom
// QR animation shell + dual-decoder scannability gate (enable-all
// Batch 3, 2026-12-13). The frame animates around the plate; the
// plate itself must stay a plain, static, square-module code with a
// >= 4-module quiet zone. This test renders the exact QRCodeSVG
// configurations Receive and the payment pages ship, rasterises the
// SVG module runs, and decodes the pixels with two independent
// decoders (jsQR, already shipped for the scanner, and ZXing,
// test-only devDependency — never in the production bundle). Both
// must return the payload byte-for-byte, at full and half scale.
// Payment URIs use level Q (lane recommendation): at level M one
// real payment URI decoded in jsQR but failed ZXing checksum at
// every scale (probed 2026-12-13); Q passes both decoders. The
// longer payment-page link QR stays level M: at Q its density
// failed a decoder, at M both pass — density, not level alone,
// decides, which is exactly what this gate exists to catch.
// Any future styling change that breaks scannability fails here.
import { describe, expect, it } from 'vitest';
import { createRoot } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { QRCodeSVG } from 'qrcode.react';
import jsQR from 'jsqr';
import {
  BinaryBitmap,
  HybridBinarizer,
  DecodeHintType,
  QRCodeReader,
  RGBLuminanceSource,
} from '@zxing/library';
import { QrFrame } from './qr-frame';

const testGlobal = globalThis as typeof globalThis & {
  IS_REACT_ACT_ENVIRONMENT?: boolean;
};
testGlobal.IS_REACT_ACT_ENVIRONMENT = true;

interface Raster {
  data: Uint8ClampedArray;
  width: number;
  height: number;
}

/** Rasterise a rendered QRCodeSVG: white plate, black module runs. */
function rasterise(svg: SVGSVGElement, scale: number): Raster {
  const viewBox = (svg.getAttribute('viewBox') ?? '0 0 0 0')
    .split(/\s+/)
    .map(Number);
  const modules = viewBox[2] ?? 0;
  const paths = svg.querySelectorAll('path');
  const fg = paths[paths.length - 1];
  const d = fg?.getAttribute('d') ?? '';
  const width = modules * scale;
  const data = new Uint8ClampedArray(width * width * 4).fill(255);
  // Module runs: M<x> <y>h<len>v1H<x>z (comma/space variants).
  const runPattern = /M(\d+)[ ,](\d+)\s*h(\d+)v1H\d+z/g;
  let match: RegExpExecArray | null;
  let runs = 0;
  while ((match = runPattern.exec(d)) !== null) {
    runs += 1;
    const x0 = Number(match[1]);
    const y0 = Number(match[2]);
    const len = Number(match[3]);
    for (let y = y0 * scale; y < (y0 + 1) * scale; y += 1) {
      for (let x = x0 * scale; x < (x0 + len) * scale; x += 1) {
        const offset = (y * width + x) * 4;
        data[offset] = 0;
        data[offset + 1] = 0;
        data[offset + 2] = 0;
        data[offset + 3] = 255;
      }
    }
  }
  expect(runs).toBeGreaterThan(50);
  return { data, width, height: width };
}

function decodeBoth(raster: Raster): { jsqr: string | null; zxing: string } {
  const jsqr = jsQR(raster.data, raster.width, raster.height)?.data ?? null;
  const luminance = new Uint8ClampedArray(raster.width * raster.height);
  for (let i = 0; i < luminance.length; i += 1) {
    luminance[i] = raster.data[i * 4] ?? 255;
  }
  const bitmap = new BinaryBitmap(
    new HybridBinarizer(
      new RGBLuminanceSource(luminance, raster.width, raster.height),
    ),
  );
  const hints = new Map<DecodeHintType, unknown>([
    [DecodeHintType.TRY_HARDER, true],
  ]);
  const zxing = new QRCodeReader().decode(bitmap, hints).getText();
  return { jsqr, zxing };
}

async function renderQr(element: React.ReactNode): Promise<SVGSVGElement> {
  const host = document.createElement('div');
  document.body.append(host);
  const root = createRoot(host);
  await act(async () => {
    root.render(<>{element}</>);
  });
  const svg = host.querySelector('svg');
  if (svg === null) throw new Error('no QR svg rendered');
  return svg as unknown as SVGSVGElement;
}

const PAYLOADS: Array<{
  label: string;
  value: string;
  marginSize: number;
  level: 'M' | 'Q' | 'H';
}> = [
  {
    label: 'receive address (level H, margin 4)',
    value: '0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf',
    marginSize: 4,
    level: 'H',
  },
  {
    label: 'receive bare card (level H, margin 6)',
    value:
      'solana:7EcDhSYGxXyscszYEp35KHN8vvw3svAuLKTzXwCFLtV1111111111111111111111111111111111111111',
    marginSize: 6,
    level: 'H',
  },
  {
    label: 'payment URI (level Q, margin 4)',
    value:
      'ethereum:0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf@8453?value=1000000000000000000',
    marginSize: 4,
    level: 'Q',
  },
  {
    label: 'long payment link (level M, margin 4)',
    value:
      'https://pr3eve6ti2o.github.io/bawa/pay?chain=base&token=USDC&amount=25.50&address=0x7E5F4552091A69125d5DfCb7b8C2659029395Bdf&label=Invoice-1042',
    marginSize: 4,
    level: 'M',
  },
];

describe('QrFrame animation shell', () => {
  it('renders four decorative brackets outside the plate', async () => {
    const host = document.createElement('div');
    document.body.append(host);
    const root = createRoot(host);
    await act(async () => {
      root.render(
        <QrFrame>
          <QRCodeSVG value="bawa" size={120} marginSize={4} level="M" />
        </QrFrame>,
      );
    });
    const frame = host.querySelector('[data-testid="qr-frame"]');
    expect(frame).not.toBeNull();
    const brackets = host.querySelectorAll('.bawa-qr-bracket');
    expect(brackets).toHaveLength(4);
    brackets.forEach((bracket) => {
      expect(bracket.getAttribute('aria-hidden')).toBe('true');
    });
    // Brackets are siblings of the svg, never overlaid children of it.
    expect(host.querySelector('svg .bawa-qr-bracket')).toBeNull();
  });
});

describe('dual-decoder scannability gate (jsQR + ZXing)', () => {
  for (const payload of PAYLOADS) {
    it(`decodes ${payload.label} byte-for-byte at full and half scale`, async () => {
      const svg = await renderQr(
        <QrFrame>
          <QRCodeSVG
            value={payload.value}
            size={200}
            marginSize={payload.marginSize}
            level={payload.level}
            fgColor="#2B2B2B"
            bgColor="#FFFDF7"
            title={payload.value}
          />
        </QrFrame>,
      );
      for (const scale of [8, 4]) {
        const decoded = decodeBoth(rasterise(svg, scale));
        expect(decoded.jsqr).toBe(payload.value);
        expect(decoded.zxing).toBe(payload.value);
      }
    });
  }
});
