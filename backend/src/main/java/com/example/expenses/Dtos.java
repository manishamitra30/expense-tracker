package com.example.expenses;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;

/** All request/response shapes live here. */
public final class Dtos {
    private Dtos() {}

    // ---- auth ----
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72, message = "must be between 8 and 72 characters") String password) {}

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {}

    public record AuthResponse(String token, String email) {}

    // ---- expenses ----
    public record ExpenseRequest(
            @NotBlank @Size(max = 255) String description,
            @NotNull @DecimalMin(value = "0.01", message = "must be at least 0.01")
            @Digits(integer = 10, fraction = 2, message = "must have at most 2 decimal places") BigDecimal amount,
            @NotNull Expense.Category category,
            @NotNull LocalDate date) {}

    public record ExpenseResponse(Long id, String description, BigDecimal amount,
                                  Expense.Category category, LocalDate date) {
        public static ExpenseResponse from(Expense e) {
            return new ExpenseResponse(e.getId(), e.getDescription(), e.getAmount(),
                    e.getCategory(), e.getExpenseDate());
        }
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
        public static <T> PageResponse<T> of(Page<T> p) {
            return new PageResponse<>(p.getContent(), p.getNumber(), p.getSize(),
                    p.getTotalElements(), p.getTotalPages());
        }
    }

    // ---- aggregation ----
    public record CategoryTotal(Expense.Category category, BigDecimal total) {}

    public record SummaryResponse(String month, BigDecimal total, long count, List<CategoryTotal> byCategory) {}

    // ---- errors ----
    public record ApiError(Instant timestamp, int status, String message, Map<String, String> fieldErrors) {}
}
