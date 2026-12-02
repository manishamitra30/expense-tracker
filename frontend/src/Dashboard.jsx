import { useEffect, useMemo, useState } from 'react';
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { errorMessage, getBudgets, getSummary, getTrend } from './api.js';
import { BudgetMeter, CategoryTag, ErrorNote, MonthSwitcher, Skeleton } from './ui.jsx';
import { compactMoney, currentMonth, money, monthLabel, monthRange } from './format.js';

export default function Dashboard({ version, onDrill, onAdd }) {
  const [month, setMonth] = useState(currentMonth());
  const [summary, setSummary] = useState(null);
  const [budgets, setBudgets] = useState(null);
  const [trend, setTrend] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    let alive = true;
    setSummary(null);
    setBudgets(null);
    Promise.all([getSummary(month), getBudgets(month)])
      .then(([s, b]) => { if (alive) { setSummary(s); setBudgets(b); setError(''); } })
      .catch((err) => alive && setError(errorMessage(err)));
    return () => { alive = false; };
  }, [month, version]);

  useEffect(() => {
    let alive = true;
    getTrend(6, month)
      .then((t) => alive && setTrend(t))
      .catch((err) => alive && setError(errorMessage(err)));
    return () => { alive = false; };
  }, [month, version]);

  const drillCategory = (categoryId) =>
    onDrill({ ...monthRange(month), categoryId: String(categoryId), type: 'EXPENSE' });

  return (
    <div className="stack-lg">
      <div className="page-head">
        <h1>Dashboard</h1>
        <MonthSwitcher value={month} onChange={setMonth} />
      </div>

      <ErrorNote>{error}</ErrorNote>

      <section className="hero" aria-label="Month summary">
        {summary ? <Hero summary={summary} month={month} /> : <HeroSkeleton />}
      </section>

      <div className="two-col">
        <section className="panel" aria-labelledby="where-h">
          <h2 id="where-h">Where it went</h2>
          {!summary ? <ListSkeleton /> : summary.byCategory.length === 0 ? (
            <div className="empty">
              <p>No spending in {monthLabel(month)} yet.</p>
              <button className="primary" onClick={onAdd}>Add an expense</button>
            </div>
          ) : (
            <CategoryBars rows={summary.byCategory} total={Number(summary.expenses)} onPick={drillCategory} />
          )}
        </section>

        <section className="panel" aria-labelledby="budgets-h">
          <div className="panel-head">
            <h2 id="budgets-h">Budgets</h2>
            <a className="link" href="#/budgets">Manage</a>
          </div>
          {!budgets ? <ListSkeleton /> : budgets.length === 0 ? (
            <div className="empty">
              <p>Set a monthly limit for a category and track it here.</p>
              <a className="link" href="#/budgets">Create a budget</a>
            </div>
          ) : (
            <ul className="plain-list">
              {[...budgets]
                .sort((a, b) => Number(b.spent) / Number(b.monthlyLimit) - Number(a.spent) / Number(a.monthlyLimit))
                .slice(0, 5)
                .map((b) => (
                  <li key={b.id}>
                    <CategoryTag category={b.category} />
                    <BudgetMeter spent={b.spent} limit={b.monthlyLimit} />
                  </li>
                ))}
            </ul>
          )}
        </section>
      </div>

      <section className="panel" aria-labelledby="trend-h">
        <h2 id="trend-h">Last 6 months</h2>
        {trend ? <TrendChart data={trend} /> : <Skeleton height={240} />}
      </section>
    </div>
  );
}

function Hero({ summary, month }) {
  const spent = Number(summary.expenses);
  const previous = Number(summary.previousExpenses);
  const net = Number(summary.net);

  let comparison;
  if (previous === 0) {
    comparison = spent === 0 ? 'No spending yet this month' : 'No spending last month to compare with';
  } else {
    const change = ((spent - previous) / previous) * 100;
    const rounded = Math.abs(Math.round(change));
    comparison = rounded === 0
      ? 'Same as last month'
      : `${rounded}% ${change > 0 ? 'more' : 'less'} than last month (${money(previous)})`;
  }
  const tone = previous === 0 || spent === previous ? '' : spent > previous ? 'up' : 'down';

  return (
    <>
      <p className="hero-label">Spent in {monthLabel(month)}</p>
      <p className="hero-value">{money(spent)}</p>
      <p className={`hero-compare ${tone}`}>{comparison}</p>
      <dl className="hero-stats">
        <div><dt>Income</dt><dd>{money(summary.income)}</dd></div>
        <div><dt>Net</dt><dd className={net < 0 ? 'neg' : 'pos'}>{net > 0 ? '+' : ''}{money(net)}</dd></div>
        <div><dt>Expenses logged</dt><dd>{summary.expenseCount}</dd></div>
      </dl>
    </>
  );
}

function HeroSkeleton() {
  return (
    <>
      <Skeleton height={14} width={140} />
      <Skeleton height={44} width={220} style={{ marginTop: 10 }} />
      <Skeleton height={14} width={260} style={{ marginTop: 10 }} />
    </>
  );
}

function ListSkeleton() {
  return (
    <div className="stack">
      <Skeleton height={34} /><Skeleton height={34} /><Skeleton height={34} />
    </div>
  );
}

/** A bar chart made of buttons: keyboard-accessible, labelled directly, and clicking filters Transactions. */
function CategoryBars({ rows, total, onPick }) {
  const max = Math.max(...rows.map((r) => Number(r.total)));
  return (
    <ul className="bars">
      {rows.map((c) => {
        const value = Number(c.total);
        const share = total > 0 ? Math.round((value / total) * 100) : 0;
        return (
          <li key={c.categoryId}>
            <button className="bar-row" onClick={() => onPick(c.categoryId)}
                    aria-label={`${c.name}: ${money(value)}, ${share}% of spending. Show these transactions`}>
              <span className="bar-label"><CategoryTag category={c} /></span>
              <span className="bar-value">{money(value)} <small>{share}%</small></span>
              <span className="bar-track">
                <span className="bar-fill" style={{ width: `${(value / max) * 100}%`, background: c.color }} />
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

function TrendChart({ data }) {
  const rows = useMemo(() => data.map((p) => ({
    label: monthLabel(p.month, { month: 'short' }),
    full: monthLabel(p.month),
    expenses: Number(p.expenses),
    income: Number(p.income),
  })), [data]);

  return (
    <>
      <div className="chart" aria-hidden="true">
        <ResponsiveContainer width="100%" height={240}>
          <BarChart data={rows} margin={{ top: 8, right: 8, left: 0, bottom: 0 }} barGap={4}>
            <CartesianGrid vertical={false} stroke="var(--line)" />
            <XAxis dataKey="label" tickLine={false} axisLine={false} />
            <YAxis tickFormatter={compactMoney} width={56} tickLine={false} axisLine={false} />
            <Tooltip
              formatter={(v) => money(v)}
              labelFormatter={(_, payload) => payload?.[0]?.payload.full ?? ''}
              cursor={{ fill: 'var(--hover)' }}
              contentStyle={{ background: 'var(--raised)', border: '1px solid var(--line)', borderRadius: 8, color: 'var(--ink)' }}
              labelStyle={{ color: 'var(--ink)', fontWeight: 600 }}
              itemStyle={{ color: 'var(--ink)' }}
            />
            <Legend iconType="square" />
            <Bar dataKey="expenses" name="Spent" fill="var(--chart-spent)" radius={[3, 3, 0, 0]} />
            <Bar dataKey="income" name="Income" fill="var(--chart-income)" radius={[3, 3, 0, 0]} />
          </BarChart>
        </ResponsiveContainer>
      </div>
      {/* The chart is visual only; screen readers get the same numbers as a table. */}
      <table className="sr-only">
        <caption>Spending and income for the last six months</caption>
        <thead><tr><th>Month</th><th>Spent</th><th>Income</th></tr></thead>
        <tbody>
          {rows.map((r) => <tr key={r.full}><td>{r.full}</td><td>{money(r.expenses)}</td><td>{money(r.income)}</td></tr>)}
        </tbody>
      </table>
    </>
  );
}
