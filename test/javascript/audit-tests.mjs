// The tests of tools/audit.mjs (REQ-OUT-001, REQ-OUT-003, REQ-OUT-010, REQ-OUT-011) on a page made for them: what it measures is known.
//
//   node test/javascript/audit-tests.mjs
//
// Run by `bb portfolio-check`. Needs Node 22+ and Chrome ($CHROME, or the usual places).
import { spawn, spawnSync } from "node:child_process";
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { tmpdir } from "node:os";
import { join } from "node:path";

// Eight rules of the same length: one always used, one never, the others in one display only
const rule = (name, color) => `.${name}{color:${color}}`.padEnd(100, " ").replace(/\}( +)$/, "$1}");
const css = [
  rule("always", "#111111"),
  rule("never", "#222222"),
  `@media (max-width: 600px) {${rule("phone", "#333333")}}`,
  `@media (prefers-color-scheme: dark) {${rule("dark", "#565656")}}`,
  `@media (prefers-reduced-motion: reduce) {${rule("still", "#444444")}}`,
  `@media print {${rule("paper", "#000000")}}`,
  rule("other-address", "#555555"),
].join("\n");
// The rules of two choices of the visitor, one of them on a page that has the class already
const chosenCss = [
  css,
  `:root[data-theme="dark"] ${rule("always", "#eeeeee")}`,
  `.site.printable ${rule("always", "#000000")}`,
].join("\n");
const svg = kb =>
  `<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><!--${"x".repeat(kb * 1024)}--></svg>`;
// A sheet a script adds, as long as the other one, none of it used
const script = `const s = document.createElement("style"); s.textContent = ".x{color:red}".padEnd(${css.length}); document.head.append(s)`;
// A video still being received, for which Chrome shows its spinner; asked once the page is loaded, not to delay it
const video = `addEventListener("load", () => { document.querySelector("video").src = "/never-answered"; })`;
// A page where axe-core gives no result
const noAxe = `Object.defineProperty(window, "axe", { value: { run: () => Promise.resolve({ violations: { map: () => undefined } }) } })`;
const html =
  query => `<!doctype html><html lang="en"${query.includes("chosen") ? ' class="site"' : ""}><head><meta name="viewport" content="width=device-width"><title>Audit</title><link rel="icon" href="data:,">
<link rel="stylesheet" href="/${query.includes("chosen") ? "chosen" : "style"}.css"></head><body style="background:${query ? "#ffffff" : "white"}"><main><h1>Audit</h1>
<p class="always phone dark still paper ${query.includes("other") ? "other-address" : ""}">Text</p>
<picture><source media="(max-width: 600px)" srcset="/image.svg?kb=300"><img src="/image.svg?kb=100" alt="" width="10" height="10"></picture>${query.includes("video") ? `<video muted controls aria-label="Film" width="300" height="200"></video><script>${video}</script>` : ""}
${query.includes("defect") ? `<img src="/image.svg?kb=1" width="10" height="10">` : ""}${query.includes("script") ? `<script>${script}</script>` : ""}${query.includes("no-axe") ? `<script>${noAxe}</script>` : ""}<div style="height:6000px"></div><img loading="lazy" src="/image.svg?kb=200" alt="" width="10" height="10"></main></body></html>`;
const server = createServer((request, response) => {
  const url = new URL(request.url, "http://localhost");
  const send = (type, body) => response.writeHead(200, { "Content-Type": type }).end(body);
  if (url.pathname === "/style.css") send("text/css", css);
  else if (url.pathname === "/chosen.css") send("text/css", chosenCss);
  else if (url.pathname === "/image.svg") send("image/svg+xml", svg(Number(url.searchParams.get("kb"))));
  else if (url.pathname !== "/never-answered") send("text/html; charset=utf-8", html(url.search));
});
await new Promise(r => server.listen(0, "127.0.0.1", r));

const audits = new Set();
process.on("exit", () => {
  for (const a of audits) a.kill();
});
// Interrupted, a program of node is over without an "exit" event, and leaves what it started: it is told to exit instead
for (const [signal, number] of Object.entries({ SIGHUP: 1, SIGINT: 2, SIGTERM: 15 }))
  process.on(signal, () => process.exit(128 + number));

let failures = 0;
function check(what, ok, detail = "") {
  if (!ok) failures++;
  console.log(`${ok ? "ok    " : "FAILED"} ${what}${ok ? "" : ` ${detail}`}`);
}
const folder = mkdtempSync(join(tmpdir(), "audit-tests-"));

// At most four audits at once: each opens its own Chrome, and a machine of GitHub running them all no longer answers in time
let free = 4;
const waiting = [];
async function audit(...args) {
  if (free > 0) free--;
  else await new Promise(r => waiting.push(r));
  try {
    return await runAudit(...args);
  } finally {
    // the place goes straight to the next one
    if (waiting.length) waiting.shift()();
    else free++;
  }
}

// The exit code of the audit with this configuration, and the measures of its page in light mode
async function runAudit(name, config, flag = "--fail-on-threshold") {
  const [configFile, reportFile] = ["config", "report"].map(f => join(folder, `${name}-${f}.json`));
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  writeFileSync(configFile, JSON.stringify({ baseUrl, pages: ["/"], tabs: 1, ...config }));
  const child = spawn("node", ["tools/audit.mjs", configFile, reportFile, flag], { stdio: "inherit" });
  audits.add(child);
  const status = await new Promise(r => child.on("exit", r));
  audits.delete(child);
  if (!existsSync(reportFile)) return { status, report: false };
  return { status, ...JSON.parse(readFileSync(reportFile, "utf8")).results.find(r => r.mode === "light") };
}

// The Chromes an audit leaves when it alone is sent `signal`, its page never loaded: those whose profile is in its own folder
async function leftAfter(signal) {
  const own = mkdtempSync(join(folder, "interrupted-"));
  const chromes = () => spawnSync("pgrep", ["-f", `user-data-dir=${own}`], { encoding: "utf8" }).stdout.trim();
  const within = async (ms, f) => {
    for (const end = Date.now() + ms; Date.now() < end; await new Promise(r => setTimeout(r, 100)))
      if (f()) return true;
    return false;
  };
  const configFile = join(own, "config.json");
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  writeFileSync(configFile, JSON.stringify({ baseUrl, pages: ["/never-answered"], tabs: 1 }));
  const child = spawn("node", ["tools/audit.mjs", configFile, join(own, "report.json")], {
    stdio: "ignore",
    env: { ...process.env, TMPDIR: own },
  });
  audits.add(child);
  const over = new Promise(r => child.on("exit", r));
  const opened = await within(20000, chromes);
  child.kill(signal);
  const status = await over;
  audits.delete(child);
  const stopped = await within(5000, () => !chromes());
  // what a failing audit leaves, this test does not
  if (!stopped) spawnSync("pkill", ["-f", `user-data-dir=${own}`]);
  return { opened, status, stopped };
}

try {
  const near = (value, expected, margin) => Math.abs(value - expected) <= margin;
  const displays = { widths: [1366, 390], queries: ["", "?other"] };
  const choices = [{ "data-theme": "dark" }, { class: "printable" }];
  const [
    plain,
    whole,
    heavy,
    unjudged,
    playing,
    scripted,
    unread,
    unchosen,
    chosen,
    faulty,
    faultyElsewhere,
    sound,
    nothing,
  ] = await Promise.all([
    audit("plain", { thresholds: { usedCodePct: 10 } }),
    audit("whole", { firstLoadWidths: [1366, 390], displays, thresholds: { firstLoadKb: 310, usedCodePct: 60 } }),
    audit("heavy", { firstLoadWidths: [390], pageThresholds: { "/": { firstLoadKb: 250, usedCodePct: 10 } } }),
    audit("unjudged", { thresholds: { pageKb: null, jsKb: null, ecoindex: null, usedCodePct: null } }),
    audit("video", { pages: ["/?video"] }),
    audit("scripted", { pages: ["/?script"] }),
    audit("unread", { pages: ["/?no-axe"] }),
    audit("unchosen", { pages: ["/?chosen"], displays: { widths: [1366, 390] } }),
    audit("chosen", { pages: ["/?chosen"], displays: { widths: [1366, 390], choices } }),
    audit("faulty", { pages: ["/?defect"] }, "--fail-on-accessibility"),
    audit("faulty-elsewhere", { a11yPages: ["/?defect"] }, "--fail-on-accessibility"),
    audit("sound", { thresholds: { pageKb: 1 } }, "--fail-on-accessibility"),
    audit("nothing", { pages: [] }, "--fail-on-accessibility"),
  ]);
  check("the weight counts what scrolling loads", near(plain.sobriety.kb, 301, 3), plain.sobriety.kb);
  check(
    "without its options, the audit adds no measure",
    !plain.sobriety.firstLoadKb && !("firstLoadKb" in plain.pass),
  );
  check(
    "without displays, the rules of the other displays are unused",
    near(plain.sobriety.usedCode.css, 12, 4),
    plain.sobriety.usedCode.css,
  );
  const first = whole.sobriety.firstLoadKb;
  check("the first load leaves out what is far below", near(first[1366], 101, 3), first[1366]);
  check("the first load on a phone counts its own image", near(first[390], 301, 3), first[390]);
  check(
    "with displays, only the rule no display uses is unused",
    near(whole.sobriety.usedCode.css, 86, 5),
    whole.sobriety.usedCode.css,
  );
  const [without, withChoices] = [unchosen, chosen].map(r => r.sobriety.usedCode.css);
  check(
    "a rule the visitor's choice applies is used once the choice is given",
    near(withChoices - without, 24, 3),
    `${without} then ${withChoices}`,
  );
  check(
    "thresholds met: exit code 0",
    whole.status === 0 && whole.pass.firstLoadKb === true,
    JSON.stringify(whole.pass),
  );
  check(
    "the threshold of a page is judged for it: exit code 1",
    heavy.status === 1 && heavy.pass.firstLoadKb === false,
    JSON.stringify(heavy.pass),
  );
  check(
    "asked for accessibility, a defect of a page fails: exit code 1",
    faulty.status === 1 && faulty.accessibility.defects > 0,
    JSON.stringify(faulty.accessibility),
  );
  check("a defect of a page checked for accessibility only fails too", faultyElsewhere.status === 1);
  check(
    "asked for accessibility, another threshold not met does not fail: exit code 0",
    sound.status === 0 && sound.pass.pageKb === false,
    JSON.stringify(sound.pass),
  );
  check("asked for accessibility, no page measured fails", nothing.status === 1);
  check("a threshold set to null is not judged", unjudged.status === 0, JSON.stringify(unjudged.pass));
  const { css: withVideo } = playing.sobriety.usedCode;
  check("the style sheet of Chrome's own video player is not counted", near(withVideo, 12, 4), withVideo);
  const { css: withScript } = scripted.sobriety.usedCode;
  check("a style sheet added by a script is counted", near(withScript, 6, 2), withScript);
  check(
    "a page axe-core can't check stops the audit, without a report",
    unread.status === 1 && unread.report === false,
  );
  for (const [signal, status] of Object.entries({ SIGINT: 130, SIGTERM: 143 })) {
    const left = await leftAfter(signal);
    check(
      `an audit sent ${signal} leaves no Chrome`,
      left.opened && left.stopped && left.status === status,
      JSON.stringify(left),
    );
  }
} catch (e) {
  failures++;
  console.error(`The tests of the audit stopped: ${e.stack}`);
} finally {
  server.close();
  server.closeAllConnections();
  rmSync(folder, { recursive: true, force: true, maxRetries: 5 });
}
console.log(failures ? `${failures} failure(s)` : "All the tests of the audit passed");
process.exit(failures ? 1 : 0);
