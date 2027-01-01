'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type PayrollEntry, type PayrollEntryPerson, type PayrollPayWeek } from '@/src/lib/api';
import { formatDate, moneyCents } from '@/src/lib/format';
import { ADP_SIGN_IN_URL, NOTE_KIND, halfScreen, signedAmount } from '@/src/lib/payroll';
import { roleLabel } from '@/src/lib/roles';

const hrs = (n: number) => n.toFixed(2);
const spotKey = (checkDate: string) => `payrollEntrySpot:${checkDate}`;

/** Where they left off for this pay period; browser storage can be missing or blocked. */
function savedSpot(checkDate: string) {
  try {
    return Number(window.localStorage.getItem(spotKey(checkDate))) || 0;
  } catch {
    return 0;
  }
}

function saveSpot(checkDate: string, i: number) {
  try {
    window.localStorage.setItem(spotKey(checkDate), String(i));
  } catch {
    // Not saved; they start at the first person next time.
  }
}

const seenKey = (checkDate: string) => `payrollEntrySeen:${checkDate}`;

/** The boxes already clicked for this pay period, by their `key`. */
function savedSeen(checkDate: string): string[] {
  try {
    const saved: unknown = JSON.parse(window.localStorage.getItem(seenKey(checkDate)) ?? '[]');
    return Array.isArray(saved) ? saved.filter((k): k is string => typeof k === 'string') : [];
  } catch {
    return [];
  }
}

function saveSeen(checkDate: string, seen: string[]) {
  try {
    window.localStorage.setItem(seenKey(checkDate), JSON.stringify(seen));
  } catch {
    // Not saved; they click them again next time.
  }
}

interface Box { label: string; value: string; on: boolean; key: string }

/** Someone's four boxes. A changed amount or a different note gives a box a new key, so it has to be clicked again. */
function boxesFor(p: PayrollEntryPerson): Box[] {
  const box = (label: string, amount: number, value: string, kind?: string): Box => ({
    label, value, on: amount > 0,
    key: [p.name, label, amount, ...p.notes.filter((n) => n.kind === kind).map((n) => `${n.id}:${n.amount}`)].join('|'),
  });
  return [
    box('Paid time off', p.ptoHours, `${hrs(p.ptoHours)} hrs`),
    box('Additions', p.additions, moneyCents(p.additions), 'ADDITION'),
    box('Bonuses', p.bonuses, moneyCents(p.bonuses), 'BONUS'),
    box('Deductions', p.deductions, moneyCents(p.deductions), 'DEDUCTION'),
  ];
}

/** Edge says "Edg/" in its user agent; Chrome and others don't. */
const inEdge = () => /\bEdg\//.test(navigator.userAgent);

/** The microsoft-edge: link looks like leaving the page to the browser; the closing warning skips it. */
let openingAdp = false;

/**
 * Opens ADP's sign-in in Microsoft Edge, the only browser the owner's ADP login works in.
 * From Edge it opens on the right half of the screen. From any other browser it goes
 * through Windows' microsoft-edge: link, which opens Edge (the browser asks once); a page
 * can't place another browser's window, so that one opens wherever Edge puts it.
 */
function openAdp() {
  if (inEdge()) {
    const w = window.open(ADP_SIGN_IN_URL, 'grove-adp', halfScreen('right').features);
    w?.focus();
  } else {
    openingAdp = true;
    window.setTimeout(() => { openingAdp = false; }, 1000);
    window.location.assign(`microsoft-edge:${ADP_SIGN_IN_URL}`);
  }
}

/**
 * A small window for entering payroll into ADP: one person at a time with everything
 * to enter for them, and Next to move on. Opened from the Payroll tab on the left half
 * of the screen; ADP opens on the right half. Each box with something in it has to be
 * clicked before moving to anyone else.
 */
export default function PayrollEntryPage() {
  const [entry, setEntry] = useState<PayrollEntry | null>(null);
  const [checkDate, setCheckDate] = useState('');
  const [index, setIndex] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [seen, setSeen] = useState<string[]>([]);
  // They tried to leave with a box not clicked yet.
  const [stopped, setStopped] = useState(false);

  useEffect(() => {
    // A window this page opened itself can be moved; one opened from the Payroll tab can too.
    try {
      const { width, height, left, top } = halfScreen('left');
      window.resizeTo(width, height);
      window.moveTo(left, top);
    } catch {
      // The browser said no; it stays where it is.
    }
    const asked = new URLSearchParams(window.location.search).get('checkDate');
    const load = (d: string) => api.payrollEntry(d).then((e) => {
      setEntry(e);
      setCheckDate(d);
      setSeen(savedSeen(d));
      setIndex(Math.min(savedSpot(d), Math.max(0, e.people.length - 1)));
    });
    (asked ? load(asked) : api.payPeriods().then((p) => load(p.defaultCheckDate)))
      .catch((e) => setError(e.message));
  }, []);

  const person = entry?.people[index];
  const boxes = person ? boxesFor(person) : [];
  const waiting = boxes.filter((b) => b.on && !seen.includes(b.key));
  const held = waiting.length > 0;

  const go = useCallback((to: number) => {
    if (!entry) return;
    const next = Math.max(0, Math.min(entry.people.length - 1, to));
    if (next === index) return;
    if (held) {
      setStopped(true);
      return;
    }
    setStopped(false);
    setIndex(next);
    saveSpot(checkDate, next);
  }, [entry, checkDate, index, held]);

  function toggle(b: Box) {
    const next = seen.includes(b.key) ? seen.filter((k) => k !== b.key) : [...seen, b.key];
    setSeen(next);
    saveSeen(checkDate, next);
  }

  // Closing the window: only the browser's own warning is allowed here.
  useEffect(() => {
    if (!held) return;
    const warn = (e: BeforeUnloadEvent) => {
      if (!openingAdp) e.preventDefault();
    };
    window.addEventListener('beforeunload', warn);
    return () => window.removeEventListener('beforeunload', warn);
  }, [held]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement)?.tagName === 'SELECT') return;
      if (e.key === 'ArrowRight') go(index + 1);
      if (e.key === 'ArrowLeft') go(index - 1);
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [go, index]);

  if (error) return <p className="text-sm text-[var(--danger)]">{error}</p>;
  if (!entry) return <p className="text-sm opacity-60">Loading…</p>;

  const p = entry.people[index];
  const last = index === entry.people.length - 1;

  return (
    <div className="mx-auto max-w-md space-y-3 text-sm">
      <div className="flex items-center justify-between gap-2">
        <div className="text-xs opacity-70">
          Work {formatDate(entry.period.workStart, false)} – {formatDate(entry.period.workEnd, false)}
          {' · '}check {formatDate(entry.period.checkDate, false)}
        </div>
        <button className="btn-ghost px-3 py-1 text-xs" onClick={openAdp}
          title="Opens ADP in Microsoft Edge. Outside Edge, press Windows key + Right arrow to snap it beside this window.">
          Open ADP in Edge
        </button>
      </div>

      {!entry.ratesLoaded && (
        <p className="text-xs font-semibold text-[var(--warn)]">Rates are blank until the pay matrix is loaded on Settings.</p>
      )}

      {entry.people.length === 0 ? (
        <p className="card p-4 opacity-70">No one to enter for this pay period yet.</p>
      ) : (
        <>
          <div className="flex items-center gap-2">
            <button className="btn-ghost px-3 py-1.5" disabled={index === 0} onClick={() => go(index - 1)}>Previous</button>
            <select className="input min-w-0 flex-1 py-1.5" aria-label="Jump to someone" value={index}
              onChange={(e) => go(Number(e.target.value))}>
              {entry.people.map((x, i) => <option key={x.name} value={i}>{i + 1}. {x.name}</option>)}
            </select>
            <button className="btn px-4 py-1.5" disabled={last} onClick={() => go(index + 1)}>Next</button>
          </div>

          <section className="card space-y-3 p-4">
            <div>
              <div className="flex items-baseline justify-between gap-2">
                <h1 className="text-xl font-extrabold">{p.name}</h1>
                <span className="text-xs opacity-60">{index + 1} of {entry.people.length}</span>
              </div>
              {p.role && <div className="text-xs opacity-60">{roleLabel(p.role)}</div>}
              {p.problem && <div className="mt-1 text-xs font-semibold text-[var(--warn)]">{p.problem}</div>}
            </div>

            {(p.week1 || p.week2) && (
              <table className="w-full tabular-nums">
                <thead>
                  <tr className="text-xs uppercase tracking-wide opacity-60">
                    <th className="py-1 text-left font-semibold" />
                    <th className="py-1 text-right font-semibold">Week 1</th>
                    <th className="py-1 text-right font-semibold">Week 2</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--border)]">
                  <Line label="Rate" w1={p.week1} w2={p.week2} show={(w) => (w.rate == null ? '-' : moneyCents(w.rate))} strong />
                  <Line label="Floor hours" w1={p.week1} w2={p.week2} show={(w) => hrs(w.floorHours)} />
                  <Line label="Off-floor hours" w1={p.week1} w2={p.week2} show={(w) => hrs(w.offFloorHours)} />
                  <Line label="Tips" w1={p.week1} w2={p.week2} show={(w) => moneyCents(w.tips)} />
                  <Line label="Commission" w1={p.week1} w2={p.week2} show={(w) => moneyCents(w.commission)} />
                </tbody>
              </table>
            )}

            <div className="grid grid-cols-4 gap-2 text-center">
              {boxes.map((b) => <Total key={b.label} box={b} seen={seen.includes(b.key)} missed={stopped} onClick={() => toggle(b)} />)}
            </div>
            {held && (
              <p role="status" className={`text-xs font-semibold ${stopped ? 'text-[var(--danger)]' : 'opacity-70'}`}>
                {stopped ? 'Before you leave' : 'Before moving on'}, click {waiting.map((b) => b.label).join(', ')} to acknowledge {waiting.length === 1 ? 'it' : 'each one'}.
              </p>
            )}
            {p.pendingPtoHours > 0 && (
              <p className="text-xs font-semibold text-[var(--warn)]">
                {hrs(p.pendingPtoHours)} more paid time off hours are waiting for approval and aren&apos;t counted.
              </p>
            )}

            {p.notes.length > 0 && (
              <ul className="space-y-1 border-t border-[var(--border)] pt-2">
                {p.notes.map((n) => (
                  <li key={n.id}>
                    <span className={`mr-1.5 rounded-full px-2 py-0.5 text-xs font-bold ${NOTE_KIND[n.kind][1]}`}>{NOTE_KIND[n.kind][0]}</span>
                    {signedAmount(n) && <b className="mr-1.5">{signedAmount(n)}</b>}
                    <span className="whitespace-pre-line">{n.note}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          {last && !held && <p className="text-center text-xs font-semibold text-[var(--success)]">That&apos;s everyone for this pay period.</p>}
          <p className="text-center text-xs opacity-50">The left and right arrow keys also move between people.</p>
        </>
      )}
    </div>
  );
}

function Line({ label, w1, w2, show, strong }: {
  label: string;
  w1: PayrollPayWeek | null;
  w2: PayrollPayWeek | null;
  show: (w: PayrollPayWeek) => string;
  strong?: boolean;
}) {
  return (
    <tr className={strong ? 'font-bold' : ''}>
      <td className="py-1 opacity-80">{label}</td>
      <td className="py-1 text-right">{w1 ? show(w1) : <span className="opacity-40">-</span>}</td>
      <td className="py-1 text-right">{w2 ? show(w2) : <span className="opacity-40">-</span>}</td>
    </tr>
  );
}

/** One of the four boxes. With something in it, it's a button to click once it's dealt with; clicking again undoes that. */
function Total({ box: b, seen, missed, onClick }: { box: Box; seen: boolean; missed: boolean; onClick: () => void }) {
  const inside = (
    <>
      <span className="block text-[11px] font-semibold uppercase tracking-wide opacity-70">{b.label}</span>
      <span className="block font-extrabold tabular-nums">{b.value}</span>
    </>
  );
  if (!b.on) return <div className="rounded-lg border-2 border-transparent bg-[var(--surface-2)] p-2 opacity-60">{inside}</div>;
  return (
    <button type="button" aria-pressed={seen} onClick={onClick}
      className={`cursor-pointer rounded-lg border-2 p-2 ${seen ? 'border-[var(--success)] bg-[var(--surface-2)]'
        : `bg-[var(--accent-soft)] ${missed ? 'border-[var(--danger)]' : 'border-[var(--accent)]'}`}`}>
      {inside}
      <span className={`block text-[11px] font-bold ${seen ? 'text-[var(--success)]' : 'text-[var(--accent-strong)]'}`}>{seen ? 'Acknowledged' : 'Click'}</span>
    </button>
  );
}
