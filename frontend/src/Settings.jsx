import { useState } from 'react';
import { changePassword, deleteAccount, errorMessage } from './api.js';
import { ErrorNote, Modal, useToast } from './ui.jsx';
import { getThemePref, setThemePref } from './theme.js';

export default function Settings({ email, onDeleted }) {
  const toast = useToast();
  const [pref, setPref] = useState(getThemePref);
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [deleting, setDeleting] = useState(false);

  const chooseTheme = (value) => { setThemePref(value); setPref(value); };

  async function submitPassword(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await changePassword(current, next);
      setCurrent('');
      setNext('');
      toast.push('Password changed. Other devices have been signed out.');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="stack-lg narrow-page">
      <div className="page-head"><h1>Settings</h1></div>
      <p className="muted">Signed in as <strong>{email}</strong></p>

      <section className="panel" aria-labelledby="appearance-h">
        <h2 id="appearance-h">Appearance</h2>
        <div className="seg" role="radiogroup" aria-label="Theme">
          {[['system', 'Match system'], ['light', 'Light'], ['dark', 'Dark']].map(([value, label]) => (
            <button key={value} role="radio" aria-checked={pref === value}
                    onClick={() => chooseTheme(value)}>{label}</button>
          ))}
        </div>
      </section>

      <section className="panel" aria-labelledby="password-h">
        <h2 id="password-h">Change password</h2>
        <form className="stack" onSubmit={submitPassword}>
          <label>
            Current password
            <input type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} required />
          </label>
          <label>
            New password
            <input type="password" autoComplete="new-password" minLength={8} value={next} onChange={(e) => setNext(e.target.value)} required />
            <span className="hint">At least 8 characters.</span>
          </label>
          <ErrorNote>{error}</ErrorNote>
          <div className="form-actions"><button className="primary" disabled={busy}>Update password</button></div>
        </form>
      </section>

      <section className="panel danger-zone" aria-labelledby="danger-h">
        <h2 id="danger-h">Delete account</h2>
        <p className="muted">Permanently deletes your account, transactions, categories, budgets and recurring entries. This can’t be undone.</p>
        <div className="form-actions"><button className="danger-btn" onClick={() => setDeleting(true)}>Delete my account</button></div>
      </section>

      {deleting && <DeleteDialog onClose={() => setDeleting(false)} onDeleted={onDeleted} />}
    </div>
  );
}

function DeleteDialog({ onClose, onDeleted }) {
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await deleteAccount(password);
      onDeleted();
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  return (
    <Modal title="Delete your account?" onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <p>Enter your password to confirm. Everything will be deleted straight away.</p>
        <label>
          Password
          <input data-autofocus type="password" autoComplete="current-password" value={password}
                 onChange={(e) => setPassword(e.target.value)} required />
        </label>
        <ErrorNote>{error}</ErrorNote>
        <div className="form-actions">
          <button className="danger-btn" disabled={busy}>Delete everything</button>
          <button type="button" onClick={onClose}>Cancel</button>
        </div>
      </form>
    </Modal>
  );
}
