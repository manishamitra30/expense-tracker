import { useCallback, useEffect, useState } from 'react';
import { apiError, deleteBudget, errorMessage, getBudgets, saveBudget } from './api.js';
import { BudgetMeter, CategoryTag, ErrorNote, Modal, MonthSwitcher, Skeleton, useToast } from './ui.jsx';
import { currentMonth, money } from './format.js';

export default function Budgets({ categories }) {
  const toast = useToast();
  const [month, setMonth] = useState(currentMonth());
  const [budgets, setBudgets] = useState(null);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(null); // null | { budget? }

  const load = useCallback(() => {
    return getBudgets(month)
      .then((b) => { setBudgets(b); setError(''); })
      .catch((err) => setError(errorMessage(err)));
  }, [month]);

  useEffect(() => { setBudgets(null); load(); }, [load]);

  async function remove(b) {
    try {
      await deleteBudget(b.id);
    } catch (err) {
      toast.push(errorMessage(err), { tone: 'error' });
      return;
    }
    load();
    toast.push(`Removed the ${b.category.name} budget`, {
      actionLabel: 'Undo',
      onAction: async () => {
        try { await saveBudget(b.category.id, b.monthlyLimit); load(); }
        catch (err) { toast.push(errorMessage(err), { tone: 'error' }); }
      },
    });
  }

  const totalLimit = (budgets ?? []).reduce((sum, b) => sum + Number(b.monthlyLimit), 0);
  const totalSpent = (budgets ?? []).reduce((sum, b) => sum + Number(b.spent), 0);
  const available = categories.filter((c) => !(budgets ?? []).some((b) => b.category.id === c.id));

  return (
    <div className="stack-lg">
      <div className="page-head">
        <h1>Budgets</h1>
        <div className="head-actions">
          <MonthSwitcher value={month} onChange={setMonth} />
          <button className="primary" disabled={!budgets || available.length === 0} onClick={() => setEditing({})}>
            Add budget
          </button>
        </div>
      </div>

      <ErrorNote>{error}</ErrorNote>

      {budgets && budgets.length > 0 && (
        <section className="panel" aria-label="Total across budgets">
          <BudgetMeter spent={totalSpent} limit={totalLimit} />
          <p className="muted small">Total across {budgets.length} {budgets.length === 1 ? 'budget' : 'budgets'}. Each limit applies to every month.</p>
        </section>
      )}

      <section className="panel" aria-label="Budgets">
        {!budgets ? (
          <div className="stack"><Skeleton height={52} /><Skeleton height={52} /></div>
        ) : budgets.length === 0 ? (
          <div className="empty">
            <p>No budgets yet. Pick a category and a monthly limit, and you’ll see how much of it you’ve used.</p>
            <button className="primary" onClick={() => setEditing({})}>Create your first budget</button>
          </div>
        ) : (
          <ul className="plain-list divided">
            {budgets.map((b) => (
              <li key={b.id} className="budget-row">
                <div className="budget-head">
                  <CategoryTag category={b.category} />
                  <span className="row-actions">
                    <button className="link" onClick={() => setEditing({ budget: b })}>Edit<span className="sr-only"> {b.category.name} budget</span></button>
                    <button className="link danger" onClick={() => remove(b)}>Remove<span className="sr-only"> {b.category.name} budget</span></button>
                  </span>
                </div>
                <BudgetMeter spent={b.spent} limit={b.monthlyLimit} />
              </li>
            ))}
          </ul>
        )}
      </section>

      {editing && (
        <BudgetDialog
          budget={editing.budget}
          choices={editing.budget ? [editing.budget.category] : available}
          onClose={() => setEditing(null)}
          onSaved={() => { load(); toast.push('Budget saved'); }}
        />
      )}
    </div>
  );
}

function BudgetDialog({ budget, choices, onClose, onSaved }) {
  const [categoryId, setCategoryId] = useState(String(budget?.category.id ?? choices[0]?.id ?? ''));
  const [limit, setLimit] = useState(budget ? String(budget.monthlyLimit) : '');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await saveBudget(Number(categoryId), limit);
      onSaved();
      onClose();
    } catch (err) {
      const { message, fields } = apiError(err);
      setError(fields.monthlyLimit ? `Monthly limit ${fields.monthlyLimit}` : message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal title={budget ? `Edit ${budget.category.name} budget` : 'New budget'} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <label>
          Category
          <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)} disabled={!!budget}>
            {choices.map((c) => <option key={c.id} value={c.id}>{c.icon ? `${c.icon} ` : ''}{c.name}</option>)}
          </select>
        </label>
        <label>
          Monthly limit
          <input data-autofocus type="number" step="0.01" min="0.01" value={limit}
                 onChange={(e) => setLimit(e.target.value)} required />
          {limit && Number(limit) > 0 && <span className="hint">Up to {money(limit)} a month</span>}
        </label>
        <ErrorNote>{error}</ErrorNote>
        <div className="form-actions">
          <button className="primary" disabled={busy}>Save budget</button>
          <button type="button" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}
