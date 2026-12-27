package com.example.transfer

/**
 * Serves the self-contained BeamDrop Multi-PC Hub HTML/CSS/JS opened by one or more
 * Windows PC / Mac / Linux browsers on the same local Wi-Fi network.
 *
 * Security note: All dynamic strings (PC names, filenames, notes, sizes) are rendered
 * exclusively via DOM `textContent` — never `innerHTML` — preventing XSS.
 */
object WebPortalHtml {
    fun buildHtml(deviceName: String, token: String, port: Int, clientIp: String): String {
        val safeTitle = escapeHtmlText(deviceName)
        val safeTokenAttr = escapeHtmlText(token)
        val safeIp = escapeHtmlText(clientIp)
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>BeamDrop PC Hub — $safeTitle</title>
<style>
  :root {
    --bg: #0b1016;
    --card: #131b24;
    --card-hi: #1a2430;
    --border: #253241;
    --cyan: #00d4c8;
    --cyan-soft: rgba(0, 212, 200, 0.14);
    --green: #2ee59d;
    --indigo: #82a3ff;
    --text: #eaf1f8;
    --muted: #93a5b8;
    --radius: 16px;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    font-family: "Segoe UI", system-ui, -apple-system, sans-serif;
    background: radial-gradient(circle at top right, rgba(0,212,200,0.09), transparent 45%), var(--bg);
    color: var(--text);
    min-height: 100vh;
    padding: 24px 16px 48px;
  }
  .wrap { max-width: 920px; margin: 0 auto; }
  header {
    display: flex; flex-wrap: wrap; align-items: center;
    justify-content: space-between; gap: 14px; margin-bottom: 18px;
  }
  .brand { display: flex; align-items: center; gap: 12px; }
  .logo {
    width: 44px; height: 44px; border-radius: 12px;
    background: linear-gradient(135deg, #003d3a, #0c3a28);
    border: 1px solid rgba(0,212,200,0.35);
    display: flex; align-items: center; justify-content: center;
    color: var(--cyan); font-weight: 800; font-size: 18px;
  }
  h1 { margin: 0; font-size: 21px; letter-spacing: -0.02em; }
  .sub { margin: 2px 0 0; color: var(--muted); font-size: 13px; }
  .pill {
    display: inline-flex; align-items: center; gap: 7px;
    background: rgba(46,229,157,0.12); color: var(--green);
    border: 1px solid rgba(46,229,157,0.3);
    padding: 6px 12px; border-radius: 999px; font-size: 12px; font-weight: 600;
  }
  .dot { width: 8px; height: 8px; border-radius: 50%; background: var(--green); }
  .grid { display: grid; grid-template-columns: 1fr; gap: 16px; }
  .card {
    background: var(--card); border: 1px solid var(--border);
    border-radius: var(--radius); padding: 18px;
  }
  .card-title {
    display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between;
    margin: 0 0 12px; gap: 10px;
  }
  .card-title h2 { margin: 0; font-size: 15px; }
  .muted { color: var(--muted); font-size: 12.5px; }
  .peers-row { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
  .peer-chip {
    display: inline-flex; align-items: center; gap: 6px;
    padding: 6px 11px; border-radius: 999px; font-size: 12px;
    background: var(--card-hi); border: 1px solid var(--border);
  }
  .peer-chip.self { border-color: rgba(0,212,200,0.45); color: var(--cyan); }
  .peer-chip.host { border-color: rgba(130,163,255,0.45); color: var(--indigo); }
  .inline-form { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 10px; }
  input[type=text], textarea {
    flex: 1; min-width: 180px; background: var(--card-hi);
    color: var(--text); border: 1px solid var(--border);
    border-radius: 10px; padding: 9px 12px; font: inherit; font-size: 13px;
  }
  textarea { width: 100%; min-height: 68px; resize: vertical; }
  .dropzone {
    border: 2px dashed var(--border); border-radius: 14px;
    padding: 28px 18px; text-align: center;
    background: var(--card-hi); cursor: pointer;
    transition: border-color 0.15s, background 0.15s;
  }
  .dropzone.over { border-color: var(--cyan); background: var(--cyan-soft); }
  .dropzone strong { display: block; font-size: 15px; margin-bottom: 4px; }
  .btn {
    display: inline-flex; align-items: center; justify-content: center; gap: 6px;
    background: var(--cyan); color: #002a28; border: none;
    border-radius: 10px; padding: 9px 15px; font-weight: 700;
    font-size: 13px; cursor: pointer; text-decoration: none; white-space: nowrap;
  }
  .btn:hover { filter: brightness(1.06); }
  .btn-ghost {
    background: var(--card-hi); color: var(--text); border: 1px solid var(--border);
  }
  .list { display: flex; flex-direction: column; gap: 9px; }
  .row {
    display: flex; align-items: center; justify-content: space-between; gap: 12px;
    background: var(--card-hi); border: 1px solid var(--border);
    border-radius: 12px; padding: 11px 14px;
  }
  .meta { min-width: 0; flex: 1; }
  .name {
    font-weight: 600; font-size: 14px;
    white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
  }
  .sub-meta { font-size: 12px; color: var(--muted); margin-top: 2px; }
  .note-text {
    font-size: 13px; color: var(--text); white-space: pre-wrap; word-break: break-word;
    margin-top: 4px;
  }
  .progress-wrap { margin-top: 12px; display: none; }
  .progress-bar { height: 8px; background: #223040; border-radius: 999px; overflow: hidden; }
  .progress-fill { height: 100%; width: 0%; background: var(--cyan); transition: width 0.1s; }
  .status-line { margin-top: 8px; font-size: 13px; color: var(--cyan); }
  .empty { text-align: center; padding: 20px 12px; color: var(--muted); font-size: 13px; }
  .speed-metrics {
    display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px;
    margin-top: 12px;
  }
  @media (max-width: 560px) { .speed-metrics { grid-template-columns: 1fr; } }
  .metric-box {
    background: var(--card-hi); border: 1px solid var(--border);
    border-radius: 12px; padding: 12px 14px;
  }
  .metric-label { font-size: 11px; text-transform: uppercase; letter-spacing: 0.06em; color: var(--muted); font-weight: 700; }
  .metric-val { font-size: 24px; font-weight: 800; margin-top: 4px; letter-spacing: -0.02em; color: var(--text); }
  .metric-val.cyan { color: var(--cyan); }
  .metric-val.green { color: var(--green); }
  .metric-val.indigo { color: var(--indigo); }
  .metric-sub { font-size: 11.5px; color: var(--muted); margin-top: 2px; }
  select.size-sel {
    background: var(--card-hi); color: var(--text); border: 1px solid var(--border);
    border-radius: 10px; padding: 8px 10px; font: inherit; font-size: 13px; font-weight: 600;
  }
  .btn:disabled { opacity: 0.55; cursor: not-allowed; }
  footer { margin-top: 22px; text-align: center; color: var(--muted); font-size: 12px; }
  input[type=file] { display: none; }
</style>
</head>
<body data-token="$safeTokenAttr" data-port="$port" data-ip="$safeIp">
  <div class="wrap">
    <header>
      <div class="brand">
        <div class="logo">B</div>
        <div>
          <h1>BeamDrop PC Hub</h1>
          <p class="sub">Share files &amp; links between Windows PCs and $safeTitle</p>
        </div>
      </div>
      <div class="pill" id="countPill"><span class="dot"></span>Connecting…</div>
    </header>

    <div class="grid">
      <!-- Connected PCs & naming -->
      <section class="card">
        <div class="card-title">
          <h2>Connected Devices on Local Wi-Fi</h2>
          <span class="muted">Open this same URL on PC #2 to link instantly</span>
        </div>
        <div id="peersRow" class="peers-row"></div>
        <div class="inline-form">
          <input id="pcNameInput" type="text" maxlength="28" placeholder="Name this PC (e.g. Office Laptop)" />
          <button id="saveNameBtn" class="btn btn-ghost" type="button">Save PC Name</button>
        </div>
      </section>

      <!-- Direct 100 GB+ Live Relay (Zero Phone Storage) -->
      <section class="card" style="border-color: rgba(0,212,200,0.4);">
        <div class="card-title">
          <div>
            <h2>Direct 100 GB+ PC-to-PC Relay (Zero Phone Storage)</h2>
            <div class="muted">Streams chunk-by-chunk through phone RAM (up to 1 TB) — never fills your phone</div>
          </div>
          <div style="display:flex; align-items:center; gap:8px; flex-wrap:wrap;">
            <select id="relayChunkSel" class="size-sel" aria-label="Relay chunk size">
              <option value="4194304">4 MB chunks</option>
              <option value="8388608" selected>8 MB chunks</option>
              <option value="16777216">16 MB chunks</option>
            </select>
            <button id="pickRelayBtn" class="btn" type="button">Send 100 GB+ File</button>
            <input id="relayFileInput" type="file" />
          </div>
        </div>
        <div id="relaySenderWrap" class="progress-wrap">
          <div class="progress-bar"><div id="relaySenderFill" class="progress-fill"></div></div>
          <div style="display:flex; align-items:center; justify-content:space-between; gap:10px; margin-top:8px; flex-wrap:wrap;">
            <div id="relaySenderStatus" class="status-line" style="margin-top:0;">Preparing relay…</div>
            <button id="stopRelayBtn" class="btn btn-ghost" type="button">Stop Relay</button>
          </div>
        </div>
        <div id="relayList" class="list" style="margin-top:10px;">
          <div class="empty">No active 100 GB+ relays. Click Send 100 GB+ File on PC #1, then click Download Stream on PC #2.</div>
        </div>
      </section>

      <!-- Upload from THIS PC to OTHER PCs & Phone -->
      <section class="card">
        <div class="card-title">
          <h2>Send Files from This PC → Other PCs &amp; Phone</h2>
          <span class="muted">Appears live on every connected PC</span>
        </div>
        <div id="dropzone" class="dropzone">
          <strong>Drag &amp; drop any file here</strong>
          <div class="muted" style="margin-bottom:12px;">Other Windows PCs on this link see it within seconds</div>
          <button class="btn" id="pickBtn" type="button">Choose Files</button>
          <input id="fileInput" type="file" multiple />
        </div>
        <div id="uploadWrap" class="progress-wrap">
          <div class="progress-bar"><div id="progressFill" class="progress-fill"></div></div>
          <div id="statusLine" class="status-line">Preparing…</div>
        </div>
      </section>

      <!-- Shared Files list -->
      <section class="card">
        <div class="card-title">
          <h2>Shared Files (Download on Any PC)</h2>
          <button class="btn btn-ghost" id="refreshBtn" type="button">Refresh</button>
        </div>
        <div id="fileList" class="list">
          <div class="empty">Loading shared files…</div>
        </div>
      </section>

      <!-- Quick Text / Link Drop between PCs -->
      <section class="card">
        <div class="card-title">
          <h2>Quick Text &amp; Link Drop (PC ↔ PC)</h2>
          <span class="muted">Instant shared clipboard on Wi-Fi</span>
        </div>
        <textarea id="noteInput" maxlength="4000" placeholder="Paste a link or short note to send to another Windows PC…"></textarea>
        <div style="margin-top:8px; display:flex; justify-content:flex-end;">
          <button id="sendNoteBtn" class="btn" type="button">Send Text</button>
        </div>
        <div id="notesList" class="list" style="margin-top:12px;"></div>
      </section>

      <!-- Local Wi-Fi Speed Test (Phone <-> This PC) -->
      <section class="card">
        <div class="card-title">
          <div>
            <h2>Local Wi-Fi Speed Test (Phone ↔ This PC)</h2>
            <div class="muted">Measures live throughput in memory — no files saved to disk</div>
          </div>
          <div style="display:flex; align-items:center; gap:8px; flex-wrap:wrap;">
            <select id="speedSizeSel" class="size-sel" aria-label="Test payload size">
              <option value="8388608">8 MB</option>
              <option value="16777216" selected>16 MB</option>
              <option value="33554432">32 MB</option>
            </select>
            <button id="runSpeedBtn" class="btn" type="button">Run Speed Test</button>
          </div>
        </div>
        <div class="speed-metrics">
          <div class="metric-box">
            <div class="metric-label">Latency (Ping)</div>
            <div id="pingVal" class="metric-val indigo">—</div>
            <div id="pingSub" class="metric-sub">Average of 5 LAN pings</div>
          </div>
          <div class="metric-box">
            <div class="metric-label">Download (Phone → PC)</div>
            <div id="dlVal" class="metric-val cyan">—</div>
            <div id="dlSub" class="metric-sub">Mbps • MB/s</div>
          </div>
          <div class="metric-box">
            <div class="metric-label">Upload (PC → Phone)</div>
            <div id="ulVal" class="metric-val green">—</div>
            <div id="ulSub" class="metric-sub">Mbps • MB/s</div>
          </div>
        </div>
        <div id="speedWrap" class="progress-wrap">
          <div class="progress-bar"><div id="speedFill" class="progress-fill"></div></div>
          <div id="speedStatus" class="status-line">Ready</div>
        </div>
        <div id="speedHistoryList" class="list" style="margin-top:12px;"></div>
      </section>
    </div>

    <footer>
      BeamDrop Multi-PC Hub • Port $port • All transfers stay strictly on your private Wi-Fi network
    </footer>
  </div>

<script>
(function() {
  const token = document.body.dataset.token;
  const baseUrl = "/" + encodeURIComponent(token);
  const peersRow = document.getElementById("peersRow");
  const countPill = document.getElementById("countPill");
  const pcNameInput = document.getElementById("pcNameInput");
  const saveNameBtn = document.getElementById("saveNameBtn");
  const fileList = document.getElementById("fileList");
  const refreshBtn = document.getElementById("refreshBtn");
  const dropzone = document.getElementById("dropzone");
  const pickBtn = document.getElementById("pickBtn");
  const fileInput = document.getElementById("fileInput");
  const uploadWrap = document.getElementById("uploadWrap");
  const progressFill = document.getElementById("progressFill");
  const statusLine = document.getElementById("statusLine");
  const noteInput = document.getElementById("noteInput");
  const sendNoteBtn = document.getElementById("sendNoteBtn");
  const notesList = document.getElementById("notesList");
  const speedSizeSel = document.getElementById("speedSizeSel");
  const runSpeedBtn = document.getElementById("runSpeedBtn");
  const pingVal = document.getElementById("pingVal");
  const pingSub = document.getElementById("pingSub");
  const dlVal = document.getElementById("dlVal");
  const dlSub = document.getElementById("dlSub");
  const ulVal = document.getElementById("ulVal");
  const ulSub = document.getElementById("ulSub");
  const speedWrap = document.getElementById("speedWrap");
  const speedFill = document.getElementById("speedFill");
  const speedStatus = document.getElementById("speedStatus");
  const speedHistoryList = document.getElementById("speedHistoryList");
  const relayChunkSel = document.getElementById("relayChunkSel");
  const pickRelayBtn = document.getElementById("pickRelayBtn");
  const relayFileInput = document.getElementById("relayFileInput");
  const relaySenderWrap = document.getElementById("relaySenderWrap");
  const relaySenderFill = document.getElementById("relaySenderFill");
  const relaySenderStatus = document.getElementById("relaySenderStatus");
  const stopRelayBtn = document.getElementById("stopRelayBtn");
  const relayList = document.getElementById("relayList");
  const selfIp = document.body.dataset.ip || "";
  let speedTestRunning = false;
  let activeSenderRelayId = null;
  let activeSenderCancelled = false;

  let savedName = "";
  try { savedName = localStorage.getItem("beamdrop_pc_name") || ""; } catch (_) {}
  if (savedName) pcNameInput.value = savedName;

  function reqHeaders(extra) {
    const h = Object.assign({}, extra || {});
    if (savedName) h["X-PC-Name"] = encodeURIComponent(savedName);
    return h;
  }

  function fmtBytes(bytes) {
    if (!bytes || bytes <= 0) return "0 B";
    const units = ["B", "KB", "MB", "GB", "TB"];
    const i = Math.min(units.length - 1, Math.floor(Math.log(bytes) / Math.log(1024)));
    return (bytes / Math.pow(1024, i)).toFixed(i === 0 ? 0 : 1) + " " + units[i];
  }

  async function loadPeers() {
    try {
      const res = await fetch(baseUrl + "/api/peers", { cache: "no-store", headers: reqHeaders() });
      if (!res.ok) return;
      const data = await res.json();
      peersRow.textContent = "";

      const hostChip = document.createElement("span");
      hostChip.className = "peer-chip host";
      hostChip.textContent = "Phone Hub: " + data.host;
      peersRow.appendChild(hostChip);

      const peers = data.peers || [];
      peers.forEach(function(p) {
        const chip = document.createElement("span");
        chip.className = "peer-chip" + (p.isSelf ? " self" : "");
        let label = p.name + (p.isSelf ? " (This PC)" : "") + " • " + p.ip;
        if (typeof p.dlMbps === "number" && typeof p.ulMbps === "number") {
          label += "  (↓" + p.dlMbps.toFixed(0) + " ↑" + p.ulMbps.toFixed(0) + " Mbps)";
        }
        chip.textContent = label;
        peersRow.appendChild(chip);
      });
      countPill.textContent = peers.length + (peers.length === 1 ? " PC + Phone" : " PCs + Phone");
    } catch (_) {}
  }

  async function loadFiles() {
    try {
      const res = await fetch(baseUrl + "/api/files", { cache: "no-store", headers: reqHeaders() });
      if (!res.ok) throw new Error("Denied");
      const files = await res.json();
      fileList.textContent = "";
      if (!files.length) {
        const empty = document.createElement("div");
        empty.className = "empty";
        empty.textContent = "No files shared yet. Drop a file on any connected Windows PC or add one on your phone.";
        fileList.appendChild(empty);
        return;
      }
      files.forEach(function(f) {
        const row = document.createElement("div");
        row.className = "row";

        const meta = document.createElement("div");
        meta.className = "meta";
        const name = document.createElement("div");
        name.className = "name";
        name.textContent = f.name;
        const sub = document.createElement("div");
        sub.className = "sub-meta";
        sub.textContent = fmtBytes(f.size) + " • " + f.category + " • From " + f.source;
        meta.appendChild(name);
        meta.appendChild(sub);

        const dl = document.createElement("a");
        dl.className = "btn";
        dl.textContent = "Download";
        dl.href = baseUrl + "/download/" + encodeURIComponent(f.id);
        dl.setAttribute("download", f.name);

        row.appendChild(meta);
        row.appendChild(dl);
        fileList.appendChild(row);
      });
    } catch (_) {
      fileList.textContent = "";
      const empty = document.createElement("div");
      empty.className = "empty";
      empty.textContent = "Disconnected from BeamDrop phone hub.";
      fileList.appendChild(empty);
    }
  }

  async function loadNotes() {
    try {
      const res = await fetch(baseUrl + "/api/notes", { cache: "no-store", headers: reqHeaders() });
      if (!res.ok) return;
      const notes = await res.json();
      notesList.textContent = "";
      notes.forEach(function(n) {
        const row = document.createElement("div");
        row.className = "row";
        const meta = document.createElement("div");
        meta.className = "meta";
        const head = document.createElement("div");
        head.className = "sub-meta";
        head.textContent = n.sender + " • " + new Date(n.ts).toLocaleTimeString();
        const body = document.createElement("div");
        body.className = "note-text";
        body.textContent = n.text;
        meta.appendChild(head);
        meta.appendChild(body);

        const copyBtn = document.createElement("button");
        copyBtn.className = "btn btn-ghost";
        copyBtn.type = "button";
        copyBtn.textContent = "Copy";
        copyBtn.addEventListener("click", function() {
          if (navigator.clipboard) navigator.clipboard.writeText(n.text);
          copyBtn.textContent = "Copied";
          setTimeout(function() { copyBtn.textContent = "Copy"; }, 1200);
        });

        row.appendChild(meta);
        row.appendChild(copyBtn);
        notesList.appendChild(row);
      });
    } catch (_) {}
  }

  function uploadFiles(files) {
    if (!files || !files.length) return;
    uploadWrap.style.display = "block";
    let index = 0;

    function sendNext() {
      if (index >= files.length) {
        progressFill.style.width = "100%";
        statusLine.textContent = "Shared " + files.length + " file(s) — now downloadable on all connected PCs!";
        loadFiles();
        loadPeers();
        return;
      }
      const file = files[index];
      const xhr = new XMLHttpRequest();
      const target = baseUrl + "/api/upload?name=" + encodeURIComponent(file.name) +
        "&type=" + encodeURIComponent(file.type || "application/octet-stream");
      xhr.open("POST", target, true);
      if (savedName) xhr.setRequestHeader("X-PC-Name", encodeURIComponent(savedName));
      xhr.upload.onprogress = function(e) {
        if (e.lengthComputable) {
          const pct = Math.round((e.loaded / e.total) * 100);
          progressFill.style.width = pct + "%";
          statusLine.textContent = "Sending (" + (index + 1) + "/" + files.length + "): " +
            file.name + " — " + pct + "% (" + fmtBytes(e.loaded) + " / " + fmtBytes(e.total) + ")";
        }
      };
      xhr.onload = function() {
        if (xhr.status >= 200 && xhr.status < 300) { index++; sendNext(); }
        else { statusLine.textContent = "Upload failed (" + xhr.status + ") for " + file.name; }
      };
      xhr.onerror = function() { statusLine.textContent = "Connection interrupted for " + file.name; };
      xhr.send(file);
    }
    sendNext();
  }

  saveNameBtn.addEventListener("click", async function() {
    const val = pcNameInput.value.trim();
    if (!val) return;
    savedName = val;
    try { localStorage.setItem("beamdrop_pc_name", val); } catch (_) {}
    await fetch(baseUrl + "/api/rename", {
      method: "POST",
      headers: reqHeaders({ "Content-Type": "application/json" }),
      body: JSON.stringify({ name: val })
    });
    loadPeers();
  });

  sendNoteBtn.addEventListener("click", async function() {
    const txt = noteInput.value.trim();
    if (!txt) return;
    const res = await fetch(baseUrl + "/api/notes", {
      method: "POST",
      headers: reqHeaders({ "Content-Type": "application/json" }),
      body: JSON.stringify({ text: txt })
    });
    if (res.ok) {
      noteInput.value = "";
      loadNotes();
    }
  });

  async function loadSpeedHistory() {
    try {
      const res = await fetch(baseUrl + "/api/speed/results", { cache: "no-store", headers: reqHeaders() });
      if (!res.ok) return;
      const items = await res.json();
      speedHistoryList.textContent = "";
      if (!items.length) return;
      items.slice(0, 5).forEach(function(r) {
        const row = document.createElement("div");
        row.className = "row";
        const meta = document.createElement("div");
        meta.className = "meta";
        const name = document.createElement("div");
        name.className = "name";
        name.textContent = r.name + " (" + r.ip + ")";
        const sub = document.createElement("div");
        sub.className = "sub-meta";
        sub.textContent = "↓ " + r.downloadMbps.toFixed(1) + " Mbps • ↑ " + r.uploadMbps.toFixed(1) +
          " Mbps • " + r.pingMs.toFixed(1) + " ms • " + fmtBytes(r.payloadBytes) +
          " • " + new Date(r.ts).toLocaleTimeString();
        meta.appendChild(name);
        meta.appendChild(sub);
        row.appendChild(meta);
        speedHistoryList.appendChild(row);
      });
    } catch (_) {}
  }

  function makePayload(byteLen) {
    const buf = new Uint8Array(byteLen);
    let x = 0x13572468;
    for (let i = 0; i < byteLen; i += 4) {
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      buf[i] = x & 0xff;
      if (i + 1 < byteLen) buf[i + 1] = (x >>> 8) & 0xff;
      if (i + 2 < byteLen) buf[i + 2] = (x >>> 16) & 0xff;
      if (i + 3 < byteLen) buf[i + 3] = (x >>> 24) & 0xff;
    }
    return buf;
  }

  function uploadSpeedTest(payloadBytes) {
    return new Promise(function(resolve, reject) {
      const payload = makePayload(payloadBytes);
      const xhr = new XMLHttpRequest();
      const start = performance.now();
      xhr.open("POST", baseUrl + "/api/speed/upload", true);
      xhr.setRequestHeader("Content-Type", "application/octet-stream");
      if (savedName) xhr.setRequestHeader("X-PC-Name", encodeURIComponent(savedName));
      xhr.upload.onprogress = function(e) {
        if (e.lengthComputable && e.total > 0) {
          const elapsedSec = Math.max((performance.now() - start) / 1000, 0.001);
          const mbps = (e.loaded * 8) / (elapsedSec * 1000000);
          const pct = Math.round((e.loaded / e.total) * 100);
          speedFill.style.width = pct + "%";
          ulVal.textContent = mbps.toFixed(1) + " Mbps";
          ulSub.textContent = (mbps / 8).toFixed(1) + " MB/s";
          speedStatus.textContent = "Testing upload (PC → Phone)… " + pct + "% • " + mbps.toFixed(1) + " Mbps";
        }
      };
      xhr.onload = function() {
        const elapsedSec = Math.max((performance.now() - start) / 1000, 0.001);
        const clientMbps = (payloadBytes * 8) / (elapsedSec * 1000000);
        if (xhr.status >= 200 && xhr.status < 300) {
          resolve(Number(clientMbps.toFixed(1)));
        } else {
          reject(new Error("Upload test failed (" + xhr.status + ")"));
        }
      };
      xhr.onerror = function() { reject(new Error("Upload connection interrupted")); };
      xhr.send(payload);
    });
  }

  runSpeedBtn.addEventListener("click", async function() {
    if (speedTestRunning) return;
    speedTestRunning = true;
    runSpeedBtn.disabled = true;
    speedWrap.style.display = "block";
    speedFill.style.width = "0%";
    pingVal.textContent = "…";
    dlVal.textContent = "…";
    ulVal.textContent = "…";
    const testBytes = parseInt(speedSizeSel.value, 10) || 16777216;

    try {
      // 1. Latency (5 pings)
      let pingSum = 0;
      let pingMin = Infinity;
      for (let i = 0; i < 5; i++) {
        speedStatus.textContent = "Measuring LAN latency (" + (i + 1) + "/5)…";
        const t0 = performance.now();
        const pRes = await fetch(baseUrl + "/api/speed/ping?i=" + i, { cache: "no-store", headers: reqHeaders() });
        if (!pRes.ok) throw new Error("Ping failed");
        await pRes.json();
        const rtt = performance.now() - t0;
        pingSum += rtt;
        if (rtt < pingMin) pingMin = rtt;
        speedFill.style.width = ((i + 1) * 4) + "%";
      }
      const avgPing = Number((pingSum / 5).toFixed(1));
      pingVal.textContent = avgPing.toFixed(1) + " ms";
      pingSub.textContent = "Best: " + pingMin.toFixed(1) + " ms";

      // 2. Download (Phone -> PC)
      speedStatus.textContent = "Testing download (Phone → PC)…";
      const dlStart = performance.now();
      const dlRes = await fetch(baseUrl + "/api/speed/download?bytes=" + testBytes, {
        cache: "no-store",
        headers: reqHeaders()
      });
      if (!dlRes.ok || !dlRes.body) throw new Error("Download stream unavailable");
      const reader = dlRes.body.getReader();
      let dlBytes = 0;
      while (true) {
        const chunk = await reader.read();
        if (chunk.done) break;
        dlBytes += chunk.value.byteLength;
        const elapsedSec = Math.max((performance.now() - dlStart) / 1000, 0.001);
        const mbps = (dlBytes * 8) / (elapsedSec * 1000000);
        const pct = Math.round((dlBytes / testBytes) * 100);
        speedFill.style.width = pct + "%";
        dlVal.textContent = mbps.toFixed(1) + " Mbps";
        dlSub.textContent = (mbps / 8).toFixed(1) + " MB/s";
        speedStatus.textContent = "Testing download (Phone → PC)… " + pct + "% • " + mbps.toFixed(1) + " Mbps";
      }
      const dlSec = Math.max((performance.now() - dlStart) / 1000, 0.001);
      const finalDl = Number(((dlBytes * 8) / (dlSec * 1000000)).toFixed(1));
      dlVal.textContent = finalDl.toFixed(1) + " Mbps";
      dlSub.textContent = (finalDl / 8).toFixed(1) + " MB/s";

      // 3. Upload (PC -> Phone)
      speedFill.style.width = "0%";
      const finalUl = await uploadSpeedTest(testBytes);
      ulVal.textContent = finalUl.toFixed(1) + " Mbps";
      ulSub.textContent = (finalUl / 8).toFixed(1) + " MB/s";
      speedFill.style.width = "100%";
      speedStatus.textContent = "Complete! ↓ " + finalDl.toFixed(1) + " Mbps • ↑ " + finalUl.toFixed(1) +
        " Mbps • " + avgPing.toFixed(1) + " ms";

      await fetch(baseUrl + "/api/speed/results", {
        method: "POST",
        headers: reqHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify({
          downloadMbps: finalDl,
          uploadMbps: finalUl,
          pingMs: avgPing,
          payloadBytes: testBytes
        })
      });
      loadSpeedHistory();
      loadPeers();
    } catch (err) {
      speedStatus.textContent = "Speed test stopped: " + (err && err.message ? err.message : "network error");
    } finally {
      speedTestRunning = false;
      runSpeedBtn.disabled = false;
    }
  });

  function fmtEta(remainingBytes, bps) {
    if (!bps || bps <= 0 || !remainingBytes || remainingBytes <= 0) return "";
    const sec = Math.ceil(remainingBytes / bps);
    if (sec < 60) return "~" + sec + "s left";
    const m = Math.floor(sec / 60);
    if (m < 60) return "~" + m + "m " + (sec % 60) + "s left";
    const h = Math.floor(m / 60);
    return "~" + h + "h " + (m % 60) + "m left";
  }

  function sleepMs(ms) { return new Promise(function(r) { setTimeout(r, ms); }); }

  async function loadRelays() {
    try {
      const res = await fetch(baseUrl + "/api/relays", { cache: "no-store", headers: reqHeaders() });
      if (!res.ok) return;
      const items = await res.json();
      relayList.textContent = "";
      if (!items.length) {
        const empty = document.createElement("div");
        empty.className = "empty";
        empty.textContent = "No active 100 GB+ relays. Click Send 100 GB+ File on PC #1, then click Download Stream on PC #2.";
        relayList.appendChild(empty);
        return;
      }
      items.forEach(function(r) {
        const row = document.createElement("div");
        row.className = "row";
        row.style.flexWrap = "wrap";

        const meta = document.createElement("div");
        meta.className = "meta";
        const name = document.createElement("div");
        name.className = "name";
        name.textContent = r.name + "  [" + r.state + "]";
        const pct = r.size > 0 ? Math.min(100, (r.bytesRelayed / r.size) * 100) : 0;
        const speedMbps = (r.speedBps || 0) * 8 / 1000000;
        const eta = r.state === "STREAMING" ? fmtEta(r.size - r.bytesRelayed, r.speedBps) : "";
        const sub = document.createElement("div");
        sub.className = "sub-meta";
        sub.textContent = fmtBytes(r.bytesRelayed) + " / " + fmtBytes(r.size) +
          " (" + pct.toFixed(1) + "%) • From " + r.senderName +
          (r.receiverName ? " → " + r.receiverName : "") +
          (speedMbps > 0.1 ? " • " + speedMbps.toFixed(1) + " Mbps" : "") +
          (eta ? " • " + eta : "");
        const bar = document.createElement("div");
        bar.className = "progress-bar";
        bar.style.marginTop = "6px";
        const fill = document.createElement("div");
        fill.className = "progress-fill";
        fill.style.width = pct.toFixed(1) + "%";
        bar.appendChild(fill);

        meta.appendChild(name);
        meta.appendChild(sub);
        meta.appendChild(bar);
        row.appendChild(meta);

        const actions = document.createElement("div");
        actions.style.display = "flex";
        actions.style.gap = "6px";
        const isSender = r.senderIp === selfIp;
        if (!isSender && (r.state === "WAITING" || r.state === "PAUSED")) {
          const dl = document.createElement("a");
          dl.className = "btn";
          const resumeOffset = r.state === "PAUSED" && r.bytesRelayed > 0 ? r.bytesRelayed : 0;
          dl.textContent = resumeOffset > 0 ? "Resume Stream" : "Download Stream";
          dl.href = baseUrl + "/relay/download/" + encodeURIComponent(r.id) +
            (resumeOffset > 0 ? "?offset=" + resumeOffset : "");
          dl.setAttribute("download", r.name);
          actions.appendChild(dl);
        }
        if (r.state === "WAITING" || r.state === "STREAMING" || r.state === "PAUSED") {
          const cancelBtn = document.createElement("button");
          cancelBtn.className = "btn btn-ghost";
          cancelBtn.type = "button";
          cancelBtn.textContent = "Cancel";
          cancelBtn.addEventListener("click", async function() {
            await fetch(baseUrl + "/api/relay/cancel/" + encodeURIComponent(r.id), {
              method: "POST",
              headers: reqHeaders()
            });
            if (activeSenderRelayId === r.id) activeSenderCancelled = true;
            loadRelays();
          });
          actions.appendChild(cancelBtn);
        }
        row.appendChild(actions);
        relayList.appendChild(row);
      });
    } catch (_) {}
  }

  async function startDirectRelay(file) {
    if (!file) return;
    if (activeSenderRelayId) {
      relaySenderWrap.style.display = "block";
      relaySenderStatus.textContent = "Finish or stop the current relay first.";
      return;
    }
    const chunkBytes = parseInt(relayChunkSel.value, 10) || 8388608;
    relaySenderWrap.style.display = "block";
    relaySenderFill.style.width = "0%";
    relaySenderStatus.textContent = "Creating zero-storage relay for " + file.name + " (" + fmtBytes(file.size) + ")…";
    activeSenderCancelled = false;
    pickRelayBtn.disabled = true;

    try {
      const createRes = await fetch(baseUrl + "/api/relay/create", {
        method: "POST",
        headers: reqHeaders({ "Content-Type": "application/json" }),
        body: JSON.stringify({
          name: file.name,
          size: file.size,
          mime: file.type || "application/octet-stream",
          chunkBytes: chunkBytes
        })
      });
      const created = await createRes.json();
      if (!createRes.ok) throw new Error(created.error || "Unable to create relay");

      const relayId = created.id;
      activeSenderRelayId = relayId;
      let offset = 0;
      const startTime = performance.now();
      let sentSinceStart = 0;
      loadRelays();

      while (!activeSenderCancelled && offset < file.size) {
        let status;
        try {
          const sRes = await fetch(baseUrl + "/api/relay/status/" + encodeURIComponent(relayId), {
            cache: "no-store",
            headers: reqHeaders()
          });
          if (!sRes.ok) { await sleepMs(1000); continue; }
          status = await sRes.json();
        } catch (_) {
          relaySenderStatus.textContent = "Reconnecting to Phone Hub… (" + fmtBytes(offset) + " / " + fmtBytes(file.size) + ")";
          await sleepMs(1200);
          continue;
        }

        if (status.state === "CANCELLED" || status.state === "FAILED") {
          relaySenderStatus.textContent = "Relay stopped (" + status.state + ") at " + fmtBytes(status.bytesRelayed);
          break;
        }
        if (status.state === "COMPLETED") {
          offset = file.size;
          break;
        }
        if (status.state !== "STREAMING") {
          relaySenderStatus.textContent = (status.state === "PAUSED"
            ? "Paused at " + fmtBytes(status.bytesRelayed) + " — waiting for receiver PC to click Resume Stream…"
            : "Ready! On PC #2, click Download Stream for " + file.name + " (" + fmtBytes(file.size) + ")");
          await sleepMs(800);
          continue;
        }

        offset = status.requestedOffset || 0;
        const end = Math.min(offset + chunkBytes, file.size);
        const slice = file.slice(offset, end);

        try {
          const cRes = await fetch(
            baseUrl + "/api/relay/chunk/" + encodeURIComponent(relayId) + "?offset=" + offset,
            {
              method: "POST",
              headers: reqHeaders({ "Content-Type": "application/octet-stream" }),
              body: slice
            }
          );
          const cData = await cRes.json().catch(function() { return {}; });
          if (cRes.status === 200) {
            const delivered = end - offset;
            sentSinceStart += delivered;
            offset = typeof cData.nextOffset === "number" ? cData.nextOffset : end;
            const pct = file.size > 0 ? Math.min(100, (offset / file.size) * 100) : 0;
            const elapsedSec = Math.max((performance.now() - startTime) / 1000, 0.001);
            const bps = sentSinceStart / elapsedSec;
            const mbps = (bps * 8) / 1000000;
            const eta = fmtEta(file.size - offset, bps);
            relaySenderFill.style.width = pct.toFixed(1) + "%";
            relaySenderStatus.textContent = "Streaming " + fmtBytes(offset) + " / " + fmtBytes(file.size) +
              " (" + pct.toFixed(1) + "%) • " + mbps.toFixed(1) + " Mbps (" + (bps / 1048576).toFixed(1) + " MB/s)" +
              (eta ? " • " + eta : "");
            if (cData.state === "COMPLETED" || offset >= file.size) break;
          } else if (cRes.status === 409) {
            if (typeof cData.nextOffset === "number") offset = cData.nextOffset;
            await sleepMs(400);
          } else if (cRes.status === 410 || cRes.status === 404) {
            relaySenderStatus.textContent = "Relay cancelled.";
            break;
          } else {
            await sleepMs(900);
          }
        } catch (_) {
          relaySenderStatus.textContent = "Wi-Fi blip — auto-resuming at " + fmtBytes(offset) + "…";
          await sleepMs(1200);
        }
      }

      if (!activeSenderCancelled && offset >= file.size) {
        relaySenderFill.style.width = "100%";
        relaySenderStatus.textContent = "Completed! Streamed " + fmtBytes(file.size) + " directly with 0 bytes stored on phone.";
      }
    } catch (err) {
      relaySenderStatus.textContent = "Relay error: " + (err && err.message ? err.message : "failed");
    } finally {
      activeSenderRelayId = null;
      pickRelayBtn.disabled = false;
      loadRelays();
    }
  }

  pickRelayBtn.addEventListener("click", function() { relayFileInput.click(); });
  relayFileInput.addEventListener("change", function() {
    if (relayFileInput.files && relayFileInput.files[0]) startDirectRelay(relayFileInput.files[0]);
    relayFileInput.value = "";
  });
  stopRelayBtn.addEventListener("click", async function() {
    activeSenderCancelled = true;
    if (activeSenderRelayId) {
      await fetch(baseUrl + "/api/relay/cancel/" + encodeURIComponent(activeSenderRelayId), {
        method: "POST",
        headers: reqHeaders()
      });
    }
  });

  refreshBtn.addEventListener("click", function() { loadPeers(); loadFiles(); loadNotes(); loadSpeedHistory(); loadRelays(); });
  pickBtn.addEventListener("click", function() { fileInput.click(); });
  fileInput.addEventListener("change", function() {
    const list = Array.from(fileInput.files || []);
    if (list.some(function(f) { return f.size > 2 * 1024 * 1024 * 1024; })) {
      statusLine.textContent = "Tip: For files over 2 GB (up to 100 GB+), use Direct 100 GB+ Relay above so your phone doesn't run out of storage.";
      uploadWrap.style.display = "block";
    }
    uploadFiles(fileInput.files);
    fileInput.value = "";
  });

  ["dragenter", "dragover"].forEach(function(evt) {
    dropzone.addEventListener(evt, function(e) { e.preventDefault(); dropzone.classList.add("over"); });
  });
  ["dragleave", "drop"].forEach(function(evt) {
    dropzone.addEventListener(evt, function(e) { e.preventDefault(); dropzone.classList.remove("over"); });
  });
  dropzone.addEventListener("drop", function(e) {
    if (e.dataTransfer && e.dataTransfer.files) uploadFiles(e.dataTransfer.files);
  });

  function tick() {
    if (!speedTestRunning) {
      loadPeers();
      loadFiles();
      loadNotes();
      loadSpeedHistory();
      loadRelays();
    }
  }
  tick();
  setInterval(tick, 2500);
})();
</script>
</body>
</html>
        """.trimIndent()
    }

    private fun escapeHtmlText(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
