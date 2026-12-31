// Sends a form without leaving the page (socle:REQ-SWB-018, auto-core:REQ-OUT-015). Copied into each site by `bb copy`
// (ext_src.edn): change it in auto-core.
//
//   <form method="post" action="/fr/contact" data-send>
//     … <p role="status"></p>
//     <template><p>It could not be sent. Try again.</p></template>
//   </form>
//   <script src="/js/proof.js" defer></script>
//   <script src="/js/form.js" defer></script>
//
// Eight seconds at most, or `data-timeout` of <html>, in milliseconds, and once again when nothing answers, or an error of
// the server; then what the <template> holds says that it failed, what was typed being kept. The <main> of the page answered
// takes the place of this one, its title reached. Near a limit, proof.js computes the proof asked (socle:REQ-SEC-018).
// Without JavaScript, the browser sends the form.
for (const form of document.querySelectorAll("form[data-send]")) {
  const status = form.querySelector("[role=status]");
  let sending = false;
  const attempt = () =>
    fetchWithProof(form.action, {
      method: "POST",
      body: new URLSearchParams(new FormData(form)),
      signal: AbortSignal.timeout(+document.documentElement.dataset.timeout || 8000),
    }).then(response => (response.status < 500 ? response : Promise.reject(response.status)));
  form.addEventListener("submit", async event => {
    event.preventDefault();
    if (sending) return;
    sending = true;
    status.replaceChildren();
    try {
      const response = await attempt().catch(attempt);
      const answer = new DOMParser().parseFromString(await response.text(), "text/html");
      document.querySelector("main").replaceWith(answer.querySelector("main"));
      document.title = answer.title;
      const title = document.querySelector("main h1");
      title.tabIndex = -1;
      title.focus();
    } catch {
      status.append(form.querySelector("template").content.cloneNode(true));
    }
    sending = false;
  });
}
