// @vitest-environment jsdom
// G-02 Lane C: the Simulation section on the review screen — all four
// states (ok / revert / unavailable / absent) plus the Solana
// observed amount. Rendering only: the run itself is covered in
// run-send-simulation.test.ts and the tap-time gate in send.test.tsx.
import { afterEach, describe, expect, it } from 'vitest';
import { createRoot, type Root } from 'react-dom/client';
import { act } from 'react-dom/test-utils';
import { SendReview, type SendReviewProps } from './send-review';
import type { TxSimulationResult } from '../wallet/tx-simulation';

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
});

const EVM_OK: TxSimulationResult = {
  status: 'ok',
  chain: 'eth',
  kind: 'native',
  amountBaseUnits: '1000000000000000',
  recipient: RECIPIENT,
  approvalsChange: 'none',
};

describe('SendReview Simulation section (G-02)', () => {
  it('ok: positive row with the expected outcome and no approvals change', () => {
    render(baseProps({ simulation: EVM_OK }));
    const text = container?.textContent ?? '';
    expect(text).toContain('Simulation');
    expect(text).toContain('Simulation: this send will go through.');
    expect(text).toContain(
      '0.001 ETH leaves your wallet and arrives at the recipient.',
    );
    expect(text).toContain('The fee is 0.0001 ETH.');
    expect(text).toContain('No token approvals change.');
    // No revert alert: the only role="alert" on the page is the
    // standing one-tap box at the bottom, which never mentions the
    // simulation.
    expect(
      [...(container?.querySelectorAll('[role="alert"]') ?? [])].some((el) =>
        (el.textContent ?? '').includes('This send would revert'),
      ),
    ).toBe(false);
  });

  it('ok on Solana with an observed amount: shows the observed figure', () => {
    render(
      baseProps({
        chainName: 'Solana',
        symbol: 'SOL',
        amount: '0.001 SOL',
        fee: '0.000005 SOL',
        total: '0.001005 SOL',
        simulation: {
          status: 'ok',
          chain: 'sol',
          kind: 'native',
          amountBaseUnits: '1000000',
          recipient: 'DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK',
          approvalsChange: 'none',
          observedRecipientAmountBaseUnits: '1000000',
        },
        simulationObservedAmount: '0.001 SOL',
      }),
    );
    expect(container?.textContent).toContain(
      'Recipient receives 0.001 SOL, as observed in the simulation.',
    );
  });

  it('ok without an observed amount: no observed line is invented', () => {
    render(baseProps({ simulation: EVM_OK }));
    expect(container?.textContent).not.toContain('as observed in the simulation');
  });

  it('revert: blocking alert with the reason, no hex', () => {
    render(
      baseProps({
        simulation: {
          status: 'revert',
          chain: 'eth',
          reason: 'ERC20: transfer amount exceeds balance',
          rawRevertData: '0x08c379a0',
        },
      }),
    );
    const alert = container?.querySelector('[role="alert"]');
    expect(alert?.textContent).toContain(
      'This send would revert: ERC20: transfer amount exceeds balance',
    );
    // The raw revert data (hex) is never shown to the user.
    expect(container?.textContent).not.toContain('0x08c379a0');
  });

  it('unavailable: honest warning row, still sendable', () => {
    render(
      baseProps({
        simulation: {
          status: 'unavailable',
          chain: 'eth',
          reason: 'The network did not answer the simulation check.',
        },
      }),
    );
    expect(container?.textContent).toContain(
      'Simulation unavailable: The network did not answer the simulation check. You can still send — this send was not checked.',
    );
  });

  it('absent (non-EVM/non-Solana chain): neutral note, never a failure', () => {
    render(baseProps({}));
    expect(container?.textContent).toContain(
      "Simulation isn't available for this chain.",
    );
    // The standing one-tap box is the only alert; no simulation
    // alert is rendered for a chain with no leg.
    expect(
      [...(container?.querySelectorAll('[role="alert"]') ?? [])].some((el) =>
        (el.textContent ?? '').includes('Simulation'),
      ),
    ).toBe(false);
  });
});
