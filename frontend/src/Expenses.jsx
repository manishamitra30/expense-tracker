import { useCallback, useEffect, useMemo, useState } from 'react';
import { createExpense, deleteExpense, errorMessage, exportExpenses, listExpenses } from './api.js';
import ImportDialog, { downloadBlob } from './ImportDialog.jsx';
import { CategoryTag, ErrorNote, Skeleton, useDebounce, useToast } from './ui.jsx';
import { currentMonth, daysAgo, formatDate, money, monthRange, today } from './format.js';

const PAGE_SIZE = 10;
const EMPTY = { q: '', from: '', to: '', categoryId: '', type: '', min: '', max: '' };

const DATE_PRESETS = [
  { id: 'month', label: 'This month', range: () => monthRange(currentMonth()) },
  { id: '30', label: 'Last 30 days', range: () => ({ from: daysAgo(29), to: today() }) },
  { id: 'year', label: 'This year', range: () => ({ from: `${new Date().getFullYear()}-01-01`, to: `${new Date().getFullYear()}-12-31` }) },
  { id: 'all', label: 'All time', range: () => ({ from: '', to: '' }) },
];

const SORT_OPTIONS = [
  { value: 'date:desc', label: 'Newest first' },
  { value: 'date:asc', label: 'Oldest first' },
  { value: 'amount:desc', label: 'Highest amount' },
  { value: 'amount:asc', label: 'Lowest amount' },
  { value: 'description:asc', label: 'Description A to Z' },
  { value: 'category:asc', label: 'Category A to Z' },
];

export default function Expenses({ version, categories, preset, onAdd, onEdit, onChanged }) {
  const toast = useToast();
  const [filters, setFilters] = useState(EMPTY);
  const [sort, setSort] = useState({ key: 'date', dir: 'desc' });
  const [page, setPage] = useState(0);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [importing, setImporting] = useState(false);

  const q = useDebounce(filters.q, 300);

  // Filters handed over by clicking a category on the dashboard.
  useEffect(() => {
    if (preset) {
      setFilters({ ...EMPTY, ...preset.filters });
      setPage(0);
    }
  }, [preset]);

  const filterParams = useMemo(() => {
    const p = {};
    if (q.trim()) p.q = q.trim();
    if (filters.from) p.from = filters.from;
    if (filters.to) p.to = filters.to;
    if (filters.categoryId) p.categoryId = filters.categoryId;
    if (filters.type) p.type = filters.type;
    if (filters.min) p.minAmount = filters.min;
    if (filters.max) p.maxAmount = filters.max;
    return p;
  }, [q, filters.from, filters.to, filters.categoryId, filters.type, filters.min, filters.max]);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    listExpenses({ ...filterParams, page, size: PAGE_SIZE, sort: sort.key, dir: sort.dir })
      .then((d) => { if (alive) { setData(d); setError(''); } })
      .catch((err) => alive && setError(errorMessage(err)))
      .finally(() => alive && setLoading(false));
    return () => { alive = false; };
  }, [filterParams, page, sort, version]);

  // Deleting the last row on a page steps back one page.
  useEffect(() => {
    if (data && data.content.length === 0 && page > 0) setPage(page - 1);
  }, [data, page]);

  const update = (patch) => { setFilters((f) => ({ ...f, ...patch })); setPage(0); };
  const toggleSort = (key) => {
    setSort((s) => (s.key === key ? { key, dir: s.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: key === 'date' || key === 'amount' ? 'desc' : 'asc' }));
    setPage(0);
  };

  const activePreset = DATE_PRESETS.find((p) => {
    const r = p.range();
    return r.from === filters.from && r.to === filters.to;
  })?.id;

  // Removable chips for every active filter.
  const chips = [];
  if (filters.q) chips.push({ key: 'q', label: `Search: ${filters.q}`, clear: { q: '' } });
  if (filters.from || filters.to) {
    const label = filters.from && filters.to ? `${formatDate(filters.from)} to ${formatDate(filters.to)}`
      : filters.from ? `From ${formatDate(filters.from)}` : `Until ${formatDate(filters.to)}`;
    chips.push({ key: 'date', label, clear: { from: '', to: '' } });
  }
  if (filters.categoryId) {
    chips.push({ key: 'category', label: categories.find((c) => String(c.id) === filters.categoryId)?.name ?? 'Category', clear: { categoryId: '' } });
  }
  if (filters.type) chips.push({ key: 'type', label: filters.type === 'INCOME' ? 'Income only' : 'Expenses only', clear: { type: '' } });
  if (filters.min || filters.max) {
    const label = filters.min && filters.max ? `${money(filters.min)} to ${money(filters.max)}`
      : filters.min ? `At least ${money(filters.min)}` : `At most ${money(filters.max)}`;
    chips.push({ key: 'amount', label, clear: { min: '', max: '' } });
  }

  async function remove(x) {
    try {
      await deleteExpense(x.id);
    } catch (err) {
      toast.push(errorMessage(err), { tone: 'error' });
      return;
    }
    onChanged();
    toast.push(`Deleted “${x.description}”`, {
      actionLabel: 'Undo',
      onAction: async () => {
        try {
          await createExpense({ description: x.description, amount: x.amount, type: x.type, categoryId: x.category.id, date: x.date });
          onChanged();
          toast.push('Entry restored');
        } catch (err) {
          toast.push(errorMessage(err), { tone: 'error' });
        }
      },
    });
  }

  async function exportCsv() {
    try {
      downloadBlob(await exportExpenses(filterParams), `expenses-${today()}.csv`);
    } catch (err) {
      toast.push(errorMessage(err), { tone: 'error' });
    }
  }

  const sortHeader = (key, label, className) => (
    <th className={className} aria-sort={sort.key === key ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'}>
      <button className="sort-btn" onClick={() => toggleSort(key)}>
        {label}<span aria-hidden="true">{sort.key === key ? (sort.dir === 'asc' ? ' ▲' : ' ▼') : ''}</span>
      </button>
    </th>
  );

  const rows = data?.content ?? [];
  const total = data?.totalElements ?? 0;
  const pages = data?.totalPages ?? 0;
  const goToPage = useCallback((n) => setPage(n), []);

  return (
    <div className="stack-lg">
      <div className="page-head">
        <h1>Transactions</h1>
        <div className="head-actions">
          <button onClick={() => setImporting(true)}>Import CSV</button>
          <button onClick={exportCsv} disabled={total === 0}>Export CSV</button>
          <button className="primary" onClick={onAdd}>Add entry</button>
        </div>
      </div>

      <ErrorNote>{error}</ErrorNote>

      <section className="panel" aria-label="Filters">
        <div className="filters">
          <label className="grow">
            Search
            <input type="search" placeholder="Search descriptions" value={filters.q}
                   onChange={(e) => update({ q: e.target.value })} />
          </label>
          <label>
            Category
            <select value={filters.categoryId} onChange={(e) => update({ categoryId: e.target.value })}>
              <option value="">All categories</option>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </label>
          <label>
            Type
            <select value={filters.type} onChange={(e) => update({ type: e.target.value })}>
              <option value="">Expenses and income</option>
              <option value="EXPENSE">Expenses</option>
              <option value="INCOME">Income</option>
            </select>
          </label>
          <label className="narrow">
            Min amount
            <input type="number" min="0" step="0.01" value={filters.min} onChange={(e) => update({ min: e.target.value })} />
          </label>
          <label className="narrow">
            Max amount
            <input type="number" min="0" step="0.01" value={filters.max} onChange={(e) => update({ max: e.target.value })} />
          </label>
        </div>

        <div className="filters">
          <div className="seg" role="group" aria-label="Date range">
            {DATE_PRESETS.map((p) => (
              <button key={p.id} aria-pressed={activePreset === p.id} onClick={() => update(p.range())}>{p.label}</button>
            ))}
          </div>
          <label className="narrow">
            From
            <input type="date" value={filters.from} onChange={(e) => update({ from: e.target.value })} />
          </label>
          <label className="narrow">
            To
            <input type="date" value={filters.to} onChange={(e) => update({ to: e.target.value })} />
          </label>
          <label className="sort-select">
            Sort by
            <select value={`${sort.key}:${sort.dir}`}
                    onChange={(e) => { const [key, dir] = e.target.value.split(':'); setSort({ key, dir }); setPage(0); }}>
              {SORT_OPTIONS.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
        </div>

        {chips.length > 0 && (
          <ul className="chips" aria-label="Active filters">
            {chips.map((c) => (
              <li key={c.key} className="chip">
                <span>{c.label}</span>
                <button aria-label={`Remove filter: ${c.label}`} onClick={() => update(c.clear)}>×</button>
              </li>
            ))}
            <li><button className="link" onClick={() => { setFilters(EMPTY); setPage(0); }}>Clear all</button></li>
          </ul>
        )}
      </section>

      <section className={`panel ${loading ? 'is-loading' : ''}`} aria-label="Transactions">
        {!data ? (
          <div className="stack"><Skeleton height={40} /><Skeleton height={40} /><Skeleton height={40} /><Skeleton height={40} /></div>
        ) : rows.length === 0 ? (
          <div className="empty">
            <p>{chips.length ? 'Nothing matches these filters.' : 'No entries yet.'}</p>
            {chips.length
              ? <button className="link" onClick={() => { setFilters(EMPTY); setPage(0); }}>Clear all filters</button>
              : <button className="primary" onClick={onAdd}>Add your first entry</button>}
          </div>
        ) : (
          <div className="table-wrap">
            <table className="responsive">
              <thead>
                <tr>
                  {sortHeader('date', 'Date')}
                  {sortHeader('description', 'Description')}
                  {sortHeader('category', 'Category')}
                  {sortHeader('amount', 'Amount', 'num')}
                  <th><span className="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody>
                {rows.map((x) => (
                  <tr key={x.id}>
                    <td data-label="Date">{formatDate(x.date)}</td>
                    <td data-label="Description">
                      {x.description}
                      {x.recurring && <span className="tag">Repeats</span>}
                    </td>
                    <td data-label="Category"><CategoryTag category={x.category} /></td>
                    <td data-label="Amount" className={`num ${x.type === 'INCOME' ? 'income' : ''}`}>
                      {x.type === 'INCOME' ? '+' : ''}{money(x.amount)}
                    </td>
                    <td className="row-actions">
                      <button className="link" onClick={() => onEdit(x)}>Edit<span className="sr-only"> {x.description}</span></button>
                      <button className="link danger" onClick={() => remove(x)}>Delete<span className="sr-only"> {x.description}</span></button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="pager">
          <span className="muted">{total} {total === 1 ? 'entry' : 'entries'}</span>
          <div>
            <button disabled={page === 0} onClick={() => goToPage(page - 1)}>Previous</button>
            <span className="page-num">Page {pages === 0 ? 0 : page + 1} of {pages}</span>
            <button disabled={page + 1 >= pages} onClick={() => goToPage(page + 1)}>Next</button>
          </div>
        </div>
      </section>

      {importing && <ImportDialog onClose={() => setImporting(false)} onImported={onChanged} />}
    </div>
  );
}
