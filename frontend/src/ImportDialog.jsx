import { useRef, useState } from 'react';
import { apiError, importExpenses } from './api.js';
import { ErrorNote, Modal, useToast } from './ui.jsx';
import { formatDate, money } from './format.js';

const TEMPLATE = 'date,type,description,amount,category\n2026-11-02,EXPENSE,Coffee,3.50,Food\n2026-11-03,INCOME,Salary,2000,Income\n';

export function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

/** Two steps: upload for a dry-run preview (nothing saved), then confirm to import. */
export default function ImportDialog({ onClose, onImported }) {
  const toast = useToast();
  const inputRef = useRef(null);
  const [file, setFile] = useState(null);
  const [result, setResult] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function preview(selected) {
    setFile(selected);
    setResult(null);
    setError('');
    if (!selected) return;
    setBusy(true);
    try {
      setResult(await importExpenses(selected, true));
    } catch (err) {
      setError(apiError(err).message);
    } finally {
      setBusy(false);
    }
  }

  async function commit() {
    setBusy(true);
    setError('');
    try {
      const done = await importExpenses(file, false);
      toast.push(`Imported ${done.imported} ${done.imported === 1 ? 'entry' : 'entries'}`);
      onImported();
      onClose();
    } catch (err) {
      setError(apiError(err).message);
    } finally {
      setBusy(false);
    }
  }

  const invalid = result ? result.totalRows - result.validRows : 0;
  const canImport = result && result.validRows > 0 && invalid === 0;

  return (
    <Modal title="Import from CSV" onClose={onClose}>
      <div className="stack">
        <p className="muted">
          Columns: <code>date, type, description, amount, category</code>. Dates look like 2026-11-30, type is
          EXPENSE or INCOME (optional), and the category must already exist. Nothing is saved until you confirm.
        </p>
        <div className="row-actions-inline">
          <input ref={inputRef} data-autofocus type="file" accept=".csv,text/csv"
                 onChange={(e) => preview(e.target.files?.[0] ?? null)} />
          <button type="button" className="link"
                  onClick={() => downloadBlob(new Blob([TEMPLATE], { type: 'text/csv' }), 'expense-template.csv')}>
            Download a template
          </button>
        </div>

        <ErrorNote>{error}</ErrorNote>
        {busy && !result && <p className="muted">Checking file…</p>}

        {result && (
          <>
            <p>
              <strong>{result.validRows}</strong> of {result.totalRows} rows are valid
              {invalid > 0 && <> and <strong className="neg">{invalid}</strong> need fixing. Fix them in your file and upload it again; nothing is imported until every row is valid.</>}
            </p>

            {result.errors.length > 0 && (
              <ul className="import-errors">
                {result.errors.map((e) => <li key={e.row}>Row {e.row}: {e.message}</li>)}
                {invalid > result.errors.length && <li>…and {invalid - result.errors.length} more</li>}
              </ul>
            )}

            {result.preview.length > 0 && (
              <div className="table-wrap">
                <table className="compact">
                  <caption className="sr-only">Preview of the first valid rows</caption>
                  <thead><tr><th>Date</th><th>Description</th><th>Category</th><th className="num">Amount</th></tr></thead>
                  <tbody>
                    {result.preview.map((r, i) => (
                      <tr key={i}>
                        <td>{formatDate(r.date)}</td>
                        <td>{r.description}</td>
                        <td>{r.category}</td>
                        <td className="num">{r.type === 'INCOME' ? '+' : ''}{money(r.amount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </>
        )}

        <div className="form-actions">
          <button className="primary" disabled={!canImport || busy} onClick={commit}>
            {canImport ? `Import ${result.validRows} ${result.validRows === 1 ? 'entry' : 'entries'}` : 'Import'}
          </button>
          <button onClick={onClose}>Cancel</button>
        </div>
      </div>
    </Modal>
  );
}
