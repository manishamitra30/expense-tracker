// 'system' follows the OS; 'light' / 'dark' are explicit choices saved in localStorage.
const KEY = 'theme';

export const getThemePref = () => localStorage.getItem(KEY) || 'system';

export function setThemePref(pref) {
  const root = document.documentElement;
  if (pref === 'light' || pref === 'dark') {
    localStorage.setItem(KEY, pref);
    root.setAttribute('data-theme', pref);
  } else {
    localStorage.removeItem(KEY);
    root.removeAttribute('data-theme');
  }
}

export function effectiveTheme() {
  return (
    document.documentElement.getAttribute('data-theme') ||
    (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
  );
}
