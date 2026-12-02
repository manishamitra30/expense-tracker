package com.example.expenses;

import com.example.expenses.Dtos.AccountResponse;
import com.example.expenses.Dtos.ChangePasswordRequest;
import com.example.expenses.Dtos.DeleteAccountRequest;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/account")
@SecurityRequirement(name = "bearerAuth")
public class AccountController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final RefreshTokenService refreshTokens;
    private final ExpenseRepository expenses;
    private final RecurringRepository recurring;
    private final BudgetRepository budgets;
    private final CategoryRepository categories;

    public AccountController(UserRepository users, PasswordEncoder encoder, RefreshTokenService refreshTokens,
                             ExpenseRepository expenses, RecurringRepository recurring,
                             BudgetRepository budgets, CategoryRepository categories) {
        this.users = users;
        this.encoder = encoder;
        this.refreshTokens = refreshTokens;
        this.expenses = expenses;
        this.recurring = recurring;
        this.budgets = budgets;
        this.categories = categories;
    }

    @GetMapping
    public AccountResponse me(@AuthenticationPrincipal Long userId) {
        User user = load(userId);
        return new AccountResponse(user.getEmail(), user.getCreatedAt());
    }

    /** Signs the user out everywhere else: all refresh tokens are revoked. */
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void changePassword(@AuthenticationPrincipal Long userId, @Valid @RequestBody ChangePasswordRequest req) {
        User user = load(userId);
        // 400, not 401: a 401 would make the client think its session expired.
        if (!encoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        user.setPasswordHash(encoder.encode(req.newPassword()));
        refreshTokens.revokeAll(userId);
    }

    /** Permanently deletes the account and everything in it. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@AuthenticationPrincipal Long userId, @Valid @RequestBody DeleteAccountRequest req) {
        User user = load(userId);
        if (!encoder.matches(req.password(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is incorrect");
        }
        // Children first, in dependency order: entries reference categories and recurring rules,
        // so they have to go before either of those.
        expenses.deleteAllByUserId(userId);
        recurring.deleteAllByUserId(userId);
        budgets.deleteAllByUserId(userId);
        categories.deleteAllByUserId(userId);
        users.delete(user); // refresh tokens go with the user (ON DELETE CASCADE)
    }

    private User load(Long userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account no longer exists"));
    }
}
