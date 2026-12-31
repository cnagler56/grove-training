'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type SalesCredit, type SalesCredits } from '@/src/lib/api';
import { moneyCents } from '@/src/lib/format';
import { longDayLabel } from '@/src/lib/schedule';
import { useDialogs } from '@/src/components/Dialogs';
import DateField from '@/src/components/DateField';

/** "Ava Stone" as "Stone, Ava", like the rest of the Payroll tab. */
function lastFirst(name: string) {
  const i = name.lastIndexOf(' ');
  return i < 0 ? name : `${name.slice(i + 1)}, ${name.slice(0, i)}`;
}

/**
 * Credit a stylist for a service Salon Ultimate didn't record, like the owner's own haircut that
 * wasn't rung up. The amount goes onto that week's service sales, so their PPH, pay rate, and
 * leaderboard sales go up. {@code onChange} lets the Payroll tab refresh its hours.
 */
export default function SalesCreditsCard({ checkDate, onChange }: { checkDate: string; onChange: () => void }) {
  const dialogs = useDialogs();
  const [data, setData] = useState<SalesCredits | null>(null);
  const [name, setName] = useState('');
  const [date, setDate] = useState<string | null>(null);
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  // Bumped after adding, to clear the typed date.
  const [formKey, setFormKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    api.salesCredits(checkDate).then((d) => { setData(d); setError(null); }).catch((e) => setError(e.message));
  }, [checkDate]);
  useEffect(load, [load]);

  async function run(action: () => Promise<unknown>, done: string) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await action();
      setNotice(done);
      load();
      onChange();
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function add(e: React.FormEvent) {
    e.preventDefault();
    if (!name || !date || !amount) return;
    const ok = await run(() => api.addSalesCredit({ suName: name, date, amount: Number(amount), note: note.trim() || null }),
      `Credited ${lastFirst(name)} ${moneyCents(Number(amount))}.`);
    if (ok) {
      setAmount('');
      setNote('');
      setDate(null);
      setFormKey((k) => k + 1);
    }
  }

  async function remove(c: SalesCredit) {
    if (!(await dialogs.confirm({
      title: `Remove ${c.name}'s ${moneyCents(c.amount)} credit?`,
      message: `${longDayLabel(c.date)}${c.note ? ` (${c.note})` : ''}. Their sales, PPH, and pay rate for that week go back to what Salon Ultimate shows.`,
      confirmLabel: 'Remove it',
      cancelLabel: 'Keep it',
      danger: true,
    }))) return;
    void run(() => api.deleteSalesCredit(c.id), `Removed ${c.name}'s credit.`);
  }

  return (
    <section className="card space-y-3 p-5 print:hidden">
      <div>
        <h2 className="text-lg font-extrabold">Sales credits</h2>
        <p className="mt-1 text-sm opacity-70">
          Give a stylist credit for a service that wasn&apos;t rung up in Salon Ultimate, like the owner&apos;s own haircut. It&apos;s
          added to that week&apos;s service sales, so their PPH, pay rate, and leaderboard sales go up.
        </p>
      </div>

      {!data ? (
        <p className="text-sm opacity-60">{error ?? 'Loading…'}</p>
      ) : (
        <>
          <form onSubmit={(e) => void add(e)} className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <label className="block text-sm">
              <span className="mb-1 block font-semibold opacity-80">Stylist</span>
              <select className="input" value={name} onChange={(e) => setName(e.target.value)}>
                <option value="">Pick someone</option>
                {data.people.map((p) => <option key={p} value={p}>{lastFirst(p)}</option>)}
              </select>
            </label>
            <div key={formKey}>
              <DateField label="Day of the service" value={date} onChange={setDate} />
            </div>
            <label className="block text-sm">
              <span className="mb-1 block font-semibold opacity-80">Amount ($)</span>
              <input className="input" type="number" min="0" step="0.01" value={amount} placeholder="45.00"
                onChange={(e) => setAmount(e.target.value)} />
            </label>
            <label className="block text-sm">
              <span className="mb-1 block font-semibold opacity-80">Note (optional)</span>
              <input className="input" maxLength={200} value={note} placeholder="Owner's haircut" onChange={(e) => setNote(e.target.value)} />
            </label>
            <div className="sm:col-span-2 lg:col-span-4">
              <button type="submit" className="btn" disabled={busy || !name || !date || !amount}>
                {busy ? 'Saving…' : 'Add credit'}
              </button>
            </div>
          </form>

          {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
          {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}

          {data.credits.length === 0 ? (
            <p className="text-sm opacity-70">No credits this pay period.</p>
          ) : (
            <ul className="divide-y divide-[var(--border)] text-sm">
              {data.credits.map((c) => (
                <li key={c.id} className="flex flex-wrap items-start justify-between gap-3 py-2">
                  <div className="min-w-0">
                    <div>
                      <b>{c.name}</b> · {longDayLabel(c.date)} · <b className="tabular-nums">{moneyCents(c.amount)}</b>
                      {c.note && <span className="opacity-70"> · {c.note}</span>}
                    </div>
                    {!c.counted && (
                      <div className="text-xs font-semibold text-[var(--warn)]">
                        Counts once that week is pulled from Salon Ultimate.
                      </div>
                    )}
                    {c.createdByName && <div className="text-xs opacity-50">Added by {c.createdByName}</div>}
                  </div>
                  <button className="shrink-0 text-sm font-semibold text-[var(--danger)] hover:underline" disabled={busy}
                    onClick={() => void remove(c)}>Remove</button>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </section>
  );
}
