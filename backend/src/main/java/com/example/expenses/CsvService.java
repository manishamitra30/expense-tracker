package com.example.expenses;

import com.example.expenses.Dtos.*;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * CSV format: {@code date,type,description,amount,category}. "type" is optional (defaults to EXPENSE);
 * the category must already exist (matched by name, ignoring case).
 */
@Service
public class CsvService {

    private static final int MAX_ROWS = 2000;
    private static final int MAX_REPORTED_ERRORS = 50;
    private static final int PREVIEW_ROWS = 10;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");
    private static final List<String> REQUIRED = List.of("date", "description", "amount", "category");
    /** A leading one of these makes spreadsheets treat a cell as a formula. */
    private static final String FORMULA_CHARS = "=+-@\t\r";

    private final ExpenseService expenseService;
    private final ExpenseRepository expenses;
    private final CategoryRepository categories;
    private final UserRepository users;

    public CsvService(ExpenseService expenseService, ExpenseRepository expenses,
                      CategoryRepository categories, UserRepository users) {
        this.expenseService = expenseService;
        this.expenses = expenses;
        this.categories = categories;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public String export(Long userId, ExpenseFilter filter) throws IOException {
        StringWriter out = new StringWriter();
        out.write('\uFEFF'); // byte-order mark so Excel opens it as UTF-8
        try (CSVPrinter printer = new CSVPrinter(out, CSVFormat.DEFAULT.builder().setRecordSeparator("\r\n").build())) {
            printer.printRecord("date", "type", "description", "amount", "category");
            for (ExpenseResponse e : expenseService.listAll(userId, filter)) {
                printer.printRecord(e.date(), e.type(), neutralise(e.description()),
                        e.amount().toPlainString(), neutralise(e.category().name()));
            }
        }
        return out.toString();
    }

    /**
     * Validates every row. With {@code dryRun} (or any row error) nothing is saved,
     * so a bad file can never be half-imported.
     */
    @Transactional
    public ImportResult importCsv(Long userId, MultipartFile file, boolean dryRun) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file is empty");
        }
        String text = new String(file.getBytes(), StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);

        Map<String, Category> byName = new HashMap<>();
        for (Category c : categories.findByUserIdOrderByNameAsc(userId)) {
            byName.put(c.getName().toLowerCase(), c);
        }
        User user = users.getReferenceById(userId);

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader().setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true).setIgnoreHeaderCase(true).setTrim(true)
                .build();

        List<Expense> valid = new ArrayList<>();
        List<ImportPreviewRow> preview = new ArrayList<>();
        List<ImportRowError> errors = new ArrayList<>();
        int total = 0;

        try (CSVParser parser = format.parse(new StringReader(text))) {
            Set<String> headers = parser.getHeaderNames().stream()
                    .map(h -> h.trim().toLowerCase()).collect(Collectors.toSet());
            List<String> missing = REQUIRED.stream().filter(h -> !headers.contains(h)).toList();
            if (!missing.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Missing column(s): " + String.join(", ", missing)
                                + ". Expected: date, type, description, amount, category");
            }
            for (CSVRecord rec : parser) {
                total++;
                if (total > MAX_ROWS) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Too many rows (maximum " + MAX_ROWS + ")");
                }
                int row = total + 1; // spreadsheet row number: the header is row 1
                try {
                    LocalDate date = parseDate(col(rec, "date"));
                    Expense.EntryType type = parseType(col(rec, "type"));
                    String description = parseDescription(col(rec, "description"));
                    BigDecimal amount = parseAmount(col(rec, "amount"));
                    String categoryName = col(rec, "category");
                    Category category = byName.get(categoryName.toLowerCase());
                    if (category == null) {
                        throw new IllegalArgumentException("Unknown category '" + categoryName + "'");
                    }
                    valid.add(new Expense(user, description, amount, type, category, date, null));
                    if (preview.size() < PREVIEW_ROWS) {
                        preview.add(new ImportPreviewRow(date, type, description, amount, category.getName()));
                    }
                } catch (IllegalArgumentException ex) {
                    if (errors.size() < MAX_REPORTED_ERRORS) errors.add(new ImportRowError(row, ex.getMessage()));
                }
            }
        }

        int imported = 0;
        boolean hasErrors = valid.size() != total;
        if (!dryRun && !hasErrors && !valid.isEmpty()) {
            expenses.saveAll(valid);
            imported = valid.size();
        }
        return new ImportResult(total, valid.size(), imported, errors, preview);
    }

    // ---------- parsing helpers ----------

    private static String col(CSVRecord rec, String name) {
        return rec.isSet(name) ? rec.get(name).trim() : "";
    }

    private static LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Date '" + raw + "' must look like 2026-11-30");
        }
    }

    private static Expense.EntryType parseType(String raw) {
        if (raw.isEmpty()) return Expense.EntryType.EXPENSE;
        try {
            return Expense.EntryType.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Type '" + raw + "' must be EXPENSE or INCOME");
        }
    }

    private static String parseDescription(String raw) {
        String text = restore(raw);
        if (text.isBlank()) throw new IllegalArgumentException("Description is required");
        if (text.length() > 255) throw new IllegalArgumentException("Description is longer than 255 characters");
        return text;
    }

    private static BigDecimal parseAmount(String raw) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Amount '" + raw + "' is not a number");
        }
        if (amount.signum() <= 0) throw new IllegalArgumentException("Amount must be greater than 0");
        if (amount.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("Amount has more than 2 decimal places");
        if (amount.compareTo(MAX_AMOUNT) > 0) throw new IllegalArgumentException("Amount is too large");
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Export prefixes risky cells with an apostrophe; import removes it again so a round trip is lossless. */
    private static String neutralise(String value) {
        return !value.isEmpty() && FORMULA_CHARS.indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }

    private static String restore(String value) {
        return value.length() > 1 && value.charAt(0) == '\'' && FORMULA_CHARS.indexOf(value.charAt(1)) >= 0
                ? value.substring(1) : value;
    }
}
