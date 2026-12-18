const $ = id => document.getElementById(id);
const S = { tools: [], installed: {}, selected: [], wordlist: "", pickedPath: "", format: "html", results: [], running: false, jobId: "", lastReport: "" };

function bf() { return window.BF || { call: () => JSON.stringify({error:"Android bridge প্রস্তুত নয়"}) }; }
function call(method, ...args) {
  try {
    const a = [...args, "", "", ""].slice(0, 3).map(v => String(v ?? ""));
    const raw = bf().call(method, a[0], a[1], a[2]);
    const result = JSON.parse(raw || "{}");
    if (result.error) toast(result.error, true);
    return result;
  } catch (e) {
    const result = {error: String(e)};
    toast(result.error, true);
    return result;
  }
}

window.BFUI = {
  event(type, payload) {
    if (type === "line") onLine(payload);
    else if (type === "state") onState(payload);
    else if (type === "done") onDone(payload);
    else if (type === "detect") onDetect(payload);
    else if (type === "runtime") onRuntime(payload);
    else if (type === "toast") toast(payload.msg, payload.bad);
    else if (type === "tools") loadTools();
  }
};

document.querySelectorAll(".tab").forEach(t => t.addEventListener("click", () => {
  document.querySelectorAll(".tab").forEach(x => x.classList.remove("on"));
  document.querySelectorAll(".pane").forEach(x => x.classList.remove("on"));
  t.classList.add("on");
  const pane = $("p-" + t.dataset.t);
  if (pane) pane.classList.add("on");
}));

function toast(msg, bad) {
  const chip = $("chip-state");
  if (!chip) return;
  chip.textContent = String(msg ?? "সম্পন্ন");
  chip.classList.toggle("on", !bad);
  chip.classList.toggle("off", !!bad);
}

function loadTools() {
  const data = call("tools");
  if (data.error) return;
  S.tools = data.tools || [];
  S.installed = data.installed || {};
  renderToolPick(); renderToolList();
}
function renderToolPick() {
  const host = $("tool-pick"); host.replaceChildren();
  for (const t of S.tools) {
    const b = document.createElement("button");
    b.className = "chip" + (S.selected.includes(t.id) ? " on" : "");
    b.textContent = t.name;
    b.addEventListener("click", () => {
      S.selected = S.selected.includes(t.id) ? S.selected.filter(x => x !== t.id) : [...S.selected, t.id];
      renderToolPick();
    });
    host.appendChild(b);
  }
}
function renderToolList() {
  const host = $("tool-list"); host.replaceChildren();
  for (const t of S.tools) {
    const card = document.createElement("div"); card.className = "tcard";
    const left = document.createElement("div");
    const name = document.createElement("b"); name.textContent = t.name;
    const desc = document.createElement("p"); desc.className = "ex"; desc.textContent = t.desc || "";
    const status = document.createElement("span"); status.className = S.installed[t.id] ? "ok" : "ex";
    status.textContent = S.installed[t.id] ? "ইনস্টলড" : (t.mode === "runtime" ? "রানটাইম দরকার" : "ডাউনলোড দরকার");
    left.append(name, desc, status);
    const btn = document.createElement("button"); btn.textContent = S.installed[t.id] ? "পুনরায় ডাউনলোড" : "ডাউনলোড";
    btn.addEventListener("click", () => {
      btn.disabled = true; btn.textContent = "প্রসেস হচ্ছে…";
      const r = call("download", t.id);
      if (r.error) { btn.disabled = false; btn.textContent = "আবার চেষ্টা"; }
    });
    const right = document.createElement("div"); right.appendChild(btn);
    card.append(left, right); host.appendChild(card);
  }
}

$("b-runtime").addEventListener("click", () => {
  $("runtime-log").classList.remove("hide"); $("runtime-log").textContent = "";
  const r = call("installRuntime"); if (r.error) toast(r.error, true);
});
function onRuntime(p) { const log = $("runtime-log"); log.classList.remove("hide"); log.textContent = (log.textContent + (p.line || "") + "\n").slice(-30000); log.scrollTop = log.scrollHeight; }

$("b-pick-wl").addEventListener("click", () => call("pickWordlist"));
function onDetect(p) {
  if (!p.picked) return;
  S.pickedPath = p.picked; S.wordlist = p.picked;
  $("wl-picked").classList.remove("hide"); $("wl-picked").textContent = "নির্বাচিত: " + p.picked + " (" + p.lines + " লাইন)";
}
function loadWordlists() {
  const data = call("wordlists"); if (data.error) return;
  const host = $("wl-list"), sel = $("x-default-wl"); host.replaceChildren(); sel.replaceChildren();
  for (const w of data.wordlists || []) {
    const row = document.createElement("div"); row.className = "li";
    const label = document.createElement("span"); label.textContent = w.name + "\n" + w.path; label.className = "p";
    const pick = document.createElement("button"); pick.textContent = "বাছুন";
    pick.addEventListener("click", () => { S.wordlist = w.path; $("wl-picked").classList.remove("hide"); $("wl-picked").textContent = "নির্বাচিত: " + w.name; });
    row.append(label, pick); host.appendChild(row);
    const o = document.createElement("option"); o.value = w.path; o.textContent = w.name; sel.appendChild(o);
  }
}
$("b-save-wl").addEventListener("click", () => {
  const name = $("wl-name").value.trim() || "custom.txt", body = $("wl-body").value;
  if (!body.trim()) return toast("লিস্ট খালি", true);
  const r = call("saveWordlist", name, body); if (r.error) return;
  toast("ডিকশনারি সেভ হয়েছে"); $("wl-name").value = ""; $("wl-body").value = ""; loadWordlists();
});

function renderPresets() {
  const host = $("preset-chips"); host.replaceChildren();
  for (const [key, p] of Object.entries(PRESETS)) {
    const b = document.createElement("button"); b.className = "chip" + (key === "balanced" ? " on" : ""); b.textContent = p.l;
    b.addEventListener("click", () => {
      host.querySelectorAll(".chip").forEach(x => x.classList.remove("on")); b.classList.add("on");
      $("e-delay").value = p.delay; $("e-jitter").value = p.jitter; $("e-conc").value = p.conc;
      $("e-retries").value = p.retries; $("e-rps").value = p.rps;
      $("e-ua").checked = p.ua; $("e-xff").checked = false; $("e-proxy").checked = false;
    });
    host.appendChild(b);
  }
}
$("b-detect").addEventListener("click", () => {
  const r = call("detect", $("t-target").value.trim()); if (!r.error) applyDetection(r);
});
function applyDetection(d) {
  $("t-proto").value = d.protocol; $("t-port").value = d.port || ""; $("t-path").value = d.path || "/";
  S.selected = d.tools || []; S.wordlist = d.wordlist || S.wordlist; renderToolPick();
  $("detect-box").classList.remove("hide");
  $("detect-box").textContent = `ডিটেক্ট: ${String(d.protocol).toUpperCase()} · পোর্ট ${d.port || "ডিফল্ট"}`;
}
$("b-go").addEventListener("click", () => {
  const target = $("t-target").value.trim(); if (!target) return toast("টার্গেট দিন", true);
  const d = call("detect", target); if (!d.error) { applyDetection(d); startJob(d); }
});
function startJob() {
  toast("স্বয়ংক্রিয় আক্রমণ/ফাজিং নিষ্ক্রিয়। এই সংস্করণে শুধু ডিকশনারি, সেটিংস ও রিপোর্ট ব্যবস্থাপনা চালু আছে।", true);
}
$("b-stop").addEventListener("click", () => { if (S.jobId) call("stop", S.jobId); });
$("b-clear").addEventListener("click", () => { $("rows").replaceChildren(); $("log").textContent = ""; S.results = []; setStats(0,0,0,0); });
function onLine(p) {
  const log = $("log"); log.textContent = (log.textContent + (p.line || "") + "\n").slice(-120000); log.scrollTop = log.scrollHeight;
}
function onState(p) { S.running = !!p.running; toast(S.running ? "চলছে…" : "থেমেছে", false); }
function onDone(p) { S.running = false; toast("কাজ শেষ"); }
function setStats(percent, hit, req, rps) {
  $("s-prog").textContent = Math.round(percent || 0) + "%"; $("s-hit").textContent = hit;
  $("s-req").textContent = req; $("s-rps").textContent = rps; $("bar").style.width = Math.min(100, percent || 0) + "%";
}
$("r-filter").addEventListener("input", () => {
  const q = $("r-filter").value.toLowerCase();
  [...$("rows").children].forEach(r => r.style.display = r.dataset.text.includes(q) ? "" : "none");
});

document.querySelectorAll("#fmt-chips .chip").forEach(c => c.addEventListener("click", () => {
  document.querySelectorAll("#fmt-chips .chip").forEach(x => x.classList.remove("on")); c.classList.add("on"); S.format = c.dataset.f;
}));
$("b-report").addEventListener("click", () => toast("রিপোর্ট তৈরির আগে অনুমোদিত পরীক্ষার ফলাফল যুক্ত করুন।", true));
$("b-save-as").addEventListener("click", () => {
  if (!S.lastReport) return toast("সেভ করার মতো রিপোর্ট নেই", true);
  call("saveAs", S.lastReport);
});
$("x-keepawake").addEventListener("change", e => call("setPref", "keepAwake", e.target.checked));
$("x-autostart").addEventListener("change", e => call("setPref", "autoStart", e.target.checked));
$("x-notify").addEventListener("change", e => call("setPref", "notify", e.target.checked));
$("x-max").addEventListener("change", e => call("setPref", "maxResults", Number(e.target.value)));
$("x-maxtime").addEventListener("change", e => call("setPref", "maxTime", Number(e.target.value)));
$("x-default-wl").addEventListener("change", e => call("setPref", "defaultWordlist", e.target.value));
function loadPrefs() {
  const p = call("prefs"); if (p.error) return;
  $("x-keepawake").checked = p.keepAwake !== false; $("x-autostart").checked = p.autoStart !== false;
  $("x-notify").checked = p.notify !== false; $("x-max").value = p.maxResults || 2000; $("x-maxtime").value = p.maxTime || 30;
}
renderPresets(); loadTools(); loadWordlists(); loadPrefs();
