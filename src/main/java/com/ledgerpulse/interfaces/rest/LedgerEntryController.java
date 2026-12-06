package com.ledgerpulse.interfaces.rest;

import com.ledgerpulse.application.LedgerEntryService;
import com.ledgerpulse.interfaces.rest.dto.LedgerEntryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/ledger-entries")
@Tag(name = "Internal Ledger", description = "Internal financial ledger entries reconciled against external bank statements")
public class LedgerEntryController {

    public record CreateLedgerEntryRequest(
            @NotBlank @Size(max = 64) @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "must contain only letters, digits, hyphens, or underscores") String tenantId,
            @NotBlank @Size(max = 128) String externalReference,
            @NotNull @Positive Long amountCents,
            @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$", message = "must be a 3-letter ISO-4217 currency code") String currency,
            @NotNull LocalDate entryDate,
            @NotBlank @Size(max = 32) String channel,
            @NotBlank @Size(max = 160) String counterparty
    ) {
    }

    private final LedgerEntryService ledgerEntryService;

    public LedgerEntryController(LedgerEntryService ledgerEntryService) {
        this.ledgerEntryService = ledgerEntryService;
    }

    @GetMapping
    @Operation(summary = "List internal ledger entries for a tenant")
    public List<LedgerEntryResponse> list(@RequestParam(defaultValue = "acme-fintech") String tenantId) {
        return ledgerEntryService.listByTenant(tenantId).stream()
                .map(LedgerEntryResponse::from)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record an internal ledger entry")
    public LedgerEntryResponse create(@Valid @RequestBody CreateLedgerEntryRequest request) {
        return LedgerEntryResponse.from(ledgerEntryService.recordEntry(
                request.tenantId(),
                request.externalReference(),
                request.amountCents(),
                request.currency(),
                request.entryDate(),
                request.channel(),
                request.counterparty()
        ));
    }
}
