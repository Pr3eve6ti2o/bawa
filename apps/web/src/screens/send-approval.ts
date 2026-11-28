// Send approval stages (P3a S11a/S11b). Leaf module: it imports nothing,
// so the send-review screen can use the stage type without importing
// send.tsx — which would create a screens/send.tsx <->
// screens/send-review.tsx cycle (send.tsx renders SendReview). The cycle
// check (scripts/check-wallet-cycles.mjs) counts type-only imports as
// edges, so the type must live here, not in send.tsx.
export const SEND_APPROVAL_STAGES = [
  'review',
  'simulating',
  'signing',
  'signed',
  // Send-fix Lane D (owner order 2026-11-29): mainnet broadcast is live
  // behind an explicit confirmation. After signing, the flow waits on
  // 'ready-to-send' until the user taps Send now; 'broadcasting' is the
  // submit in flight, 'sent' is the submitted broadcast, and
  // 'broadcast-failed' is a refused or unclear broadcast (the signed
  // transaction stays available either way). The old
  // 'broadcast-disabled' stage is gone with the disabled broadcast.
  'ready-to-send',
  'broadcasting',
  'sent',
  'broadcast-failed',
  // TEMPORARY devnet mode: the signed transaction is broadcasting to
  // the test network (broadcastSignedDevnet). Mainnet has no such stage.
  'broadcast-devnet',
] as const;

export type SendApprovalStage = (typeof SEND_APPROVAL_STAGES)[number];

export function canStartSigning(stage: SendApprovalStage): boolean {
  return stage === 'review';
}
