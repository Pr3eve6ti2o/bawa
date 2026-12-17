// Iter75: one double-tap defeated every two-tap confirm. The
// first tap arms the button and relabels it "Tap again to …";
// the second tap of the same gesture lands before that label
// can be read and confirms at once (verified live: a
// double-click on Remove in the address book removed the
// entry, and the same on a price alert). The confirming tap
// must be a deliberate, separate tap.
//
// A touch double-tap and a mouse double-click both report
// click detail 2 on the second tap (verified in Chromium);
// keyboard activation reports detail 0, and holding Enter
// fires a single click, so deliberate taps and keyboard
// confirms are untouched. A slower second tap reports
// detail 1 again — by then the armed label has been visible
// for the whole pause, which is the confirmation the two-tap
// pattern exists to collect.
export function isDoubleTap(event: { detail: number }): boolean {
  return event.detail > 1;
}
