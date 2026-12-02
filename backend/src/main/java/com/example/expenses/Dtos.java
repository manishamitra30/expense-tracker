package com.example.expenses;

import jakarta.validation.constraints.*;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** All request/response shapes live here. */
public final class Dtos {
    private Dtos() {}

    // ---------- auth & account ----------
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72, message = "must be between 8 and 72 characters") String password) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    /** {@code token} is the short-lived access token; {@code refreshToken} is single-use and rotates. */
    public record AuthResponse(String token, String refreshToken, String email) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 72, message = "must be between 8 and 72 characters") String newPassword) {}

    public record DeleteAccountRequest(@NotBlank String password) {}

    public record AccountResponse(String email, Instant createdAt) {}

    // ---------- categories ----------
    public record CategoryRequest(
            @NotBlank @Size(max = 40) String name,
            @NotBlank @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "must be a hex colour like #0F766E") String color,
            @Size(max = 16) String icon) {}

    public record CategoryResponse(Long id, String name, String color, String icon) {
        public static CategoryResponse from(Category c) {
            return new CategoryResponse(c.getId(), c.getName(), c.getColor(), c.getIcon());
        }
    }

    // ---------- expenses ----------
    public record ExpenseRequest(
            @NotBlank @Size(max = 255) String description,
            @NotNull @DecimalMin(value = "0.01", message = "must be at least 0.01")
            @Digits(integer = 10, fraction = 2, message = "must have at most 2 decimal places") BigDecimal amount,
            Expense.EntryType type,                      // optional, defaults to EXPENSE
            @NotNull Long categoryId,
            @NotNull LocalDate date) {}

    public record ExpenseResponse(Long id, String description, BigDecimal amount, Expense.EntryType type,
                                  CategoryResponse category, LocalDate date, boolean recurring) {
        public static ExpenseResponse from(Expense e) {
            return new ExpenseResponse(e.getId(), e.getDescription(), e.getAmount(), e.getEntryType(),
                    CategoryResponse.from(e.getCategory()), e.getExpenseDate(), e.getRecurring() != null);
        }
    }

    /** Filters shared by the list endpoint and the CSV export. */
    public record ExpenseFilter(LocalDate from, LocalDate to, Long categoryId, Expense.EntryType type,
                                String q, BigDecimal minAmount, BigDecimal maxAmount) {}

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
        public static <T> PageResponse<T> of(Page<T> p) {
            return new PageResponse<>(p.getContent(), p.getNumber(), p.getSize(),
                    p.getTotalElements(), p.getTotalPages());
        }
    }

    // ---------- reports ----------
    public record CategoryTotal(Long categoryId, String name, String color, String icon, BigDecimal total) {}

    public record SummaryResponse(String month, BigDecimal expenses, BigDecimal income, BigDecimal net,
                                  long expenseCount, BigDecimal previousExpenses, List<CategoryTotal> byCategory) {}

    public record TrendPoint(String month, BigDecimal expenses, BigDecimal income) {}

    // ---------- budgets ----------
    public record BudgetRequest(
            @NotNull Long categoryId,
            @NotNull @DecimalMin(value = "0.01", message = "must be at least 0.01")
            @Digits(integer = 10, fraction = 2, message = "must have at most 2 decimal places") BigDecimal monthlyLimit) {}

    public record BudgetResponse(Long id, CategoryResponse category, BigDecimal monthlyLimit, BigDecimal spent) {
        public static BudgetResponse from(Budget b, BigDecimal spent) {
            return new BudgetResponse(b.getId(), CategoryResponse.from(b.getCategory()), b.getMonthlyLimit(), spent);
        }
    }

    // ---------- recurring ----------
    public record RecurringRequest(
            @NotBlank @Size(max = 255) String description,
            @NotNull @DecimalMin(value = "0.01", message = "must be at least 0.01")
            @Digits(integer = 10, fraction = 2, message = "must have at most 2 decimal places") BigDecimal amount,
            Expense.EntryType type,
            @NotNull Long categoryId,
            @NotNull RecurringExpense.Frequency frequency,
            @NotNull LocalDate startDate,
            LocalDate endDate) {}

    /** Start date and frequency are fixed once a rule exists. */
    public record RecurringUpdateRequest(
            @NotBlank @Size(max = 255) String description,
            @NotNull @DecimalMin(value = "0.01", message = "must be at least 0.01")
            @Digits(integer = 10, fraction = 2, message = "must have at most 2 decimal places") BigDecimal amount,
            Expense.EntryType type,
            @NotNull Long categoryId,
            LocalDate endDate,
            @NotNull Boolean active) {}

    public record RecurringResponse(Long id, String description, BigDecimal amount, Expense.EntryType type,
                                    CategoryResponse category, RecurringExpense.Frequency frequency,
                                    LocalDate startDate, LocalDate endDate, LocalDate nextDue, boolean active) {
        public static RecurringResponse from(RecurringExpense r) {
            return new RecurringResponse(r.getId(), r.getDescription(), r.getAmount(), r.getEntryType(),
                    CategoryResponse.from(r.getCategory()), r.getFrequency(), r.getStartDate(),
                    r.getEndDate(), r.getNextDue(), r.isActive());
        }
    }

    // ---------- CSV import ----------
    public record ImportRowError(int row, String message) {}

    public record ImportPreviewRow(LocalDate date, Expense.EntryType type, String description,
                                   BigDecimal amount, String category) {}

    /** {@code imported} is 0 for a dry run, or when any row had an error (nothing is saved then). */
    public record ImportResult(int totalRows, int validRows, int imported,
                               List<ImportRowError> errors, List<ImportPreviewRow> preview) {}

    // ---------- errors ----------
    public record ApiError(Instant timestamp, int status, String message, Map<String, String> fieldErrors) {}
}
