package com.example.expenses;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long>, JpaSpecificationExecutor<Expense> {

    @EntityGraph(attributePaths = "category")
    Optional<Expense> findByIdAndUserId(Long id, Long userId);

    // Re-declared only to fetch the category in the same query (avoids N+1 when rendering lists).
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Expense> findAll(Specification<Expense> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "category")
    List<Expense> findAll(Specification<Expense> spec, Sort sort);

    long countByCategoryId(Long categoryId);

    @Modifying
    @Query("delete from Expense e where e.user.id = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);

    @Modifying
    @Query("update Expense e set e.category = :to where e.category = :from")
    int reassignCategory(@Param("from") Category from, @Param("to") Category to);

    // ---------- aggregation ----------

    interface CategoryTotalView {
        Long getCategoryId();
        String getName();
        String getColor();
        String getIcon();
        BigDecimal getTotal();
        long getTxCount();
    }

    @Query("""
            select c.id as categoryId, c.name as name, c.color as color, c.icon as icon,
                   sum(e.amount) as total, count(e) as txCount
            from Expense e join e.category c
            where e.user.id = :userId and e.entryType = :entryType
              and e.expenseDate between :from and :to
            group by c.id, c.name, c.color, c.icon
            order by sum(e.amount) desc
            """)
    List<CategoryTotalView> byCategory(@Param("userId") Long userId,
                                       @Param("entryType") Expense.EntryType entryType,
                                       @Param("from") LocalDate from,
                                       @Param("to") LocalDate to);

    interface TypeTotalView {
        Expense.EntryType getEntryType();
        BigDecimal getTotal();
        long getTxCount();
    }

    @Query("""
            select e.entryType as entryType, sum(e.amount) as total, count(e) as txCount
            from Expense e
            where e.user.id = :userId and e.expenseDate between :from and :to
            group by e.entryType
            """)
    List<TypeTotalView> byType(@Param("userId") Long userId,
                               @Param("from") LocalDate from,
                               @Param("to") LocalDate to);

    interface MonthTotalView {
        Integer getYr();
        Integer getMo();
        Expense.EntryType getEntryType();
        BigDecimal getTotal();
    }

    @Query("""
            select year(e.expenseDate) as yr, month(e.expenseDate) as mo,
                   e.entryType as entryType, sum(e.amount) as total
            from Expense e
            where e.user.id = :userId and e.expenseDate between :from and :to
            group by year(e.expenseDate), month(e.expenseDate), e.entryType
            """)
    List<MonthTotalView> byMonth(@Param("userId") Long userId,
                                 @Param("from") LocalDate from,
                                 @Param("to") LocalDate to);
}
