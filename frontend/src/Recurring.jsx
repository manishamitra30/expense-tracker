import { useCallback, useEffect, useState } from 'react';
import { apiError, createRecurring, deleteRecurring, errorMessage, getRecurring, updateRecurring } from './api.js';
import { CategoryTag, ConfirmDialog, ErrorNote, Modal, Skeleton, useToast } from './ui.jsx';
import { formatDate, money, today } from './format.js';

const FREQUENCIES = { WEEKLY: 'Weekly', MONTHLY: 'Monthly', YEARLY: 'Yearly' };

export default function Recurring({ categories, onChanged }) {
  const toast = useToast();
  const [rules, setRules] = useState(null);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(null);   // null | { rule? }
  const [deleting, setDeleting] = useState(null);

  const load = useCallback(() => {
    return getRecurring()
      .then((r) => { setRules(r); setError(''); })
      .catch((err) => setError(errorMessage(err)));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function togglePause(rule) {
    try {
      await updateRecurring(rule.id, {
        description: rule.description, amount: rule.amount, type: rule.type,
        categoryId: rule.category.id, endDate: rule.endDate, active: !rule.active,
      });
      toast.push(rule.active ? `Paused “${rule.description}”` : `Resumed “${rule.description}”`);
      load();
    } catch (err) {
      toast.push(errorMessage(err), { tone: 'error' });
    }
  }

  async function confirmDelete() {
    try {
      await deleteRecurring(deleting.id);
      toast.push(`Deleted “${deleting.description}”. Past entries were kept.`);
      setDeleting(null);
      load();
      onChanged();
    } catch (err) {
      toast.push(errorMessage(err), { tone: 'error' });
      setDeleting(null);
    }
  }

  return (
    <div className="stack-lg">
      <div className="page-head">
        <h1>Recurring</h1>
        <button className="primary" onClick={() => setEditing({})}>Add recurring entry</button>
      </div>
      <p className="muted">Rent, subscriptions, salary. Entries are created automatically on each due date.</p>

      <ErrorNote>{error}</ErrorNote>

      <section className="panel" aria-label="Recurring entries">
        {!rules ? (
          <div className="stack"><Skeleton height={44} /><Skeleton height={44} /></div>
        ) : rules.length === 0 ? (
          <div className="empty">
            <p>Nothing recurring yet.</p>
            <button className="primary" onClick={() => setEditing({})}>Set up your first one</button>
          </div>
        ) : (
          <div className="table-wrap">
            <table className="responsive">
              <thead>
                <tr><th>Description</th><th>Category</th><th>Repeats</th><th>Next due</th><th className="num">Amount</th><th><span className="sr-only">Actions</span></th></tr>
              </thead>
              <tbody>
                {rules.map((r) => (
                  <tr key={r.id} className={r.active ? '' : 'muted-row'}>
                    <td data-label="Description">{r.description}{!r.active && <span className="tag">{r.endDate && r.nextDue > r.endDate ? 'Ended' : 'Paused'}</span>}</td>
                    <td data-label="Category"><CategoryTag category={r.category} /></td>
                    <td data-label="Repeats">{FREQUENCIES[r.frequency]}</td>
                    <td data-label="Next due">{r.active ? formatDate(r.nextDue) : 'None'}</td>
                    <td data-label="Amount" className={`num ${r.type === 'INCOME' ? 'income' : ''}`}>{r.type === 'INCOME' ? '+' : ''}{money(r.amount)}</td>
                    <td className="row-actions">
                      <button className="link" onClick={() => togglePause(r)}>{r.active ? 'Pause' : 'Resume'}<span className="sr-only"> {r.description}</span></button>
                      <button className="link" onClick={() => setEditing({ rule: r })}>Edit<span className="sr-only"> {r.description}</span></button>
                      <button className="link danger" onClick={() => setDeleting(r)}>Delete<span className="sr-only"> {r.description}</span></button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {editing && (
        <RuleForm
          rule={editing.rule}
          categories={categories}
          onClose={() => setEditing(null)}
          onSaved={() => { load(); onChanged(); toast.push(editing.rule ? 'Changes saved' : 'Recurring entry created'); }}
        />
      )}

      {deleting && (
        <ConfirmDialog
          title="Delete recurring entry?"
          message={`“${deleting.description}” will stop repeating. Entries it already created stay in your transactions.`}
          confirmLabel="Delete"
          danger
          onConfirm={confirmDelete}
          onCancel={() => setDeleting(null)}
        />
      )}
    </div>
  );
}

function RuleForm({ rule, categories, onClose, onSaved }) {
  const editing = !!rule;
  const [form, setForm] = useState(() => editing
    ? { description: rule.description, amount: String(rule.amount), type: rule.type, categoryId: String(rule.category.id), endDate: rule.endDate ?? '' }
    : { description: '', amount: '', type: 'EXPENSE', categoryId: String(categories[0]?.id ?? ''), frequency: 'MONTHLY', startDate: today(), endDate: '' });
  const [fieldErrors, setFieldErrors] = useState({});
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);

  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));
  const fieldError = (name) => fieldErrors[name] && <span className="field-error">{fieldErrors[name]}</span>;

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setFieldErrors({});
    setMessage('');
    try {
      if (editing) {
        await updateRecurring(rule.id, {
          description: form.description.trim(), amount: form.amount, type: form.type,
          categoryId: Number(form.categoryId), endDate: form.endDate || null, active: rule.active,
        });
      } else {
        await createRecurring({
          description: form.description.trim(), amount: form.amount, type: form.type,
          categoryId: Number(form.categoryId), frequency: form.frequency,
          startDate: form.startDate, endDate: form.endDate || null,
        });
      }
      onSaved();
      onClose();
    } catch (err) {
      const apiErr = apiError(err);
      setFieldErrors(apiErr.fields);
      setMessage(Object.keys(apiErr.fields).length ? '' : apiErr.message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal variant="drawer" title={editing ? 'Edit recurring entry' : 'New recurring entry'} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <div className="seg" role="group" aria-label="Entry type">
          <button type="button" aria-pressed={form.type === 'EXPENSE'} onClick={() => setForm((f) => ({ ...f, type: 'EXPENSE' }))}>Expense</button>
          <button type="button" aria-pressed={form.type === 'INCOME'} onClick={() => setForm((f) => ({ ...f, type: 'INCOME' }))}>Income</button>
        </div>
        <label>
          Description
          <input data-autofocus value={form.description} onChange={set('description')} maxLength={255} required />
          {fieldError('description')}
        </label>
        <div className="row-2">
          <label>
            Amount
            <input type="number" inputMode="decimal" step="0.01" min="0.01" value={form.amount} onChange={set('amount')} required />
            {fieldError('amount')}
          </label>
          <label>
            Category
            <select value={form.categoryId} onChange={set('categoryId')}>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.icon ? `${c.icon} ` : ''}{c.name}</option>)}
            </select>
          </label>
        </div>

        {editing ? (
          <p className="muted small">
            Repeats {FREQUENCIES[rule.frequency].toLowerCase()}, starting {formatDate(rule.startDate)}. The schedule can’t be changed; delete and recreate it to change that.
          </p>
        ) : (
          <div className="row-2">
            <label>
              Repeats
              <select value={form.frequency} onChange={set('frequency')}>
                {Object.entries(FREQUENCIES).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
              </select>
            </label>
            <label>
              Starts on
              <input type="date" value={form.startDate} onChange={set('startDate')} required />
              {fieldError('startDate')}
            </label>
          </div>
        )}

        <label>
          Ends on <span className="hint">(optional)</span>
          <input type="date" value={form.endDate} onChange={set('endDate')} />
        </label>

        {!editing && form.startDate && form.startDate < today() && (
          <p className="muted small">The start date is in the past, so entries for each missed date will be created right away.</p>
        )}

        <ErrorNote>{message}</ErrorNote>
        <div className="form-actions">
          <button className="primary" disabled={busy}>{editing ? 'Save changes' : 'Create'}</button>
          <button type="button" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}
