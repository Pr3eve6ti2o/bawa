// Shared lookalike warning for recipient fields outside Send
// (Swap recipient, imported-key send — row 2.18). Send keeps its
// richer diff view; these screens get the same recognition result
// in a compact form: what it resembles, the full known address to
// compare against, and two ways forward — use the known address, or
// acknowledge the exact entered address for this one flow. The
// caller gates its primary action until one of those happens.
import type { Recognition } from '../wallet/lookalike';
import { Button } from '../ui/components/button';

export function LookalikeWarning({
  recognition,
  acknowledged,
  onUseKnown,
  onAcknowledge,
}: {
  recognition: Recognition;
  acknowledged: boolean;
  onUseKnown: (address: string) => void;
  onAcknowledge: () => void;
}) {
  if (recognition.state !== 'lookalike' || recognition.lookalike === undefined) {
    return null;
  }
  const known = recognition.lookalike.known;
  return (
    <div
      role="alert"
      className="space-y-2 rounded-flat-lg border border-error bg-paper p-3"
    >
      <p className="text-base font-semibold text-error">
        Check the recipient — lookalike address
      </p>
      <p className="text-base text-ink">
        {recognition.headline}. {recognition.detail} A lookalike can be
        planted in your history with a tiny transfer so you copy it by
        mistake.
      </p>
      <p className="break-all font-mono text-sm text-ink">
        Known {known.label ?? 'address'}: {known.address}
      </p>
      {acknowledged ? (
        <p className="text-sm text-muted-foreground">
          You checked this address and chose to continue anyway.
        </p>
      ) : (
        <div className="flex flex-wrap gap-2">
          <Button
            type="button"
            variant="secondary"
            onClick={() => onUseKnown(known.address)}
          >
            Use {known.label ?? 'the known address'} instead
          </Button>
          <Button type="button" variant="secondary" onClick={onAcknowledge}>
            I checked — continue anyway
          </Button>
        </div>
      )}
    </div>
  );
}
