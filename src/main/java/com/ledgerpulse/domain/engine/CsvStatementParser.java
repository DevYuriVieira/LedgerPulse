package com.ledgerpulse.domain.engine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.function.Consumer;

public class CsvStatementParser {

    public record ParseSummary(String sha256, int totalRows) {
    }

    public ParseSummary streamAndHash(InputStream inputStream, Consumer<StatementRow> rowConsumer) throws IOException {
        MessageDigest digest = sha256Digest();
        int rowCount = 0;

        try (DigestInputStream digestStream = new DigestInputStream(inputStream, digest);
             BufferedReader reader = new BufferedReader(new InputStreamReader(digestStream, StandardCharsets.UTF_8))) {

            String header = reader.readLine();
            if (header == null || header.isBlank()) {
                throw new IllegalArgumentException("Statement CSV is empty");
            }
            validateHeader(header);

            String line;
            int lineNumber = 1;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                rowConsumer.accept(parseLine(line, lineNumber));
                rowCount++;
            }
        }

        return new ParseSummary(HexFormat.of().formatHex(digest.digest()), rowCount);
    }

    public String computeSha256(InputStream inputStream) throws IOException {
        MessageDigest digest = sha256Digest();
        byte[] buffer = new byte[8192];
        try (DigestInputStream digestStream = new DigestInputStream(inputStream, digest)) {
            while (digestStream.read(buffer) != -1) {
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void validateHeader(String header) {
        String normalized = header.replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT);
        String[] columns = normalized.split(",");
        if (columns.length < 4
                || !"external_reference".equals(columns[0].trim())
                || !"amount_cents".equals(columns[1].trim())
                || !"currency".equals(columns[2].trim())
                || !"entry_date".equals(columns[3].trim())) {
            throw new IllegalArgumentException(
                    "Invalid CSV header. Expected: external_reference,amount_cents,currency,entry_date"
            );
        }
    }

    private StatementRow parseLine(String line, int lineNumber) {
        String[] parts = line.split(",", -1);
        if (parts.length < 4) {
            throw new IllegalArgumentException("Malformed CSV row at line " + lineNumber + ": expected 4 columns");
        }
        String externalRef = parts[0].trim();
        if (externalRef.isEmpty()) {
            throw new IllegalArgumentException("Missing external_reference at line " + lineNumber);
        }
        long amountCents;
        try {
            amountCents = Long.parseLong(parts[1].trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid amount_cents at line " + lineNumber + ": " + parts[1].trim(), ex);
        }
        String currency = parts[2].trim().toUpperCase(Locale.ROOT);
        if (currency.length() != 3) {
            throw new IllegalArgumentException("Invalid currency code at line " + lineNumber + ": " + currency);
        }
        LocalDate entryDate;
        try {
            entryDate = LocalDate.parse(parts[3].trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid ISO entry_date at line " + lineNumber + ": " + parts[3].trim(), ex);
        }
        return new StatementRow(lineNumber, externalRef, amountCents, currency, entryDate);
    }

    private MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
