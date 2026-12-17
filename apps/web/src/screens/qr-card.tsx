// QR card (UI/UX Round 2, item 1; Lane H redesign; Lane 5 full-card
// redesign, 2026-11-24; QR-cards programme, Lane E, 2026-11-25;
// Lane B card redesign, 2026-11-28, hands-on, 0 Sol): the Receive QR
// shown as a full card, not a bare QR — the form the owner asked for
// ("the type of card QR I wanted you to create but you were messing
// with the QR only").
//
// Lane B restyled all seven templates in the polished style-B
// language (flat, clean, strong hierarchy, generous spacing, real
// contrast — the Bitget bar the owner showed us): the wobbly
// rounded-bawa radii, the 2 px ink frames and the hard offset
// --bawa-shadow are gone from the card — every surface is a clean
// 24/20/16 px radius with a 1 px hairline (border-border) and, on
// the card root and the tiles over coloured fields, the soft
// shadow-lg. Nothing of Bitget's branding, logo, colours-as-brand
// or "Deposit from Bitget Exchange" link is copied: the card is
// Bawa's own treatment, Bawa's wording, and Bawa's logos (the
// in-repo Trust Wallet assets, screens/token-logo).
//
// The card, top to bottom: the asset's logo in a circle with the
// network's mark as a small badge on it, a "Receive {TOKEN}" title, a
// subtitle naming the one network this address can receive on (the
// network name bolded — the one word that, if wrong, loses the
// funds), a large QR in its own rounded tile with the asset's logo in
// the centre of the code, the requested amount, a "Receiving address"
// label with the FULL address and a copy button, and a footer in
// Bawa's own words.
//
// Template A (Dark Teal) is the exception to that order, since the
// QR-colour deep re-fix, Lane B, 2026-11-29: its header, title,
// subtitle and footer live on the Receive page
// (QrCardPageHeader / QrCardPageFooter), and the card itself is only
// the QR tile, the amount, a full-width hairline, the single-row
// address band and the brand row — the PNG export's composition, so
// the card fits on one phone screen. See the template-'a' branch.
//
// The address is split into balanced lines (splitAddressLines: a
// 42-char address reads as two 21-char lines, like Bitget's
// 21 + 21) — never break-all mid-address, and never a 41 + 1 orphan
// line. The tagline (QR_CARD_FOOTER, wallet/payment-links — that is
// where it lives, not in this file) is rendered in EVERY template
// now, not only in B: A, C, D, E, F and G each carry it above their
// brand row, in their own colours.
//
// The three-template behaviour
// (Address / Payment / Share link) is untouched — the card
// shows whichever template is selected, and Share/Download send this
// same card.
//
// Seven card templates (design/DESIGN.md in bawa-qr-cards + Lane 4
// DESIGN.md in bawa-redesign-receive/design), picked on the Receive
// screen — default B (Paper), the current card respaced
// (gaps 8 px to 20 px, title 24 px to 28 px, QR 192 px to 200 px,
// brand strip added). A (Dark Teal) is the showcase variant, closest
// to the owner's Bitget bar, with an inverted white-on-dark code —
// conditional on a phone decode test, since only jsQR has verified
// it so far. C (Minimal) is the quiet fallback. D (Poster) is the
// loud share variant. The PNG export (wallet/payment-links) draws
// the same card in the picked template, so the shared image is the
// card, not a bare QR.
//
// UX-major Lane 1 (2026-11-26, hands-on Muse, 0 Sol): the owner
// said the card still looked way too bad next to the Bitget card, so
// all seven templates were redesigned against it, not tweaked —
// codes grown toward Bitget's 62%-of-card share (B/G 200 -> 216,
// C 216 -> 224, D 210 -> 222, E 210 -> 218, F 208 -> 216; A already
// 218), tile padding doubled on B/G (8 -> 16 px) and C's quiet zone
// raised to 6 modules, addresses raised a step everywhere (B/C/G
// 12 -> 13 px, D/E/F strips 13 -> 14 px; A already 17 px bold),
// amounts given real weight steps (B bold, C 16 px bold, F 22 px
// like E), C's uneven -mt rhythm evened to 24 px, D's PNG tile
// matched to its in-app tile (code + 48), brand marks grown (A
// 44 -> 48 px, B/G 24 -> 28 px), and E's black tab fixed in the PNG
// exporter (its square shadow rect poked past the tile's rounded
// corner — the shadow is a rounded rect now). A/F muted subtitles
// stay low-contrast by design (the confined --qr-* exception,
// DESIGN-SYSTEM.md §2.2), never reused outside the card.
//
// The centre logo rides on the QR via qrcode.react's imageSettings
// (excavate: true, error level H): the modules under the mark are
// cleared when the code is drawn, so the code still decodes —
// verified by decoding the rendered QR in CDP on this lane, never
// trusted from the render alone. The mark sizes are per template
// (wallet/payment-links QR_CARD_TEMPLATE_QR) and match the PNG
// export exactly. A token with no logo gets no centre mark rather
// than a broken image.
//
// Template A needs its centre mark redrawn: the raw logo is a dark
// glyph, invisible on the inverted code's dark excavation. The hook
// below rebuilds it as a white silhouette on a coral disc (the
// design's mark) and hands that data URL to imageSettings; while it
// loads, the code renders without a mark, exactly as a token with
// no logo does. The PNG exporter does the same redraw on canvas.
import { useEffect, useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { QrFrame } from './qr-frame';
import { chainConfig, type ChainId } from '../wallet/chains';
import type { TokenRecord } from '../wallet/tokens';
import {
  DEFAULT_QR_CARD_TEMPLATE,
  QR_CARD_FOOTER,
  QR_CARD_SCAN_LINE,
  QR_CARD_TEMPLATE_QR,
  STARKNET_RECEIVE_ONLY_WARNING,
  type QrCardTemplate,
} from '../wallet/payment-links';
import { chainLogoFor, FallbackMark, qrCardHeaderLogoFor, tokenLogoFor } from './token-logo';
import { AddressIdenticon } from '../ui/components/address-identicon';

export { QR_CARD_FOOTER };

/**
 * Split an address into balanced lines at clean boundaries — a
 * 42-char EVM address reads as two 21-char lines, exactly like the
 * Bitget bar (0x4e2C…A5Cd / 02c27B71bb092); a 44-char address as
 * 22 + 22; a 66-char Starknet address as 22 + 22 + 22. The lines are
 * balanced, never greedy: a 45-char address reads 15 + 15 + 15, never
 * 22 + 22 + 1, so no line is ever a 1–2 char orphan (Phase 4, 3B F2).
 * Pure, so tests can check it without rendering.
 */
export function splitAddressLines(address: string): string[] {
  if (address.length === 0) return [];
  // A short address fits on one line everywhere (the narrowest
  // band, A's, holds 21 mono chars at 16 px bold) — only split a
  // longer one: two balanced lines up to 44 chars, then 22s.
  if (address.length <= 21) return [address];
  const perLine =
    address.length <= 44 ? Math.ceil(address.length / 2) : 22;
  const lineCount = Math.ceil(address.length / perLine);
  const base = Math.floor(address.length / lineCount);
  const extra = address.length % lineCount;
  const lines: string[] = [];
  let at = 0;
  for (let i = 0; i < lineCount; i++) {
    const take = base + (i < extra ? 1 : 0);
    lines.push(address.slice(at, at + take));
    at += take;
  }
  return lines;
}

/**
 * The full address as chunked lines: one block span per line, so
 * the break is always at a chunk boundary and never mid-address.
 * The element's textContent is still the whole address, character
 * for character — a receiver copying it, and the tests asserting
 * it, see the same string as before.
 */
function AddressLines({
  address,
  className,
}: {
  address: string;
  className: string;
}): React.ReactElement {
  return (
    <p data-testid="qr-card-address" className={className}>
      {splitAddressLines(address).map((line, index) => (
        <span key={`${index}-${line}`} className="block">
          {line}
        </span>
      ))}
    </p>
  );
}

/**
 * The footer tagline, in Bawa's own words — rendered in EVERY
 * template (Lane B, 2026-11-28): before this lane only B carried
 * it, and the other six templates ended at their brand row. The
 * wording lives in wallet/payment-links (QR_CARD_FOOTER) — that is
 * where the owner's screenshot shows it coming from, not this file.
 */
function QrCardFooter({
  className,
}: {
  className: string;
}): React.ReactElement {
  return (
    <p data-testid="qr-card-footer" className={className}>
      {QR_CARD_FOOTER}
    </p>
  );
}

/**
 * The short chain tag in the card label: the chain id, except BNB
 * Smart Chain, whose short tag is the coin everybody uses — 'bnb'.
 */
export function chainShortLabel(chain: ChainId): string {
  return chain === 'bsc' ? 'bnb' : chain;
}

/**
 * The token line on the card: 'usdc (base)', 'pengu (bnb)'. A
 * native coin has no token symbol, so it reads as its network
 * name instead — 'Ethereum', 'Base' — with the chain logo beside
 * it, which is unambiguous on its own. (Kept for the PNG share
 * card in wallet/payment-links, which draws this label.)
 */
export function qrCardTokenLabel(
  token: TokenRecord | null,
  chain: ChainId,
): string {
  if (token === null) return chainConfig(chain).displayName;
  return `${token.symbol.toLowerCase()} (${chainShortLabel(chain)})`;
}

export function qrCardTokenSubline(
  token: TokenRecord | null,
  chain: ChainId,
): string {
  const config = chainConfig(chain);
  if (token === null) return 'Native coin';
  return `${token.name} · ${config.displayName}`;
}

/**
 * The card title: 'Receive ETH', 'Receive USDC' — the asset being
 * received, in the symbol the wallet already shows everywhere else.
 */
export function qrCardTitle(
  token: TokenRecord | null,
  chain: ChainId,
): string {
  const symbol = token === null ? chainConfig(chain).symbol : token.symbol;
  return `Receive ${symbol}`;
}

/**
 * The card subtitle: the one network this address can receive on,
 * in plain English. The network name comes from the caller when the
 * screen is on a test network (devnet passes its test-network name);
 * otherwise it is the chain's display name.
 */
export function qrCardSubtitle(
  chain: ChainId,
  networkDisplayName?: string,
): string {
  const name = networkDisplayName ?? chainConfig(chain).displayName;
  return `Only ${name} network assets can be received here.`;
}

/**
 * The subtitle with its network name bolded — the one word that, if
 * wrong, loses the funds. Plain text when the name is not in the
 * subtitle (a test network the caller did not name).
 */
function NetworkSubtitle({
  subtitle,
  networkName,
  className,
  boldClassName,
}: {
  subtitle: string;
  networkName: string;
  className: string;
  boldClassName: string;
}): React.ReactElement {
  const at = networkName === '' ? -1 : subtitle.indexOf(networkName);
  if (at === -1) return <p className={className}>{subtitle}</p>;
  return (
    <p data-testid="qr-card-subtitle" className={className}>
      {subtitle.slice(0, at)}
      <strong className={boldClassName}>{networkName}</strong>
      {subtitle.slice(at + networkName.length)}
    </p>
  );
}

/**
 * The Starknet receive-only warning: a Starknet address is a
 * counterfactual Argent account this wallet cannot deploy yet, so
 * the address is receive-only. Shown only when chain is starknet,
 * in every template, after the subtitle and before the QR tile —
 * the same place the PNG exporter draws it. The wording is the
 * shared STARKNET_RECEIVE_ONLY_WARNING constant, in full, never
 * paraphrased or shortened. The colour is per template, passed in
 * by the caller, so the warning reads in each template's own
 * colours: the strong text colour, never a muted subtitle tone.
 */
function StarknetWarning({
  chain,
  className,
}: {
  chain: ChainId;
  className: string;
}): React.ReactElement | null {
  if (chain !== 'starknet') return null;
  return (
    <p data-testid="qr-card-starknet-warning" className={className}>
      {STARKNET_RECEIVE_ONLY_WARNING}
    </p>
  );
}

/**
 * Template A's centre mark as a data URL: the token logo redrawn as
 * a dark-teal silhouette on a white disc, 56 px square (drawn at 28 px
 * in the code). A dark glyph on the dark inverted code would be
 * invisible; the silhouette is the design's diamond, dark on white so
 * it reads on the code's white modules. (QR-colour deep re-fix,
 * Lane B, 2026-11-29: the disc was coral — one coral accent too many.
 * The copy pill is the card's single coral now; the centre disc and
 * the brand mark go white. Lane C mirrors this in the PNG exporter's
 * centreMark.) Returns undefined while loading, or when the logo
 * cannot load — the code then renders without a mark, exactly as a
 * token with no logo does.
 */
function useDiscLogoImage(src: string | undefined): string | undefined {
  const [dataUrl, setDataUrl] = useState<string | undefined>(undefined);
  useEffect(() => {
    if (src === undefined) {
      setDataUrl(undefined);
      return;
    }
    let cancelled = false;
    const image = new Image();
    image.onload = () => {
      // White silhouette first: the logo's own pixels, recoloured.
      const mark = 36;
      const silhouette = document.createElement('canvas');
      silhouette.width = mark;
      silhouette.height = mark;
      const silhouetteCtx = silhouette.getContext('2d');
      if (silhouetteCtx === null) return;
      silhouetteCtx.drawImage(image, 0, 0, mark, mark);
      // Drop the logo's own light background before recolouring:
      // the repo's chain logos carry the glyph on a near-white disc
      // (luminance ~244) while the glyph is dark (<= ~131, measured
      // on the ETH asset) — without this the silhouette is the whole
      // disc, a blank white circle on coral instead of the diamond.
      if (
        typeof silhouetteCtx.getImageData === 'function' &&
        typeof silhouetteCtx.putImageData === 'function'
      ) {
        const pixels = silhouetteCtx.getImageData(0, 0, mark, mark);
        const data = pixels.data;
        for (let i = 0; i < data.length; i += 4) {
          const luminance =
            0.2126 * (data[i] ?? 0) +
            0.7152 * (data[i + 1] ?? 0) +
            0.0722 * (data[i + 2] ?? 0);
          if (luminance > 160) data[i + 3] = 0;
        }
        silhouetteCtx.putImageData(pixels, 0, 0);
      }
      silhouetteCtx.globalCompositeOperation = 'source-in';
      silhouetteCtx.fillStyle = '#011F29';
      silhouetteCtx.fillRect(0, 0, mark, mark);
      // White disc carrying the silhouette.
      const size = 56;
      const disc = document.createElement('canvas');
      disc.width = size;
      disc.height = size;
      const discCtx = disc.getContext('2d');
      if (discCtx === null) return;
      discCtx.fillStyle = '#FFFFFF';
      discCtx.beginPath();
      discCtx.arc(size / 2, size / 2, size / 2, 0, Math.PI * 2);
      discCtx.fill();
      discCtx.drawImage(
        silhouette,
        (size - mark) / 2,
        (size - mark) / 2,
        mark,
        mark,
      );
      if (!cancelled) setDataUrl(disc.toDataURL('image/png'));
    };
    image.onerror = () => {
      if (!cancelled) setDataUrl(undefined);
    };
    image.src = src;
    return () => {
      cancelled = true;
    };
  }, [src]);
  return dataUrl;
}

function LogoImage({
  src,
  alt,
  overlap = false,
  size = 'md',
}: {
  src: string | undefined;
  alt: string;
  /** The chain mark overlaps the token mark, with a paper ring cutting it out. */
  overlap?: boolean;
  /** xl is the 40 px minimal mark; lg the 56 px header mark; md the 32 px token mark; sm the 20 px chain mark riding on it. */
  size?: 'xl' | 'lg' | 'md' | 'sm';
}): React.ReactElement {
  // Iter58: failure keyed by source — switching chain or
  // token in the same card position retries the new mark.
  const [failedFor, setFailedFor] = useState<string | null>(null);
  const failed = src !== undefined && failedFor === src;
  const sizeClass =
    size === 'xl'
      ? 'size-10'
      : size === 'lg'
        ? 'size-14'
        : size === 'sm'
          ? 'size-5'
          : 'size-8';
  const px = size === 'xl' ? 40 : size === 'lg' ? 56 : size === 'sm' ? 20 : 32;
  if (src !== undefined && !failed) {
    return (
      <img
        src={src}
        alt={alt}
        width={px}
        height={px}
        decoding="async"
        draggable={false}
        referrerPolicy="no-referrer"
        className={`${sizeClass} shrink-0 rounded-full ${overlap ? '-ml-2 border-2 border-paper' : ''}`}
        onError={() => setFailedFor(src)}
      />
    );
  }
  // Merge (2026-11-24): the missing-logo fallback is the shared
  // FallbackMark (Lane E's link mark) — the same mark TokenLogo and
  // ChainLogo show, so the card can never drift from the rows again.
  // The old fallback was the yellow ticker badge (bg-sun + symbol
  // text), the badge the owner ordered removed on 2026-11-23; Lane B
  // replaced it with the empty ring, and the merge replaces the ring
  // with the link mark everywhere.
  return <FallbackMark label={alt} size={px} className={overlap ? '-ml-2' : ''} />;
}

function CopyGlyph({
  className,
  strokeWidth = 1.5,
}: {
  className: string;
  /** Template A uses 2 — its dark-teal glyph on the coral disc needs
   * the heavier stroke to read at 44 px (QR-colour deep re-fix,
   * Lane B, D4). Every other template keeps the 1.5 default, so
   * their glyphs are byte-identical. */
  strokeWidth?: number;
}): React.ReactElement {
  return (
    <svg viewBox="0 0 16 16" aria-hidden="true" className={className}>
      <rect
        x="5.5"
        y="5.5"
        width="8"
        height="8"
        rx="1.5"
        fill="none"
        stroke="currentColor"
        strokeWidth={strokeWidth}
      />
      <path
        d="M10.5 5.5v-2a1.5 1.5 0 0 0-1.5-1.5H4A1.5 1.5 0 0 0 2.5 3.5v5A1.5 1.5 0 0 0 4 10h1.5"
        fill="none"
        stroke="currentColor"
        strokeWidth={strokeWidth}
        strokeLinecap="round"
      />
    </svg>
  );
}

/**
 * The chain badge rides on the header mark only when it says
 * something the mark does not: a native coin's mark IS its chain's
 * mark (qrCardHeaderLogoFor resolves a native by chain id first),
 * so the badge would draw the same image twice — the double logo
 * (Q1, S2-13, 2026-11-29). A token keeps its badge: the token's
 * own mark plus the network's mark is real information. A token
 * with no logo keeps the badge too (its mark is the fallback, the
 * badge is the real network mark).
 */
function showChainBadge(
  tokenLogo: string | undefined,
  chainLogo: string | undefined,
): boolean {
  return chainLogo !== undefined && chainLogo !== tokenLogo;
}

/**
 * The one Copy affordance, shared by every template (Q1, S2-15,
 * 2026-11-29): a labelled pill — copy glyph + "Copy" text — min
 * 44 px tall, so the same action never reads as three different
 * controls (labelled pill on B/G, icon-only disc on A, icon-only
 * glyph on D/E/F, underlined text link on C). Only the colours
 * differ: the white pill on every template, the coral pill on Dark
 * Teal — the card's single coral accent there (D4), dark-teal
 * glyph + text on coral.
 */
function CardCopyButton({
  onCopyAddress,
  variant,
  ringClassName,
}: {
  onCopyAddress?: () => void;
  /** 'coral' is Template A's pill; 'white' is every other template's. */
  variant: 'coral' | 'white';
  /** Per-template focus ring — ink on light, white on dark. Bright
      coral was 2.77:1, below the 3:1 bar, so no template carries a
      coral ring any more (Lane 4A ring test); the global
      :focus-visible ink outline is the signal behind either ring. */
  ringClassName: string;
}): React.ReactElement {
  return (
    <button
      type="button"
      onClick={onCopyAddress}
      disabled={onCopyAddress === undefined}
      aria-label="Copy receiving address"
      className={`flex min-h-11 shrink-0 cursor-pointer items-center gap-1 rounded-[10px] px-3 text-sm font-semibold focus-visible:outline-none focus-visible:ring-2 disabled:cursor-not-allowed disabled:opacity-50 ${
        variant === 'coral'
          ? 'bg-coral text-qr-teal-deep'
          : 'border border-border bg-white text-ink hover:bg-paper'
      } ${ringClassName}`}
    >
      <CopyGlyph
        className="size-4 shrink-0"
        strokeWidth={variant === 'coral' ? 2 : 1.5}
      />
      Copy
    </button>
  );
}

function BrandMark({
  markClassName,
  textClassName,
  markTextClassName = 'text-white',
}: {
  markClassName: string;
  textClassName: string;
  /** Template F's sun mark carries an ink B; every other mark carries a white B. */
  markTextClassName?: string;
}): React.ReactElement {
  return (
    <span className="flex items-center gap-2">
      <span
        className={`flex items-center justify-center font-display font-bold ${markTextClassName} ${markClassName}`}
      >
        B
      </span>
      <span className={textClassName}>Bawa Wallet</span>
    </span>
  );
}

interface QrCardProps {
  /** The QR payload: the payment request when one exists, else the address. */
  qrValue: string;
  /** e.g. '25 USDC' — null when no amount is set, shown as 'Any amount'. */
  amountText: string | null;
  address: string;
  /** Null for the selected network's native coin. */
  token: TokenRecord | null
  chain: ChainId;
  /** Called when the copy button beside the address is tapped. */
  onCopyAddress?: () => void;
  /** Network name in the subtitle; defaults to the chain display name. */
  networkDisplayName?: string;
  /** Which of the seven card templates to render; default 'b' (Paper). */
  template?: QrCardTemplate;
  /**
   * Deep Audit 4 (F2, §5.1 rebuild): the compact fit variant — same
   * card, same content, denser layout, so the Receive details step
   * fits the viewport. The QR displays at 120 px (CSS-scaled, its
   * intrinsic size untouched, so the PNG export serialises it
   * unchanged — the template-A precedent), the header disc + title
   * go screen-reader-only (the page's summary row already names the
   * chain and asset), gaps and padding tighten, and the brand row is
   * dropped (the PNG keeps it). Receive-fit (Lane F, 2026-12-07):
   * 160 px left the Share button under the sticky bottom nav at
   * 390/412 (bottom 839 vs the nav top 775); 120 px saves 40 px
   * toward putting it above the nav. The footer tagline goes
   * screen-reader-only too in compact mode — it stays in the DOM
   * (tests and screen readers read it), stays on the downloaded
   * PNG (the exporter re-draws it from data), and stays visible
   * on screen in the Manage panel. The subtitle, amount, address
   * and copy stay visible: nothing the receiver needs to check is
   * hidden.
   */
  compact?: boolean;
}

/**
 * The centred card skeleton shared by templates E (Sun) and F (Ink):
 * header disc, title, subtitle, white tile, amount + underline, address
 * strip, footer tagline, brand row. The two differ only in colours, the tile frame, and
 * the strip — passed in as props, so the skeleton is written once.
 */
function CentredQrCard({
  template,
  rootClassName,
  titleClassName,
  subtitleClassName,
  subtitleBoldClassName,
  warning,
  tileClassName,
  amountClassName,
  amountSizeClassName,
  underlineClassName,
  strip,
  footerClassName,
  markClassName,
  markTextClassName,
  brandTextClassName,
  tokenLogo,
  chainLogo,
  headerLogoAlt,
  config,
  title,
  subtitle,
  networkName,
  amountText,
  qrCode,
  compact,
}: {
  template: 'e' | 'f';
  rootClassName: string;
  titleClassName: string;
  subtitleClassName: string;
  subtitleBoldClassName: string;
  /** The Starknet warning, already styled in the template's own
   * colours by the caller — null for every other chain. Rendered
   * after the subtitle, before the QR tile. */
  warning: React.ReactNode;
  tileClassName: string;
  amountClassName: string;
  /** E's amount is 22 px, F's 20 px — as the PNG draws them. */
  amountSizeClassName: string;
  underlineClassName: string;
  strip: React.ReactNode;
  /** The footer tagline's colours in this template (E: ink on sun; F: faint on ink). */
  footerClassName: string;
  markClassName: string;
  markTextClassName: string;
  brandTextClassName: string;
  tokenLogo: string | undefined;
  chainLogo: string | undefined;
  /** The header mark's alt: the network name for a native coin
   * (its mark IS the chain's mark), the symbol for a token. */
  headerLogoAlt: string;
  config: { displayName: string };
  title: string;
  subtitle: string;
  networkName: string;
  amountText: string | null;
  qrCode: React.ReactNode;
  /** Deep Audit 4 (F2): the compact fit variant — see QrCardProps. */
  compact: boolean;
}): React.ReactElement {
  // Same compact treatment as QrCard's own branches: the QR displays
  // at 120 px, the header disc + title go screen-reader-only, gaps
  // and padding tighten, the brand row is dropped.
  const identityClassName = compact ? 'sr-only' : 'contents';
  const qrWrapClass = compact ? 'w-[120px] shrink-0' : 'shrink-0';
  return (
    <div
      data-testid="qr-card"
      data-template={template}
      className={`flex w-full flex-col items-center ${compact ? 'gap-2 p-3' : 'gap-5 p-6'} rounded-[24px] ${rootClassName}`}
    >
      <div className={identityClassName}>
      <div
        data-testid="qr-card-header"
        className="relative rounded-full bg-white p-1"
      >
        <LogoImage src={tokenLogo} alt={headerLogoAlt} size="lg" />
        {showChainBadge(tokenLogo, chainLogo) && (
          <span className="absolute -bottom-1 -right-1 flex rounded-full border-2 border-white bg-white">
            <LogoImage
              src={chainLogo}
              alt={`${config.displayName} logo`}
              size="sm"
            />
          </span>
        )}
      </div>
      <h2
        data-testid="qr-card-title"
        className={`text-center text-[30px] font-medium leading-tight ${titleClassName}`}
      >
        {title}
      </h2>
      </div>
      <NetworkSubtitle
        subtitle={subtitle}
        networkName={networkName}
        className={`text-center text-[15px] leading-[22px] ${subtitleClassName}`}
        boldClassName={subtitleBoldClassName}
      />
      {warning}
      <div data-testid="qr-card-tile" className={tileClassName}>
        <div id="qr-card-qr" className={qrWrapClass}>
          {qrCode}
        </div>
      </div>
      <div className="space-y-2">
        <p
          className={`text-center font-display font-bold ${amountSizeClassName} ${amountClassName}`}
        >
          {amountText ?? 'Any amount'}
        </p>
        <span
          className={`mx-auto block h-1 w-12 ${underlineClassName}`}
          aria-hidden="true"
        />
      </div>
      {strip}
      {/* Receive-fit (Lane F): the tagline goes screen-reader-only
          in compact mode — same precedent as the header disc +
          title above. It stays in the DOM and on the PNG, and
          stays visible in the Manage panel. */}
      <QrCardFooter
        className={compact ? `${footerClassName} sr-only` : footerClassName}
      />
      {/* Deep Audit 4 (F2): the brand row is dropped in compact mode. */}
      {!compact && (
      <div className="flex w-full items-center">
        <BrandMark
          markClassName={markClassName}
          markTextClassName={markTextClassName}
          textClassName={brandTextClassName}
        />
      </div>
      )}
    </div>
  );
}

/**
 * Template A's page header and footer (QR-colour deep re-fix,
 * Lane B, 2026-11-29, hands-on, 0 Sol): Dark Teal is the only
 * template whose header, title, subtitle and footer tagline live
 * on the Receive page instead of inside the card — the PNG
 * export's composition (and Bitget's): the page carries the
 * identity, the card carries only the QR, the amount, the address
 * band and the brand row. The Receive screen renders these around
 * <QrCard> when the picked template is 'a'; every other template
 * keeps its header and footer inside the card. The testids stay
 * qr-card-header / qr-card-title / qr-card-subtitle /
 * qr-card-footer — the same elements in a different parent.
 *
 * DECISION (owner can overrule): the in-card header duplicated the
 * page — the screen already says "Receive" and "Ethereum · ETH" —
 * so the card's logo/title/subtitle are removed from the card and
 * rendered here, compact (one logo+title row, subtitle under it),
 * instead of restating the whole block. Nothing is dropped: the
 * title, the subtitle (with the network name bolded — the word
 * that, if wrong, loses the funds) and the tagline still render,
 * on the page around the card. The Starknet warning does
 * NOT move: it stays first inside the card, directly before the QR
 * it warns about (and it renders only on starknet, so it costs the
 * fit nothing on every other chain).
 * Q1 (S2-18, 2026-11-29): the "Open the Bawa link ›" line that
 * used to sit under the tagline is gone — it was plain text, not
 * a link, and no other template carries it.
 */
export function QrCardPageHeader({
  token,
  chain,
  networkDisplayName,
}: {
  token: TokenRecord | null;
  chain: ChainId;
  networkDisplayName?: string;
}): React.ReactElement {
  const config = chainConfig(chain);
  const tokenSymbol = token === null ? config.symbol : token.symbol;
  const tokenLogo = qrCardHeaderLogoFor(token, chain);
  const chainLogo = chainLogoFor(chain) ?? tokenLogoFor(chain);
  // Q1 (S2-13): a native coin's header mark IS its chain's mark, so
  // its alt names the network, not the coin symbol ("ETH logo" on
  // the OP mark mislabels it); a token's mark keeps its symbol alt.
  const headerLogoAlt =
    token === null ? `${config.displayName} logo` : `${tokenSymbol} logo`;
  const title = qrCardTitle(token, chain);
  const subtitle = qrCardSubtitle(chain, networkDisplayName);
  const networkName = networkDisplayName ?? config.displayName;
  return (
    <div
      data-testid="qr-card-page-header"
      className="flex w-full flex-col items-center gap-2"
    >
      <div className="flex items-center gap-3">
        <div
          data-testid="qr-card-header"
          className="relative rounded-full bg-white p-1 shadow-sm"
        >
          <LogoImage src={tokenLogo} alt={headerLogoAlt} size="md" />
          {showChainBadge(tokenLogo, chainLogo) && (
            <span className="absolute -bottom-1 -right-1 flex rounded-full border-2 border-white bg-white">
              <LogoImage
                src={chainLogo}
                alt={`${config.displayName} logo`}
                size="sm"
              />
            </span>
          )}
        </div>
        <h2
          data-testid="qr-card-title"
          className="font-display text-[22px] font-medium leading-tight text-ink"
        >
          {title}
        </h2>
      </div>
      <NetworkSubtitle
        subtitle={subtitle}
        networkName={networkName}
        className="text-center text-[15px] leading-[22px] text-text-secondary-gray"
        boldClassName="font-bold text-ink"
      />
    </div>
  );
}

export function QrCardPageFooter({
  compact = false,
}: {
  /**
   * Receive-fit (Lane F): the details step renders its cards
   * compact, so the page footer takes the same screen-reader-only
   * treatment as the in-card tagline — it stays in the DOM (and
   * the PNG exporter re-draws it from data), while the visible
   * tagline lives in the Manage panel.
   */
  compact?: boolean;
}): React.ReactElement {
  // Q1 (S2-18, 2026-11-29): the footer is the tagline only now.
  // The "Open the Bawa link ›" line is gone: it was plain text, not
  // a link, in-app and static text in the PNG — dead furniture no
  // other template carries. The share link itself is still shown
  // below the card with a working Copy link button.
  return (
    <div
      data-testid="qr-card-page-footer"
      className={`flex w-full flex-col items-center gap-1${compact ? ' sr-only' : ''}`}
    >
      <QrCardFooter className="text-center text-[15px] text-text-secondary-gray" />
    </div>
  );
}

export function QrCard({
  qrValue,
  amountText,
  address,
  token,
  chain,
  onCopyAddress,
  networkDisplayName,
  template = DEFAULT_QR_CARD_TEMPLATE,
  compact = false,
}: QrCardProps) {
  const config = chainConfig(chain);
  const subline = qrCardTokenSubline(token, chain);
  const tokenSymbol = token === null ? config.symbol : token.symbol;
  // Lane 4 (honest remains, 2026-11-28): a native coin's header mark
  // is its chain's mark (chain id first, symbol second) - the old
  // symbol-only lookup showed the link mark for BNB and every other
  // native whose symbol is not in the token map. A token's own
  // resolved icon wins; see qrCardHeaderLogoFor in token-logo.
  const tokenLogo = qrCardHeaderLogoFor(token, chain);
  const chainLogo = chainLogoFor(chain) ?? tokenLogoFor(chain);
  // Q1 (S2-13): a native coin's header mark IS its chain's mark, so
  // its alt names the network, not the coin symbol ("ETH logo" on
  // the OP mark mislabels it); a token's mark keeps its symbol alt.
  const headerLogoAlt =
    token === null ? `${config.displayName} logo` : `${tokenSymbol} logo`;
  // The mark in the centre of the QR: the asset's logo where the
  // repo has one, else the network's mark, else no mark at all.
  const centreLogoSrc = tokenLogo ?? chainLogo;
  const qrVisual = QR_CARD_TEMPLATE_QR[template];
  const discLogoSrc = useDiscLogoImage(
    template === 'a' ? centreLogoSrc : undefined,
  );
  const title = qrCardTitle(token, chain);
  const subtitle = qrCardSubtitle(chain, networkDisplayName);
  const networkName = networkDisplayName ?? config.displayName;
  // Deep Audit 4 (F2, §5.1 rebuild): compact display scaling. The
  // svg keeps its intrinsic size (the PNG export serialises it
  // unchanged); CSS scales the display to 120 px, and the wrapper
  // below caps it there. Template A already scaled this way (D9).
  // Receive-fit (Lane F): 160 px -> 120 px — the 40 px saved puts
  // the Share button above the sticky bottom nav at 390/412.
  const qrSvgClassName =
    template === 'a' || compact ? 'h-auto w-full' : undefined;
  const qrWrapClass = compact ? 'w-[120px] shrink-0' : 'shrink-0';
  const qrWrapClassA = compact
    ? 'w-[63%] max-w-[120px] shrink-0'
    : 'w-[63%] max-w-[218px] shrink-0';
  // The header disc + title, visually hidden in compact mode — still
  // in the DOM (tests and screen readers read them); the page shows
  // the same identity visibly in its summary row. 'contents' when
  // not compact, so the wrapper adds no layout of its own.
  const identityClassName = compact ? 'sr-only' : 'contents';
  // Enable-all Batch 3: animated shell around the static plate
  // (qr-frame.tsx). Every template shares this element, so every
  // Receive card gets the same entrance + corner brackets; the
  // payload, modules and quiet zone are unchanged.
  const qrCode = (
    <QrFrame>
    <QRCodeSVG
      value={qrValue}
      size={qrVisual.size}
      // Template A only (D9): the code displays at 63% of the card's
      // content width, capped at the 218 design size — the svg keeps
      // its intrinsic 218 size (the PNG export serialises it
      // unchanged), CSS scales the display. Every other template
      // renders its code at its fixed size, className untouched.
      // Compact (F2): every template scales the same way, to 120 px.
      className={qrSvgClassName}
      // UX-major Lane 1: C has no tile, so its quiet zone is the
      // margin alone — 6 modules there (was 4 everywhere), the
      // generous breathing Bitget's bare code has. The other
      // templates keep 4 modules inside their tiles.
      marginSize={template === 'c' ? 6 : 4}
      level="H"
      fgColor={qrVisual.fg}
      bgColor={qrVisual.bg}
      title={qrValue}
      aria-label={`QR code for receiving on ${networkName}`}
      imageSettings={
        template === 'a'
          ? discLogoSrc === undefined
            ? undefined
            : {
                src: discLogoSrc,
                width: qrVisual.logo,
                height: qrVisual.logo,
                excavate: true,
              }
          : centreLogoSrc === undefined
            ? undefined
            : {
                src: centreLogoSrc,
                width: qrVisual.logo,
                height: qrVisual.logo,
                excavate: true,
              }
      }
    />
    </QrFrame>
  );

  if (template === 'a') {
    // QR-colour deep re-fix, Lane B (2026-11-29, hands-on, 0 Sol):
    // the card is restructured toward the PNG export's composition
    // (Lane A §6/§8 D1–D5, D9) — the colours are untouched, the
    // shape is not the 324×921 slab any more. The header, title,
    // subtitle and footer tagline live on the Receive page
    // (QrCardPageHeader / QrCardPageFooter, rendered by receive.tsx
    // when this template is picked); the card itself is only the QR
    // tile, the amount, a full-width hairline, the single-row
    // address band and the anchored brand row. The Starknet warning
    // stays in the card, first, so it still sits directly before
    // the QR it warns about (it renders only on starknet).
    return (
      <div
        data-testid="qr-card"
        data-template="a"
        className={`flex w-full flex-col items-center ${compact ? 'gap-2 px-5 py-3' : 'gap-4 px-6 py-5'} rounded-[24px] bg-qr-teal-deep`}
      >
        <StarknetWarning
          chain={chain}
          className="text-center text-[13px] leading-[19px] text-white"
        />
        {/* The QR tile: no capped inner container any more — the
            card IS the tile (one flat field, like the PNG). The code
            displays at 63% of the card's content width, capped at
            the 218 design size (D9): 174 px @390, 188 @412, 218
            @1280. The svg keeps its 218 intrinsic size (the PNG
            export serialises it unchanged); CSS scales the display,
            so the quiet zone (4 modules + the card's breathing
            room) holds at every width. */}
        <div
          data-testid="qr-card-tile"
          className="flex w-full flex-col items-center"
        >
          <div id="qr-card-qr" className={qrWrapClassA}>
            {qrCode}
          </div>
          <p className="mt-4 text-center font-display text-xl font-bold text-white">
            {amountText ?? 'Any amount'}
          </p>
        </div>
        {/* The hairline spans the FULL card width (D2): it bleeds
            past the card padding to the card's edges, like the PNG's
            hairline (full 352 design px) — the old border-t on the
            band inside the max-w-[352px] tile container spanned only
            81–86% of the card and read as a content divider. */}
        <div
          className="-mx-6 w-[calc(100%+3rem)] border-t border-qr-hairline-teal"
          aria-hidden="true"
        />
        {/* Single-row band (D2), mirroring the PNG's geometry
            (payment-links.ts:1599–1606, :2063–2080): label + two
            address lines on the left, the coral copy pill on the
            right (Q1, S2-15: the labelled pill every template
            shares — the old icon-only disc was one of three
            different Copy affordances). The re-proof for the first
            fix's overlap (Lane B, 2026-11-28: the single-row
            address column was 136 px vs 168 px needed): dropping
            the identicon (D3) frees 32 px + the gap, and the band
            now spans the full card content width, so the column is
            190 px @390 with the ~74 px pill — a 21-char line at
            14 px bold mono measures 168 px (JetBrains Mono), 22 px
            of slack; a 22-char line is 176 px, still clear;
            verified in the browser at 390/412/1280, see the lane
            report. */}
        <div className="flex w-full items-center gap-3">
          <div className="min-w-0 flex-1">
            <span className="block text-sm text-qr-muted">
              Receiving address
            </span>
            <AddressLines
              address={address}
              className="font-mono text-[14px] font-bold leading-6 text-white"
            />
          </div>
          <CardCopyButton
            onCopyAddress={onCopyAddress}
            variant="coral"
            ringClassName="focus-visible:ring-white"
          />
        </div>
        {/* Brand row, anchored (D5): a hairline above it, like
            Template B's divider, and a tighter row — 40 px mark,
            20 px wordmark — so it is ~53 px, not 88 px of empty
            teal. One coral accent only (D4): the copy pill above is
            the card's single coral; the centre disc is a white disc
            with a dark-teal diamond (useDiscLogoImage) and this mark
            is a white square with a dark-teal B. */}
        {/* Deep Audit 4 (F2): the brand row is dropped in compact mode
            — the page header already says Bawa, and the PNG keeps it. */}
        {!compact && (
        <div className="flex w-full items-center justify-center border-t border-qr-hairline-teal pt-3">
          <BrandMark
            markClassName="size-10 rounded-[10px] bg-white text-xl"
            markTextClassName="text-qr-teal-deep"
            textClassName="text-xl font-medium text-white"
          />
        </div>
        )}
      </div>
    );
  }

  if (template === 'c') {
    // UX-major Lane 1: one even 24 px rhythm (was gap-8 with
    // -mt-2/-mt-6/-mt-4/-mt-6 hacks — the subtitle crowded the title
    // and the wordmark floated far below Copy, which is why C read as
    // unfinished). Tighter top/bottom pads, larger title and amount,
    // 13 px address, grey wordmark instead of faint.
    // Lane B: the bare card gets a hairline + soft shadow, so the
    // white reads as a card on the paper page, and the footer
    // tagline sits above the wordmark.
    return (
      <div
        data-testid="qr-card"
        data-template="c"
        className={`flex w-full flex-col items-center ${compact ? 'gap-2 px-5 py-3' : 'gap-6 px-6 py-6'} rounded-[24px] border border-border bg-white shadow-lg`}
      >
        <div className={identityClassName}>
        <LogoImage src={centreLogoSrc} alt={headerLogoAlt} size="xl" />
        <h2
          data-testid="qr-card-title"
          className="text-center text-[28px] font-semibold leading-tight text-qr-nearblack"
        >
          {title}
        </h2>
        </div>
        <NetworkSubtitle
          subtitle={subtitle}
          networkName={networkName}
          className="text-center text-sm text-qr-grey"
          boldClassName="font-bold text-qr-nearblack"
        />
        <StarknetWarning
          chain={chain}
          className="text-center text-[13px] leading-[19px] text-qr-nearblack"
        />
        <div data-testid="qr-card-tile" className="shrink-0">
          <div id="qr-card-qr" className={qrWrapClass}>
            {qrCode}
          </div>
        </div>
        <p
          data-testid="qr-card-instruction"
          className="text-center text-sm text-qr-grey"
        >
          {QR_CARD_SCAN_LINE}
        </p>
        <p className="text-center text-base font-bold text-qr-nearblack">
          {amountText ?? 'Any amount'}
        </p>
        <div className="flex w-full items-center justify-center gap-2">
          <AddressIdenticon address={address} size={24} />
          <AddressLines
            address={address}
            className="min-w-0 flex-1 text-center font-mono text-[13px] leading-[19px] text-qr-grey"
          />
        </div>
        {/* Q1 (S2-15): the underlined text link was the third Copy
            affordance — now the shared labelled pill, like every
            other template. */}
        <CardCopyButton
          onCopyAddress={onCopyAddress}
          variant="white"
          ringClassName="focus-visible:ring-ink"
        />
        <QrCardFooter
          className={
            compact
              ? 'text-center text-sm text-qr-grey sr-only'
              : 'text-center text-sm text-qr-grey'
          }
        />
        {/* Deep Audit 4 (F2): the brand wordmark is dropped in compact
            mode — the page header already says Bawa. */}
        {!compact && (
        <p className="text-[13px] font-semibold tracking-wide text-qr-grey">
          Bawa
        </p>
        )}
      </div>
    );
  }

  if (template === 'd') {
    return (
      <div
        data-testid="qr-card"
        data-template="d"
        className={`flex w-full flex-col items-start ${compact ? 'gap-2 p-3' : 'gap-6 p-6'} rounded-[24px] bg-coral`}
      >
        <div className="flex w-full items-start justify-between gap-4">
          <div className="min-w-0 space-y-3">
            <h2
              data-testid="qr-card-title"
              className={`font-display text-[34px] font-medium leading-tight text-ink${compact ? ' sr-only' : ''}`}
            >
              {title}
            </h2>
            <NetworkSubtitle
              subtitle={subtitle}
              networkName={networkName}
              className="text-[15px] leading-[22px] text-ink"
              boldClassName="font-bold text-ink"
            />
            <StarknetWarning
              chain={chain}
              className="text-left text-[13px] leading-[19px] text-ink"
            />
          </div>
          <span className={`flex size-[72px] shrink-0 items-center justify-center rounded-full bg-white${compact ? ' sr-only' : ''}`}>
            <LogoImage
              src={chainLogo ?? tokenLogo}
              alt={`${config.displayName} logo`}
              size="lg"
            />
          </span>
        </div>
        <div
          data-testid="qr-card-tile"
          className="self-center rounded-[24px] bg-white p-6 shadow-lg"
        >
          <div id="qr-card-qr" className={qrWrapClass}>
            {qrCode}
          </div>
        </div>
        <div className="space-y-2">
          <p className="font-display text-2xl font-bold text-ink">
            {amountText ?? 'Any amount'}
          </p>
          <span className="block h-1 w-12 bg-sun" aria-hidden="true" />
        </div>
        {/* Lane B: the strip is an inset rounded panel now, not a
            full-bleed band — the card's 24 px radius shows on all
            four sides, and the footer tagline sits under it. */}
        {/* Q1 (S2-15 + strip fit, 2026-11-29): the strip is two
            rows now — identicon + the FULL address on the first,
            the Copy pill right-aligned on the second. The labelled
            pill beside the address did not fit at 390: the strip's
            address column is ~116 px there, a 21-char mono line
            needs ~176 px, so the address was cut mid-string
            ("…cC6") and the receiver could not see the whole
            address to check it. The pill keeps its place at the
            strip's right edge, under the address. */}
        <div className="flex w-full flex-col gap-3 rounded-[16px] bg-ink px-4 py-4">
          <div className="flex w-full items-center gap-3">
            <AddressIdenticon address={address} size={28} />
            <AddressLines
              address={address}
              className="min-w-0 flex-1 font-mono text-sm leading-5 text-white"
            />
          </div>
          <div className="flex w-full justify-end">
            <CardCopyButton
              onCopyAddress={onCopyAddress}
              variant="white"
              ringClassName="focus-visible:ring-white"
            />
          </div>
        </div>
        <QrCardFooter
          className={compact ? 'text-[15px] text-ink sr-only' : 'text-[15px] text-ink'}
        />
        {/* Deep Audit 4 (F2): the brand row is dropped in compact mode. */}
        {!compact && (
        <BrandMark
          markClassName="size-9 rounded-[8px] bg-ink text-xl"
          textClassName="font-display text-[22px] font-medium text-ink"
        />
        )}
      </div>
    );
  }

  if (template === 'e') {
    return (
      <CentredQrCard
        template="e"
        compact={compact}
        rootClassName="bg-sun"
        titleClassName="text-ink"
        subtitleClassName="text-ink"
        subtitleBoldClassName="font-bold text-ink"
        warning={
          <StarknetWarning
            chain={chain}
            className="text-center text-[13px] leading-[19px] text-ink"
          />
        }
        tileClassName="rounded-[24px] bg-white p-6 shadow-lg"
        amountClassName="text-ink"
        amountSizeClassName="text-[22px]"
        underlineClassName="bg-coral"
        strip={
          <div className="flex w-full flex-col gap-3 rounded-[16px] bg-ink px-4 py-4">
            <div className="flex w-full items-center gap-3">
              <AddressIdenticon address={address} size={28} />
              <AddressLines
                address={address}
                className="min-w-0 flex-1 font-mono text-sm leading-5 text-white"
              />
            </div>
            {/* Q1 (S2-15 + strip fit, 2026-11-29): the Copy pill
                sits under the address, not beside it — beside it
                the address column was ~116 px at 390 and a 21-char
                mono line needs ~176 px, so the address was cut
                mid-string. */}
            <div className="flex w-full justify-end">
              <CardCopyButton
                onCopyAddress={onCopyAddress}
                variant="white"
                ringClassName="focus-visible:ring-white"
              />
            </div>
          </div>
        }
        footerClassName="text-center text-[15px] text-ink"
        markClassName="size-9 rounded-[8px] bg-ink text-xl"
        markTextClassName="text-white"
        brandTextClassName="font-display text-[22px] font-medium text-ink"
        tokenLogo={tokenLogo}
        chainLogo={chainLogo}
        headerLogoAlt={headerLogoAlt}
        config={config}
        title={title}
        subtitle={subtitle}
        networkName={networkName}
        amountText={amountText}
        qrCode={qrCode}
      />
    );
  }

  if (template === 'f') {
    return (
      <CentredQrCard
        template="f"
        compact={compact}
        rootClassName="bg-ink"
        titleClassName="text-white"
        subtitleClassName="text-qr-faint"
        subtitleBoldClassName="font-bold text-white"
        warning={
          <StarknetWarning
            chain={chain}
            className="text-center text-[13px] leading-[19px] text-white"
          />
        }
        tileClassName="rounded-[24px] bg-white p-6 shadow-lg"
        amountClassName="text-white"
        // UX-major Lane 1: F's amount is 22 px like E's (was 20) —
        // the two centred cards share one amount step now.
        amountSizeClassName="text-[22px]"
        underlineClassName="bg-sun"
        strip={
          <div className="flex w-full flex-col gap-3 rounded-[16px] bg-paper px-4 py-4">
            <div className="flex w-full items-center gap-3">
              <AddressIdenticon address={address} size={28} />
              <AddressLines
                address={address}
                className="min-w-0 flex-1 font-mono text-sm leading-5 text-ink"
              />
            </div>
            {/* Q1 (S2-15 + strip fit, 2026-11-29): the Copy pill
                sits under the address, not beside it — beside it
                the address column was ~116 px at 390 and a 21-char
                mono line needs ~176 px, so the address was cut
                mid-string. */}
            <div className="flex w-full justify-end">
              <CardCopyButton
                onCopyAddress={onCopyAddress}
                variant="white"
                ringClassName="focus-visible:ring-ink"
              />
            </div>
          </div>
        }
        footerClassName="text-center text-[15px] text-qr-faint"
        markClassName="size-9 rounded-[8px] bg-sun text-xl"
        markTextClassName="text-ink"
        brandTextClassName="font-display text-[22px] font-medium text-white"
        tokenLogo={tokenLogo}
        chainLogo={chainLogo}
        headerLogoAlt={headerLogoAlt}
        config={config}
        title={title}
        subtitle={subtitle}
        networkName={networkName}
        amountText={amountText}
        qrCode={qrCode}
      />
    );
  }

  if (template === 'g') {
    return (
      <div
        data-testid="qr-card"
        data-template="g"
        className={`relative flex w-full flex-col items-center ${compact ? 'gap-2 p-3' : 'gap-5 p-5'} rounded-[24px] border border-border bg-paper shadow-lg`}
      >
        <div className={identityClassName}>
        <div
          data-testid="qr-card-header"
          className="relative mt-1 rounded-full border border-border bg-paper p-1"
        >
          <LogoImage src={tokenLogo} alt={headerLogoAlt} size="lg" />
          {showChainBadge(tokenLogo, chainLogo) && (
            <span className="absolute -bottom-1 -right-1 flex rounded-full border-2 border-paper bg-paper">
              <LogoImage
                src={chainLogo}
                alt={`${config.displayName} logo`}
                size="sm"
              />
            </span>
          )}
        </div>
        <h2
          data-testid="qr-card-title"
          className="text-center font-display text-[28px] leading-tight text-ink"
        >
          {title}
        </h2>
        </div>
        <NetworkSubtitle
          subtitle={subtitle}
          networkName={networkName}
          className="text-center text-sm text-ink"
          boldClassName="font-bold"
        />
        <StarknetWarning
          chain={chain}
          className="text-center text-[13px] leading-[19px] text-ink"
        />
        <div
          data-testid="qr-card-tile"
          className="rounded-[20px] border border-border bg-white p-4"
        >
          <div id="qr-card-qr" className={qrWrapClass}>
            {qrCode}
          </div>
        </div>
        <div className="relative w-[calc(100%+2.5rem)]">
          <div
            className="border-t border-dashed border-ink"
            aria-hidden="true"
          />
          <span
            className="absolute -left-2 -top-2 size-4 rounded-full border border-ink bg-paper"
            aria-hidden="true"
          />
          <span
            className="absolute -right-2 -top-2 size-4 rounded-full border border-ink bg-paper"
            aria-hidden="true"
          />
        </div>
        <div className="-mx-5 -mb-5 flex w-[calc(100%+2.5rem)] flex-col items-center gap-4 rounded-b-[24px] bg-sun px-5 pb-5 pt-5">
          <p className="text-center font-display text-[22px] font-bold text-ink">
            {amountText ?? 'Any amount'}
          </p>
          <div className="flex w-full items-center justify-center gap-2">
            <AddressIdenticon address={address} size={24} />
            <AddressLines
              address={address}
              className="min-w-0 flex-1 text-center font-mono text-[13px] leading-[19px] text-ink"
            />
          </div>
          {/* Q1 (S2-15): same labelled pill as every other template
              now — the shared CardCopyButton. */}
          <CardCopyButton
            onCopyAddress={onCopyAddress}
            variant="white"
            ringClassName="focus-visible:ring-ink"
          />
          <QrCardFooter
            className={
              compact
                ? 'text-center text-sm text-ink sr-only'
                : 'text-center text-sm text-ink'
            }
          />
          {/* Deep Audit 4 (F2): the brand row is dropped in compact mode. */}
          {!compact && (
          <div className="flex w-full items-center justify-center border-t border-border pt-3">
            <BrandMark
              markClassName="size-7 rounded-[8px] bg-coral text-lg"
              textClassName="font-display text-lg font-bold text-ink"
            />
          </div>
          )}
        </div>
      </div>
    );
  }

  // Template B (default): Lane B restyled it flat and premium —
  // white card, 24 px clean radius, 1 px hairline, soft shadow; the
  // QR tile is paper on white with a hairline, the address sits in
  // its own soft panel, and the tagline and brand row are quiet
  // secondary grey under a hairline rule. The wobbly radius, the
  // 2 px ink frames and the hard offset shadow are gone.
  return (
    <div
      data-testid="qr-card"
      data-template="b"
      className={`flex flex-col items-center ${compact ? 'gap-2 p-3' : 'gap-5 p-6'} rounded-[24px] border border-border bg-white shadow-lg`}
    >
      <div className={identityClassName}>
      {/* The header: the asset's mark in a circle, with the network's
          mark as a small badge on its bottom-right edge — the card's
          face, so the receiver knows at a glance which coin and which
          network this card is for. Q1 (S2-13): the badge is omitted
          when the two marks are the same image (a native coin). */}
      <div
        data-testid="qr-card-header"
        className="relative mt-1 rounded-full bg-white p-1 shadow-sm"
      >
        <LogoImage src={tokenLogo} alt={headerLogoAlt} size="lg" />
        {showChainBadge(tokenLogo, chainLogo) && (
          <span className="absolute -bottom-1 -right-1 flex rounded-full border-2 border-white bg-white">
            <LogoImage
              src={chainLogo}
              alt={`${config.displayName} logo`}
              size="sm"
            />
          </span>
        )}
      </div>
      <h2
        data-testid="qr-card-title"
        className="text-center font-display text-[28px] leading-tight text-ink"
      >
        {title}
      </h2>
      </div>
      <NetworkSubtitle
        subtitle={subtitle}
        networkName={networkName}
        className="text-center text-sm text-text-secondary-gray"
        boldClassName="font-bold text-ink"
      />
      <StarknetWarning
        chain={chain}
        className="text-center text-[13px] leading-[19px] text-ink"
      />
      {/* Lane B: the QR in its own clean tile — a paper panel with a
          1 px hairline on the white card, 20 px radius, no ink frame
          and no hard offset shadow. The asset's mark sits in the
          centre of the code (imageSettings, excavated, level H) —
          the same mark as the header circle, so the code and the
          card read as one thing. */}
      <div
        data-testid="qr-card-tile"
        className="rounded-[20px] border border-border bg-paper p-4"
      >
        <div id="qr-card-qr" className={qrWrapClass}>
          {qrCode}
        </div>
      </div>
      {/* UX-major Lane 1: the amount is bold (was regular — the PNG
          already drew it 700, so in-app and PNG disagreed), and the
          tile padding is 16 px (was 8), so the code breathes. */}
      <p className="text-center font-display text-[22px] font-bold text-ink">
        {amountText ?? 'Any amount'}
      </p>
      {/* The address in its own soft panel: the full string, never
          truncated — a receiver who cannot see the whole address
          cannot check it. The label names it, and the copy button
          beside the label copies the whole address. The address
          reads as balanced lines (21 + 21 for a 42-char address),
          never break-all mid-address. */}
      <div className="w-full rounded-[16px] border border-border bg-paper px-4 py-3">
        <div className="flex items-center justify-between gap-2">
          <span className="text-sm text-text-secondary-gray">
            Receiving address
          </span>
          {/* Q1 (S2-15): same labelled pill as every other template
              now — the shared CardCopyButton. */}
          <CardCopyButton
            onCopyAddress={onCopyAddress}
            variant="white"
            ringClassName="focus-visible:ring-ink"
          />
        </div>
        <div className="mt-2 flex w-full items-start gap-2">
          <AddressIdenticon address={address} size={24} />
          <AddressLines
            address={address}
            className="min-w-0 flex-1 text-center font-mono text-[13px] leading-[19px] text-ink"
          />
        </div>
      </div>
      {/* The token's full name and network — only for tokens, where
          the symbol alone does not say which coin this is. A native
          coin's title and subtitle already name it and its network. */}
      {token !== null && (
        <p className="text-center text-sm text-text-secondary-gray">{subline}</p>
      )}
      <QrCardFooter
        className={
          compact
            ? 'text-center text-sm text-text-secondary-gray sr-only'
            : 'text-center text-sm text-text-secondary-gray'
        }
      />
      {/* Deep Audit 4 (F2): the brand row is dropped in compact mode. */}
      {!compact && (
      <div className="flex w-full items-center justify-center border-t border-border pt-3">
        <BrandMark
          markClassName="size-7 rounded-[8px] bg-coral text-lg"
          textClassName="font-display text-lg font-bold text-ink"
        />
      </div>
      )}
    </div>
  );
}
