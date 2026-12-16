// Iter27: amount drafts in sessionStorage are stamped with the
// network mode and account they were typed under. The on-screen
// guards (iter24-26) cannot run while the screen is unmounted, so
// a mode flip or account switch in another tab used to resurrect
// the amount on return with no note. On mount, a draft whose stamp
// does not match the current mode/account has its amount cleared
// (recipient/label kept) and the form says so. A legacy draft with
// no stamp never matches: its amount is cleared, the safe side.
export function draftStampMatches(
  stamp: unknown,
  devnet: boolean,
  account: number | null,
): boolean {
  if (stamp === null || typeof stamp !== 'object') return false;
  const record = stamp as { devnet?: unknown; account?: unknown };
  return record.devnet === devnet && record.account === account;
}
