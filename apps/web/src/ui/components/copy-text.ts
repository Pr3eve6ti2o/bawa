// Iter70: one copy path with a fallback. navigator.clipboard
// rejects where permission is denied, in non-secure contexts
// and in some Firefox configurations; the buttons used to show
// "Copy failed" for an address the user may not be able to
// select in full. Fall back to a temporary textarea and
// execCommand('copy'), and report success honestly either way.
export async function copyTextToClipboard(value: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(value);
    return true;
  } catch {
    // Fall through to the legacy path.
  }
  if (!value || typeof document === 'undefined') return false;
  const textarea = document.createElement('textarea');
  textarea.value = value;
  textarea.setAttribute('readonly', '');
  textarea.style.position = 'fixed';
  textarea.style.opacity = '0';
  document.body.appendChild(textarea);
  try {
    textarea.select();
    textarea.setSelectionRange(0, value.length);
    return document.execCommand('copy');
  } catch {
    return false;
  } finally {
    textarea.remove();
  }
}
