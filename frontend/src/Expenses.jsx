import { useCallback, useEffect, useState } from 'react';
import { Bar, BarChart, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import {
  createExpense, deleteExpense, errorMessage, getCategories,
  getSummary, listExpenses, updateExpense,
} from './api.js';

const CURRENCY = 'USD'; // change to 'INR', 'EUR', ... as needed
const money = new Intl.NumberFormat(undefined, { style: 'currency', currency: CURRENCY });
const PAGE_SIZE = 10;
const COLORS = ['#0f6b63', '#c2410c', '#2f5d9e', '#8a6d1d', '#7a3e8c', '#4d7c0f', '#b4325a', '#5b6573'];

const label = (c) => c.charAt(0) + c.slice(1).toLowerCase();
const today = () => {
  const d = new Date();
  d.setMinutes(d.getMinutes() - d.getTimezoneOffset());
  return d.toISOString().slice(0, 10);
};
const emptyForm = (category) => ({ description: '', amount: '', category: category ?? 'FOOD', date: today() });

export default function Expenses({ email, onSignOut }) {
  const [categories, setCategories] = useState([]);
  const [filters, setFilters] = useState({ from: '', to: '', category: '' });
  const [page, setPage] = useState(0);
  const [data, setData] = useState({ content: [], totalElements: 0, totalPages: 0 });
  const [month, setMonth] = useState(today().slice(0, 7));
  const [summary, setSummary] = useState(null);
  const [form, setForm] = useState(emptyForm());
  const [editingId, setEditingId] = useState(null);
  const [error, setError] = useState('');

  const loadList = useCallback(async () => {
    try {
      const params = { page, size: PAGE_SIZE };
      if (filters.from) params.from = filters.from;
      if (filters.to) params.to = filters.to;
      if (filters.category) params.category = filters.category;
      setData(await listExpenses(params));
      setError('');
    } catch (err) {
      setError(errorMessage(err));
    }
  }, [page, filters]);

  const loadSummary = useCallback(async () => {
    try {
      setSummary(await getSummary(month));
    } catch (err) {
      setError(errorMessage(err));
    }
  }, [month]);

  useEffect(() => {
    getCategories().then((c) => {
      setCategories(c);
      setForm((f) => emptyForm(c[0] ?? f.category));
    }).catch((err) => setError(errorMessage(err)));
  }, []);
  useEffect(() => { loadList(); }, [loadList]);
  useEffect(() => { loadSummary(); }, [loadSummary]);

  const refresh = () => Promise.all([loadList(), loadSummary()]);

  const setFilter = (key) => (e) => {
    setFilters((f) => ({ ...f, [key]: e.target.value }));
    setPage(0);
  };
  const setField = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));

  async function submit(e) {
    e.preventDefault();
    const body = { ...form, amount: form.amount };
    try {
      if (editingId) await updateExpense(editingId, body);
      else await createExpense(body);
      cancelEdit();
      await refresh();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  function startEdit(x) {
    setEditingId(x.id);
    setForm({ description: x.description, amount: String(x.amount), category: x.category, date: x.date });
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function cancelEdit() {
    setEditingId(null);
    setForm(emptyForm(categories[0]));
  }

  async function remove(x) {
    if (!window.confirm(`Delete "${x.description}"?`)) return;
    try {
      await deleteExpense(x.id);
      // Deleting the last row of a page should step back one page.
      if (data.content.length === 1 && page > 0) setPage(page - 1);
      else await loadList();
      await loadSummary();
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <div className="shell">
      <header className="topbar">
        <h1>Expense Tracker</h1>
        <div className="who">
          <span className="muted">{email}</span>
          <button className="link" onClick={onSignOut}>Sign out</button>
        </div>
      </header>

      {error && <p className="error" role="alert">{error}</p>}

      <section className="panel" aria-labelledby="summary-h">
        <div className="panel-head">
          <h2 id="summary-h">Monthly summary</h2>
          <input type="month" value={month} onChange={(e) => e.target.value && setMonth(e.target.value)}
                 aria-label="Month" />
        </div>
        <Summary summary={summary} />
      </section>

      <section className="panel" aria-labelledby="form-h">
        <h2 id="form-h">{editingId ? 'Edit expense' : 'Add an expense'}</h2>
        <form className="expense-form" onSubmit={submit}>
          <label className="grow">Description
            <input value={form.description} onChange={setField('description')} maxLength={255} required />
          </label>
          <label>Amount
            <input type="number" step="0.01" min="0.01" value={form.amount} onChange={setField('amount')} required />
          </label>
          <label>Category
            <select value={form.category} onChange={setField('category')}>
              {categories.map((c) => <option key={c} value={c}>{label(c)}</option>)}
            </select>
          </label>
          <label>Date
            <input type="date" value={form.date} onChange={setField('date')} required />
          </label>
          <div className="actions">
            <button className="primary">{editingId ? 'Save changes' : 'Add expense'}</button>
            {editingId && <button type="button" onClick={cancelEdit}>Cancel</button>}
          </div>
        </form>
      </section>

      <section className="panel" aria-labelledby="list-h">
        <div className="panel-head">
          <h2 id="list-h">Expenses</h2>
          <div className="filters">
            <label>From <input type="date" value={filters.from} onChange={setFilter('from')} /></label>
            <label>To <input type="date" value={filters.to} onChange={setFilter('to')} /></label>
            <label>Category
              <select value={filters.category} onChange={setFilter('category')}>
                <option value="">All</option>
                {categories.map((c) => <option key={c} value={c}>{label(c)}</option>)}
              </select>
            </label>
            {(filters.from || filters.to || filters.category) && (
              <button className="link" onClick={() => { setFilters({ from: '', to: '', category: '' }); setPage(0); }}>
                Clear filters
              </button>
            )}
          </div>
        </div>

        {data.content.length === 0 ? (
          <p className="empty">No expenses match. Add one above, or widen the filters.</p>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr><th>Date</th><th>Description</th><th>Category</th><th className="num">Amount</th><th /></tr>
              </thead>
              <tbody>
                {data.content.map((x) => (
                  <tr key={x.id}>
                    <td>{x.date}</td>
                    <td>{x.description}</td>
                    <td>{label(x.category)}</td>
                    <td className="num">{money.format(x.amount)}</td>
                    <td className="row-actions">
                      <button className="link" onClick={() => startEdit(x)}>Edit</button>
                      <button className="link danger" onClick={() => remove(x)}>Delete</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="pager">
          <span className="muted">{data.totalElements} expense{data.totalElements === 1 ? '' : 's'}</span>
          <div>
            <button disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
            <span className="page-num">Page {data.totalPages === 0 ? 0 : page + 1} of {data.totalPages}</span>
            <button disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</button>
          </div>
        </div>
      </section>
    </div>
  );
}

function Summary({ summary }) {
  if (!summary) return <p className="muted">Loading…</p>;
  if (summary.count === 0) return <p className="empty">Nothing spent in this month yet.</p>;

  const rows = summary.byCategory.map((c) => ({ name: label(c.category), total: Number(c.total) }));
  return (
    <div className="summary">
      <div className="total">
        <span className="total-value">{money.format(summary.total)}</span>
        <span className="muted">across {summary.count} expense{summary.count === 1 ? '' : 's'}</span>
      </div>
      <div className="chart" role="img"
           aria-label={'Spending by category: ' + rows.map((r) => `${r.name} ${money.format(r.total)}`).join(', ')}>
        <ResponsiveContainer width="100%" height={Math.max(160, rows.length * 44)}>
          <BarChart data={rows} layout="vertical" margin={{ left: 8, right: 24 }}>
            <XAxis type="number" hide />
            <YAxis type="category" dataKey="name" width={110} tickLine={false} axisLine={false} />
            <Tooltip formatter={(v) => money.format(v)} cursor={{ fill: 'rgba(0,0,0,0.04)' }} />
            <Bar dataKey="total" radius={[0, 4, 4, 0]}>
              {rows.map((_, i) => <Cell key={i} fill={COLORS[i % COLORS.length]} />)}
            </Bar>
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}
