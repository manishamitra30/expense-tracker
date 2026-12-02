import { useCallback, useEffect, useState } from 'react';
import Login from './Login.jsx';
import Dashboard from './Dashboard.jsx';
import Expenses from './Expenses.jsx';
import Budgets from './Budgets.jsx';
import Recurring from './Recurring.jsx';
import Categories from './Categories.jsx';
import Settings from './Settings.jsx';
import ExpenseForm from './ExpenseForm.jsx';
import { ToastProvider } from './ui.jsx';
import { clearSession, getCategories, getSession, logout, saveSession } from './api.js';
import { effectiveTheme, setThemePref } from './theme.js';

const VIEWS = [
  { id: 'dashboard', label: 'Dashboard' },
  { id: 'transactions', label: 'Transactions' },
  { id: 'budgets', label: 'Budgets' },
  { id: 'recurring', label: 'Recurring' },
  { id: 'categories', label: 'Categories' },
];
const ALL_VIEWS = [...VIEWS.map((v) => v.id), 'settings'];

const viewFromHash = () => {
  const id = window.location.hash.replace(/^#\/?/, '');
  return ALL_VIEWS.includes(id) ? id : 'dashboard';
};

export default function App() {
  const [session, setSession] = useState(getSession);

  const signIn = (data) => {
    saveSession(data);
    setSession({ token: data.token, email: data.email });
  };

  const signOut = useCallback(async () => {
    await logout();
    clearSession();
    setSession(null);
  }, []);

  // api.js fires this when a request fails and the refresh token can't renew the session.
  useEffect(() => {
    const expired = () => { clearSession(); setSession(null); };
    window.addEventListener('auth:expired', expired);
    return () => window.removeEventListener('auth:expired', expired);
  }, []);

  return (
    <ToastProvider>
      {session ? <Shell email={session.email} onSignOut={signOut} onDeleted={() => { clearSession(); setSession(null); }} />
               : <Login onAuth={signIn} />}
    </ToastProvider>
  );
}

function Shell({ email, onSignOut, onDeleted }) {
  const [view, setView] = useState(viewFromHash);
  const [categories, setCategories] = useState([]);
  const [form, setForm] = useState(null);       // null | { mode: 'new' } | { mode: 'edit', expense }
  const [version, setVersion] = useState(0);    // bumped after any change so views reload their data
  const [preset, setPreset] = useState(null);   // filters handed to Transactions from the dashboard
  const [theme, setTheme] = useState(effectiveTheme);

  const reloadCategories = useCallback(() => getCategories().then(setCategories).catch(() => {}), []);
  const changed = useCallback(() => setVersion((v) => v + 1), []);

  useEffect(() => { reloadCategories(); }, [reloadCategories]);

  useEffect(() => {
    const onHash = () => setView(viewFromHash());
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  // Press N anywhere (outside form fields and dialogs) to add an entry.
  useEffect(() => {
    const onKey = (e) => {
      if (e.key.toLowerCase() !== 'n' || e.metaKey || e.ctrlKey || e.altKey) return;
      const t = e.target;
      if (t instanceof HTMLElement && (t.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(t.tagName))) return;
      if (document.querySelector('[aria-modal="true"]')) return;
      e.preventDefault();
      setForm({ mode: 'new' });
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);

  const go = (id) => { window.location.hash = `#/${id}`; };
  const drill = (filters) => { setPreset({ nonce: Date.now(), filters }); go('transactions'); };

  const toggleTheme = () => {
    const next = theme === 'dark' ? 'light' : 'dark';
    setThemePref(next);
    setTheme(next);
  };

  return (
    <div className="shell">
      <a className="skip-link" href="#main">Skip to content</a>
      <aside className="sidebar">
        <a className="brand" href="#/dashboard">Expense Tracker</a>
        <nav aria-label="Main" className="nav">
          {VIEWS.map((v) => (
            <a key={v.id} href={`#/${v.id}`} aria-current={view === v.id ? 'page' : undefined}>{v.label}</a>
          ))}
        </nav>
        <div className="side-foot">
          <button className="primary" onClick={() => setForm({ mode: 'new' })}>
            Add entry <kbd>N</kbd>
          </button>
          <div className="side-links">
            <a className="nav-link" href="#/settings" aria-current={view === 'settings' ? 'page' : undefined}>Settings</a>
            <button className="icon-btn" onClick={toggleTheme}
                    aria-label={theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme'}>
              {theme === 'dark' ? <SunIcon /> : <MoonIcon />}
            </button>
          </div>
          <div className="side-user">
            <span className="muted small" title={email}>{email}</span>
            <button className="link" onClick={onSignOut}>Sign out</button>
          </div>
        </div>
      </aside>

      <main id="main" className="page">
        {view === 'dashboard' && (
          <Dashboard version={version} onDrill={drill} onAdd={() => setForm({ mode: 'new' })} />
        )}
        {view === 'transactions' && (
          <Expenses
            version={version}
            categories={categories}
            preset={preset}
            onAdd={() => setForm({ mode: 'new' })}
            onEdit={(expense) => setForm({ mode: 'edit', expense })}
            onChanged={changed}
          />
        )}
        {view === 'budgets' && <Budgets categories={categories} />}
        {view === 'recurring' && <Recurring categories={categories} onChanged={changed} />}
        {view === 'categories' && <Categories categories={categories} reload={reloadCategories} onChanged={changed} />}
        {view === 'settings' && <Settings email={email} onDeleted={onDeleted} />}
      </main>

      {form && (
        <ExpenseForm
          mode={form.mode}
          expense={form.expense}
          categories={categories}
          onClose={() => setForm(null)}
          onSaved={changed}
        />
      )}
    </div>
  );
}

const iconProps = { width: 18, height: 18, viewBox: '0 0 24 24', fill: 'none', stroke: 'currentColor', strokeWidth: 2, strokeLinecap: 'round', strokeLinejoin: 'round', 'aria-hidden': true };
const SunIcon = () => (
  <svg {...iconProps}><circle cx="12" cy="12" r="4" /><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" /></svg>
);
const MoonIcon = () => (
  <svg {...iconProps}><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z" /></svg>
);
