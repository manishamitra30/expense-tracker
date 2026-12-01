package com.example.expenses;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long>, JpaSpecificationExecutor<Expense> {

    Optional<Expense> findByIdAndUserId(Long id, Long userId);

    interface CategoryTotalView {
        Expense.Category getCategory();
        BigDecimal getTotal();
        long getExpenseCount();
    }

    @Query("""
            select e.category as category, sum(e.amount) as total, count(e) as expenseCount
            from Expense e
            where e.user.id = :userId and e.expenseDate between :from and :to
            group by e.category
            order by sum(e.amount) desc
            """)
    List<CategoryTotalView> summarize(@Param("userId") Long userId,
                                      @Param("from") LocalDate from,
                                      @Param("to") LocalDate to);
}
