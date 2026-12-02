package com.example.expenses;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A rule such as "rent, 900, on the 1st of every month". The scheduler
 * materialises due rules into normal {@link Expense} rows.
 */
@Entity
@Table(name = "recurring_expenses")
public class RecurringExpense {

    public enum Frequency {
        WEEKLY, MONTHLY, YEARLY;

        /** The nth occurrence counted from start. Computed from the start date each time so
         *  "31st of the month" doesn't drift to the 28th after February. */
        LocalDate occurrence(LocalDate start, int n) {
            return switch (this) {
                case WEEKLY -> start.plusWeeks(n);
                case MONTHLY -> start.plusMonths(n);
                case YEARLY -> start.plusYears(n);
            };
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 16)
    private Expense.EntryType entryType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Frequency frequency;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "next_due", nullable = false)
    private LocalDate nextDue;

    @Column(nullable = false)
    private int occurrences;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected RecurringExpense() {}

    public RecurringExpense(User user, String description, BigDecimal amount, Expense.EntryType entryType,
                            Category category, Frequency frequency, LocalDate startDate, LocalDate endDate) {
        this.user = user;
        this.description = description;
        this.amount = amount;
        this.entryType = entryType;
        this.category = category;
        this.frequency = frequency;
        this.startDate = startDate;
        this.endDate = endDate;
        this.nextDue = startDate;
    }

    /** Moves to the next occurrence. */
    public void advance() {
        occurrences++;
        nextDue = frequency.occurrence(startDate, occurrences);
    }

    /** Skips (without generating) every occurrence before the given date. Used when resuming a paused rule. */
    public void skipTo(LocalDate date) {
        int guard = 0;
        while (nextDue.isBefore(date) && guard++ < 5000) {
            advance();
        }
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public Expense.EntryType getEntryType() { return entryType; }
    public Category getCategory() { return category; }
    public Frequency getFrequency() { return frequency; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public LocalDate getNextDue() { return nextDue; }
    public boolean isActive() { return active; }

    public void setDescription(String description) { this.description = description; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public void setEntryType(Expense.EntryType entryType) { this.entryType = entryType; }
    public void setCategory(Category category) { this.category = category; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public void setActive(boolean active) { this.active = active; }
}
