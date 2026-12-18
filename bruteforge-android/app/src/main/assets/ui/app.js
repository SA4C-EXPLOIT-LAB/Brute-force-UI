const $ = id => document.getElementById(id);
const S = {
  tools: [],
  installed: {},
  downloadState: {},
  selected: [],
  wordlist: "",
  pickedPath: "",
  format: "html",
  results: [],
  running: false,
  jobId: "",
  lastReport: ""
};

/* ---------- bridge ---------- */
function bf() { return window.BF || { call: () => JSON.stringify({error:"Android bridge প্রস্তুত নয়"}) }; }
function call(method, ...args) {
  try {
    const a = [...args, "", "", ""].slice(0, 3).map(v => String(v ?? ""));
    const result = JSON.parse(bf().call(method, a[0], a[1], a[2]) || "{}");
    if (result.error) toast(result.error, true);
    return result;
  } catch (e) {
    const result = { error: String(e) };
    toast(result.error, true);
    return result;
  }
}

window.BFUI = {
  event(type, payload) {
    if (type === "line") onLine(payload);
    if (type === "state") onState(payload);
    if (type === "done") onDone(payload);
    if (type === "detect") onDetect(payload);
    if (type === "runtime") onRuntime(payload);
    if (type === "toolDownload") onToolDownload(payload);
    if (type === "tools" && payload.reload) {
      loadTools();
      loadWordlists();
    }
    if (type === "toast") {
      toast(payload.msg, payload.bad);
      if (payload.bad && String(payload.msg || "").startsWith("ডাউনলোড ব্যর্থ:")) renderToolList();
    }
  }
};

/* ---------- tabs ---------- */
document.querySelectorAll(".tab").forEach(t => t.addEventListener("click", () => {
  document.querySelectorAll(".tab").forEach(x => x.classList.remove("on"));
  document.querySelectorAll(".pane").forEach(x => x.classList.remove("on"));
  t.classList.add("on");
  $("p-" + t.dataset.t).classList.add("on");
}));

function toast(msg, bad) {
  $("chip-state").textContent = msg;
  $("chip-state").classList.toggle("on", !bad);
  $("chip-state").classList.toggle("off", !!bad);
}

/* ---------- tools ---------- */
function loadTools() {
  const data = call("tools");
  S.tools = data.tools || [];
  S.installed = data.installed || {};
  renderToolPick();
  renderToolList();
}

function renderToolPick() {
  const host = $("tool-pick");
  host.innerHTML = "";
  for (const t of S.tools) {
    const b = document.createElement("button");
    b.className = "chip" + (S.selected.includes(t.id) ? " on" : "");
    b.textContent = t.name;
    b.addEventListener("click", () => {
      S.selected = S.selected.includes(t.id)
        ? S.selected.filter(x => x !== t.id)
        : [...S.selected, t.id];
      renderToolPick();
    });
    host.appendChild(b);
  }
}

function onToolDownload(p) {
  if (!p || !p.id) return;
  S.downloadState[p.id] = { status: p.status || "working", message: p.message || "" };
  renderToolList();
}

function renderToolList() {
  const host = $("tool-list");
  host.innerHTML = "";
  for (const t of S.tools) {
    const card = document.createElement("div");
    card.className = "tcard";
    const left = document.createElement("div");
    const title = document.createElement("b"); title.textContent = t.name;
    const desc = document.createElement("p"); desc.className = "ex"; desc.textContent = t.desc || "";
    left.append(title, desc);
    const status = document.createElement("span");
    status.className = S.installed[t.id] ? "ok" : "ex";
    const ds = S.downloadState[t.id];
    status.textContent = ds ? ds.message : (S.installed[t.id] ? "ইনস্টলড" : (t.mode === "runtime" ? "রানটাইম দরকার" : "ডাউনলোড দরকার"));
    if (ds?.status === "failed") status.className = "ex";
    if (ds?.status === "success") status.className = "ok";
    left.appendChild(status);
    const right = document.createElement("div");
    const btn = document.createElement("button");
    btn.textContent = ["starting", "installing", "downloading", "extracting", "verifying"].includes(ds?.status) ? "চলছে…" : (ds?.status === "failed" ? "আবার চেষ্টা" : (S.installed[t.id] ? "আপডেট" : "ডাউনলোড"));
    btn.disabled = ["starting", "installing", "downloading", "extracting", "verifying"].includes(ds?.status);
    btn.addEventListener("click", () => {
      S.downloadState[t.id] = { status: "starting", message: "অনুরোধ পাঠানো হচ্ছে…" };
      renderToolList();
      const r = call("download", t.id);
      if (r.error) {
        S.downloadState[t.id] = { status: "failed", message: r.error };
        toast(r.error, true);
        renderToolList();
      }
    });
    right.appendChild(btn);
    card.appendChild(left);
    card.appendChild(right);
    host.appendChild(card);
  }
}

$("b-runtime").addEventListener("click", () => {
  $("runtime-log").classList.remove("hide");
  const r = call("installRuntime");
  if (r.error) toast(r.error, true);
});

function onRuntime(p) {
  const log = $("runtime-log");
  log.classList.remove("hide");
  log.textContent += p.line + "\n";
  log.scrollTop = log.scrollHeight;
}

/* ---------- wordlists ---------- */
$("b-pick-wl").addEventListener("click", () => call("pickWordlist"));

function onDetect(p) {
  if (p.picked) {
    S.pickedPath = p.picked;
    $("wl-picked").classList.remove("hide");
    $("wl-picked").textContent = "নির্বাচিত: " + (p.name || p.picked) + " (" + p.lines + " লাইন)";
    S.wordlist = p.picked;
    loadWordlists();
    toast("ফাইল ইমপোর্ট হয়েছে");
  }
}

function loadWordlists() {
  const data = call("wordlists");
  const host = $("wl-list");
  const sel = $("x-default-wl");
  host.innerHTML = "";
  sel.innerHTML = "";
  for (const w of data.wordlists || []) {
    const row = document.createElement("div");
    row.className = "li";
    const info = document.createElement("span");
    const name = document.createElement("b"); name.textContent = w.name;
    const path = document.createElement("span"); path.className = "p"; path.textContent = w.path;
    info.append(name, document.createElement("br"), path);
    const pick = document.createElement("button");
    pick.textContent = S.wordlist === w.path ? "নির্বাচিত" : "বাছুন";
    pick.style.color = "var(--acc)";
    pick.addEventListener("click", () => {
      S.wordlist = w.path;
      $("wl-picked").classList.remove("hide");
      $("wl-picked").textContent = "নির্বাচিত: " + w.name;
      renderWordlistSelection();
    });
    row.append(info, pick);
    host.appendChild(row);

    const o = document.createElement("option");
    o.value = w.path; o.textContent = w.name;
    sel.appendChild(o);
  }
  if (S.wordlist) sel.value = S.wordlist;
  renderWordlistSelection();
}

function renderWordlistSelection() {
  [...$("wl-list").children].forEach(row => {
    const path = row.querySelector(".p")?.textContent;
    const button = row.querySelector("button");
    if (button) button.textContent = path === S.wordlist ? "নির্বাচিত" : "বাছুন";
  });
}

$("b-save-wl").addEventListener("click", () => {
  const name = $("wl-name").value.trim() || "custom.txt";
  const body = $("wl-body").value;
  if (!body.trim()) return toast("লিস্ট খালি", true);
  const r = call("saveWordlist", name, body);
  if (r.error) return toast(r.error, true);
  toast("সেভ হয়েছে");
  $("wl-name").value = "";
  $("wl-body").value = "";
  loadWordlists();
});

/* ---------- evasion ---------- */
function renderPresets() {
  const host = $("preset-chips");
  host.innerHTML = "";
  for (const [key, p] of Object.entries(PRESETS)) {
    const b = document.createElement("button");
    b.className = "chip" + (key === "stealth" ? " on" : "");
    b.textContent = p.l;
    b.addEventListener("click", () => {
      document.querySelectorAll("#preset-chips .chip").forEach(x => x.classList.remove("on"));
      b.classList.add("on");
      $("e-delay").value = p.delay;
      $("e-jitter").value = p.jitter;
      $("e-conc").value = p.conc;
      $("e-retries").value = p.retries;
      $("e-rps").value = p.rps;
      $("e-ua").checked = p.ua;
      $("e-xff").checked = p.xff;
      $("e-proxy").checked = p.proxy;
    });
    host.appendChild(b);
  }
}

/* ---------- detect + start ---------- */
$("b-detect").addEventListener("click", () => {
  const r = call("detect", $("t-target").value.trim());
  if (r.error) return toast(r.error, true);
  applyDetection(r);
});

function applyDetection(d) {
  $("t-proto").value = d.protocol;
  $("t-port").value = d.port || "";
  $("t-path").value = d.path || "/FUZZ";
  S.selected = d.tools || [];
  S.wordlist = d.wordlist || S.wordlist;
  renderToolPick();
  $("detect-box").classList.remove("hide");
  $("detect-box").textContent = `ডিটেক্ট: ${d.protocol.toUpperCase()} · পোর্ট ${d.port || "ডিফল্ট"} · টুল ${S.selected.join(", ") || "—"}`;
}

$("b-go").addEventListener("click", () => {
  const target = $("t-target").value.trim();
  if (!target) return toast("টার্গেট দিন", true);
  const d = call("detect", target);
  if (d.error) return toast(d.error, true);
  applyDetection(d);
  startJob(d);
});

function startJob(d) {
  if (!S.selected.length) return toast("কোনো টুল বাছা হয়নি", true);
  if (!S.wordlist) return toast("ডিকশনারি বাছুন", true);
  S.results = [];
  $("rows").innerHTML = "";
  $("log").textContent = "";
  setStats(0, 0, 0, 0);

  const job = {
    target: $("t-target").value.trim(),
    protocol: $("t-proto").value,
    host: d.host,
    port: Number($("t-port").value) || d.port || 0,
    path: $("t-path").value || "/FUZZ",
    login: $("t-login").value.trim(),
    tools: S.selected,
    wordlist: S.wordlist,
    flags: {},
    evasion: {
      delay: Number($("e-delay").value) || 0,
      jitter: Number($("e-jitter").value) || 0,
      conc: Number($("e-conc").value) || 1,
      retries: Number($("e-retries").value) || 0,
      rps: Number($("e-rps").value) || 0,
      ua: $("e-ua").checked,
      xff: $("e-xff").checked,
      proxy: $("e-proxy").checked,
      proxies: $("e-proxies").value.split("\n").map(x => x.trim()).filter(Boolean),
      timeout: Number($("e-timeout").value) || 20
    },
    options: {
      max: Number($("x-max").value) || 2000,
      maxtime: Number($("x-maxtime").value) || 30
    }
  };

  const r = call("start", JSON.stringify(job));
  if (r.error) return toast(r.error, true);
  S.jobId = r.jobId;
  S.running = true;
  toast("চলছে…");
  document.querySelector('.tab[data-t="run"]').click();
}

$("b-stop").addEventListener("click", () => {
  if (S.jobId) call("stop", S.jobId);
});

$("b-clear").addEventListener("click", () => {
  $("rows").innerHTML = "";
  $("log").textContent = "";
  S.results = [];
  setStats(0, 0, 0, 0);
});

/* ---------- run events ---------- */
function onLine(p) {
  const log = $("log");
  log.textContent = (log.textContent + p.line + "\n").slice(-120000);
  log.scrollTop = log.scrollHeight;

  if (p.result) {
    S.results.push(p.result);
    addRow(p.result);
    $("s-hit").textContent = S.results.length;
  }
  if (p.done != null) setStats(p.percent, S.results.length, p.done, p.rps);
}

function onState(p) {
  S.running = p.running;
  toast(p.running ? "চলছে…" : "থেমেছে", false);
}

function onDone(p) {
  S.running = false;
  setStats(100, S.results.length, 0, 0);
  toast(`${p.tool} শেষ — ${p.found} হিট`);
  if (p.found > 0) document.querySelector('.tab[data-t="report"]').click();
}

function setStats(percent, hit, req, rps) {
  $("s-prog").textContent = Math.round(percent || 0) + "%";
  $("s-hit").textContent = hit;
  $("s-req").textContent = req;
  $("s-rps").textContent = rps;
  $("bar").style.width = Math.min(100, percent || 0) + "%";
}

function addRow(item) {
  const tr = document.createElement("tr");
  const cells = [S.results.length, item.status ?? "—", item.url ?? "—", item.size ?? "—", item.extra ?? ""];
  cells.forEach((v, i) => {
    const td = document.createElement("td");
    td.textContent = v;
    if (i === 1) td.className = "s" + String(v).charAt(0);
    tr.appendChild(td);
  });
  tr.dataset.text = cells.join(" ").toLowerCase();
  $("rows").appendChild(tr);
}

$("r-filter").addEventListener("input", () => {
  const q = $("r-filter").value.toLowerCase();
  [...$("rows").children].forEach(r => {
    r.style.display = r.dataset.text.includes(q) ? "" : "none";
  });
});

/* ---------- report ---------- */
document.querySelectorAll("#fmt-chips .chip").forEach(c => c.addEventListener("click", () => {
  document.querySelectorAll("#fmt-chips .chip").forEach(x => x.classList.remove("on"));
  c.classList.add("on");
  S.format = c.dataset.f;
}));

$("b-report").addEventListener("click", () => {
  if (!S.jobId) return toast("আগে স্ক্যান করুন", true);
  const r = call("report", S.jobId, S.format, $("rep-note").value.trim());
  if (r.error) return toast(r.error, true);
  S.lastReport = r.path;
  $("rep-out").classList.remove("hide");
  $("rep-out").textContent = "তৈরি: " + r.path;
  call("share", r.path);
  toast("রিপোর্ট তৈরি হয়েছে");
});

$("b-save-as").addEventListener("click", () => {
  if (!S.lastReport) return toast("আগে রিপোর্ট তৈরি করুন", true);
  call("saveAs", S.lastReport);
});

/* ---------- settings ---------- */
$("x-keepawake").addEventListener("change", e => call("setPref", "keepAwake", e.target.checked));
$("x-autostart").addEventListener("change", e => call("setPref", "autoStart", e.target.checked));
$("x-notify").addEventListener("change", e => call("setPref", "notify", e.target.checked));
$("x-max").addEventListener("change", e => call("setPref", "maxResults", Number(e.target.value)));
$("x-maxtime").addEventListener("change", e => call("setPref", "maxTime", Number(e.target.value)));
$("x-default-wl").addEventListener("change", e => {
  S.wordlist = e.target.value;
  call("setPref", "defaultWordlist", e.target.value);
  renderWordlistSelection();
});

function loadPrefs() {
  const p = call("prefs");
  $("x-keepawake").checked = p.keepAwake !== false;
  $("x-autostart").checked = p.autoStart !== false;
  $("x-notify").checked = p.notify !== false;
  $("x-max").value = p.maxResults || 2000;
  $("x-maxtime").value = p.maxTime || 30;
  if (p.defaultWordlist) S.wordlist = p.defaultWordlist;
}


/* ---------- offline-only demo and diagnostics ---------- */
function renderDiagnostics() {
  const data = call("logs");
  $("diag-log").textContent = (data.logs || []).join("\n") || "এখনও কোনো লগ নেই";
}
$("b-refresh-logs").addEventListener("click", renderDiagnostics);
$("b-clear-logs").addEventListener("click", () => {
  call("clearLogs");
  renderDiagnostics();
});
$("b-demo").addEventListener("click", () => {
  if (S.running) return toast("চলমান কাজ শেষ হলে ডেমো চালান", true);
  S.results = [];
  $("rows").innerHTML = "";
  $("log").textContent = "OFFLINE DEMO — কোনো নেটওয়ার্ক রিকোয়েস্ট করা হয়নি।\n";
  const samples = [
    {status:200,url:"https://demo.example.invalid/robots.txt",size:184,extra:"Synthetic fixture"},
    {status:403,url:"https://demo.example.invalid/admin/",size:92,extra:"Synthetic fixture"},
    {status:404,url:"https://demo.example.invalid/backup/",size:0,extra:"Synthetic fixture"},
    {status:200,url:"https://demo.example.invalid/health",size:36,extra:"Synthetic fixture"}
  ];
  samples.forEach((item, index) => {
    S.results.push(item);
    addRow(item);
    $("log").textContent += "[" + (index + 1) + "] " + item.status + " " + item.url + "\n";
  });
  setStats(100, samples.length, samples.length, 0);
  call("logEvent", "offline_demo_completed");
  renderDiagnostics();
  toast("অফলাইন ডেমো সম্পন্ন");
});

/* ---------- boot ---------- */
renderPresets();
loadTools();
loadPrefs();
loadWordlists();
renderDiagnostics();
