// search.ts — one search-matching rule (launch-loop-again
// iteration 55).
//
// Search used to lowercase whole records, identifiers included,
// so a case-variant fragment of a Solana mint, address or
// signature matched a different asset or record — the exact
// confusion iteration 54 removed from identity comparisons.
// Display text and identifiers now match by different rules:
// text is normalised the way people type (accents optional,
// the tugrik sign folded to T as token grouping already does),
// identifiers follow identity spelling (hex/bech32 fold, TON
// canonicalises, base58 stays exact).

import {
  isCaseFoldableIdentifier,
  tonIdentity,
} from '../ui/components/identity-shape';

/**
 * Normalise display text for search: NFKD with combining marks
 * stripped (cafe matches café in either composed form), the
 * tugrik sign folded to T (USDT matches USD₮), ß to ss, then
 * lowercased and trimmed.
 */
export function normalizeSearchText(value: string): string {
  return value
    .normalize('NFKD')
    .replace(/\p{M}+/gu, '')
    .replace(/₮/g, 'T')
    .replace(/ß/g, 'ss')
    .toLowerCase()
    .trim();
}

/** Normalised text with spacing punctuation removed, so
 * "bit coin", "bnb-chain" and "x.layer" find their chains. */
export function compactSearchText(value: string): string {
  return normalizeSearchText(value).replace(/[\s\-_./]+/g, '');
}

/** True when the display text contains the query, normalised,
 * with the compact (punctuation-free) comparison as well. */
export function searchTextMatches(text: string, query: string): boolean {
  const needle = normalizeSearchText(query);
  if (needle === '') return true;
  if (normalizeSearchText(text).includes(needle)) return true;
  const compactNeedle = compactSearchText(query);
  return compactNeedle !== '' && compactSearchText(text).includes(compactNeedle);
}

function identifierMatch(
  identifier: string,
  query: string,
  prefixOnly: boolean,
): boolean {
  const id = identifier.trim();
  const q = query.trim();
  if (q === '') return true;
  if (id === '') return false;
  const ton = tonIdentity(id);
  if (ton !== null) {
    // A full TON spelling in either form matches; a fragment
    // matches the friendly spelling exactly or the canonical
    // hash in either case.
    if (tonIdentity(q) === ton) return true;
    const hash = ton.split(':')[1] ?? '';
    const qLower = q.toLowerCase().replace(/^0x/, '');
    return prefixOnly
      ? id.startsWith(q) || hash.startsWith(qLower)
      : id.includes(q) || hash.includes(qLower);
  }
  if (isCaseFoldableIdentifier(id)) {
    const idLower = id.toLowerCase();
    const qLower = q.toLowerCase();
    return prefixOnly ? idLower.startsWith(qLower) : idLower.includes(qLower);
  }
  // Case-sensitive identifier (Solana mint/address/signature,
  // TRON, Tezos, XRP): the fragment must match as written.
  return prefixOnly ? id.startsWith(q) : id.includes(q);
}

/** True when a search fragment matches an identifier under
 * identity spelling rules. */
export function identifierSearchMatches(
  identifier: string,
  query: string,
): boolean {
  return identifierMatch(identifier, query, false);
}

/** Prefix form for short queries, so a three-letter ticker
 * cannot substring-match inside a contract. */
export function identifierSearchPrefixMatches(
  identifier: string,
  query: string,
): boolean {
  return identifierMatch(identifier, query, true);
}
