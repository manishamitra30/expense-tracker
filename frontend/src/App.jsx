import { useEffect, useState } from 'react';
import Login from './Login.jsx';
import Expenses from './Expenses.jsx';

export default function App() {
  const [session, setSession] = useState(() => {
    const token = localStorage.getItem('token');
    return token ? { token, email: localStorage.getItem('email') ?? '' } : null;
  });

  const signIn = ({ token, email }) => {
    localStorage.setItem('token', token);
    localStorage.setItem('email', email);
    setSession({ token, email });
  };

  const signOut = () => {
    localStorage.removeItem('token');
    localStorage.removeItem('email');
    setSession(null);
  };

  // api.js fires this when the server rejects our token (e.g. it expired).
  useEffect(() => {
    window.addEventListener('auth:expired', signOut);
    return () => window.removeEventListener('auth:expired', signOut);
  }, []);

  return session ? <Expenses email={session.email} onSignOut={signOut} /> : <Login onAuth={signIn} />;
}
