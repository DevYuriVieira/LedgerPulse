package com.ledgerpulse.infrastructure.report;

import com.ledgerpulse.application.port.ReportGeneratorPort;
import com.ledgerpulse.domain.model.ReconciliationBatch;
import com.ledgerpulse.domain.model.ReconciliationDiscrepancy;
import com.ledgerpulse.domain.engine.ReconciliationResult;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class OpenPdfReportGeneratorAdapter implements ReportGeneratorPort {

    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")
            .withZone(ZoneOffset.UTC);

    private final Clock clock;

    public OpenPdfReportGeneratorAdapter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public byte[] generateCsv(ReconciliationBatch batch, List<ReconciliationDiscrepancy> discrepancies) {
        StringBuilder sb = new StringBuilder();
        sb.append("batch_id,tenant_id,external_reference,discrepancy_type,ledger_amount_cents,statement_amount_cents,delta_cents,currency,entry_date,details\n");
        for (ReconciliationDiscrepancy d : discrepancies) {
            sb.append(batch.getId()).append(',')
                    .append(escapeCsv(batch.getTenantId())).append(',')
                    .append(escapeCsv(d.getExternalReference())).append(',')
                    .append(d.getDiscrepancyType().name()).append(',')
                    .append(d.getLedgerAmountCents() == null ? "" : d.getLedgerAmountCents()).append(',')
                    .append(d.getStatementAmountCents() == null ? "" : d.getStatementAmountCents()).append(',')
                    .append(d.getDeltaCents()).append(',')
                    .append(d.getCurrency()).append(',')
                    .append(d.getEntryDate() == null ? "" : d.getEntryDate()).append(',')
                    .append(escapeCsv(d.getDetails())).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public byte[] generatePdf(ReconciliationBatch batch, ReconciliationResult result) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 40, 36);
        PdfWriter.getInstance(document, out);
        document.open();

        Font titleFont = new Font(Font.HELVETICA, 17, Font.BOLD, new Color(22, 26, 32));
        Font subtitleFont = new Font(Font.HELVETICA, 9.5f, Font.NORMAL, new Color(96, 104, 118));
        Font sectionFont = new Font(Font.HELVETICA, 11, Font.BOLD, new Color(28, 33, 42));
        Font headerFont = new Font(Font.HELVETICA, 8.5f, Font.BOLD, Color.WHITE);
        Font cellFont = new Font(Font.HELVETICA, 8.2f, Font.NORMAL, new Color(34, 39, 48));
        Font boldCellFont = new Font(Font.HELVETICA, 8.2f, Font.BOLD, new Color(22, 26, 32));

        Paragraph title = new Paragraph("LEDGERPULSE FINANCIAL RECONCILIATION REPORT", titleFont);
        title.setSpacingAfter(4);
        document.add(title);

        Paragraph meta = new Paragraph(
                "Batch: " + batch.getId()
                        + "  |  Tenant: " + batch.getTenantId()
                        + "  |  Period: " + batch.getPeriodStart() + " to " + batch.getPeriodEnd()
                        + "  |  Generated: " + TS_FORMAT.format(clock.instant()),
                subtitleFont
        );
        meta.setSpacingAfter(14);
        document.add(meta);

        PdfPTable kpiTable = new PdfPTable(4);
        kpiTable.setWidthPercentage(100);
        kpiTable.setSpacingAfter(16);
        addSummaryCell(kpiTable, "STATEMENT ROWS", String.valueOf(result.totalRows()), subtitleFont, boldCellFont);
        addSummaryCell(kpiTable, "MATCHED", String.valueOf(result.matchedCount()), subtitleFont, boldCellFont);
        addSummaryCell(kpiTable, "DISCREPANCIES", String.valueOf(result.discrepancyCount()), subtitleFont, boldCellFont);
        addSummaryCell(kpiTable, "NET DELTA", formatMoney(result.deltaAmountCents()), subtitleFont, boldCellFont);
        document.add(kpiTable);

        Paragraph digest = new Paragraph(
                "Input File: " + batch.getFileName()
                        + "  |  SHA-256: " + result.fileSha256()
                        + "  |  Matched Volume: " + formatMoney(result.matchedAmountCents()),
                subtitleFont
        );
        digest.setSpacingAfter(14);
        document.add(digest);

        Paragraph discTitle = new Paragraph("Discrepancy Ledger (" + result.discrepancies().size() + ")", sectionFont);
        discTitle.setSpacingAfter(6);
        document.add(discTitle);

        if (result.discrepancies().isEmpty()) {
            document.add(new Paragraph("No discrepancies detected. Statement matches internal ledger 100%.", cellFont));
        } else {
            PdfPTable table = new PdfPTable(new float[]{2.2f, 2.0f, 1.3f, 1.3f, 1.3f, 3.4f});
            table.setWidthPercentage(100);
            addHeader(table, "REFERENCE", headerFont);
            addHeader(table, "TYPE", headerFont);
            addHeader(table, "LEDGER", headerFont);
            addHeader(table, "STATEMENT", headerFont);
            addHeader(table, "DELTA", headerFont);
            addHeader(table, "DETAILS", headerFont);

            for (ReconciliationDiscrepancy d : result.discrepancies()) {
                addCell(table, d.getExternalReference(), cellFont, Element.ALIGN_LEFT);
                addCell(table, d.getDiscrepancyType().name(), boldCellFont, Element.ALIGN_LEFT);
                addCell(table, d.getLedgerAmountCents() == null ? "-" : formatMoney(d.getLedgerAmountCents()), cellFont, Element.ALIGN_RIGHT);
                addCell(table, d.getStatementAmountCents() == null ? "-" : formatMoney(d.getStatementAmountCents()), cellFont, Element.ALIGN_RIGHT);
                addCell(table, formatMoney(d.getDeltaCents()), boldCellFont, Element.ALIGN_RIGHT);
                addCell(table, d.getDetails(), cellFont, Element.ALIGN_LEFT);
            }
            document.add(table);
        }

        document.close();
        return out.toByteArray();
    }

    private void addSummaryCell(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(8);
        cell.setBorderColor(new Color(214, 219, 226));
        cell.setBackgroundColor(new Color(246, 248, 250));
        Paragraph p = new Paragraph();
        p.add(new Phrase(label + "\n", labelFont));
        p.add(new Phrase(value, valueFont));
        cell.addElement(p);
        table.addCell(cell);
    }

    private void addHeader(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setBackgroundColor(new Color(28, 33, 42));
        cell.setPadding(6);
        cell.setBorderColor(new Color(28, 33, 42));
        table.addCell(cell);
    }

    private void addCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setHorizontalAlignment(align);
        cell.setPadding(5);
        cell.setBorderColor(new Color(222, 226, 232));
        table.addCell(cell);
    }

    private String formatMoney(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    private String escapeCsv(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        String safe = (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r')
                ? "'" + value
                : value;
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
