// Animated frame around a QR plate (enable-all Batch 3, 2026-12-13).
// The renderer is qrcode.react (QRCodeSVG) — the lane-recommended
// GitHub repo (zpao/qrcode.react, ISC), already shipped for Receive
// and payment codes, so no second QR library is added. Animation
// lives only in this shell: an entrance fade/rise of the whole frame
// and a slow corner-bracket pulse OUTSIDE the plate. The QR modules
// and quiet zone are never transformed, recoloured, overlaid or
// scaled after the entrance settles, so the settled code is
// pixel-static and scannable. prefers-reduced-motion removes the
// motion (globals.css). Payload is untouched by this wrapper.
import { Component, type ReactNode } from 'react';
import { QRCodeSVG } from 'qrcode.react';

/**
 * QR payload ceiling shared by every long-payload QR (payment link,
 * print invoice). QRCodeSVG throws a RangeError ("Data too long")
 * on overflow; an all-payable payment link runs well past 1,000
 * chars and crashed payment creation to the error boundary live
 * (2026-12-14) because the old guard allowed 2,000. Past 1,000
 * bytes a code is too dense to scan at display size anyway, so
 * callers show the link/address instead. SafeQrCode also wraps the
 * QR in an error boundary: an over-capacity payload can never
 * crash the screen, whatever it contains.
 */
export const QR_PAYLOAD_MAX_BYTES = 1000;

export function fitsQrPayload(value: string): boolean {
  return new TextEncoder().encode(value).length <= QR_PAYLOAD_MAX_BYTES;
}

class QrBoundary extends Component<
  { children: ReactNode; fallback: ReactNode },
  { failed: boolean }
> {
  state = { failed: false };

  static getDerivedStateFromError(): { failed: boolean } {
    return { failed: true };
  }

  render(): ReactNode {
    return this.state.failed ? this.props.fallback : this.props.children;
  }
}

/** QRCodeSVG that renders `fallback` instead of throwing on overflow. */
export function SafeQrCode({
  value,
  size,
  level,
  fgColor,
  bgColor,
  title,
  fallback,
}: {
  value: string;
  size: number;
  level: 'L' | 'M' | 'Q' | 'H';
  fgColor: string;
  bgColor: string;
  title: string;
  fallback: ReactNode;
}): ReactNode {
  if (!fitsQrPayload(value)) return fallback;
  return (
    <QrBoundary fallback={fallback}>
      <QRCodeSVG
        value={value}
        size={size}
        marginSize={4}
        level={level}
        fgColor={fgColor}
        bgColor={bgColor}
        title={title}
        aria-label={title}
      />
    </QrBoundary>
  );
}

const BRACKETS = ['tl', 'tr', 'bl', 'br'] as const;

export function QrFrame({
  children,
  className,
}: {
  children: ReactNode;
  className?: string;
}): ReactNode {
  return (
    <span
      data-testid="qr-frame"
      className={`bawa-qr-frame${className !== undefined ? ` ${className}` : ''}`}
    >
      {BRACKETS.map((corner) => (
        <span
          key={corner}
          aria-hidden="true"
          className={`bawa-qr-bracket bawa-qr-bracket-${corner}`}
        />
      ))}
      {children}
    </span>
  );
}
