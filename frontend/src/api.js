import axios from 'axios';

const api = axios.create({ baseURL: import.meta.env.VITE_API_URL ?? '/api' });

// Attach the JWT to every request.
api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

// An expired/invalid token on a protected call means "log in again".
api.interceptors.response.use(
  (res) => res,
  (err) => {
    const isAuthCall = err.config?.url?.startsWith('/auth');
    if (err.response?.status === 401 && !isAuthCall) {
      window.dispatchEvent(new Event('auth:expired'));
    }
    return Promise.reject(err);
  }
);

// ---- auth ----
export const register = (email, password) =>
  api.post('/auth/register', { email, password }).then((r) => r.data);
export const login = (email, password) =>
  api.post('/auth/login', { email, password }).then((r) => r.data);

// ---- expenses ----
export const listExpenses = (params) =>
  api.get('/expenses', { params }).then((r) => r.data);
export const getCategories = () => api.get('/expenses/categories').then((r) => r.data);
export const getSummary = (month) =>
  api.get('/expenses/summary', { params: { month } }).then((r) => r.data);
export const createExpense = (body) => api.post('/expenses', body).then((r) => r.data);
export const updateExpense = (id, body) => api.put(`/expenses/${id}`, body).then((r) => r.data);
export const deleteExpense = (id) => api.delete(`/expenses/${id}`);

/** Turns an API error into a user-facing message, including per-field details. */
export function errorMessage(err) {
  const data = err.response?.data;
  if (!data) return 'Could not reach the server. Check that the API is running.';
  const fields = data.fieldErrors ? Object.entries(data.fieldErrors) : [];
  if (fields.length) return fields.map(([f, m]) => `${f}: ${m}`).join(' · ');
  return data.message ?? 'Something went wrong. Try again.';
}
