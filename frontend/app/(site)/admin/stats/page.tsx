'use client';

import { useCallback, useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { api, type MonthStats, type StatLine, type TeamStatRow, type TeamStats } from '@/src/lib/api';
import { formatDate, hours, money, moneyCents } from '@/src/lib/format';
import { addDays, weekRangeLabel } from '@/src/lib/schedule';
import MonthlyServices from '@/src/components/MonthlyServices';

/** Below this many floor hours, "per hour" is too noisy to rank. */
const MIN_HOURS_FOR_RATE = 5;
/** Like payroll, per-hour sales count after-discount sales plus this share of the discounts. */
const DISCOUNT_CREDIT = 0.2;
/** How many people each leaderboard card shows until it's clicked open. */
const BOARD_SIZE = 5;

type Column = {
  key: string;
  label: string;
  value: (s: StatLine) => number | null;
  format: (n: number) => string;
};

const count = (n: number) => n.toLocaleString('en-US');

const COLUMNS: Column[] = [
  { key: 'services', label: 'Services', value: (s) => s.services, format: count },
  { key: 'clients', label: 'Clients', value: (s) => s.clients, format: count },
  { key: 'colors', label: 'Colors', value: (s) => s.colors, format: count },
  { key: 'treatments', label: 'Treatments', value: (s) => s.treatments, format: count },
  { key: 'waxes', label: 'Waxes', value: (s) => s.waxes, format: count },
  { key: 'service', label: 'Service', value: (s) => s.serviceSales, format: money },
  { key: 'net', label: 'After discounts', value: (s) => s.netServiceSales, format: money },
  { key: 'retail', label: 'Retail', value: (s) => s.retailSales, format: money },
  { key: 'ppg', label: 'Per guest', value: (s) => s.productPerGuest, format: moneyCents },
  { key: 'rate', label: 'Per hour', value: (s) => s.serviceSalesPerHour, format: moneyCents },
  { key: 'hours', label: 'Floor hrs', value: (s) => s.floorHours, format: hours },
  { key: 'off', label: 'Off floor', value: (s) => s.offFloorHours, format: hours },
];

const BOARDS: { title: string; column: string; note?: string }[] = [
  { title: 'Services', column: 'services' },
  { title: 'Clients', column: 'clients' },
  { title: 'Colors', column: 'colors' },
  { title: 'Treatments', column: 'treatments' },
  { title: 'Waxes', column: 'waxes' },
  { title: 'Service sales', column: 'service' },
  { title: 'Retail sales', column: 'retail' },
  { title: 'Product per guest', column: 'ppg' },
  { title: 'Service sales per hour', column: 'rate', note: `As payroll figures it, ${MIN_HOURS_FOR_RATE}+ floor hours` },
];

const column = (key: string) => COLUMNS.find((c) => c.key === key)!;

/** Move a month (its 1st, e.g. 2026-12-01) by n months. */
function shiftMonth(first: string, n: number) {
  const [y, m] = first.split('-').map(Number);
  const d = new Date(y, m - 1 + n, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-01`;
}
const monthLabel = (first: string) =>
  new Date(`${first}T12:00:00`).toLocaleDateString('en-US', { month: 'long', year: 'numeric' });

/**
 * Everyone's numbers from Salon Ultimate for one Saturday–Friday week or one
 * calendar month: top-five leaderboards plus the full table. Managers and up only.
 */
export default function LeaderboardsPage() {
  const [mode, setMode] = useState<'week' | 'month'>('week');
  const [week, setWeek] = useState<string | undefined>(undefined);
  const [data, setData] = useState<TeamStats | null>(null);
  const [month, setMonth] = useState<string | undefined>(undefined);
  const [monthData, setMonthData] = useState<MonthStats | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [pulling, setPulling] = useState(false);
  const [sort, setSort] = useState('service');
  // Leaderboard cards clicked open to show everyone instead of the top five.
  const [open, setOpen] = useState<Set<string>>(new Set());
  const toggleBoard = (title: string) => {
    const next = new Set(open);
    if (next.has(title)) next.delete(title); else next.add(title);
    setOpen(next);
  };

  const load = useCallback((w?: string) => {
    api.teamStats(w).then((d) => { setData(d); setError(null); }).catch((e) => setError(e.message));
  }, []);
  useEffect(() => { load(week); }, [week, load]);
  const loadMonth = useCallback((m?: string) => {
    api.monthStats(m).then((d) => { setMonthData(d); setError(null); }).catch((e) => setError(e.message));
  }, []);
  useEffect(() => { if (mode === 'month') loadMonth(month); }, [mode, month, loadMonth]);
  // A month in progress fills in on its own in the background after a page visit; look again shortly.
  useEffect(() => {
    if (mode !== 'month' || !monthData || !monthData.configured) return;
    const pending = monthData.through >= monthData.monthStart && (!monthData.lastImport
      || (monthData.lastImport.status === 'OK' && (monthData.lastImport.through ?? '') < monthData.through));
    if (!pending) return;
    const t = setTimeout(() => loadMonth(monthData.monthStart), 20000);
    return () => clearTimeout(t);
  }, [mode, monthData, loadMonth]);

  const byMonth = mode === 'month';
  const rowsNow = useMemo(() => (byMonth ? monthData?.rows : data?.rows) ?? [], [byMonth, monthData, data]);

  const ranked = useMemo(() => {
    const c = column(sort);
    return [...rowsNow].sort((a, b) => (c.value(b.stats) ?? -1) - (c.value(a.stats) ?? -1));
  }, [rowsNow, sort]);

  async function pull() {
    setPulling(true);
    setError(null);
    try {
      if (byMonth) {
        if (!monthData) return;
        await api.pullMonthStats(monthData.monthStart);
        loadMonth(monthData.monthStart);
      } else {
        if (!data) return;
        await api.pullStats(data.weekStart);
        load(data.weekStart);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : byMonth ? 'Could not pull the month' : 'Could not pull the week');
    } finally {
      setPulling(false);
    }
  }

  if (!data || (byMonth && !monthData)) return <p className="opacity-60">{error ?? 'Loading…'}</p>;

  const shown = byMonth ? monthData!.monthStart : data.weekStart;
  const isLatest = byMonth ? shown === monthData!.currentMonth : shown === data.latestCompleteWeek;
  const rows = rowsNow;
  const last = byMonth ? monthData!.lastImport : data.lastImport;
  const configured = byMonth ? monthData!.configured : data.configured;
  // A month in progress shows how far it runs.
  const monthThrough = byMonth && monthData!.lastImport?.status === 'OK' ? monthData!.lastImport.through : null;
  const inProgress = byMonth && isLatest;
  const go = (n: number) => (byMonth ? setMonth(shiftMonth(shown, n)) : setWeek(addDays(shown, 7 * n)));
  const unit = byMonth ? 'month' : 'week';
  const unlinked = rows.filter((r) => r.userId === null);
  const total = (key: string) => rows.reduce((sum, r) => sum + (column(key).value(r.stats) ?? 0), 0);

  return (
    <div className="leaderboard-sheet space-y-6">
      {/* Letter, landscape, so the full table fits. Boards go three across, the table on its own page. */}
      <style>{`
        @page { size: letter landscape; margin: 0.4in; }
        @media print {
          .leaderboard-sheet { font-size: 12px; }
          .leaderboard-sheet .card { overflow: visible; box-shadow: none; border-radius: 0.5rem; padding: 0.5rem 0.75rem; break-inside: avoid; }
          .leaderboard-sheet .board-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 0.5rem; }
          .leaderboard-sheet .board-grid li { padding-block: 0.125rem; }
          .leaderboard-sheet .everyone { break-before: page; }
          .leaderboard-sheet table { font-size: 11px; }
          .leaderboard-sheet th, .leaderboard-sheet td { padding: 0.25rem 0.375rem; }
          .leaderboard-sheet .card > * { padding-inline: 0; }
        }
      `}</style>

      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-3xl font-extrabold tracking-tight">Leaderboards</h1>
          <p className="mt-1 text-sm opacity-70 print:hidden">
            {byMonth
              ? 'From Salon Ultimate. Whole calendar months; the month in progress updates each morning through yesterday.'
              : 'From Salon Ultimate. Each week is pulled automatically on Saturday morning.'}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2 print:hidden">
          <div className="mr-2 flex" role="group" aria-label="Leaderboard period">
            <button className={mode === 'week' ? 'btn' : 'btn-ghost'} aria-pressed={mode === 'week'} onClick={() => setMode('week')}>Week</button>
            <button className={mode === 'month' ? 'btn' : 'btn-ghost'} aria-pressed={mode === 'month'} onClick={() => setMode('month')}>Month</button>
          </div>
          {rows.length > 0 && <button className="btn-ghost" onClick={() => window.print()}>Print</button>}
          <button className="btn-ghost" onClick={() => go(-1)}>Previous {unit}</button>
          <button className="btn-ghost" disabled={isLatest} onClick={() => go(1)}>Next {unit}</button>
          {!isLatest && (
            <button className="btn-ghost" onClick={() => (byMonth ? setMonth(undefined) : setWeek(undefined))}>Latest</button>
          )}
        </div>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-xl font-extrabold">
          {byMonth ? monthLabel(shown) : <>Week of {weekRangeLabel(shown)}</>}
          {inProgress && monthThrough && (
            <span className="ml-2 text-sm font-semibold normal-case tracking-normal opacity-70">through {formatDate(monthThrough, false)}</span>
          )}
        </h2>
        {configured && !(inProgress && monthData!.through < shown) && (
          <button className="btn print:hidden" onClick={() => void pull()} disabled={pulling}>
            {pulling ? 'Pulling from Salon Ultimate…' : rows.length ? 'Pull again' : `Pull this ${unit}`}
          </button>
        )}
      </div>

      {error && <p className="text-sm text-[var(--danger)] print:hidden">{error}</p>}
      {!configured && (
        <p className="card p-4 text-sm print:hidden">
          Salon Ultimate sign-in isn&apos;t set up on the server yet, so {unit}s can&apos;t be pulled.
        </p>
      )}
      {last && last.status !== 'OK' && (
        <p className="card border-2 border-[var(--danger)] p-4 text-sm print:hidden">
          <b>Last try {formatDate(last.attemptedAt)}:</b> {last.message}
        </p>
      )}

      {rows.length === 0 ? (
        <p className="card p-5 text-sm opacity-80">
          {inProgress && monthData!.through < shown
            ? 'The month just started. Numbers come in tomorrow morning.'
            : <>No numbers for this {unit}{configured ? `. Use Pull this ${unit} to get them from Salon Ultimate.` : '.'}</>}
        </p>
      ) : (
        <>
          <div className="board-grid grid gap-4 md:grid-cols-2">
            {BOARDS.map((b) => {
              const c = column(b.column);
              const eligible = rows.filter((r) => c.value(r.stats) !== null
                && (b.column !== 'rate' || r.stats.floorHours >= MIN_HOURS_FOR_RATE));
              if (eligible.length === 0) return null;
              const ranked = eligible.sort((x, y) => c.value(y.stats)! - c.value(x.stats)!);
              const expanded = open.has(b.title);
              const top = expanded ? ranked : ranked.slice(0, BOARD_SIZE);
              const more = ranked.length > BOARD_SIZE;
              return (
                <section key={b.title} className="card p-5">
                  <button
                    type="button"
                    className="flex w-full items-baseline justify-between gap-2 text-left"
                    onClick={() => more && toggleBoard(b.title)}
                    aria-expanded={more ? expanded : undefined}
                    disabled={!more}
                  >
                    <h3 className="text-lg font-extrabold">{b.title}</h3>
                    {b.note && <span className="text-xs opacity-60">{b.note}</span>}
                  </button>
                  <ol className="mt-2 divide-y divide-[var(--border)] text-sm">
                    {top.map((r, i) => (
                      <li key={r.suName} className="flex items-center justify-between gap-3 py-1.5">
                        <span className="min-w-0 truncate">
                          <span className="inline-block w-6 font-bold text-[var(--accent-strong)]">{i + 1}</span>
                          <Name row={r} />
                        </span>
                        <span className="font-semibold">{c.format(c.value(r.stats)!)}</span>
                      </li>
                    ))}
                  </ol>
                  {more && (
                    <button type="button" className="mt-2 text-sm font-semibold text-[var(--accent-strong)] hover:underline print:hidden"
                      onClick={() => toggleBoard(b.title)}>
                      {expanded ? 'Show top 5' : `Show all ${ranked.length}`}
                    </button>
                  )}
                </section>
              );
            })}
          </div>

          <section className="everyone card overflow-x-auto">
            <div className="px-5 pt-5">
              <h3 className="text-lg font-extrabold">Everyone</h3>
              <p className="text-xs opacity-60 print:hidden">Click a column to rank by it.</p>
            </div>
            <table className="mt-3 w-full text-left text-sm">
              <thead className="border-b border-[var(--border)] text-xs uppercase tracking-wide">
                <tr>
                  <th className="px-5 py-2 font-semibold opacity-60">Name</th>
                  {COLUMNS.map((c) => (
                    <th key={c.key} className="px-3 py-2 text-right font-semibold">
                      <button
                        onClick={() => setSort(c.key)}
                        className={`uppercase tracking-wide ${sort === c.key ? 'text-[var(--accent-strong)]' : 'opacity-60 hover:opacity-100'}`}
                      >
                        {c.label}
                      </button>
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border)]">
                {ranked.map((r) => (
                  <tr key={r.suName} className="hover:bg-[var(--surface-2)]">
                    <td className="whitespace-nowrap px-5 py-2"><Name row={r} /></td>
                    {COLUMNS.map((c) => {
                      const v = c.value(r.stats);
                      return (
                        <td key={c.key} className={`px-3 py-2 text-right ${sort === c.key ? 'font-semibold' : ''}`}>
                          {v === null ? '' : c.format(v)}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
              <tfoot className="border-t-2 border-[var(--border)] font-bold">
                <tr>
                  <td className="px-5 py-2">Salon total</td>
                  <td className="px-3 py-2 text-right">{rows.some((r) => r.stats.services !== null) ? count(total('services')) : ''}</td>
                  <td className="px-3 py-2 text-right">{rows.some((r) => r.stats.clients !== null) ? count(total('clients')) : ''}</td>
                  {(['colors', 'treatments', 'waxes'] as const).map((key) => (
                    <td key={key} className="px-3 py-2 text-right">{rows.some((r) => r.stats[key] !== null) ? count(total(key)) : ''}</td>
                  ))}
                  <td className="px-3 py-2 text-right">{money(total('service'))}</td>
                  <td className="px-3 py-2 text-right">{money(total('net'))}</td>
                  <td className="px-3 py-2 text-right">{money(total('retail'))}</td>
                  <td className="px-3 py-2" />
                  <td className="px-3 py-2 text-right">
                    {total('hours') > 0 ? moneyCents((total('net') + DISCOUNT_CREDIT * (total('service') - total('net'))) / total('hours')) : ''}
                  </td>
                  <td className="px-3 py-2 text-right">{hours(total('hours'))}</td>
                  <td className="px-3 py-2 text-right">{hours(total('off'))}</td>
                </tr>
              </tfoot>
            </table>
          </section>

          {!byMonth && <MonthlyServices teamWeeks={data.teamWeeks} />}

          {unlinked.length > 0 && (
            <p className="text-sm opacity-70 print:hidden">
              Not linked to a site account yet: {unlinked.map((r) => r.suName).join(', ')}. Link them from their page under Team so they see
              their own numbers on My week.
            </p>
          )}
        </>
      )}
    </div>
  );
}

function Name({ row }: { row: TeamStatRow }) {
  return row.userId === null
    ? <span className="opacity-70">{row.name}</span>
    : <Link href={`/employee-info/${row.userId}`} className="font-semibold hover:underline">{row.name}</Link>;
}
