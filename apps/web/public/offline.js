// Bawa offline page retry (1E-F29). The offline page is a static file
// served by the service worker from the precache; its retry button must
// not use an inline onclick — script-src 'self' (no 'unsafe-inline',
// no hash for this page) blocks inline handlers whenever the page is
// served with headers (vite preview, any header-sending host). An
// external same-origin script is allowed by script-src 'self', and
// this file is precached with the offline page (see the bawa-sw
// manifest in vite.config.ts) so the button works while offline too.
document.getElementById('retry-button')?.addEventListener('click', () => {
  window.location.reload();
});
// Iter66: retry by itself when the connection returns; the page
// used to sit there until a manual tap.
window.addEventListener('online', () => {
  window.location.reload();
});
