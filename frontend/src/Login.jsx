import { useState } from 'react';
import { login, register, errorMessage } from './api.js';
import { ErrorNote } from './ui.jsx';

export default function Login({ onAuth }) {
  const [mode, setMode] = useState('login'); // 'login' | 'register'
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const isRegister = mode === 'register';

  async function submit(e) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      const data = await (isRegister ? register : login)(email, password);
      onAuth(data);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth">
      <form className="auth-card" onSubmit={submit}>
        <h1>{isRegister ? 'Create your account' : 'Sign in to Expense Tracker'}</h1>
        <p className="muted">
          {isRegister ? 'Start tracking where your money goes.' : 'Welcome back.'}
        </p>

        <label>
          Email
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)}
                 autoComplete="email" required autoFocus />
        </label>

        <label>
          Password
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)}
                 autoComplete={isRegister ? 'new-password' : 'current-password'}
                 minLength={isRegister ? 8 : undefined} required />
          {isRegister && <span className="hint">At least 8 characters.</span>}
        </label>

        <ErrorNote>{error}</ErrorNote>

        <button className="primary" disabled={busy}>
          {busy ? 'Please wait…' : isRegister ? 'Create account' : 'Sign in'}
        </button>

        <button type="button" className="link" onClick={() => { setMode(isRegister ? 'login' : 'register'); setError(''); }}>
          {isRegister ? 'I already have an account' : 'Create an account'}
        </button>
      </form>
    </main>
  );
}
