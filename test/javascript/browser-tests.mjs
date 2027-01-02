// The tests of auto-core in a real Chrome (socle:REQ-BIB-002, socle:REQ-SWB-021): it starts the portfolio
// (env/portfolio), whose pages are served under the content security policy of a site, then
//   - runs the ClojureScript tests in the browser;
//   - uses each feature as a visitor would, and checks what happens, no violation of the policy being allowed.
//
//   node test/javascript/browser-tests.mjs [--audit]
//
// Run it by `bb portfolio-check`, which builds the pages first. With --audit, tools/audit.mjs then measures the pages of
// env/portfolio/audit.json, and a threshold not met is a failure. Needs Node 22+ and Chrome ($CHROME, or the usual places).
import { spawn } from "node:child_process";
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const sleep = ms => new Promise(r => setTimeout(r, ms));
const chromePath = [
  process.env.CHROME,
  "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
  "/usr/bin/google-chrome",
  "/usr/bin/google-chrome-stable",
  "/usr/bin/chromium",
  "/usr/bin/chromium-browser",
].find(p => p && existsSync(p));
if (!chromePath) {
  console.error("Chrome not found: give its path in $CHROME");
  process.exit(2);
}

const server = spawn("clojure", ["-M:portfolio", "0"], { stdio: ["ignore", "pipe", "inherit"], detached: true });
const profile = mkdtempSync(join(tmpdir(), "browser-tests-"));
let chrome;
let audit;
// Interrupted, a program of node is over without an "exit" event, and leaves what it started: it is told to exit instead
for (const [signal, number] of Object.entries({ SIGHUP: 1, SIGINT: 2, SIGTERM: 15 }))
  process.on(signal, () => process.exit(128 + number));
function stop() {
  chrome?.kill();
  audit?.kill();
  // the server and the JVM it started
  try {
    process.kill(-server.pid);
  } catch {
    /* already over */
  }
}
process.on("exit", stop);
let failures = 0;
function check(what, ok, detail = "") {
  if (!ok) failures++;
  console.log(`${ok ? "ok    " : "FAILED"} ${what}${ok ? "" : " " + detail}`);
}

async function until(f, ms = 15000) {
  for (const end = Date.now() + ms; Date.now() < end; await sleep(50)) {
    const v = await f();
    if (v) return v;
  }
  return undefined;
}

// The address the portfolio says it listens on.
const baseUrl = await new Promise((resolve, reject) => {
  let out = "";
  server.stdout.on("data", d => {
    out += d;
    const m = /http:\/\/localhost:\d+/.exec(out);
    if (m) resolve(m[0]);
  });
  server.on("exit", code => reject(new Error(`the portfolio stopped (${code})`)));
}).catch(e => {
  console.error(e.message);
  process.exit(1);
});

async function openChrome() {
  chrome = spawn(
    chromePath,
    ["--headless=new", "--remote-debugging-port=0", "--no-sandbox", `--user-data-dir=${profile}`, "about:blank"],
    { stdio: "ignore" },
  );
  const portFile = join(profile, "DevToolsActivePort");
  await until(() => existsSync(portFile) && readFileSync(portFile, "utf8").includes("\n"));
  const port = readFileSync(portFile, "utf8").split("\n")[0];
  const targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
  const ws = new WebSocket(targets.find(t => t.type === "page").webSocketDebuggerUrl);
  await new Promise(r => (ws.onopen = r));
  let id = 0;
  const pending = new Map();
  const tab = { requests: [], violations: [], console: [] };
  ws.onmessage = e => {
    const m = JSON.parse(e.data);
    if (pending.has(m.id)) {
      pending.get(m.id)(m.result ?? { error: m.error });
      pending.delete(m.id);
    }
    if (m.method === "Network.requestWillBeSent") tab.requests.push(m.params.request.url.replace(baseUrl, ""));
    if (m.method === "Audits.issueAdded" && m.params.issue.code === "ContentSecurityPolicyIssue")
      tab.violations.push(JSON.stringify(m.params.issue.details.contentSecurityPolicyIssueDetails));
    if (m.method === "Runtime.exceptionThrown") tab.console.push(m.params.exceptionDetails.exception?.description);
    if (m.method === "Runtime.consoleAPICalled") tab.console.push(m.params.args.map(a => a.value).join(" "));
  };
  tab.send = (method, params = {}) =>
    new Promise(r => {
      const i = ++id;
      pending.set(i, r);
      ws.send(JSON.stringify({ id: i, method, params }));
    });
  tab.eval = async expression =>
    (await tab.send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true })).result?.value;
  tab.open = async path => {
    await tab.send("Page.navigate", { url: baseUrl + path });
    await until(() => tab.eval(`document.readyState === "complete" && location.href !== "about:blank"`));
  };
  tab.click = selector => tab.eval(`document.querySelector(${JSON.stringify(selector)}).click()`);
  for (const domain of ["Page", "Runtime", "Network", "Audits"]) await tab.send(domain + ".enable");
  return tab;
}

const counts = async () => (await (await fetch(baseUrl + "/stats/recues?format=json&days=1")).json()).counts;

async function unitTests(tab) {
  await tab.open("/tests/");
  const result = await until(() => tab.eval("window.testResult"), 30000);
  if (!result || result.fail || result.error) console.log(tab.console.join("\n"));
  check(
    `ClojureScript tests in the browser: ${JSON.stringify(result)}`,
    result && result.test > 0 && result.fail === 0 && result.error === 0,
  );
}

async function language(tab) {
  const path = () => tab.eval("location.pathname + location.search + location.hash");
  const go = async (lang, expected) => {
    await tab.click(`[data-lang=${lang}]`);
    await until(
      async () => (await path()) === expected && (await tab.eval("document.readyState")) === "complete",
      5000,
    );
    check(`choosing ${lang} leads to the same page in that language`, (await path()) === expected, await path());
  };
  await tab.send("Emulation.setUserAgentOverride", {
    userAgent: "Mozilla/5.0 Safari/605.1.15",
    acceptLanguage: "fr-FR,fr",
  });
  await tab.open("/fr/langue?a=1#top");
  await go("en", "/en/langue?a=1#top");
  check("a language that is not the browser's is kept", (await tab.eval("document.cookie")) === "lang=en");
  const { cookies } = await tab.send("Network.getCookies");
  check(
    "the cookie is Secure and SameSite=Lax",
    cookies.every(c => c.secure && c.sameSite === "Lax"),
    JSON.stringify(cookies),
  );
  await go("fr", "/fr/langue?a=1#top");
  check("the browser's own language keeps no cookie", (await tab.eval("document.cookie")) === "");
}

async function preferences(tab) {
  const choose = (list, value) =>
    tab.eval(`(() => { const s = document.querySelector("select[name=${list}]");
    s.value = "${value}"; s.dispatchEvent(new Event("change", { bubbles: true })); })()`);
  // Nothing while the page loads, its script not yet listening to the lists: the callers wait.
  const state = async () =>
    (await tab.eval(`document.readyState !== "complete" ? "" : location.pathname + " " + (document.documentElement.dataset.theme || "auto") + " " +
    getComputedStyle(document.documentElement).colorScheme`)) || "";
  const cookies = async () =>
    (await tab.send("Network.getCookies")).cookies
      .map(c => `${c.name}=${c.value}`)
      .sort()
      .join(" ");
  await tab.open("/fr/preferences");
  check("without a choice, the device's mode", (await state()) === "/fr/preferences auto light dark", await state());
  await choose("mode", "dark");
  check("a mode is applied at once, the page staying", (await state()) === "/fr/preferences dark dark", await state());
  check("and kept", await until(async () => (await cookies()) === "theme=dark", 5000), await cookies());
  await choose("lang", "en");
  await until(async () => (await state()) === "/en/preferences dark dark", 5000);
  check(
    "a language leads to the same page, its mode kept",
    (await state()) === "/en/preferences dark dark",
    await state(),
  );
  check("both choices are kept", (await cookies()) === "lang=en theme=dark", await cookies());
  await choose("lang", "fr");
  await until(async () => (await state()).startsWith("/fr/"), 5000);
  await choose("mode", "auto");
  check(
    "back to the defaults, no cookie stays",
    await until(async () => (await cookies()) === "", 5000),
    await cookies(),
  );
  await tab.send("Emulation.setScriptExecutionDisabled", { value: true });
  await tab.open("/fr/preferences");
  await tab.eval(`document.querySelector("select[name=mode]").value = "light"`);
  await tab.click("noscript button");
  await until(async () => (await state()) === "/fr/preferences light light", 5000);
  check(
    "without JavaScript, the button applies the choices",
    (await state()) === "/fr/preferences light light",
    await state(),
  );
  await tab.send("Emulation.setScriptExecutionDisabled", { value: false });
  await tab.send("Network.clearBrowserCookies");
  await tab.open("/fr/en-tete");
  const names = (await tab.send("Accessibility.getFullAXTree")).nodes
    .filter(n => n.role?.value === "combobox")
    .map(n => n.name.value)
    .join(", ");
  check("in a header, the labels are read", names === "Mode d'affichage, Langue (la page change aussitôt)", names);
  check(
    "and not shown",
    !(await tab.eval("document.querySelector('form.preferences').innerText")).includes("Mode d'affichage"),
  );
  await choose("mode", "dark");
  check("the lists of a header work the same", (await state()) === "/fr/en-tete dark dark", await state());
  await until(async () => (await cookies()) === "theme=dark", 5000);
  await tab.send("Network.clearBrowserCookies");
}

async function modeAlone(tab) {
  const state = () =>
    tab.eval(`(document.documentElement.dataset.theme || "auto") + " " + document.querySelector("select").value + " " +
    getComputedStyle(document.documentElement).colorScheme + " " + document.cookie`);
  const choose = mode =>
    tab.eval(`(() => { const s = document.querySelector("select");
    s.value = "${mode}"; s.dispatchEvent(new Event("change", { bubbles: true })); })()`);
  await tab.open("/mode");
  check(
    "without a server, no choice: the device's mode, no cookie",
    (await state()) === "auto auto light dark ",
    await state(),
  );
  await choose("dark");
  check("without a server, a mode is applied and kept", (await state()) === "dark dark dark theme=dark", await state());
  await tab.open("/mode");
  check(
    "and found again on the next page, its list showing it",
    (await state()) === "dark dark dark theme=dark",
    await state(),
  );
  const kept = (await tab.send("Network.getCookies")).cookies[0];
  const days = (kept.expires - Date.now() / 1000) / 86400;
  check(
    "its cookie is Secure, SameSite=Lax and lasts a year",
    kept.secure && kept.sameSite === "Lax" && days > 364 && days < 366,
    JSON.stringify(kept),
  );
  await choose("auto");
  check("back to the automatic mode, no cookie stays", (await state()) === "auto auto light dark ", await state());
  await tab.eval(`document.cookie = "theme=other; Path=/"`);
  await tab.open("/mode");
  check(
    "a value that is no mode is not applied",
    (await state()) === "auto auto light dark theme=other",
    await state(),
  );
  await tab.send("Network.clearBrowserCookies");
}

async function foldedMenu(tab) {
  const state = () =>
    tab.eval(`document.querySelector("[data-menu]").getAttribute("aria-expanded") + " " +
    getComputedStyle(document.getElementById("nav")).display + " " + document.activeElement.tagName`);
  const click = async selector => {
    const [x, y] = await tab.eval(`(() => { const r = document.querySelector("${selector}").getBoundingClientRect();
      return [r.x + r.width / 2, r.y + r.height / 2]; })()`);
    for (const type of ["mousePressed", "mouseReleased"])
      await tab.send("Input.dispatchMouseEvent", { type, x, y, button: "left", clickCount: 1 });
  };
  const press = async key => {
    for (const type of ["keyDown", "keyUp"]) await tab.send("Input.dispatchKeyEvent", { type, key, code: key });
  };
  await tab.open("/menu");
  check("the menu is folded at first", (await state()) === "false none BODY", await state());
  await click("[data-menu]");
  check("its button opens it, and says so", (await state()) === "true block BUTTON", await state());
  await click("[data-menu]");
  check("and closes it", (await state()) === "false none BUTTON", await state());
  await click("[data-menu]");
  await tab.eval(`document.querySelector("#nav a").focus()`);
  await press("Escape");
  check("Escape closes it, the focus back on the button", (await state()) === "false none BUTTON", await state());
  await click("[data-menu]");
  await click("#nav");
  check(
    "a click in the menu, beside its links, leaves it open",
    (await state()).startsWith("true block"),
    await state(),
  );
  await click("#suite");
  check("a click outside closes it", (await state()).startsWith("false none"), await state());
  await click("[data-menu]");
  await click("#nav a");
  check(
    "the choice of a link closes it, and is followed",
    (await state()).startsWith("false none") && (await tab.eval("location.hash")) === "#suite",
    await state(),
  );
  await tab.eval(`document.querySelector("h1").tabIndex = -1; document.querySelector("h1").focus()`);
  await press("Escape");
  check("Escape on a closed menu moves nothing", (await state()) === "false none H1", await state());
}

async function printable(tab) {
  const state = () =>
    tab.eval(`["[data-print]", "[data-print-exit]", "a"].map(s => document.querySelector(s))
    .map(e => (e.checkVisibility() ? "seen" : "hidden")).join(" ") + " " + (document.activeElement.textContent.split(" ")[0])`);
  const click = selector => tab.eval(`document.querySelector("${selector}").click()`);
  await tab.open("/impression");
  await tab.eval(`document.querySelector("a").focus()`);
  check("the page offers its printable version", (await state()) === "seen hidden seen Retour", await state());
  await click("[data-print]");
  check(
    "the printable version applies the printer's sheet to the screen, the focus on what leaves it",
    await until(async () => (await state()) === "hidden seen hidden Quitter", 5000),
    await state(),
  );
  const color = () => tab.eval(`getComputedStyle(document.querySelector("h1")).color`);
  check(
    "it is dark on light, as every site prints it",
    await until(async () => (await color()) === "rgb(17, 17, 17)", 5000),
    await color(),
  );
  await tab.send("Emulation.setEmulatedMedia", { media: "print" });
  check("the button to leave is not printed", (await state()).startsWith("hidden hidden hidden"), await state());
  await tab.send("Emulation.setEmulatedMedia", { media: "" });
  await click("[data-print-exit]");
  check("the button brings the page back", (await state()) === "seen hidden seen Version", await state());
  await click("[data-print]");
  for (const type of ["keyDown", "keyUp"])
    await tab.send("Input.dispatchKeyEvent", { type, key: "Escape", code: "Escape" });
  check("so does Escape", (await state()) === "seen hidden seen Version", await state());
  await tab.eval(`document.querySelector("a").focus()`);
  for (const type of ["keyDown", "keyUp"])
    await tab.send("Input.dispatchKeyEvent", { type, key: "Escape", code: "Escape" });
  check("Escape on the page itself moves nothing", (await state()) === "seen hidden seen Retour", await state());
}

async function forms(tab) {
  const send = action =>
    tab.eval(`(() => { const f = document.querySelector('form[action="${action}"]');
    f.message.value = "bonjour"; f.requestSubmit(); })()`);
  const sent = uri => tab.requests.filter(r => r === uri).length;
  await tab.open("/formulaire");
  await send("/formulaire/panne");
  const failure = () =>
    tab.eval(`(() => { const f = document.querySelector('form[action="/formulaire/panne"]');
    return f.querySelector("[role=status]").textContent + " " + f.message.value; })()`);
  check(
    "a form that could not be sent says so, what was typed being kept",
    await until(async () => (await failure()) === "L'envoi a échoué. Réessayez. bonjour", 5000),
    await failure(),
  );
  check("it was sent twice", sent("/formulaire/panne") === 2, String(sent("/formulaire/panne")));
  await send("/formulaire/recu");
  const answer = () => tab.eval(`location.pathname + " " + document.title + " " + document.activeElement.textContent`);
  check(
    "the answer to a form takes the place of the page, its title reached",
    await until(async () => (await answer()) === "/formulaire Message reçu — auto-core Message reçu", 5000),
    await answer(),
  );
  check("an answered form is sent once", sent("/formulaire/recu") === 1);
}

async function storage(tab) {
  const visits = () => tab.eval("document.getElementById('visites').textContent");
  await tab.open("/stockage");
  check("nothing is stored at first", (await visits()) === "0");
  await tab.click("#compter");
  await tab.click("#compter");
  await tab.open("/stockage");
  check("a value is found again on the next page", (await visits()) === "2", await visits());
  await tab.click("#oublier");
  await tab.open("/stockage");
  check("a value removed is forgotten", (await visits()) === "0");
}

async function proof(tab) {
  await tab.open("/preuve");
  check("the solver is not loaded with the page", !tab.requests.includes("/js/proof-solver.js"));
  const answer = async uri => {
    await tab.click(`[data-send="${uri}"]`);
    return until(async () => {
      const v = await tab.eval("document.getElementById('reponse').textContent");
      return v !== "…" && v;
    });
  };
  const sent = uri => tab.requests.filter(r => r === uri).length;
  check("far from the limit, a request is served", (await answer("/envoi/libre")) === "200");
  check("without being sent twice", sent("/envoi/libre") === 1);
  check("near the limit, the proof asked is computed and accepted", (await answer("/envoi/preuve")) === "200");
  check("the request being sent again, once", sent("/envoi/preuve") === 2, String(sent("/envoi/preuve")));
  await answer("/envoi/refus");
  check("past the limit, a request is refused", (await answer("/envoi/refus")) === "429");
}

async function errors(tab) {
  await tab.open("/erreurs");
  // from the page's own timer: an error raised by the debugger is not told to the window
  await tab.click("#promesse");
  for (let i = 0; i < 5; i++) await tab.click("#erreur");
  const names =
    (await until(async () => {
      const found = (await counts()).filter(c => c.kind === "js-error");
      return found.reduce((n, c) => n + c.count, 0) >= 3 && found;
    }, 5000)) || [];
  await sleep(300);
  const received = (await counts()).filter(c => c.kind === "js-error").reduce((n, c) => n + c.count, 0);
  check(
    "an error of the page is reported",
    names.some(c => /^\/erreurs — .*Erreur du portfolio/.test(c.name)),
    JSON.stringify(names),
  );
  check(
    "a promise rejected too",
    names.some(c => /Rejet du portfolio/.test(c.name)),
    JSON.stringify(names),
  );
  check("at most 3 by page", received === 3, String(received));
}

async function statsView(tab) {
  await tab.send("Emulation.setDeviceMetricsOverride", {
    width: 320,
    height: 640,
    deviceScaleFactor: 1,
    mobile: false,
  });
  for (const page of ["/stats/exemple", "/stats/vide"]) {
    await tab.open(page);
    const small = await tab.eval(`[...document.querySelectorAll("a,button")].map(e => e.getBoundingClientRect())
      .filter(r => r.width < 24 || r.height < 24).length`);
    check(`${page}: each target is at least 24 × 24 pixels`, small === 0, String(small));
    check(
      `${page}: no horizontal scroll at 320 pixels`,
      await tab.eval("document.documentElement.scrollWidth <= document.documentElement.clientWidth"),
    );
  }
  await tab.send("Emulation.clearDeviceMetricsOverride");
  check("the view asks for its password", (await fetch(baseUrl + "/stats/refusee")).status === 401);
  check("without a password set, there is no view", (await fetch(baseUrl + "/stats/absente")).status === 404);
}

let tab;
try {
  tab = await openChrome();
  await unitTests(tab);
  tab.violations.length = 0;
  if (!process.env.ONLY_UNIT)
    for (const test of [
      language,
      preferences,
      modeAlone,
      foldedMenu,
      printable,
      storage,
      proof,
      forms,
      errors,
      statsView,
    ])
      await test(tab);
  await tab.open("/");
  await sleep(300);
  const reported = (await counts()).filter(c => c.kind === "security");
  check(
    "no page breaks the content security policy",
    tab.violations.length === 0 && reported.length === 0,
    [...tab.violations, JSON.stringify(reported)].join("\n"),
  );
  chrome.kill();
  if (process.argv.includes("--audit")) {
    const config = Object.assign(JSON.parse(readFileSync("env/portfolio/audit.json", "utf8")), { baseUrl });
    const configFile = join(profile, "audit.json");
    writeFileSync(configFile, JSON.stringify(config));
    audit = spawn("node", ["tools/audit.mjs", configFile, "target/audit-report.json", "--fail-on-threshold"], {
      stdio: "inherit",
    });
    const status = await new Promise(r => audit.on("exit", r));
    check("accessibility and sobriety of the portfolio", status === 0);
  }
} catch (e) {
  failures++;
  console.error("The browser tests stopped: " + e.stack);
} finally {
  stop();
  await sleep(300);
  rmSync(profile, { recursive: true, force: true, maxRetries: 5 });
}
console.log(failures ? `${failures} failure(s)` : "All the browser tests passed");
process.exit(failures ? 1 : 0);
