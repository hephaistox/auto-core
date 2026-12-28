// The display mode of a site without a server, light, dark or automatic (socle:REQ-AFF-001, socle:REQ-AFF-002): the
// browser itself keeps the choice, where preferences.js sends it to the server. Copied into each site by `bb copy`
// (ext_src.edn): change it in auto-core.
//
// Loaded in <head>, without defer, so the page never shows the other mode first:
//   <script src="/theme.js"></script>
// The page offers <select name="mode"> with the values auto, light and dark; its style follows the data-theme attribute
// of <html>, or the device without it. The cookie `theme`, the same as preferences.cljc's, is kept a year, and only
// for light or dark (socle:REQ-TRC-002 to socle:REQ-TRC-004).
(() => {
  const root = document.documentElement;
  const kept = /(?:^|; )theme=(light|dark)(?:;|$)/.exec(document.cookie);
  if (kept) root.dataset.theme = kept[1];
  addEventListener("DOMContentLoaded", () => {
    const list = document.querySelector('select[name="mode"]');
    if (!list) return;
    list.value = root.dataset.theme || "auto";
    list.addEventListener("change", () => {
      const mode = list.value === "auto" ? "" : list.value;
      if (mode) root.dataset.theme = mode;
      else delete root.dataset.theme;
      // biome-ignore lint/suspicious/noDocumentCookie: some browsers still lack cookieStore
      document.cookie = `theme=${mode}; Max-Age=${mode ? 31536000 : 0}; Path=/; SameSite=Lax; Secure`;
    });
  });
})();
