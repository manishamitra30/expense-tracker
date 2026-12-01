package com.example.expenses;

import com.example.expenses.Dtos.*;
import com.example.expenses.ExpenseRepository.CategoryTotalView;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class ExpenseService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ExpenseRepository expenses;
    private final UserRepository users;

    public ExpenseService(ExpenseRepository expenses, UserRepository users) {
        this.expenses = expenses;
        this.users = users;
    }

    public PageResponse<ExpenseResponse> list(Long userId, LocalDate from, LocalDate to,
                                              Expense.Category category, int page, int size) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'from' must not be after 'to'");
        }
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("expenseDate"), Sort.Order.desc("id")));

        Specification<Expense> spec = (root, q, cb) -> cb.equal(root.get("user").get("id"), userId);
        if (from != null) {
            spec = spec.and((root, q, cb) -> cb.greaterThanOrEqualTo(root.get("expenseDate"), from));
        }
        if (to != null) {
            spec = spec.and((root, q, cb) -> cb.lessThanOrEqualTo(root.get("expenseDate"), to));
        }
        if (category != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("category"), category));
        }
        Page<ExpenseResponse> result = expenses.findAll(spec, pageable).map(ExpenseResponse::from);
        return PageResponse.of(result);
    }

    public ExpenseResponse get(Long userId, Long id) {
        return ExpenseResponse.from(findOwned(userId, id));
    }

    @Transactional
    public ExpenseResponse create(Long userId, ExpenseRequest req) {
        Expense e = new Expense(users.getReferenceById(userId), req.description().trim(),
                req.amount(), req.category(), req.date());
        return ExpenseResponse.from(expenses.save(e));
    }

    @Transactional
    public ExpenseResponse update(Long userId, Long id, ExpenseRequest req) {
        Expense e = findOwned(userId, id);
        e.setDescription(req.description().trim());
        e.setAmount(req.amount());
        e.setCategory(req.category());
        e.setExpenseDate(req.date());
        return ExpenseResponse.from(e); // flushed on commit
    }

    @Transactional
    public void delete(Long userId, Long id) {
        expenses.delete(findOwned(userId, id));
    }

    public SummaryResponse summary(Long userId, YearMonth month) {
        List<CategoryTotalView> rows = expenses.summarize(userId, month.atDay(1), month.atEndOfMonth());
        BigDecimal total = rows.stream().map(CategoryTotalView::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        long count = rows.stream().mapToLong(CategoryTotalView::getExpenseCount).sum();
        List<CategoryTotal> byCategory = rows.stream()
                .map(r -> new CategoryTotal(r.getCategory(), r.getTotal()))
                .toList();
        return new SummaryResponse(month.toString(), total, count, byCategory);
    }

    /** Returns 404 (not 403) for other users' rows so ids can't be probed. */
    private Expense findOwned(Long userId, Long id) {
        return expenses.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }
}
