const HOUR = 3600 * 1000;

let state = {
  liveConfig: null,
  cases: [],
  matches: []
};

const navButtons = document.querySelectorAll(".nav-btn");
const views = document.querySelectorAll(".view");
const viewTitle = document.getElementById("viewTitle");
const searchInput = document.getElementById("searchInput");
const statusFilter = document.getElementById("statusFilter");

const titles = {
  cases: "Active & Pending Cases",
  matches: "AI & CCTV Match Alerts",
  cctv: "Live CCTV Demo Feed (Rekognition AI)",
  upload: "Upload Official Police Report"
};

navButtons.forEach((btn) => {
  btn.addEventListener("click", () => {
    navButtons.forEach((b) => b.classList.remove("active"));
    btn.classList.add("active");
    const target = btn.dataset.view;
    views.forEach((v) => v.classList.toggle("active", v.id === `view-${target}`));
    viewTitle.textContent = titles[target] || "HopeConnect Police Portal";
  });
});

searchInput.addEventListener("input", render);
statusFilter.addEventListener("change", render);

function isCritical72(c) {
  return c.status === "active" && c.createdAtMs && (Date.now() - c.createdAtMs) <= 72 * HOUR;
}

function hoursLeft72(c) {
  const left = Math.max(1, Math.round((72 * HOUR - (Date.now() - c.createdAtMs)) / HOUR));
  return `${left}h left in 72h`;
}

function formatTimeAgo(ms) {
  if (!ms) return "Just now";
  const diffMin = Math.max(0, Math.round((Date.now() - Number(ms)) / 60000));
  if (diffMin < 1) return "Just now";
  if (diffMin < 60) return `${diffMin} mins ago`;
  const diffHr = Math.round(diffMin / 60);
  if (diffHr < 24) return `${diffHr} hours ago`;
  return new Date(Number(ms)).toLocaleString();
}

function render() {
  const q = searchInput.value.trim().toLowerCase();
  const filter = statusFilter.value;

  const filtered = state.cases.filter((c) => {
    const matchFilter =
      filter === "all" ||
      (filter === "critical72" && isCritical72(c)) ||
      c.status === filter;
    const matchQ =
      !q ||
      (c.name || "").toLowerCase().includes(q) ||
      (c.location || "").toLowerCase().includes(q) ||
      (c.firRef || "").toLowerCase().includes(q);
    return matchFilter && matchQ;
  });

  document.getElementById("kpiCritical").textContent = state.cases.filter(isCritical72).length;
  document.getElementById("kpiPending").textContent = state.cases.filter((c) => c.status === "pending").length;
  document.getElementById("kpiActive").textContent = state.cases.filter((c) => c.status === "active").length;
  document.getElementById("kpiMatches").textContent = state.matches.filter((m) => m.status === "pending_dispatch").length;

  const casesList = document.getElementById("casesList");
  casesList.innerHTML = filtered.length
    ? filtered.map(renderCaseCard).join("")
    : `<div class="panel">No cases found in live AWS database. Submit a report or migrate Appwrite records to populate.</div>`;

  const matchesList = document.getElementById("matchesList");
  matchesList.innerHTML = state.matches.length
    ? state.matches.map(renderMatchCard).join("")
    : `<div class="panel">No live CCTV or AI match alerts yet. Alerts from Amazon Rekognition / CCTV scanner appear here automatically.</div>`;
}

function renderCaseCard(c) {
  const criticalBadge = isCritical72(c)
    ? `<span class="badge urgent">72h &bull; ${hoursLeft72(c)}</span>`
    : "";
  const photoHtml = c.photoUrl
    ? `<img src="${escapeHtml(c.photoUrl)}" alt="${escapeHtml(c.name)}" style="width:100%;max-height:180px;object-fit:cover;border-radius:8px;margin-top:8px;" />`
    : "";
  return `
    <article class="case-card">
      <div class="case-header">
        <h3 class="case-title">${escapeHtml(c.name)} (${escapeHtml(String(c.age))}, ${escapeHtml(c.gender)})</h3>
        <span class="badge ${escapeHtml(c.status)}">${escapeHtml(c.status)}</span>
      </div>
      <div style="margin-top:6px;">${criticalBadge}</div>
      ${photoHtml}
      <div class="meta">
        <div><strong>Station/FIR:</strong> ${escapeHtml(c.firRef || "Citizen / Station Report")}</div>
        <div><strong>Last Seen:</strong> ${escapeHtml(c.location || "—")} (${escapeHtml(c.missingSince || "")})</div>
        <div><strong>Contact:</strong> ${escapeHtml(c.emergencyContact1 || "Masked")}</div>
        <div>${escapeHtml(c.description || "")}</div>
      </div>
      <div class="actions-row">
        ${c.status === "pending" ? `<button class="btn approve" onclick="updateStatus('${c.id}','active')">Verify &amp; Approve</button>` : ""}
        ${c.status === "active" ? `<button class="btn primary" onclick="updateStatus('${c.id}','found')">Mark Found</button>` : ""}
        ${c.status !== "fake" ? `<button class="btn danger" onclick="updateStatus('${c.id}','fake')">Flag Fake</button>` : ""}
      </div>
    </article>`;
}

function renderMatchCard(m) {
  return `
    <article class="case-card">
      <div class="case-header">
        <h3 class="case-title">${escapeHtml(m.personName)}</h3>
        <span class="badge ${m.status === "dispatched" ? "found" : "active"}">${escapeHtml(String(m.confidence))}% Match</span>
      </div>
      <div class="meta">
        <div><strong>Source:</strong> ${escapeHtml(m.source)}</div>
        <div><strong>Detected:</strong> ${escapeHtml(m.timestamp)}</div>
        <div><strong>Action Status:</strong> ${escapeHtml(m.status)}</div>
      </div>
      <div class="actions-row">
        ${m.status !== "dispatched" ? `<button class="btn primary" onclick="dispatchMatch('${m.id}')">Dispatch Patrol &amp; Alert Family</button>` : `<span class="badge found">Unit Dispatched</span>`}
      </div>
    </article>`;
}

window.updateStatus = async (id, newStatus) => {
  const c = state.cases.find((x) => x.id === id);
  if (!c || !state.liveConfig) return;
  try {
    const res = await fetch(`${state.liveConfig.awsEndpoint}/cases/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status: newStatus })
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    c.status = newStatus;
    render();
  } catch (err) {
    alert(`AWS update failed: ${err.message}`);
  }
};

window.dispatchMatch = async (matchId) => {
  const m = state.matches.find((x) => x.id === matchId);
  if (!m || !state.liveConfig) return;
  try {
    const res = await fetch(`${state.liveConfig.awsEndpoint}/alerts/${encodeURIComponent(matchId)}`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status: "dispatched" })
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    m.status = "dispatched";
    render();
  } catch (err) {
    alert(`Failed to dispatch alert: ${err.message}`);
  }
};

document.getElementById("uploadForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  if (!state.liveConfig) {
    alert("AWS backend is not connected yet.");
    return;
  }
  const fd = new FormData(e.target);
  const payloadData = {
    name: fd.get("name"),
    age: Number(fd.get("age")),
    gender: fd.get("gender"),
    missingSince: fd.get("missingSince"),
    firNumber: fd.get("firRef"),
    policeStation: fd.get("firRef"),
    lastSeenLocation: fd.get("firRef"),
    emergencyContact1: fd.get("emergencyContact1"),
    description: `${fd.get("firRef")} — ${fd.get("description")}`,
    status: "active",
    caseSource: "police_portal",
    reporterName: fd.get("firRef") || "Police Portal"
  };

  try {
    const res = await fetch(`${state.liveConfig.awsEndpoint}/cases`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payloadData)
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    e.target.reset();
    document.querySelector('[data-view="cases"]').click();
    await loadLiveAwsData(state.liveConfig.awsEndpoint);
  } catch (err) {
    alert(`Publish failed: ${err.message}`);
  }
});

async function loadLiveAwsData(awsEndpoint) {
  const modeBadge = document.getElementById("modeBadge");
  try {
    const [casesRes, alertsRes] = await Promise.all([
      fetch(`${awsEndpoint}/cases?status=all&limit=100`),
      fetch(`${awsEndpoint}/alerts?limit=50`).catch(() => null)
    ]);
    if (!casesRes.ok) throw new Error(`Cases HTTP ${casesRes.status}`);
    const casesPayload = await casesRes.json();

    state.liveConfig = { provider: "aws", awsEndpoint };
    state.cases = (casesPayload.cases || []).map((doc) => ({
      id: doc.reportId || doc.id,
      name: doc.name || "Unknown",
      age: doc.age || 0,
      gender: doc.gender || "N/A",
      status: doc.status || "pending",
      missingSince: doc.missingSince || doc.lastSeen || "",
      location: doc.lastSeenLocation || doc.location || (doc.locationLat ? `${doc.locationLat}, ${doc.locationLng}` : ""),
      firRef: doc.firNumber || doc.policeStation || doc.reporterName || "Citizen / Station Report",
      emergencyContact1: doc.emergencyContact1 || doc.contact || "Masked",
      description: doc.description || "",
      photoUrl: doc.photoUrl || ((doc.photoUrls && doc.photoUrls[0]) || ""),
      createdAtMs: Number(doc.createdAt) || Date.now()
    }));

    if (alertsRes && alertsRes.ok) {
      const alertsPayload = await alertsRes.json();
      state.matches = (alertsPayload.alerts || []).map((a) => {
        const topMatch = (a.matches && a.matches[0]) || {};
        const matchedCase = state.cases.find((c) => c.id === topMatch.reportId);
        return {
          id: a.alertId,
          caseId: topMatch.reportId || "",
          personName: a.personName || topMatch.name || (matchedCase ? matchedCase.name : topMatch.reportId) || "Unknown Candidate",
          source: a.source || "CCTV / Rekognition AI",
          confidence: a.similarity || topMatch.similarity || 0,
          timestamp: formatTimeAgo(a.createdAt),
          status: a.status || "pending_dispatch"
        };
      });
    } else {
      state.matches = [];
    }

    modeBadge.textContent = `Mode: Live AWS Sync (${awsEndpoint.replace("https://", "").split(".")[0]})`;
    render();
  } catch (err) {
    modeBadge.textContent = "Mode: AWS Offline / Retry Needed";
    console.warn("AWS sync failed:", err);
    render();
  }
}

async function initBackendFromConfigFile() {
  const raw = window.HOPECONNECT_CONFIG;
  const modeBadge = document.getElementById("modeBadge");
  if (!raw || !raw.awsEndpoint || raw.awsEndpoint.includes("your-api-id")) {
    modeBadge.textContent = "Mode: Configure police-portal/config.js";
    render();
    return;
  }

  const awsEndpoint = raw.awsEndpoint.trim().replace(/\/$/, "");
  await loadLiveAwsData(awsEndpoint);
  setInterval(() => loadLiveAwsData(awsEndpoint), 15000);
}

const btnRefresh = document.getElementById("btnRefreshLive");
if (btnRefresh) {
  btnRefresh.addEventListener("click", () => {
    if (state.liveConfig && state.liveConfig.awsEndpoint) {
      loadLiveAwsData(state.liveConfig.awsEndpoint);
    } else {
      initBackendFromConfigFile();
    }
  });
}

document.getElementById("btnExportCsv").addEventListener("click", () => {
  const header = "ID,Name,Age,Gender,Status,Critical72h,FIR/Station,Location,MissingSince\n";
  const rows = state.cases.map((c) => [
    c.id,
    c.name,
    c.age,
    c.gender,
    c.status,
    isCritical72(c) ? "YES" : "NO",
    c.firRef || "",
    c.location || "",
    c.missingSince || ""
  ].map((v) => `"${String(v).replace(/"/g, '""')}"`).join(","));
  const blob = new Blob([header + rows.join("\n")], { type: "text/csv;charset=utf-8;" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = `hopeconnect_police_triage_${new Date().toISOString().slice(0, 10)}.csv`;
  a.click();
  URL.revokeObjectURL(url);
});

function escapeHtml(str) {
  return String(str).replace(/[&<>"']/g, (m) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
  }[m]));
}

// ── Live CCTV Webcam / .MP4 Demo Scanner ──────────────────────────────────
let cctvStream = null;
let cctvTimer = null;
const cctvVideo = document.getElementById("cctvVideo");
const cctvCanvas = document.getElementById("cctvCanvas");
const cctvStatus = document.getElementById("cctvScanStatus");

function stopCctvFeed() {
  if (cctvTimer) { clearInterval(cctvTimer); cctvTimer = null; }
  if (cctvStream) {
    cctvStream.getTracks().forEach((t) => t.stop());
    cctvStream = null;
  }
  if (cctvVideo) {
    cctvVideo.pause();
    cctvVideo.srcObject = null;
    if (cctvVideo.src && cctvVideo.src.startsWith("blob:")) {
      URL.revokeObjectURL(cctvVideo.src);
    }
    cctvVideo.removeAttribute("src");
    cctvVideo.load();
  }
  if (cctvStatus) cctvStatus.textContent = "Feed stopped.";
}

async function scanCurrentCctvFrame() {
  if (!state.liveConfig || !cctvVideo || cctvVideo.readyState < 2) return;
  const w = cctvVideo.videoWidth || 640;
  const h = cctvVideo.videoHeight || 480;
  if (!w || !h) return;

  cctvCanvas.width = Math.min(w, 800);
  cctvCanvas.height = Math.round(h * (cctvCanvas.width / w));
  const ctx = cctvCanvas.getContext("2d");
  ctx.drawImage(cctvVideo, 0, 0, cctvCanvas.width, cctvCanvas.height);

  const dataUrl = cctvCanvas.toDataURL("image/jpeg", 0.82);
  const b64 = dataUrl.split(",")[1];
  const srcLabel = (document.getElementById("cctvSourceLabel")?.value || "Authorised Demo CCTV").trim();

  try {
    cctvStatus.textContent = "Scanning frame with Amazon Rekognition...";
    const res = await fetch(`${state.liveConfig.awsEndpoint}/ai/match`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ imageBase64: b64, threshold: 75, source: srcLabel })
    });
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
    if (data.count > 0) {
      const top = data.matches[0];
      cctvStatus.style.color = "#dc2626";
      cctvStatus.textContent = `MATCH DETECTED: ${top.name || top.reportId} (${top.similarity}% confidence) — Alert logged & SNS triggered!`;
      await loadLiveAwsData(state.liveConfig.awsEndpoint);
    } else {
      cctvStatus.style.color = "#15803d";
      cctvStatus.textContent = `Scanned at ${new Date().toLocaleTimeString()} — No match (frame discarded for privacy).`;
    }
  } catch (err) {
    cctvStatus.style.color = "#b45309";
    cctvStatus.textContent = `Scan note: ${err.message}`;
  }
}

document.getElementById("btnStartWebcam")?.addEventListener("click", async () => {
  stopCctvFeed();
  try {
    cctvStream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
    cctvVideo.srcObject = cctvStream;
    await cctvVideo.play();
    cctvStatus.textContent = "Live camera active — auto-scanning every 3 seconds...";
    cctvTimer = setInterval(scanCurrentCctvFrame, 3000);
  } catch (err) {
    cctvStatus.textContent = `Camera access error: ${err.message}`;
  }
});

document.getElementById("mp4FileInput")?.addEventListener("change", async (e) => {
  const file = e.target.files?.[0];
  if (!file) return;
  stopCctvFeed();
  cctvVideo.src = URL.createObjectURL(file);
  cctvVideo.loop = true;
  await cctvVideo.play();
  cctvStatus.textContent = `Playing ${file.name} — auto-scanning every 3 seconds...`;
  cctvTimer = setInterval(scanCurrentCctvFrame, 3000);
});

document.getElementById("btnScanOnce")?.addEventListener("click", scanCurrentCctvFrame);
document.getElementById("btnStopCctv")?.addEventListener("click", stopCctvFeed);

initBackendFromConfigFile();
