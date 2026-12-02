import axios from 'axios';

const baseURL = import.meta.env.VITE_API_URL ?? '/api';
const api = axios.create({ baseURL });

// ---------- session storage ----------
export function getSession() {
  const token = localStorage.getItem('token');
  return token ? { token, email: localStorage.getItem('email') ?? '' } : null;
}

export function saveSession({ token, refreshToken, email }) {
  localStorage.setItem('token', token);
  localStorage.setItem('refreshToken', refreshToken);
  localStorage.setItem('email', email);
}

export function clearSession() {
  ['token', 'refreshToken', 'email'].forEach((k) => localStorage.removeItem(k));
}

// ---------- interceptors ----------
api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

// Access tokens are short-lived. On a 401 we trade the refresh token for a new pair and retry once.
// Concurrent requests share a single refresh, because refresh tokens are single-use.
let refreshing = null;

async function refreshSession() {
  const refreshToken = localStorage.getItem('refreshToken');
  if (!refreshToken) throw new Error('No refresh token');
  // Plain axios (not `api`) so this call can't trigger the interceptor again.
  const { data } = await axios.post(`${baseURL}/auth/refresh`, { refreshToken });
  saveSession(data);
  return data.token;
}

api.interceptors.response.use(
  (res) => res,
  async (err) => {
    const original = err.config;
    const isAuthCall = original?.url?.startsWith('/auth');
    if (err.response?.status === 401 && original && !isAuthCall && !original._retried) {
      original._retried = true;
      try {
        refreshing ??= refreshSession().finally(() => { refreshing = null; });
        const token = await refreshing;
        original.headers.Authorization = `Bearer ${token}`;
        return api(original);
      } catch {
        window.dispatchEvent(new Event('auth:expired'));
      }
    }
    return Promise.reject(err);
  }
);

// ---------- errors ----------
/** { message, fields } where fields maps a request property to its validation message. */
export function apiError(err) {
  const data = err.response?.data;
  if (!data || typeof data !== 'object') {
    return { message: 'Could not reach the server. Check that the API is running.', fields: {} };
  }
  return { message: data.message ?? 'Something went wrong. Try again.', fields: data.fieldErrors ?? {} };
}

export function errorMessage(err) {
  const { message, fields } = apiError(err);
  const entries = Object.entries(fields);
  return entries.length ? entries.map(([field, msg]) => `${field}: ${msg}`).join(', ') : message;
}

// ---------- auth & account ----------
export const register = (email, password) => api.post('/auth/register', { email, password }).then((r) => r.data);
export const login = (email, password) => api.post('/auth/login', { email, password }).then((r) => r.data);
export const logout = () => {
  const refreshToken = localStorage.getItem('refreshToken');
  return refreshToken ? api.post('/auth/logout', { refreshToken }).catch(() => {}) : Promise.resolve();
};
export const changePassword = (currentPassword, newPassword) =>
  api.post('/account/password', { currentPassword, newPassword });
export const deleteAccount = (password) => api.delete('/account', { data: { password } });

// ---------- categories ----------
export const getCategories = () => api.get('/categories').then((r) => r.data);
export const createCategory = (body) => api.post('/categories', body).then((r) => r.data);
export const updateCategory = (id, body) => api.put(`/categories/${id}`, body).then((r) => r.data);
export const deleteCategory = (id, reassignTo) =>
  api.delete(`/categories/${id}`, { params: reassignTo ? { reassignTo } : {} });

// ---------- expenses ----------
export const listExpenses = (params) => api.get('/expenses', { params }).then((r) => r.data);
export const createExpense = (body) => api.post('/expenses', body).then((r) => r.data);
export const updateExpense = (id, body) => api.put(`/expenses/${id}`, body).then((r) => r.data);
export const deleteExpense = (id) => api.delete(`/expenses/${id}`);
export const getSummary = (month) => api.get('/expenses/summary', { params: { month } }).then((r) => r.data);
export const getTrend = (months, to) => api.get('/expenses/trend', { params: { months, to } }).then((r) => r.data);
export const exportExpenses = (params) =>
  api.get('/expenses/export', { params, responseType: 'blob' }).then((r) => r.data);
export const importExpenses = (file, dryRun) => {
  const form = new FormData();
  form.append('file', file);
  return api.post('/expenses/import', form, { params: { dryRun } }).then((r) => r.data);
};

// ---------- budgets ----------
export const getBudgets = (month) => api.get('/budgets', { params: { month } }).then((r) => r.data);
export const saveBudget = (categoryId, monthlyLimit) =>
  api.put('/budgets', { categoryId, monthlyLimit }).then((r) => r.data);
export const deleteBudget = (id) => api.delete(`/budgets/${id}`);

// ---------- recurring ----------
export const getRecurring = () => api.get('/recurring').then((r) => r.data);
export const createRecurring = (body) => api.post('/recurring', body).then((r) => r.data);
export const updateRecurring = (id, body) => api.put(`/recurring/${id}`, body).then((r) => r.data);
export const deleteRecurring = (id) => api.delete(`/recurring/${id}`);
