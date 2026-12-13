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
import type { ReactNode } from 'react';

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
