package com.example.expenses;

import com.example.expenses.Dtos.*;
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
import java.util.List;

@Service
@Transactional(readOnly = true)
public class ExpenseService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ExpenseRepository expenses;
    private final UserRepository users;
    private final CategoryRepository categories;

    public ExpenseService(ExpenseRepository expenses, UserRepository users, CategoryRepository categories) {
        this.expenses = expenses;
        this.users = users;
        this.categories = categories;
    }

    public PageResponse<ExpenseResponse> list(Long userId, ExpenseFilter filter, String sort, String dir,
                                              int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                sortFor(sort, dir));
        Page<ExpenseResponse> result = expenses.findAll(spec(userId, filter), pageable).map(ExpenseResponse::from);
        return PageResponse.of(result);
    }

    /** Everything matching the filter, newest first (used by the CSV export). */
    public List<ExpenseResponse> listAll(Long userId, ExpenseFilter filter) {
        return expenses.findAll(spec(userId, filter), sortFor("date", "desc"))
                .stream().map(ExpenseResponse::from).toList();
    }

    public ExpenseResponse get(Long userId, Long id) {
        return ExpenseResponse.from(findOwned(userId, id));
    }

    @Transactional
    public ExpenseResponse create(Long userId, ExpenseRequest req) {
        Category category = ownedCategory(userId, req.categoryId());
        Expense e = new Expense(users.getReferenceById(userId), req.description().trim(), req.amount(),
                typeOrDefault(req.type()), category, req.date(), null);
        return ExpenseResponse.from(expenses.save(e));
    }

    @Transactional
    public ExpenseResponse update(Long userId, Long id, ExpenseRequest req) {
        Expense e = findOwned(userId, id);
        e.setDescription(req.description().trim());
        e.setAmount(req.amount());
        e.setEntryType(typeOrDefault(req.type()));
        e.setCategory(ownedCategory(userId, req.categoryId()));
        e.setExpenseDate(req.date());
        return ExpenseResponse.from(e); // flushed on commit
    }

    @Transactional
    public void delete(Long userId, Long id) {
        expenses.delete(findOwned(userId, id));
    }

    // ---------- helpers ----------

    static Specification<Expense> spec(Long userId, ExpenseFilter f) {
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw bad("'from' must not be after 'to'");
        }
        if (f.minAmount() != null && f.maxAmount() != null && f.minAmount().compareTo(f.maxAmount()) > 0) {
            throw bad("'minAmount' must not be greater than 'maxAmount'");
        }

        Specification<Expense> spec = (r, cq, cb) -> cb.equal(r.get("user").get("id"), userId);

        if (f.from() != null) {
            LocalDate from = f.from();
            spec = spec.and((r, cq, cb) -> cb.greaterThanOrEqualTo(r.get("expenseDate"), from));
        }
        if (f.to() != null) {
            LocalDate to = f.to();
            spec = spec.and((r, cq, cb) -> cb.lessThanOrEqualTo(r.get("expenseDate"), to));
        }
        if (f.categoryId() != null) {
            Long categoryId = f.categoryId();
            spec = spec.and((r, cq, cb) -> cb.equal(r.get("category").get("id"), categoryId));
        }
        if (f.type() != null) {
            Expense.EntryType type = f.type();
            spec = spec.and((r, cq, cb) -> cb.equal(r.get("entryType"), type));
        }
        if (f.minAmount() != null) {
            BigDecimal min = f.minAmount();
            spec = spec.and((r, cq, cb) -> cb.greaterThanOrEqualTo(r.get("amount"), min));
        }
        if (f.maxAmount() != null) {
            BigDecimal max = f.maxAmount();
            spec = spec.and((r, cq, cb) -> cb.lessThanOrEqualTo(r.get("amount"), max));
        }
        if (f.q() != null && !f.q().isBlank()) {
            // Escape LIKE wildcards so a search for "50%" matches the text, not everything.
            String text = f.q().trim().toLowerCase()
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            String pattern = "%" + text + "%";
            spec = spec.and((r, cq, cb) -> cb.like(cb.lower(r.get("description")), pattern, '\\'));
        }
        return spec;
    }

    /** Only whitelisted sort keys reach the query. */
    static Sort sortFor(String sort, String dir) {
        Sort.Direction direction = "asc".equalsIgnoreCase(dir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort.Order primary = switch (sort == null ? "date" : sort) {
            case "amount" -> new Sort.Order(direction, "amount");
            case "description" -> new Sort.Order(direction, "description").ignoreCase();
            case "category" -> new Sort.Order(direction, "category.name").ignoreCase();
            default -> new Sort.Order(direction, "expenseDate");
        };
        return Sort.by(primary, Sort.Order.desc("id"));
    }

    private Expense findOwned(Long userId, Long id) {
        return expenses.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Entry not found"));
    }

    /** A category id from someone else's account is treated as non-existent. */
    private Category ownedCategory(Long userId, Long categoryId) {
        return categories.findByIdAndUserId(categoryId, userId).orElseThrow(() -> bad("Category not found"));
    }

    private static Expense.EntryType typeOrDefault(Expense.EntryType t) {
        return t != null ? t : Expense.EntryType.EXPENSE;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
