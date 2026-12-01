import { type ClassValue, clsx } from 'clsx'
import { twMerge } from 'tailwind-merge'

// DA-139: tailwind-merge is restored (v3.7.1). Lane C removed it to
// save 25,958 bytes and left cn() as a plain clsx join, which does
// NOT resolve conflicting Tailwind classes — any future conflicting
// className was decided by stylesheet order, silently. cn() now
// resolves conflicts (the later class wins), so the contract is no
// longer convention-only. The components keep their prop-based
// overrides (Button size/variant, Card radius/tone/borderTone/
// padding, CardHeader padding/gap, Input radius/height/width, Label
// weight) — twMerge is the backstop, not the mechanism.
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}
