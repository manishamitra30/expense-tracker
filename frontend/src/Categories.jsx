import { useState } from 'react';
import { apiError, createCategory, deleteCategory, errorMessage, updateCategory } from './api.js';
import { CategoryTag, ErrorNote, Modal, useToast } from './ui.jsx';

const SWATCHES = ['#D55E00', '#0072B2', '#009E73', '#A6761D', '#CC79A7', '#9B5DC4', '#5B7083', '#8A94A0', '#1B7F5C', '#B42318', '#0F766E', '#4D7C0F'];
const ICONS = ['🍜', '🚌', '🏠', '💡', '🎬', '🩺', '🛒', '📦', '💰', '🎓', '✈️', '🐾', '🎁', '☕', '💪', '📱'];

export default function Categories({ categories, reload, onChanged }) {
  const toast = useToast();
  const [editing, setEditing] = useState(null);     // null | { category? }
  const [reassigning, setReassigning] = useState(null);

  async function remove(category) {
    try {
      await deleteCategory(category.id);
      toast.push(`Deleted ${category.name}`);
      reload();
    } catch (err) {
      if (err.response?.status === 409) setReassigning({ category, message: err.response.data.message });
      else toast.push(errorMessage(err), { tone: 'error' });
    }
  }

  return (
    <div className="stack-lg">
      <div className="page-head">
        <h1>Categories</h1>
        <button className="primary" onClick={() => setEditing({})}>Add category</button>
      </div>

      <section className="panel" aria-label="Categories">
        <ul className="plain-list divided">
          {categories.map((c) => (
            <li key={c.id} className="category-row">
              <CategoryTag category={c} />
              <span className="row-actions">
                <button className="link" onClick={() => setEditing({ category: c })}>Edit<span className="sr-only"> {c.name}</span></button>
                <button className="link danger" onClick={() => remove(c)}>Delete<span className="sr-only"> {c.name}</span></button>
              </span>
            </li>
          ))}
        </ul>
      </section>

      {editing && (
        <CategoryForm
          category={editing.category}
          onClose={() => setEditing(null)}
          onSaved={() => { reload(); onChanged(); toast.push(editing.category ? 'Category updated' : 'Category added'); }}
        />
      )}

      {reassigning && (
        <ReassignDialog
          category={reassigning.category}
          message={reassigning.message}
          others={categories.filter((c) => c.id !== reassigning.category.id)}
          onClose={() => setReassigning(null)}
          onDone={() => { reload(); onChanged(); toast.push(`Deleted ${reassigning.category.name} and moved its entries`); }}
        />
      )}
    </div>
  );
}

function CategoryForm({ category, onClose, onSaved }) {
  const editing = !!category;
  const [name, setName] = useState(category?.name ?? '');
  const [color, setColor] = useState(category?.color ?? SWATCHES[0]);
  const [icon, setIcon] = useState(category?.icon ?? '');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    const body = { name: name.trim(), color, icon: icon.trim() || null };
    try {
      if (editing) await updateCategory(category.id, body);
      else await createCategory(body);
      onSaved();
      onClose();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal title={editing ? 'Edit category' : 'New category'} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <label>
          Name
          <input data-autofocus value={name} onChange={(e) => setName(e.target.value)} maxLength={40} required />
        </label>

        <fieldset>
          <legend>Colour</legend>
          <div className="swatches">
            {SWATCHES.map((c) => (
              <button type="button" key={c} className="swatch" style={{ background: c }}
                      aria-label={`Colour ${c}`} aria-pressed={color.toLowerCase() === c.toLowerCase()}
                      onClick={() => setColor(c)} />
            ))}
            <label className="swatch-custom">
              <span className="sr-only">Custom colour</span>
              <input type="color" value={color} onChange={(e) => setColor(e.target.value.toUpperCase())} />
            </label>
          </div>
        </fieldset>

        <fieldset>
          <legend>Icon <span className="hint">(optional)</span></legend>
          <div className="swatches">
            {ICONS.map((i) => (
              <button type="button" key={i} className="icon-choice" aria-pressed={icon === i}
                      aria-label={`Icon ${i}`} onClick={() => setIcon(icon === i ? '' : i)}>{i}</button>
            ))}
          </div>
        </fieldset>

        <p className="preview-line">Preview: <CategoryTag category={{ name: name || 'Category', color, icon }} /></p>

        <ErrorNote>{error}</ErrorNote>
        <div className="form-actions">
          <button className="primary" disabled={busy}>{editing ? 'Save changes' : 'Add category'}</button>
          <button type="button" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}

function ReassignDialog({ category, message, others, onClose, onDone }) {
  const [target, setTarget] = useState(String(others[0]?.id ?? ''));
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function confirm() {
    setBusy(true);
    setError('');
    try {
      await deleteCategory(category.id, Number(target));
      onDone();
      onClose();
    } catch (err) {
      setError(apiError(err).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal title={`Delete ${category.name}?`} onClose={onClose}>
      <div className="stack">
        <p>{message}</p>
        <label>
          Move them to
          <select data-autofocus value={target} onChange={(e) => setTarget(e.target.value)}>
            {others.map((c) => <option key={c.id} value={c.id}>{c.icon ? `${c.icon} ` : ''}{c.name}</option>)}
          </select>
        </label>
        <p className="muted small">Any budget set on {category.name} is deleted with it.</p>
        <ErrorNote>{error}</ErrorNote>
        <div className="form-actions">
          <button className="danger-btn" disabled={busy || !target} onClick={confirm}>Move entries and delete</button>
          <button onClick={onClose}>Cancel</button>
        </div>
      </div>
    </Modal>
  );
}
