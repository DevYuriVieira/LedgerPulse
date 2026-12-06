const TENANT = "acme-fintech";
const usd = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" });

const STATUS_BADGE = {
  COMPLETED: ["ok", "Completed"],
  PROCESSING: ["neutral", "Processing"],
  AWAITING_UPLOAD: ["neutral", "Awaiting upload"],
  DEDUPLICATED: ["info", "Deduplicated"],
  FAILED: ["danger", "Failed"]
};

const TYPE_BADGE = {
  AMOUNT_MISMATCH: ["warn", "Amount mismatch"],
  MISSING_IN_LEDGER: ["danger", "Missing in ledger"],
  MISSING_IN_STATEMENT: ["danger", "Missing in statement"],
  DUPLICATE_IN_STATEMENT: ["info", "Duplicate in statement"]
};

let selectedBatchId = null;

const $ = (id) => document.getElementById(id);

function escapeHtml(value) {
  if (value === null || value === undefined) return "";
  return String(value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function money(cents) {
  if (cents === null || cents === undefined) return "-";
  return usd.format(cents / 100);
}

function signedMoney(cents) {
  if (cents === null || cents === undefined) return `<span class="dim">-</span>`;
  if (cents === 0) return `<span class="dim">${money(0)}</span>`;
  const cls = cents > 0 ? "positive" : "negative";
  const sign = cents > 0 ? "+" : "";
  return `<span class="${cls}">${sign}${money(cents)}</span>`;
}

function badge(map, key) {
  const [tone, label] = map[key] || ["neutral", key];
  return `<span class="badge badge-${tone}">${escapeHtml(label)}</span>`;
}

function setStatus(message, isError = false) {
  const el = $("status-line");
  el.textContent = message;
  el.classList.toggle("error", isError);
}

async function fetchJson(url, options = {}) {
  const res = await fetch(url, options);
  if (!res.ok) {
    const text = await res.text();
    throw new Error(text || `HTTP ${res.status}`);
  }
  return res.json();
}

async function run(action) {
  try {
    await action();
  } catch (err) {
    setStatus(err.message, true);
  }
}

function matchRate(batch) {
  if (!batch.totalRows) return null;
  return Math.round((batch.matchedCount / batch.totalRows) * 100);
}

function rateCell(batch) {
  const rate = matchRate(batch);
  if (rate === null) return `<span class="dim">-</span>`;
  const tone = rate >= 80 ? "" : rate >= 50 ? "mid" : "low";
  return `<div class="rate"><div class="rate-bar"><div class="rate-fill ${tone}" style="width:${rate}%"></div></div><span>${rate}%</span></div>`;
}

async function openReport(batchId, kind) {
  await run(async () => {
    const links = await fetchJson(`/api/v1/batches/${encodeURIComponent(batchId)}/reports`);
    window.open(kind === "pdf" ? links.pdfUrl : links.csvUrl, "_blank", "noopener");
  });
}

async function selectBatch(batch) {
  selectedBatchId = batch.id;
  $("inspector-title").textContent = `Discrepancies in ${batch.fileName}`;
  $("inspector-sub").textContent = batch.fileSha256
    ? `SHA-256 ${batch.fileSha256.slice(0, 24)}...`
    : (batch.status === "DEDUPLICATED" && batch.errorMessage ? batch.errorMessage : `Batch ${batch.id.slice(0, 8)}`);

  const tbody = $("discrepancies-tbody");
  const summary = $("type-summary");
  try {
    const items = await fetchJson(`/api/v1/batches/${encodeURIComponent(batch.id)}/discrepancies`);
    if (!items.length) {
      summary.innerHTML = "";
      const note = batch.errorMessage || "No discrepancies. Ledger and statement are fully reconciled.";
      tbody.innerHTML = `<tr><td colspan="7" class="empty-cell">${escapeHtml(note)}</td></tr>`;
      return;
    }
    const counts = items.reduce((acc, d) => ({ ...acc, [d.discrepancyType]: (acc[d.discrepancyType] || 0) + 1 }), {});
    summary.innerHTML = Object.entries(counts)
      .map(([type, count]) => {
        const [tone, label] = TYPE_BADGE[type] || ["neutral", type];
        return `<span class="badge badge-${tone}">${count} ${escapeHtml(label.toLowerCase())}</span>`;
      })
      .join("");
    tbody.innerHTML = items.map(d => `
      <tr>
        <td class="mono">${escapeHtml(d.externalReference)}</td>
        <td>${badge(TYPE_BADGE, d.discrepancyType)}</td>
        <td class="num mono">${d.ledgerAmountCents != null ? money(d.ledgerAmountCents) : `<span class="dim">-</span>`}</td>
        <td class="num mono">${d.statementAmountCents != null ? money(d.statementAmountCents) : `<span class="dim">-</span>`}</td>
        <td class="num mono">${signedMoney(d.deltaCents)}</td>
        <td class="mono">${escapeHtml(d.entryDate || "-")}</td>
        <td class="details-cell">${escapeHtml(d.details)}</td>
      </tr>
    `).join("");
  } catch (err) {
    tbody.innerHTML = `<tr><td colspan="7" class="empty-cell">${escapeHtml(err.message)}</td></tr>`;
  }
}

function renderKpis(batches) {
  const completed = batches.filter(b => b.status === "COMPLETED");
  const deduped = batches.filter(b => b.status === "DEDUPLICATED").length;
  const failed = batches.filter(b => b.status === "FAILED").length;
  const matchedCents = completed.reduce((acc, b) => acc + (b.matchedAmountCents || 0), 0);
  const discrepancies = completed.reduce((acc, b) => acc + (b.discrepancyCount || 0), 0);
  const deltaCents = completed.reduce((acc, b) => acc + (b.deltaAmountCents || 0), 0);
  const rows = completed.reduce((acc, b) => acc + (b.totalRows || 0), 0);
  const matchedRows = completed.reduce((acc, b) => acc + (b.matchedCount || 0), 0);

  $("kpi-batches").textContent = batches.length;
  $("kpi-batches-sub").textContent = batches.length ? `${completed.length} completed` : "No activity yet";
  $("kpi-matched").textContent = money(matchedCents);
  $("kpi-match-rate").textContent = rows ? `Match rate ${Math.round((matchedRows / rows) * 100)}% across ${rows} rows` : "Match rate -";
  $("kpi-discrepancies").textContent = discrepancies;
  $("kpi-delta").textContent = `Net delta ${money(deltaCents)}`;
  $("kpi-exceptions").textContent = deduped + failed;
  $("kpi-exceptions-sub").textContent = `${deduped} deduplicated, ${failed} failed`;
}

function renderQueue(stats, dlq) {
  $("queue-depth").textContent = stats.approximateMessages;
  const dlqDepth = $("dlq-depth");
  dlqDepth.textContent = stats.approximateDlqMessages;
  dlqDepth.classList.toggle("alert", stats.approximateDlqMessages > 0);
  $("btn-redrive").disabled = !dlq.length;

  const list = $("dlq-list");
  if (!dlq.length) {
    list.innerHTML = `<div class="empty"><strong>Queue is healthy</strong><span>No messages awaiting redrive.</span></div>`;
    return;
  }
  list.innerHTML = dlq.map(m => `
    <div class="dlq-item">
      <div class="dlq-item-head">
        <code>${escapeHtml(m.messageId.slice(0, 18))}</code>
        <span>${escapeHtml(m.receiveCount)} attempts</span>
      </div>
      <p>${escapeHtml(m.attributes?.lastError || "Message exceeded maxReceiveCount")}</p>
    </div>
  `).join("");
}

function renderBatches(batches) {
  const tbody = $("batches-tbody");
  if (!batches.length) {
    tbody.innerHTML = `<tr><td colspan="8" class="empty-cell">No batches yet. Start with "New Demo Batch".</td></tr>`;
    return;
  }
  tbody.innerHTML = batches.map(b => `
    <tr class="${b.id === selectedBatchId ? "selected" : ""}" data-id="${escapeHtml(b.id)}">
      <td class="file-cell"><strong>${escapeHtml(b.fileName)}</strong><span>${escapeHtml(b.id.slice(0, 8))}</span></td>
      <td>${badge(STATUS_BADGE, b.status)}</td>
      <td class="num mono">${b.totalRows}</td>
      <td>${rateCell(b)}</td>
      <td class="num mono">${b.discrepancyCount || `<span class="dim">0</span>`}</td>
      <td class="num mono">${signedMoney(b.deltaAmountCents)}</td>
      <td class="num mono">${b.processingMs != null ? `${b.processingMs} ms` : `<span class="dim">-</span>`}</td>
      <td class="num">
        ${b.reportPdfS3Key ? `
          <span class="report-links">
            <a class="report-link" href="#" data-report-id="${escapeHtml(b.id)}" data-report-kind="pdf">PDF</a>
            <a class="report-link" href="#" data-report-id="${escapeHtml(b.id)}" data-report-kind="csv">CSV</a>
          </span>` : `<span class="dim">-</span>`}
      </td>
    </tr>
  `).join("");

  tbody.querySelectorAll("a[data-report-id]").forEach(link => {
    link.addEventListener("click", (ev) => {
      ev.preventDefault();
      ev.stopPropagation();
      openReport(link.dataset.reportId, link.dataset.reportKind);
    });
  });

  batches.forEach(b => {
    const row = tbody.querySelector(`tr[data-id="${CSS.escape(b.id)}"]`);
    row?.addEventListener("click", () => {
      tbody.querySelectorAll("tr").forEach(r => r.classList.remove("selected"));
      row.classList.add("selected");
      selectBatch(b);
    });
  });

  const current = batches.find(b => b.id === selectedBatchId) || batches[0];
  if (current) selectBatch(current);
}

async function refreshAll() {
  const live = $("live-indicator");
  try {
    const [batches, stats, dlq] = await Promise.all([
      fetchJson("/api/v1/batches"),
      fetchJson("/api/v1/queue/stats"),
      fetchJson("/api/v1/dlq")
    ]);
    renderKpis(batches);
    renderQueue(stats, dlq);
    renderBatches(batches);
    $("last-sync").textContent = new Date().toLocaleTimeString("en-US", { hour12: false });
    live.classList.remove("stale");
  } catch (err) {
    live.classList.add("stale");
    setStatus(`Sync failed: ${err.message}`, true);
  }
}

function postDemo(duplicatePrevious) {
  return fetchJson("/api/v1/batches/demo", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ tenantId: TENANT, duplicatePrevious })
  });
}

$("btn-demo").addEventListener("click", () => run(async () => {
  setStatus("Seeding ledger and uploading statement to S3...");
  await postDemo(false);
  setStatus("Statement uploaded. Reconciliation queued on SQS.");
  setTimeout(refreshAll, 700);
}));

$("btn-dedup").addEventListener("click", () => run(async () => {
  setStatus("Replaying an identical file to verify SHA-256 idempotency...");
  await postDemo(true);
  setStatus("Duplicate uploaded. It will be marked as deduplicated without reprocessing.");
  setTimeout(refreshAll, 700);
}));

$("btn-poison").addEventListener("click", () => run(async () => {
  setStatus("Uploading malformed CSV. The worker retries 3 times before routing to DLQ...");
  await fetchJson(`/api/v1/batches/demo/poison-pill?tenantId=${TENANT}`, { method: "POST" });
  setTimeout(refreshAll, 2000);
}));

$("btn-redrive").addEventListener("click", () => run(async () => {
  const res = await fetchJson("/api/v1/dlq/redrive?maxMessages=10", { method: "POST" });
  setStatus(`${res.redrivenCount} message(s) moved back to the main queue.`);
  setTimeout(refreshAll, 700);
}));

$("btn-refresh").addEventListener("click", refreshAll);

$("csv-file").addEventListener("change", (e) => {
  const file = e.target.files[0];
  $("file-name").textContent = file ? file.name : "Select a bank statement CSV";
});

$("upload-form").addEventListener("submit", (e) => {
  e.preventDefault();
  const input = $("csv-file");
  const file = input.files[0];
  if (!file) return;
  run(async () => {
    setStatus(`Requesting presigned URL for ${file.name}...`);
    const presign = await fetchJson("/api/v1/batches/presign", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ tenantId: TENANT, periodStart: "2026-12-01", periodEnd: "2026-12-04", fileName: file.name })
    });
    const putRes = await fetch(presign.uploadUrl, {
      method: "PUT",
      headers: { "Content-Type": "text/csv" },
      body: await file.arrayBuffer()
    });
    if (!putRes.ok) throw new Error(`S3 upload failed (${putRes.status})`);
    setStatus(`${file.name} uploaded directly to S3. Reconciliation queued.`);
    input.value = "";
    $("file-name").textContent = "Select a bank statement CSV";
    setTimeout(refreshAll, 700);
  });
});

refreshAll();
setInterval(refreshAll, 3000);
