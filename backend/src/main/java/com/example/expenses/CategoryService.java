package com.example.expenses;

import com.example.expenses.Dtos.CategoryRequest;
import com.example.expenses.Dtos.CategoryResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class CategoryService {

    private record Default(String name, String color, String icon) {}

    private static final List<Default> DEFAULTS = List.of(
            new Default("Food", "#D55E00", "🍜"),
            new Default("Transport", "#0072B2", "🚌"),
            new Default("Housing", "#009E73", "🏠"),
            new Default("Utilities", "#A6761D", "💡"),
            new Default("Entertainment", "#CC79A7", "🎬"),
            new Default("Health", "#9B5DC4", "🩺"),
            new Default("Shopping", "#5B7083", "🛒"),
            new Default("Other", "#8A94A0", "📦"),
            new Default("Income", "#1B7F5C", "💰"));

    private final CategoryRepository categories;
    private final ExpenseRepository expenses;
    private final RecurringRepository recurring;
    private final UserRepository users;

    public CategoryService(CategoryRepository categories, ExpenseRepository expenses,
                           RecurringRepository recurring, UserRepository users) {
        this.categories = categories;
        this.expenses = expenses;
        this.recurring = recurring;
        this.users = users;
    }

    @Transactional
    public void seedDefaults(User user) {
        DEFAULTS.forEach(d -> categories.save(new Category(user, d.name(), d.color(), d.icon())));
    }

    public List<CategoryResponse> list(Long userId) {
        return categories.findByUserIdOrderByNameAsc(userId).stream().map(CategoryResponse::from).toList();
    }

    @Transactional
    public CategoryResponse create(Long userId, CategoryRequest req) {
        String name = req.name().trim();
        if (categories.findByUserIdAndNameIgnoreCase(userId, name).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already have a category named \"" + name + "\"");
        }
        Category c = new Category(users.getReferenceById(userId), name, req.color(), blankToNull(req.icon()));
        return CategoryResponse.from(categories.save(c));
    }

    @Transactional
    public CategoryResponse update(Long userId, Long id, CategoryRequest req) {
        Category c = findOwned(userId, id);
        String name = req.name().trim();
        categories.findByUserIdAndNameIgnoreCase(userId, name).ifPresent(other -> {
            if (!other.getId().equals(id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "You already have a category named \"" + name + "\"");
            }
        });
        c.setName(name);
        c.setColor(req.color());
        c.setIcon(blankToNull(req.icon()));
        return CategoryResponse.from(c);
    }

    /**
     * Deleting a category that still has entries needs somewhere to move them:
     * without {@code reassignTo} the request is refused with 409.
     */
    @Transactional
    public void delete(Long userId, Long id, Long reassignTo) {
        Category c = findOwned(userId, id);
        long used = expenses.countByCategoryId(id) + recurring.countByCategoryId(id);
        if (used > 0) {
            if (reassignTo == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This category is used by " + used + " entries. Choose a category to move them to.");
            }
            if (reassignTo.equals(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a different category to move entries to");
            }
            Category target = findOwned(userId, reassignTo);
            expenses.reassignCategory(c, target);
            recurring.reassignCategory(c, target);
        }
        categories.delete(c); // budgets for this category go with it (ON DELETE CASCADE)
    }

    private Category findOwned(Long userId, Long id) {
        return categories.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
