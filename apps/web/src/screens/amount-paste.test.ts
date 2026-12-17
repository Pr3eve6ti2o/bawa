import { describe, expect, it, vi } from 'vitest';
import { amountPasteHandler, normaliseAmountPaste } from './amount-paste';

describe('normaliseAmountPaste (iter69)', () => {
  it('strips a leading or trailing currency symbol or code', () => {
    expect(normaliseAmountPaste('$25')).toBe('25');
    expect(normaliseAmountPaste('25 USD')).toBe('25');
    expect(normaliseAmountPaste('usd 25.50')).toBe('25.50');
    expect(normaliseAmountPaste('\u20B91,000')).toBe('1,000');
    expect(normaliseAmountPaste('2.5%')).toBe('2.5');
  });

  it('ungroups space thousands and reads a decimal comma', () => {
    expect(normaliseAmountPaste('1 000.50')).toBe('1,000.50'.replace(',', ''));
    expect(normaliseAmountPaste('0,5')).toBe('0.5');
    expect(normaliseAmountPaste('1,50')).toBe('1.50');
  });

  it('folds local-script digits in a paste (iter76)', () => {
    expect(normaliseAmountPaste('\u0660\u066b\u0665')).toBe('0.5');
    expect(normaliseAmountPaste('\uff12\uff15')).toBe('25');
  });

  it('leaves plain amounts and non-amounts to the browser', () => {
    expect(normaliseAmountPaste('25')).toBeNull();
    expect(normaliseAmountPaste('1,000.50')).toBeNull();
    expect(normaliseAmountPaste('hello')).toBeNull();
    expect(normaliseAmountPaste('$')).toBeNull();
    expect(normaliseAmountPaste('1.2.3')).toBeNull();
    expect(normaliseAmountPaste('x'.repeat(200))).toBeNull();
  });

  it('handler applies only a normalised paste', () => {
    const apply = vi.fn();
    const handler = amountPasteHandler(apply);
    const event = {
      clipboardData: { getData: () => '$25' },
      preventDefault: vi.fn(),
    };
    handler(event);
    expect(event.preventDefault).toHaveBeenCalledTimes(1);
    expect(apply).toHaveBeenCalledWith('25');
    const plain = {
      clipboardData: { getData: () => '25' },
      preventDefault: vi.fn(),
    };
    handler(plain);
    expect(plain.preventDefault).not.toHaveBeenCalled();
    expect(apply).toHaveBeenCalledTimes(1);
  });
});
