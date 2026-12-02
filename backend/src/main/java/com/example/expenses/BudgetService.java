package com.example.expenses;

import com.example.expenses.Dtos.BudgetRequest;
import com.example.expenses.Dtos.BudgetResponse;
import com.example.expenses.ExpenseRepository.CategoryTotalView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class BudgetService {

    private final BudgetRepository budgets;
    private final CategoryRepository categories;
    private final ExpenseRepository expenses;
    private final UserRepository users;

    public BudgetService(BudgetRepository budgets, CategoryRepository categories,
                         ExpenseRepository expenses, UserRepository users) {
        this.budgets = budgets;
        this.categories = categories;
        this.expenses = expenses;
        this.users = users;
    }

    /** Each budget with how much has been spent in the given month. */
    public List<BudgetResponse> list(Long userId, YearMonth month) {
        Map<Long, BigDecimal> spent = spentByCategory(userId, month);
        return budgets.findByUserIdOrderByCategoryNameAsc(userId).stream()
                .map(b -> BudgetResponse.from(b, spent.getOrDefault(b.getCategory().getId(), BigDecimal.ZERO)))
                .toList();
    }

    /** One budget per category: sets the limit, creating the budget if needed. */
    @Transactional
    public BudgetResponse upsert(Long userId, BudgetRequest req) {
        Category category = categories.findByIdAndUserId(req.categoryId(), userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category not found"));
        Budget budget = budgets.findByUserIdAndCategoryId(userId, category.getId())
                .orElseGet(() -> new Budget(users.getReferenceById(userId), category, req.monthlyLimit()));
        budget.setMonthlyLimit(req.monthlyLimit());
        budgets.save(budget);
        BigDecimal spent = spentByCategory(userId, YearMonth.now()).getOrDefault(category.getId(), BigDecimal.ZERO);
        return BudgetResponse.from(budget, spent);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        Budget b = budgets.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Budget not found"));
        budgets.delete(b);
    }

    private Map<Long, BigDecimal> spentByCategory(Long userId, YearMonth month) {
        Map<Long, BigDecimal> spent = new HashMap<>();
        for (CategoryTotalView row : expenses.byCategory(userId, Expense.EntryType.EXPENSE,
                month.atDay(1), month.atEndOfMonth())) {
            spent.put(row.getCategoryId(), row.getTotal());
        }
        return spent;
    }
}
