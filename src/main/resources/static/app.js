let selectedBatchId = null;

function escapeHtml(value) {
  if (value === null || value === undefined) return "";
  return String(value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function formatMoney(cents) {
  if (cents === null || cents === undefined) return "-";
  return (cents / 100).toLocaleString("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function setStatus(message) {
  document.getElementById("status-line").textContent = message;
}

async function fetchJson(url, options = {}) {
  const res = await fetch(url, options);
  if (!res.ok) {
    const text = await res.text();
    throw new Error(text || `HTTP ${res.status}`);
  }
  return res.json();
}

async function openReport(batchId, kind, event) {
  event.stopPropagation();
  try {
    const links = await fetchJson(`/api/v1/batches/${encodeURIComponent(batchId)}/reports`);
    const url = kind === "pdf" ? links.pdfUrl : links.csvUrl;
    window.open(url, "_blank", "noopener");
  } catch (err) {
    setStatus(`Report error: ${err.message}`);
  }
}

async function selectBatch(batch) {
  selectedBatchId = batch.id;
  document.getElementById("discrepancies-title").textContent = `Discrepancy Inspector (${batch.fileName})`;
  document.getElementById("selected-sha").textContent = batch.fileSha256
    ? `sha256: ${batch.fileSha256.slice(0, 16)}...`
    : `status: ${batch.status}`;

  const tbody = document.getElementById("discrepancies-tbody");
  try {
    const items = await fetchJson(`/api/v1/batches/${encodeURIComponent(batch.id)}/discrepancies`);
    if (!items.length) {
      tbody.innerHTML = `<tr><td colspan="7" class="empty-note">${escapeHtml(batch.errorMessage || "No discrepancies recorded for this batch.")}</td></tr>`;
      return;
    }
    tbody.innerHTML = items.map(d => `
      <tr>
        <td class="mono">${escapeHtml(d.externalReference)}</td>
        <td><span class="badge badge-${escapeHtml(d.discrepancyType)}">${escapeHtml(d.discrepancyType)}</span></td>
        <td class="mono">${formatMoney(d.ledgerAmountCents)}</td>
        <td class="mono">${formatMoney(d.statementAmountCents)}</td>
        <td class="mono">${formatMoney(d.deltaCents)}</td>
        <td class="mono">${escapeHtml(d.entryDate || "-")}</td>
        <td>${escapeHtml(d.details)}</td>
      </tr>
    `).join("");
  } catch (err) {
    tbody.innerHTML = `<tr><td colspan="7" class="empty-note">Failed to load discrepancies: ${escapeHtml(err.message)}</td></tr>`;
  }
}

async function refreshAll() {
  try {
    const [batches, stats, dlq] = await Promise.all([
      fetchJson("/api/v1/batches"),
      fetchJson("/api/v1/queue/stats"),
      fetchJson("/api/v1/dlq")
    ]);

    const queuePill = document.getElementById("queue-pill");
    const dlqPill = document.getElementById("dlq-pill");
    queuePill.textContent = `SQS: ${stats.approximateMessages}`;
    dlqPill.textContent = `DLQ: ${stats.approximateDlqMessages}`;
    dlqPill.className = stats.approximateDlqMessages > 0 ? "pill pill-danger" : "pill";

    const completed = batches.filter(b => b.status === "COMPLETED");
    const deduped = batches.filter(b => b.status === "DEDUPLICATED").length;
    const failed = batches.filter(b => b.status === "FAILED").length;
    const totalMatched = completed.reduce((acc, b) => acc + (b.matchedAmountCents || 0), 0);
    const totalDisc = completed.reduce((acc, b) => acc + (b.discrepancyCount || 0), 0);

    document.getElementById("kpi-batches").textContent = batches.length;
    document.getElementById("kpi-matched").textContent = formatMoney(totalMatched);
    document.getElementById("kpi-discrepancies").textContent = totalDisc;
    document.getElementById("kpi-dedup-fail").textContent = `${deduped} / ${failed}`;

    const dlqList = document.getElementById("dlq-list");
    if (!dlq.length) {
      dlqList.innerHTML = `<p class="empty-note">DLQ is empty.</p>`;
    } else {
      dlqList.innerHTML = dlq.map(m => `
        <div class="dlq-item">
          <div><strong>ID:</strong> ${escapeHtml(m.messageId)} (attempts: ${escapeHtml(m.receiveCount)})</div>
          <div>${escapeHtml(m.attributes?.lastError || "Poison pill message routed to DLQ")}</div>
        </div>
      `).join("");
    }

    const tbody = document.getElementById("batches-tbody");
    if (!batches.length) {
      tbody.innerHTML = `<tr><td colspan="9" class="empty-note">No batches yet. Click "Run Demo Batch" to start.</td></tr>`;
    } else {
      tbody.innerHTML = batches.map(b => `
        <tr class="${b.id === selectedBatchId ? "selected" : ""}" data-id="${escapeHtml(b.id)}">
          <td class="mono">${escapeHtml(b.id.slice(0, 8))}</td>
          <td class="mono">${escapeHtml(b.fileName)}</td>
          <td><span class="badge badge-${escapeHtml(b.status)}">${escapeHtml(b.status)}</span></td>
          <td class="mono">${b.totalRows}</td>
          <td class="mono">${b.matchedCount}</td>
          <td class="mono">${b.discrepancyCount}</td>
          <td class="mono">${formatMoney(b.deltaAmountCents)}</td>
          <td class="mono">${b.processingMs != null ? b.processingMs + " ms" : "-"}</td>
          <td>
            ${b.reportPdfS3Key ? `
              <span class="report-links">
                <a class="report-link" href="#" data-report-id="${escapeHtml(b.id)}" data-report-kind="pdf">PDF</a>
                <a class="report-link" href="#" data-report-id="${escapeHtml(b.id)}" data-report-kind="csv">CSV</a>
              </span>
            ` : "-"}
          </td>
        </tr>
      `).join("");

      tbody.querySelectorAll("a[data-report-id]").forEach(link => {
        link.addEventListener("click", (ev) => {
          ev.preventDefault();
          openReport(link.dataset.reportId, link.dataset.reportKind, ev);
        });
      });

      batches.forEach(b => {
        const row = tbody.querySelector(`tr[data-id="${CSS.escape(b.id)}"]`);
        if (row) {
          row.addEventListener("click", () => {
            selectBatch(b);
            tbody.querySelectorAll("tr").forEach(r => r.classList.remove("selected"));
            row.classList.add("selected");
          });
        }
      });

      const current = batches.find(b => b.id === selectedBatchId) || batches[0];
      if (current && (!selectedBatchId || current.id === selectedBatchId)) {
        selectBatch(current);
      }
    }
  } catch (err) {
    setStatus(`Sync error: ${err.message}`);
  }
}

document.getElementById("btn-demo").addEventListener("click", async () => {
  setStatus("Seeding ledger entries and uploading statement to S3...");
  await fetchJson("/api/v1/batches/demo", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ tenantId: "acme-fintech", duplicatePrevious: false })
  });
  setStatus("Demo batch uploaded to S3. Waiting for S3 -> SQS worker...");
  setTimeout(refreshAll, 700);
});

document.getElementById("btn-dedup").addEventListener("click", async () => {
  setStatus("Uploading identical statement checksum to test SHA-256 idempotency...");
  await fetchJson("/api/v1/batches/demo", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ tenantId: "acme-fintech", duplicatePrevious: true })
  });
  setStatus("Duplicate batch uploaded. Second run will be marked DEDUPLICATED.");
  setTimeout(refreshAll, 700);
});

document.getElementById("btn-poison").addEventListener("click", async () => {
  setStatus("Uploading corrupted CSV statement to trigger SQS retry -> DLQ...");
  await fetchJson("/api/v1/batches/demo/poison-pill?tenantId=acme-fintech", { method: "POST" });
  setStatus("Poison pill uploaded. After 3 worker attempts it will move to DLQ.");
  setTimeout(refreshAll, 2000);
});

document.getElementById("btn-redrive").addEventListener("click", async () => {
  const res = await fetchJson("/api/v1/dlq/redrive?maxMessages=10", { method: "POST" });
  setStatus(`Redriven ${res.redrivenCount} message(s) from DLQ back to main SQS queue.`);
  setTimeout(refreshAll, 700);
});

document.getElementById("btn-refresh").addEventListener("click", refreshAll);

document.getElementById("upload-form").addEventListener("submit", async (e) => {
  e.preventDefault();
  const fileInput = document.getElementById("csv-file");
  const file = fileInput.files[0];
  if (!file) return;
  try {
    setStatus(`Requesting S3 Presigned PUT URL for ${file.name}...`);
    const presign = await fetchJson("/api/v1/batches/presign", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        tenantId: "acme-fintech",
        periodStart: "2026-12-01",
        periodEnd: "2026-12-04",
        fileName: file.name
      })
    });
    const content = await file.arrayBuffer();
    const putRes = await fetch(presign.uploadUrl, {
      method: "PUT",
      headers: { "Content-Type": "text/csv" },
      body: content
    });
    if (!putRes.ok) throw new Error(`S3 upload failed (${putRes.status})`);
    setStatus(`Uploaded ${file.name} directly to S3 (${presign.batchId.slice(0, 8)}). Worker queued via S3 Event Notification.`);
    fileInput.value = "";
    setTimeout(refreshAll, 700);
  } catch (err) {
    setStatus(`Upload error: ${err.message}`);
  }
});

refreshAll();
setInterval(refreshAll, 3000);
