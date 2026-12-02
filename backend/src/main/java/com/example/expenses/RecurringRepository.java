package com.example.expenses;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RecurringRepository extends JpaRepository<RecurringExpense, Long> {

    @EntityGraph(attributePaths = "category")
    List<RecurringExpense> findByUserIdOrderByNextDueAsc(Long userId);

    Optional<RecurringExpense> findByIdAndUserId(Long id, Long userId);

    long countByCategoryId(Long categoryId);

    @Modifying
    @Query("delete from RecurringExpense r where r.user.id = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);

    @Query("select r from RecurringExpense r where r.active = true and r.nextDue <= :today")
    List<RecurringExpense> findDue(@Param("today") LocalDate today);

    @Modifying
    @Query("update RecurringExpense r set r.category = :to where r.category = :from")
    int reassignCategory(@Param("from") Category from, @Param("to") Category to);
}
