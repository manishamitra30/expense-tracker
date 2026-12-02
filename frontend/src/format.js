export const CURRENCY = 'INR'; // ISO currency code, e.g. 'USD', 'EUR'
const LOCALE = 'en-IN';        // controls digit grouping: 1,23,456.00 (lakh/crore) rather than 123,456.00

const currency = new Intl.NumberFormat(LOCALE, { style: 'currency', currency: CURRENCY });
export const money = (value) => currency.format(Number(value));

export const compactMoney = (value) =>
  new Intl.NumberFormat(LOCALE, { style: 'currency', currency: CURRENCY, notation: 'compact', maximumFractionDigits: 1 })
    .format(Number(value));

const pad = (n) => String(n).padStart(2, '0');

/** yyyy-MM-dd in the user's local time zone (toISOString would use UTC and can be a day off). */
export const isoDate = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const today = () => isoDate(new Date());
export const currentMonth = () => today().slice(0, 7);

export function shiftMonth(ym, delta) {
  const [y, m] = ym.split('-').map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}`;
}

export function monthLabel(ym, options = { month: 'long', year: 'numeric' }) {
  const [y, m] = ym.split('-').map(Number);
  return new Date(y, m - 1, 1).toLocaleDateString(undefined, options);
}

export function monthRange(ym) {
  const [y, m] = ym.split('-').map(Number);
  return { from: `${ym}-01`, to: isoDate(new Date(y, m, 0)) };
}

export const formatDate = (iso) =>
  new Date(`${iso}T00:00:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });

export function daysAgo(n) {
  const d = new Date();
  d.setDate(d.getDate() - n);
  return isoDate(d);
}
