// @vitest-environment jsdom
// Lane 3 (UX-major): the review screen's transparency additions —
// shortened recipient with the full address on tap, the self-send
// note, and the copycat token warning. No signing or broadcast is
// exercised here: the Send button is never clicked.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { SendReview, reviewHeroSizeClass, reviewRowAmountSizeClass, type SendReviewProps } from './send-review';

const RECIPIENT = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';

function baseProps(extra: Partial<SendReviewProps> = {}): SendReviewProps {
  return {
    chainName: 'Ethereum',
    symbol: 'ETH',
    from: '0x0000000000000000000000000000000000000001',
    recipient: RECIPIENT,
    amount: '0.001 ETH',
    fee: '0.0001 ETH',
    total: '0.0011 ETH',
    feeNote: 'Estimated fee.',
    disabledReason: 'Sending is switched off.',
    stage: 'review',
    onBack: () => {},
    onSend: () => {},
    ...extra,
  };
}

let root: Root | null = null;
let container: HTMLDivElement | null = null;

function render(props: SendReviewProps): void {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
  act(() => {
    root?.render(<SendReview {...props} />);
  });
}

afterEach(() => {
  act(() => {
    root?.unmount();
  });
  root = null;
  container?.remove();
  container = null;
  vi.restoreAllMocks();
});

describe('SendReview transparency (Lane 3)', () => {
  it('shows the recipient shortened, with the full address on tap', () => {
    render(baseProps());
    const summary = container?.querySelector('summary');
    expect(summary?.textContent).toBe('0x742d…f44e');
    // The full address is in the disclosure, with Copy beside it.
    expect(container?.textContent).toContain(RECIPIENT);
    expect(
      container?.querySelector('[aria-label="Copy recipient address"]'),
    ).not.toBeNull();
  });

  it('pairs the From and Recipient addresses with their identicons', () => {
    // Lane P2-C (M6): the signer checks the picture at a glance —
    // the From identicon sits in the From row, the Recipient one in
    // the (always visible) summary, before the disclosure is opened.
    render(baseProps());
    const identicons = container?.querySelectorAll(
      'svg[data-testid="address-identicon"]',
    );
    expect(identicons).toHaveLength(2);
    const fromTerm = [...(container?.querySelectorAll('dt') ?? [])].find(
      (dt) => dt.textContent === 'From',
    );
    const fromRow = fromTerm?.closest('div');
    expect(fromRow?.querySelector('svg[data-testid="address-identicon"]')).not.toBeNull();
    const summary = container?.querySelector('summary');
    expect(summary?.querySelector('svg[data-testid="address-identicon"]')).not.toBeNull();
    expect(summary?.textContent).toBe('0x742d…f44e');
  });

  it('notes a send to your own address, and stays silent otherwise', () => {
    render(baseProps({ from: RECIPIENT }));
    expect(container?.textContent).toContain(
      'You are sending to your own address.',
    );
    render(baseProps());
    expect(container?.textContent).not.toContain(
      'You are sending to your own address.',
    );
  });

  it('shows the copycat token warning when given, and hides it otherwise', () => {
    const warning =
      'Unverified USDC — a verified USDC exists on Ethereum. Check the contract address before signing.';
    render(baseProps({ tokenWarning: warning }));
    expect(container?.textContent).toContain('Check the token');
    expect(container?.textContent).toContain(warning);
    render(baseProps());
    expect(container?.textContent).not.toContain('Check the token');
  });

  it('shows the recipient warning when given, and hides it otherwise (audit W-12)', () => {
    const warning =
      'This address is new — it is not in your address book or history. Check it carefully before sending.';
    render(baseProps({ recipientWarning: warning }));
    expect(container?.textContent).toContain('Check the recipient');
    expect(container?.textContent).toContain(warning);
    render(baseProps());
    expect(container?.textContent).not.toContain('Check the recipient');
  });

  it('still shows network, amount, fee and total rows', () => {
    render(baseProps());
    const text = container?.textContent ?? '';
    expect(text).toContain('Ethereum · ETH');
    expect(text).toContain('0.001 ETH');
    expect(text).toContain('0.0001 ETH');
    expect(text).toContain('0.0011 ETH');
  });
});

describe('SendReview disclosures are 44px tap targets (Lane G4)', () => {
  it('gives the recipient disclosure a 44px hit area', () => {
    // The recipient summary is a ~24px line before the fix — a tap
    // target below the 44px bar at mobile widths.
    render(baseProps());
    const summary = container?.querySelector('summary');
    expect(summary).not.toBeNull();
    expect(summary?.classList.contains('min-h-11')).toBe(true);
  });
});

describe('SendReview single-tap Send (Send-flow fix, 2026-11-29)', () => {
  it('offers one Send button and no Sign offline or Send now button', () => {
    render(baseProps());
    const buttons = [...(container?.querySelectorAll('button') ?? [])];
    expect(
      buttons.filter((button) => button.textContent?.trim() === 'Send'),
    ).toHaveLength(1);
    expect(
      buttons.some((button) =>
        /sign offline|send now/i.test(button.textContent ?? ''),
      ),
    ).toBe(false);
  });

  it('says one tap sends it, and the review helper says the same', () => {
    render(baseProps());
    const text = container?.textContent ?? '';
    expect(text).toContain('One tap sends it.');
    expect(text).toContain(
      'tapping Send signs and broadcasts in one tap',
    );
    expect(text).not.toContain('Signing is offline. Sending needs');
    expect(text).not.toContain('Sign offline');
  });

  it('disables Send while the send is in flight', () => {
    render(baseProps({ stage: 'signing' }));
    const sendButton = [...(container?.querySelectorAll('button') ?? [])].find(
      (button) => button.textContent?.trim() === 'Send',
    );
    expect(sendButton?.disabled).toBe(true);
  });
});

describe('SendReview amount/fee display (Lane B, Send-flow fix)', () => {
  function rowDd(label: string): HTMLElement | null {
    const dt = [...(container?.querySelectorAll('dt') ?? [])].find(
      (el) => el.textContent === label,
    );
    return dt?.closest('div')?.querySelector('dd') ?? null;
  }

  it('sizes the hero by the amount length so a long amount fits', () => {
    // The owner's amount (Step 4 Review, OP Mainnet): at text-4xl it
    // measured 378 px in a 332 px box at 412 px and clipped at the
    // right edge. It must render in full, at the smaller hero size.
    render(
      baseProps({
        amount: '0.000049978427288 ETH',
        fee: '0.000000032431791 ETH (≈ $0.00)',
        total: '0.000050010859079 ETH',
      }),
    );
    const hero = container?.querySelector('p.text-2xl');
    expect(hero).not.toBeNull();
    expect(hero?.textContent).toBe('0.000049978427288 ETH');
    expect(container?.querySelector('p.text-4xl')).toBeNull();
  });

  it('keeps the big hero for short amounts', () => {
    render(baseProps());
    const hero = container?.querySelector('p.text-4xl');
    expect(hero).not.toBeNull();
    expect(hero?.textContent).toBe('0.001 ETH');
  });

  it('reviewHeroSizeClass steps down at the measured thresholds', () => {
    expect(reviewHeroSizeClass('0.001 ETH')).toBe('text-4xl');
    expect(reviewHeroSizeClass('12345678901 ETH')).toBe('text-4xl');
    expect(reviewHeroSizeClass('123456789012 ETH')).toBe('text-3xl');
    expect(reviewHeroSizeClass('12345678901234 ETH')).toBe('text-3xl');
    expect(reviewHeroSizeClass('0.000049978427288 ETH')).toBe('text-2xl');
    expect(reviewHeroSizeClass('123456789012345678 ETH')).toBe('text-xl');
    expect(reviewHeroSizeClass('123456789012345678901 ETH')).toBe('text-xl');
    expect(reviewHeroSizeClass('0.000000000123456789012345 ETH')).toBe(
      'text-base',
    );
  });

  it('reviewRowAmountSizeClass steps down for long numbers (R16)', () => {
    expect(reviewRowAmountSizeClass('0.001 ETH')).toBe('text-base');
    expect(reviewRowAmountSizeClass('12345678901234567890 ETH')).toBe('text-base');
    expect(reviewRowAmountSizeClass('123456789012345678901 ETH')).toBe('text-sm');
    expect(reviewRowAmountSizeClass('12345678901234567890123456 ETH')).toBe('text-sm');
    expect(reviewRowAmountSizeClass('12345678901234567890123456789 ETH')).toBe('text-xs');
  });

  it('shows the fee as one clean number with exactly one unit', () => {
    // The garbled fee: "0.0000000215727 12 ETH (≈ $0.00)" was the exact
    // fee "0.000000021572712 ETH" split mid-number by break-words in
    // the narrow value column. The fee line must contain exactly one
    // unit, and its value cell must never break a number in two.
    render(
      baseProps({
        amount: '0.000049978427288 ETH',
        fee: '0.000000032431791 ETH (≈ $0.00)',
        total: '0.000050010859079 ETH',
      }),
    );
    const feeDd = rowDd('Estimated fee');
    expect(feeDd).not.toBeNull();
    expect(feeDd?.textContent).toBe('0.000000032431791 ETH (≈ $0.00)');
    expect(feeDd?.textContent?.match(/ETH/g)).toHaveLength(1);
    expect(feeDd?.className).not.toContain('break-words');
  });

  it('never splits the amount or total mid-number either', () => {
    render(
      baseProps({
        amount: '0.000049978427288 ETH',
        fee: '0.000000032431791 ETH (≈ $0.00)',
        total: '0.000050010859079 ETH',
      }),
    );
    for (const label of ['Amount', 'Total']) {
      const dd = rowDd(label);
      expect(dd).not.toBeNull();
      expect(dd?.className).not.toContain('break-words');
    }
    expect(rowDd('Amount')?.textContent).toBe('0.000049978427288 ETH');
    expect(rowDd('Total')?.textContent).toBe('0.000050010859079 ETH');
  });
});
