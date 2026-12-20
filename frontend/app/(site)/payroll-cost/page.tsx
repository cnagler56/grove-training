'use client';

import { useEffect, useState } from 'react';
import { api, type PayrollCostRow, type PayrollCosts } from '@/src/lib/api';
import { money } from '@/src/lib/format';
import { useDialogs } from '@/src/components/Dialogs';
import { periodLabel, workRange } from '@/src/components/PayPeriodPicker';

/** What's saved for a payroll, to change it. */
const savedTotal = (d: PayrollCosts, checkDate: string) => String(d.rows.find((r) => r.period.checkDate === checkDate)?.total ?? '');

/** The newest payroll that isn't in yet. */
function nextToAdd(d: PayrollCosts) {
  const saved = new Set(d.rows.map((r) => r.period.checkDate));
  return (d.periods.find((p) => !saved.has(p.checkDate)) ?? d.periods[0]).checkDate;
}

const pct = (n: number) => `${n.toFixed(1)}%`;

/** Owners only (Numbers menu): what each payroll cost as a share of the sales it paid for. */
export default function PayrollCostPage() {
  const dialogs = useDialogs();
  const [data, setData] = useState<PayrollCosts | null>(null);
  const [checkDate, setCheckDate] = useState('');
  const [total, setTotal] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    api.payrollCosts().then((d) => {
      setData(d);
      setCheckDate(nextToAdd(d));
    }).catch((e) => setError(e.message));
  }, []);

  if (!data) {
    return error
      ? <section className="card p-5 text-sm text-[var(--danger)]">{error}</section>
      : <section className="card p-5 text-sm opacity-60">Loading payroll cost…</section>;
  }

  const saved = data.rows.find((r) => r.period.checkDate === checkDate);
  const top = Math.max(1, ...data.rows.map((r) => r.percent ?? 0));
  const latest = data.rows.find((r) => r.percent !== null);

  function pick(d: PayrollCosts, date: string) {
    setCheckDate(date);
    setTotal(savedTotal(d, date));
    setNotice(null);
    setError(null);
  }

  async function run(action: () => Promise<PayrollCosts>, done: string) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const d = await action();
      setData(d);
      setCheckDate(nextToAdd(d));
      setTotal(savedTotal(d, nextToAdd(d)));
      setNotice(done);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
    } finally {
      setBusy(false);
    }
  }

  function save(e: React.FormEvent) {
    e.preventDefault();
    void run(() => api.savePayrollCost({ checkDate, total: Number(total) }), 'Payroll saved.');
  }

  async function remove(r: PayrollCostRow) {
    if (!(await dialogs.confirm({
      title: 'Remove this payroll?',
      message: `${periodLabel(r.period)}. This only takes it off this page; nothing changes in ADP.`,
      confirmLabel: 'Remove it',
      cancelLabel: 'Keep it',
      danger: true,
    }))) return;
    void run(() => api.deletePayrollCost(r.period.checkDate), 'Payroll removed.');
  }

  return (
    <div className="max-w-3xl space-y-4">
      <div>
        <h1 className="text-2xl font-extrabold">Payroll cost</h1>
        <p className="mt-1 text-sm opacity-70">What each payroll cost as a share of the sales in the two weeks it paid for.</p>
      </div>

      <section className="card space-y-4 p-5">
        {latest && latest.percent !== null && (
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <div className="text-xs font-semibold opacity-60">Latest payroll</div>
              <div className="text-3xl font-extrabold tabular-nums">{pct(latest.percent)}</div>
              <div className="text-xs opacity-60">{workRange(latest.period)}</div>
            </div>
            {data.averagePercent !== null && data.averagedOver > 1 && (
              <div>
                <div className="text-xs font-semibold opacity-60">Average</div>
                <div className="text-3xl font-extrabold tabular-nums">{pct(data.averagePercent)}</div>
                <div className="text-xs opacity-60">Last {data.averagedOver} payrolls</div>
              </div>
            )}
          </div>
        )}
        {data.rows.length === 0 ? (
          <p className="text-sm opacity-70">No payrolls yet. Add one below with the totals from ADP.</p>
        ) : (
          <ul className="divide-y divide-[var(--border)] text-sm">
            {data.rows.map((r) => (
              <li key={r.period.checkDate} className="space-y-1.5 py-3">
                <div className="flex items-baseline justify-between gap-3">
                  <span className="font-semibold">{workRange(r.period)}</span>
                  <span className="font-extrabold tabular-nums">{r.percent === null ? 'Waiting on sales' : pct(r.percent)}</span>
                </div>
                <div className="h-3 overflow-hidden rounded bg-[var(--surface-2)]">
                  <div className="h-full rounded bg-[var(--accent)]" style={{ width: `${((r.percent ?? 0) / top) * 100}%` }} />
                </div>
                <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1 text-xs">
                  <span className="tabular-nums opacity-70">
                    {money(r.total)} payroll{r.sales !== null && ` · ${money(r.sales)} sales`}
                  </span>
                  <span className="flex gap-3">
                    <button className="font-semibold hover:underline" disabled={busy} onClick={() => pick(data, r.period.checkDate)}>Edit</button>
                    <button className="font-semibold text-[var(--danger)] hover:underline" disabled={busy} onClick={() => void remove(r)}>Remove</button>
                  </span>
                </div>
              </li>
            ))}
          </ul>
        )}
        <p className="text-xs opacity-50">
          Payroll is everything ADP took for it, taxes and retirement plan included. Tips aren&apos;t part of it. Sales are services after discounts plus retail, from Salon Ultimate.
        </p>
      </section>

      <form onSubmit={save} className="card space-y-3 p-5">
        <div>
          <h2 className="text-lg font-extrabold">{saved ? 'Change a payroll' : 'Add a payroll'}</h2>
          <p className="mt-1 text-sm opacity-70">In ADP, open Payroll and scroll down to the past payrolls. Copy the total for this check.</p>
        </div>
        <label className="block text-sm">
          <span className="mb-1 block font-semibold opacity-80">Pay period</span>
          <select className="input" value={checkDate} onChange={(e) => pick(data, e.target.value)}>
            {data.periods.map((p) => <option key={p.checkDate} value={p.checkDate}>{periodLabel(p)}</option>)}
          </select>
        </label>
        <label className="block text-sm">
          <span className="mb-1 block font-semibold opacity-80">Payroll total from ADP ($)</span>
          <input className="input" type="number" min="0" step="0.01" value={total} onChange={(e) => setTotal(e.target.value)} />
        </label>
        {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
        {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}
        <button type="submit" className="btn" disabled={busy || !total}>{busy ? 'Saving…' : 'Save payroll'}</button>
      </form>
    </div>
  );
}
