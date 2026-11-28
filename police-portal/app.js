const now = Date.now();
const HOUR = 3600 * 1000;

let state = {
  liveConfig: null,
  cases: [
    {
      id: "demo-101",
      name: "Aarav Deshmukh",
      age: 9,
      gender: "Male",
      status: "active",
      missingSince: "Today, 10:30 AM",
      location: "Pune Railway Station, Gate 2",
      firRef: "FIR #412/2026 • Pune GRP",
      emergencyContact1: "112 / +91-20-2612-xxxx",
      description: "Blue school uniform, carrying a red backpack. Last seen near Platform 3 footbridge.",
      createdAtMs: now - 6 * HOUR
    },
    {
      id: "demo-102",
      name: "Meera Patil",
      age: 68,
      gender: "Female",
      status: "pending",
      missingSince: "Yesterday, 5:15 PM",
      location: "Nashik Panchavati Area",
      firRef: "Pending Station Verification",
      emergencyContact1: "Family Relay (Masked)",
      description: "Wearing a green cotton saree; may appear disoriented. Family filed via HopeConnect Android.",
      createdAtMs: now - 28 * HOUR
    },
    {
      id: "demo-103",
      name: "Rohan Jadhav",
      age: 22,
      gender: "Male",
      status: "found",
      missingSince: "3 days ago",
      location: "Thane Bus Depot",
      firRef: "FIR #389/2026 • Thane City",
      emergencyContact1: "Thane Control Room",
      description: "Located safely with help of volunteer sighting report and verified by Thane Police.",
      createdAtMs: now - 82 * HOUR
    }
  ],
  matches: [
    {
      id: "match-901",
      caseId: "demo-101",
      personName: "Aarav Deshmukh",
      source: "Authorised Public CCTV • Pune Station Cam #04",
      confidence: 88,
      timestamp: "12 mins ago",
      status: "pending_dispatch"
    },
    {
      id: "match-902",
      caseId: "demo-102",
      personName: "Meera Patil",
      source: "Volunteer On-Device AI Match • MobileFaceNet",
      confidence: 79,
      timestamp: "41 mins ago",
      status: "pending_dispatch"
    }
  ]
};

const navButtons = document.querySelectorAll(".nav-btn");
const views = document.querySelectorAll(".view");
const viewTitle = document.getElementById("viewTitle");
const searchInput = document.getElementById("searchInput");
const statusFilter = document.getElementById("statusFilter");

const titles = {
  cases: "Active & Pending Cases",
  matches: "AI & CCTV Match Alerts",
  upload: "Upload Official Police Report",
  config: "Backend Connection"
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
    : `<div class="panel">No matching cases found.</div>`;

  const matchesList = document.getElementById("matchesList");
  matchesList.innerHTML = state.matches.map(renderMatchCard).join("");
}

function renderCaseCard(c) {
  const criticalBadge = isCritical72(c)
    ? `<span class="badge urgent">72h • ${hoursLeft72(c)}</span>`
    : "";
  return `
    <article class="case-card">
      <div class="case-header">
        <h3 class="case-title">${escapeHtml(c.name)} (${escapeHtml(String(c.age))}, ${escapeHtml(c.gender)})</h3>
        <span class="badge ${escapeHtml(c.status)}">${escapeHtml(c.status)}</span>
      </div>
      <div style="margin-top:6px;">${criticalBadge}</div>
      <div class="meta">
        <div><strong>Station/FIR:</strong> ${escapeHtml(c.firRef || "Unassigned")}</div>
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
        <span class="badge ${m.status === "dispatched" ? "found" : "active"}">${m.confidence}% Match</span>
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
  if (!c) return;
  if (state.liveConfig) {
    try {
      const cfg = state.liveConfig;
      const res = cfg.provider === "aws"
        ? await fetch(`${cfg.awsEndpoint}/cases/${id}/status`, {
            method: "PATCH",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ status: newStatus })
          })
        : await fetch(`${cfg.endpoint}/databases/${cfg.dbId}/collections/${cfg.collectionId}/documents/${id}`, {
            method: "PATCH",
            headers: { "Content-Type": "application/json", "X-Appwrite-Project": cfg.projectId },
            body: JSON.stringify({ data: { status: newStatus } })
          });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
    } catch (err) {
      alert(`Backend update failed: ${err.message}`);
      return;
    }
  }
  c.status = newStatus;
  render();
};

window.dispatchMatch = (matchId) => {
  const m = state.matches.find((x) => x.id === matchId);
  if (m) {
    m.status = "dispatched";
    render();
  }
};

document.getElementById("uploadForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  const newCase = {
    id: `pol-${Date.now()}`,
    name: fd.get("name"),
    age: Number(fd.get("age")),
    gender: fd.get("gender"),
    missingSince: fd.get("missingSince"),
    firRef: fd.get("firRef"),
    emergencyContact1: fd.get("emergencyContact1"),
    description: fd.get("description"),
    location: fd.get("firRef"),
    status: "active",
    createdAtMs: Date.now()
  };

  if (state.liveConfig) {
    try {
      const cfg = state.liveConfig;
      const payloadData = {
        name: newCase.name,
        age: newCase.age,
        gender: newCase.gender,
        missingSince: newCase.missingSince,
        emergencyContact1: newCase.emergencyContact1,
        description: `${newCase.firRef} — ${newCase.description}`,
        status: "active",
        reporterName: "Police Portal"
      };
      const res = cfg.provider === "aws"
        ? await fetch(`${cfg.awsEndpoint}/cases`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payloadData)
          })
        : await fetch(`${cfg.endpoint}/databases/${cfg.dbId}/collections/${cfg.collectionId}/documents`, {
            method: "POST",
            headers: { "Content-Type": "application/json", "X-Appwrite-Project": cfg.projectId },
            body: JSON.stringify({ documentId: "unique()", data: payloadData })
          });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
    } catch (err) {
      alert(`Publish failed: ${err.message}`);
      return;
    }
  }

  state.cases.unshift(newCase);
  e.target.reset();
  document.querySelector('[data-view="cases"]').click();
  render();
});

document.getElementById("configForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fd = new FormData(e.target);
  const provider = fd.get("provider") || "appwrite";
  const cfg = {
    provider,
    awsEndpoint: (fd.get("awsEndpoint") || "").trim().replace(/\/$/, ""),
    endpoint: fd.get("endpoint").trim().replace(/\/$/, ""),
    projectId: fd.get("projectId").trim(),
    dbId: fd.get("dbId").trim(),
    collectionId: fd.get("collectionId").trim() || "reports"
  };

  if (provider === "aws") {
    if (!cfg.awsEndpoint) {
      alert("AWS API Gateway URL is required.");
      return;
    }
    try {
      const res = await fetch(`${cfg.awsEndpoint}/cases?status=all&limit=100`);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const payload = await res.json();
      state.liveConfig = cfg;
      state.cases = (payload.cases || []).map((doc) => ({
        id: doc.reportId || doc.id,
        name: doc.name || "Unknown",
        age: doc.age || 0,
        gender: doc.gender || "N/A",
        status: doc.status || "pending",
        missingSince: doc.missingSince || "",
        location: doc.locationLat ? `${doc.locationLat}, ${doc.locationLng}` : "",
        firRef: doc.reporterName || "Citizen / Station Report",
        emergencyContact1: doc.emergencyContact1 || doc.contact || "Masked",
        description: doc.description || "",
        createdAtMs: doc.createdAt || Date.now()
      }));
      document.getElementById("modeBadge").textContent = "Mode: Live AWS Sync";
      document.querySelector('[data-view="cases"]').click();
      render();
    } catch (err) {
      alert(`Could not connect to AWS API: ${err.message}`);
    }
    return;
  }

  if (!cfg.projectId || !cfg.dbId) {
    alert("Project ID and Database ID are required for Appwrite live sync.");
    return;
  }
  try {
    const res = await fetch(`${cfg.endpoint}/databases/${cfg.dbId}/collections/${cfg.collectionId}/documents`, {
      headers: { "X-Appwrite-Project": cfg.projectId }
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const payload = await res.json();
    state.liveConfig = cfg;
    state.cases = (payload.documents || []).map((doc) => ({
      id: doc.$id,
      name: doc.name || "Unknown",
      age: doc.age || 0,
      gender: doc.gender || "N/A",
      status: doc.status || "pending",
      missingSince: doc.missingSince || "",
      location: doc.location || "",
      firRef: doc.reporterName || "Citizen / Station Report",
      emergencyContact1: doc.emergencyContact1 || doc.contact || "Masked",
      description: doc.description || "",
      createdAtMs: doc.$createdAt ? Date.parse(doc.$createdAt) : Date.now()
    }));
    document.getElementById("modeBadge").textContent = "Mode: Live Appwrite Sync";
    document.querySelector('[data-view="cases"]').click();
    render();
  } catch (err) {
    alert(`Could not connect: ${err.message}`);
  }
});

document.getElementById("btnDemoMode").addEventListener("click", () => {
  state.liveConfig = null;
  document.getElementById("modeBadge").textContent = "Mode: Demo Preview";
  render();
});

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

render();
