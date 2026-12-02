package com.example.expenses;

import com.example.expenses.Dtos.CategoryTotal;
import com.example.expenses.Dtos.SummaryResponse;
import com.example.expenses.Dtos.TrendPoint;
import com.example.expenses.ExpenseRepository.MonthTotalView;
import com.example.expenses.ExpenseRepository.TypeTotalView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class ReportService {

    private final ExpenseRepository expenses;

    public ReportService(ExpenseRepository expenses) {
        this.expenses = expenses;
    }

    public SummaryResponse summary(Long userId, YearMonth month) {
        BigDecimal spent = BigDecimal.ZERO;
        BigDecimal income = BigDecimal.ZERO;
        long count = 0;
        for (TypeTotalView t : expenses.byType(userId, month.atDay(1), month.atEndOfMonth())) {
            if (t.getEntryType() == Expense.EntryType.EXPENSE) {
                spent = t.getTotal();
                count = t.getTxCount();
            } else {
                income = t.getTotal();
            }
        }
        YearMonth previous = month.minusMonths(1);
        BigDecimal previousSpent = BigDecimal.ZERO;
        for (TypeTotalView t : expenses.byType(userId, previous.atDay(1), previous.atEndOfMonth())) {
            if (t.getEntryType() == Expense.EntryType.EXPENSE) previousSpent = t.getTotal();
        }
        List<CategoryTotal> byCategory = expenses
                .byCategory(userId, Expense.EntryType.EXPENSE, month.atDay(1), month.atEndOfMonth()).stream()
                .map(c -> new CategoryTotal(c.getCategoryId(), c.getName(), c.getColor(), c.getIcon(), c.getTotal()))
                .toList();
        return new SummaryResponse(month.toString(), spent, income, income.subtract(spent),
                count, previousSpent, byCategory);
    }

    /** Spend and income for each of the last {@code months} months ending at {@code to}; empty months are zero. */
    public List<TrendPoint> trend(Long userId, YearMonth to, int months) {
        int n = Math.min(Math.max(months, 1), 24);
        YearMonth first = to.minusMonths(n - 1L);

        Map<YearMonth, BigDecimal[]> buckets = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            buckets.put(first.plusMonths(i), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        for (MonthTotalView row : expenses.byMonth(userId, first.atDay(1), to.atEndOfMonth())) {
            BigDecimal[] bucket = buckets.get(YearMonth.of(row.getYr(), row.getMo()));
            if (bucket == null) continue;
            bucket[row.getEntryType() == Expense.EntryType.EXPENSE ? 0 : 1] = row.getTotal();
        }
        List<TrendPoint> points = new ArrayList<>();
        buckets.forEach((month, v) -> points.add(new TrendPoint(month.toString(), v[0], v[1])));
        return points;
    }
}
