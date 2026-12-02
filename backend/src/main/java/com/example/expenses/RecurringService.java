package com.example.expenses;

import com.example.expenses.Dtos.RecurringRequest;
import com.example.expenses.Dtos.RecurringResponse;
import com.example.expenses.Dtos.RecurringUpdateRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class RecurringService {

    /** Upper bound on rows generated per rule per run (e.g. a weekly rule that started years ago). */
    private static final int MAX_CATCH_UP = 520;

    private final RecurringRepository recurring;
    private final ExpenseRepository expenses;
    private final CategoryRepository categories;
    private final UserRepository users;

    public RecurringService(RecurringRepository recurring, ExpenseRepository expenses,
                            CategoryRepository categories, UserRepository users) {
        this.recurring = recurring;
        this.expenses = expenses;
        this.categories = categories;
        this.users = users;
    }

    public List<RecurringResponse> list(Long userId) {
        return recurring.findByUserIdOrderByNextDueAsc(userId).stream().map(RecurringResponse::from).toList();
    }

    @Transactional
    public RecurringResponse create(Long userId, RecurringRequest req) {
        if (req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw bad("End date must not be before the start date");
        }
        RecurringExpense r = new RecurringExpense(users.getReferenceById(userId), req.description().trim(),
                req.amount(), typeOrDefault(req.type()), ownedCategory(userId, req.categoryId()),
                req.frequency(), req.startDate(), req.endDate());
        recurring.save(r);
        materialize(r, LocalDate.now()); // a rule that starts today or earlier produces its first entries right away
        return RecurringResponse.from(r);
    }

    @Transactional
    public RecurringResponse update(Long userId, Long id, RecurringUpdateRequest req) {
        RecurringExpense r = findOwned(userId, id);
        if (req.endDate() != null && req.endDate().isBefore(r.getStartDate())) {
            throw bad("End date must not be before the start date");
        }
        boolean resuming = !r.isActive() && Boolean.TRUE.equals(req.active());
        r.setDescription(req.description().trim());
        r.setAmount(req.amount());
        r.setEntryType(typeOrDefault(req.type()));
        r.setCategory(ownedCategory(userId, req.categoryId()));
        r.setEndDate(req.endDate());
        r.setActive(Boolean.TRUE.equals(req.active()));
        if (resuming) {
            r.skipTo(LocalDate.now()); // don't back-fill everything missed while paused
        }
        return RecurringResponse.from(r);
    }

    /** Entries already created stay; only the rule goes away. */
    @Transactional
    public void delete(Long userId, Long id) {
        recurring.delete(findOwned(userId, id));
    }

    /** Creates every entry that has come due. Safe to run repeatedly. */
    @Transactional
    public int generateDue() {
        LocalDate today = LocalDate.now();
        int created = 0;
        for (RecurringExpense r : recurring.findDue(today)) {
            created += materialize(r, today);
        }
        return created;
    }

    private int materialize(RecurringExpense r, LocalDate today) {
        int created = 0;
        while (r.isActive() && !r.getNextDue().isAfter(today) && created < MAX_CATCH_UP) {
            if (r.getEndDate() != null && r.getNextDue().isAfter(r.getEndDate())) {
                r.setActive(false);
                break;
            }
            expenses.save(new Expense(r.getUser(), r.getDescription(), r.getAmount(), r.getEntryType(),
                    r.getCategory(), r.getNextDue(), r));
            r.advance();
            created++;
        }
        if (r.isActive() && r.getEndDate() != null && r.getNextDue().isAfter(r.getEndDate())) {
            r.setActive(false); // finished
        }
        return created;
    }

    private RecurringExpense findOwned(Long userId, Long id) {
        return recurring.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Recurring entry not found"));
    }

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

/** Runs the generator daily and once at startup, so a restart catches up on anything missed. */
@Component
class RecurringScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecurringScheduler.class);

    private final RecurringService service;

    RecurringScheduler(RecurringService service) {
        this.service = service;
    }

    @Scheduled(cron = "0 5 0 * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void run() {
        try {
            int created = service.generateDue();
            if (created > 0) log.info("Generated {} recurring entries", created);
        } catch (RuntimeException e) {
            log.error("Recurring generation failed", e); // never let this stop the app
        }
    }
}
