import { useRef, useState } from 'react';
import { createExpense, updateExpense, apiError } from './api.js';
import { ErrorNote, Modal, useToast } from './ui.jsx';
import { today } from './format.js';

const incomeCategory = (categories) => categories.find((c) => c.name.toLowerCase() === 'income');

/** Income defaults to the "Income" category; expenses default to the first non-income one. */
function defaultCategoryId(type, categories, current) {
  const income = incomeCategory(categories);
  if (type === 'INCOME') return (income ?? categories[0])?.id ?? '';
  if (current && current !== income?.id) return current;
  return (categories.find((c) => c !== income) ?? categories[0])?.id ?? '';
}

/** Slide-over for adding or editing a transaction. mode: 'new' | 'edit'. */
export default function ExpenseForm({ mode, expense, categories, onClose, onSaved }) {
  const editing = mode === 'edit';
  const toast = useToast();
  const descriptionRef = useRef(null);

  const [form, setForm] = useState(() =>
    editing
      ? {
          type: expense.type,
          description: expense.description,
          amount: String(expense.amount),
          categoryId: String(expense.category.id),
          date: expense.date,
        }
      : {
          type: 'EXPENSE',
          description: '',
          amount: '',
          categoryId: String(defaultCategoryId('EXPENSE', categories)),
          date: today(),
        }
  );
  const [fieldErrors, setFieldErrors] = useState({});
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);

  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));

  function setType(type) {
    setForm((f) => ({
      ...f,
      type,
      categoryId: editing ? f.categoryId : String(defaultCategoryId(type, categories, Number(f.categoryId))),
    }));
  }

  async function submit(addAnother) {
    setBusy(true);
    setFieldErrors({});
    setMessage('');
    const body = {
      type: form.type,
      description: form.description.trim(),
      amount: form.amount,
      categoryId: Number(form.categoryId),
      date: form.date,
    };
    try {
      if (editing) await updateExpense(expense.id, body);
      else await createExpense(body);
      onSaved();
      toast.push(editing ? 'Changes saved' : form.type === 'INCOME' ? 'Income added' : 'Expense added');
      if (addAnother && !editing) {
        setForm((f) => ({ ...f, description: '', amount: '' }));
        descriptionRef.current?.focus();
      } else {
        onClose();
      }
    } catch (err) {
      const e = apiError(err);
      setFieldErrors(e.fields);
      setMessage(Object.keys(e.fields).length ? '' : e.message);
    } finally {
      setBusy(false);
    }
  }

  const fieldError = (name) => fieldErrors[name] && <span className="field-error">{fieldErrors[name]}</span>;

  return (
    <Modal variant="drawer" title={editing ? 'Edit entry' : 'New entry'} onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); submit(false); }}>
        <div className="seg" role="group" aria-label="Entry type">
          <button type="button" aria-pressed={form.type === 'EXPENSE'} onClick={() => setType('EXPENSE')}>Expense</button>
          <button type="button" aria-pressed={form.type === 'INCOME'} onClick={() => setType('INCOME')}>Income</button>
        </div>

        <label>
          Description
          <input ref={descriptionRef} data-autofocus value={form.description} onChange={set('description')}
                 maxLength={255} required />
          {fieldError('description')}
        </label>

        <div className="row-2">
          <label>
            Amount
            <input type="number" inputMode="decimal" step="0.01" min="0.01" value={form.amount}
                   onChange={set('amount')} required />
            {fieldError('amount')}
          </label>
          <label>
            Date
            <input type="date" value={form.date} onChange={set('date')} required />
            {fieldError('date')}
          </label>
        </div>

        <label>
          Category
          <select value={form.categoryId} onChange={set('categoryId')} required>
            {categories.map((c) => (
              <option key={c.id} value={c.id}>{c.icon ? `${c.icon} ` : ''}{c.name}</option>
            ))}
          </select>
          {fieldError('categoryId')}
        </label>

        <ErrorNote>{message}</ErrorNote>

        <div className="form-actions">
          <button className="primary" disabled={busy}>{editing ? 'Save changes' : 'Save'}</button>
          {!editing && (
            <button type="button" disabled={busy} onClick={() => submit(true)}>Save and add another</button>
          )}
          <button type="button" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}
