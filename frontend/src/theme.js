// Saved choice is 'light', 'dark' or 'system' (follow the OS). Nothing saved means dark.
const KEY = 'theme';

export const getThemePref = () => localStorage.getItem(KEY) || 'dark';

export function setThemePref(pref) {
  const root = document.documentElement;
  localStorage.setItem(KEY, pref);
  if (pref === 'light' || pref === 'dark') root.setAttribute('data-theme', pref);
  else root.removeAttribute('data-theme');
}

export function effectiveTheme() {
  return (
    document.documentElement.getAttribute('data-theme') ||
    (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
  );
}
