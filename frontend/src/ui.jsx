import { createContext, useCallback, useContext, useEffect, useId, useMemo, useRef, useState } from 'react';
import { currentMonth, money, monthLabel, shiftMonth } from './format.js';

// ---------- toasts ----------
const ToastContext = createContext(null);
export const useToast = () => useContext(ToastContext);

export function ToastProvider({ children }) {
  const [toasts, setToasts] = useState([]);
  const nextId = useRef(0);

  const dismiss = useCallback((id) => setToasts((list) => list.filter((t) => t.id !== id)), []);

  const push = useCallback((message, options = {}) => {
    const id = ++nextId.current;
    setToasts((list) => [...list, { id, message, ...options }]);
    setTimeout(() => dismiss(id), options.duration ?? 6000);
    return id;
  }, [dismiss]);

  const value = useMemo(() => ({ push, dismiss }), [push, dismiss]);

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div className="toasts" role="status" aria-live="polite">
        {toasts.map((t) => (
          <div key={t.id} className={`toast ${t.tone ?? ''}`}>
            <span>{t.message}</span>
            {t.actionLabel && (
              <button className="link" onClick={() => { t.onAction?.(); dismiss(t.id); }}>{t.actionLabel}</button>
            )}
            <button className="icon-btn" aria-label="Dismiss" onClick={() => dismiss(t.id)}>×</button>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  );
}

// ---------- modal / drawer ----------
/** variant: 'dialog' (centred) or 'drawer' (slides in from the right). Traps focus, closes on Esc or backdrop click. */
export function Modal({ title, onClose, variant = 'dialog', children }) {
  const ref = useRef(null);
  const closeRef = useRef(onClose);
  closeRef.current = onClose;
  const titleId = useId();

  useEffect(() => {
    const root = ref.current;
    const previous = document.activeElement;
    (root.querySelector('[data-autofocus]') ?? root.querySelector('input, select, textarea, button'))?.focus();

    const onKey = (e) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        closeRef.current();
        return;
      }
      if (e.key !== 'Tab') return;
      const items = [...root.querySelectorAll(
        'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled])'
      )];
      if (!items.length) return;
      const first = items[0];
      const last = items[items.length - 1];
      if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
    };

    document.addEventListener('keydown', onKey);
    document.body.classList.add('no-scroll');
    return () => {
      document.removeEventListener('keydown', onKey);
      document.body.classList.remove('no-scroll');
      previous?.focus?.();
    };
  }, []);

  return (
    <div className={`overlay ${variant}`} onMouseDown={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div ref={ref} className="modal" role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <div className="modal-head">
          <h2 id={titleId}>{title}</h2>
          <button className="icon-btn" aria-label="Close" onClick={onClose}>×</button>
        </div>
        <div className="modal-body">{children}</div>
      </div>
    </div>
  );
}

export function ConfirmDialog({ title, message, confirmLabel = 'Confirm', danger = false, busy = false, onConfirm, onCancel }) {
  return (
    <Modal title={title} onClose={onCancel}>
      <p>{message}</p>
      <div className="form-actions">
        <button className={danger ? 'danger-btn' : 'primary'} onClick={onConfirm} disabled={busy}>{confirmLabel}</button>
        <button data-autofocus onClick={onCancel}>Cancel</button>
      </div>
    </Modal>
  );
}

// ---------- small pieces ----------
export function Skeleton({ height = 16, width = '100%', style }) {
  return <span className="skeleton" style={{ height, width, ...style }} aria-hidden="true" />;
}

export function CategoryTag({ category }) {
  if (!category) return null;
  return (
    <span className="cat-tag">
      <span className="dot" style={{ background: category.color }} aria-hidden="true" />
      {category.icon && <span aria-hidden="true">{category.icon}</span>}
      <span>{category.name}</span>
    </span>
  );
}

export function MonthSwitcher({ value, onChange }) {
  const isCurrent = value >= currentMonth();
  return (
    <div className="month-switcher">
      <button aria-label="Previous month" onClick={() => onChange(shiftMonth(value, -1))}>‹</button>
      <span className="month-name" aria-live="polite">{monthLabel(value)}</span>
      <button aria-label="Next month" disabled={isCurrent} onClick={() => onChange(shiftMonth(value, 1))}>›</button>
    </div>
  );
}

/** Spend against a limit. Turns amber at 80% and red when over; the numbers are always shown too. */
export function BudgetMeter({ spent, limit }) {
  const s = Number(spent);
  const l = Number(limit);
  const pct = l > 0 ? (s / l) * 100 : 0;
  const tone = pct >= 100 ? 'over' : pct >= 80 ? 'warn' : 'ok';
  const status = pct >= 100 ? `${money(s - l)} over` : `${money(l - s)} left`;
  return (
    <div className={`meter ${tone}`}>
      <div
        className="meter-track"
        role="progressbar"
        aria-label="Budget used"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.min(100, Math.round(pct))}
      >
        <span style={{ width: `${Math.min(100, pct)}%` }} />
      </div>
      <div className="meter-text">
        <span>{money(s)} of {money(l)}</span>
        <strong>{Math.round(pct)}% used, {status}</strong>
      </div>
    </div>
  );
}

export function useDebounce(value, delay = 300) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), delay);
    return () => clearTimeout(t);
  }, [value, delay]);
  return debounced;
}

export function ErrorNote({ children }) {
  return children ? <p className="error" role="alert">{children}</p> : null;
}
