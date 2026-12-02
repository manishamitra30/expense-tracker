package com.example.expenses;

import com.example.expenses.Dtos.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@RestController
@RequestMapping("/api/expenses")
@SecurityRequirement(name = "bearerAuth")
public class ExpenseController {

    private final ExpenseService service;
    private final ReportService reports;
    private final CsvService csv;

    public ExpenseController(ExpenseService service, ReportService reports, CsvService csv) {
        this.service = service;
        this.reports = reports;
        this.csv = csv;
    }

    /**
     * Filters: from/to (yyyy-MM-dd), categoryId, type, q (text in description), minAmount, maxAmount.
     * Sorting: sort = date | amount | description | category, dir = asc | desc.
     */
    @GetMapping
    public PageResponse<ExpenseResponse> list(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Expense.EntryType type,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(defaultValue = "date") String sort,
            @RequestParam(defaultValue = "desc") String dir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        ExpenseFilter filter = new ExpenseFilter(from, to, categoryId, type, q, minAmount, maxAmount);
        return service.list(userId, filter, sort, dir, page, size);
    }

    /** Totals for one month (defaults to the current month): spent, income, net and per-category spend. */
    @GetMapping("/summary")
    public SummaryResponse summary(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return reports.summary(userId, month != null ? month : YearMonth.now());
    }

    /** Spend and income per month for the last {@code months} months, ending at {@code to} (default: this month). */
    @GetMapping("/trend")
    public List<TrendPoint> trend(
            @AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "6") int months,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth to) {
        return reports.trend(userId, to != null ? to : YearMonth.now(), months);
    }

    /** CSV of everything matching the same filters as the list. */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @AuthenticationPrincipal Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Expense.EntryType type,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount) throws IOException {
        ExpenseFilter filter = new ExpenseFilter(from, to, categoryId, type, q, minAmount, maxAmount);
        byte[] body = csv.export(userId, filter).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"expenses.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    /** Upload a CSV. Use dryRun=true (the default) to validate and preview without saving. */
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportResult importCsv(@AuthenticationPrincipal Long userId,
                                  @RequestParam("file") MultipartFile file,
                                  @RequestParam(defaultValue = "true") boolean dryRun) throws IOException {
        return csv.importCsv(userId, file, dryRun);
    }

    @GetMapping("/{id}")
    public ExpenseResponse get(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        return service.get(userId, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse create(@AuthenticationPrincipal Long userId, @Valid @RequestBody ExpenseRequest req) {
        return service.create(userId, req);
    }

    @PutMapping("/{id}")
    public ExpenseResponse update(@AuthenticationPrincipal Long userId, @PathVariable Long id,
                                  @Valid @RequestBody ExpenseRequest req) {
        return service.update(userId, id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        service.delete(userId, id);
    }
}
