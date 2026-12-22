'use client';

import { useEffect, useMemo, useState } from 'react';
import { api, type MissedClient, type MissedView, type MissedVisit } from '@/src/lib/api';
import { formatDate, formatDateTime, money } from '@/src/lib/format';

const RANGES = [30, 90, 180];
/** Clients shown before "Show everyone". */
const FIRST_CLIENTS = 40;

const weekday = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-US', { weekday: 'short' });

/** "14:30:00" → "2:30 PM". */
function clock(t: string | null): string {
  if (!t) return '';
  const [h, m] = t.split(':').map(Number);
  return `${h % 12 || 12}:${String(m).padStart(2, '0')} ${h < 12 ? 'AM' : 'PM'}`;
}

/** How much notice a cancellation gave, in plain words. */
function notice(minutes: number | null): string {
  if (minutes == null) return 'Cancelled late';
  if (minutes < 0) return `Cancelled ${duration(-minutes)} after it should have started`;
  if (minutes < 5) return 'Cancelled at the last minute';
  return `Cancelled ${duration(minutes)} before`;
}

function duration(minutes: number): string {
  if (minutes < 60) return `${minutes} min`;
  const h = Math.round(minutes / 60);
  return `${h} hr${h === 1 ? '' : 's'}`;
}

function counts(noShows: number, lateCancels: number): string {
  const parts = [];
  if (noShows) parts.push(`${noShows} no-show${noShows === 1 ? '' : 's'}`);
  if (lateCancels) parts.push(`${lateCancels} late cancel${lateCancels === 1 ? '' : 's'}`);
  return parts.join(', ');
}

function Visit({ v }: { v: MissedVisit }) {
  return (
    <li className="flex flex-wrap items-baseline justify-between gap-x-3 py-1.5">
      <span className="min-w-0">
        <span className="font-semibold">{weekday(v.date)} {formatDate(v.date)}</span>
        {v.time && <span className="opacity-70"> at {clock(v.time)}</span>}
        <span className="block text-xs opacity-70">
          {[v.stylist, v.services].filter(Boolean).join(' · ')}
        </span>
      </span>
      <span className="text-right text-xs">
        {v.kind === 'NO_SHOW' ? (
          <span className="block font-bold uppercase tracking-wide text-[var(--danger)]">No-show</span>
        ) : (
          <span className="block font-semibold">{notice(v.noticeMinutes)}</span>
        )}
        <span className="block opacity-60">
          {v.kind === 'NO_SHOW'
            ? v.value ? `${money(v.value)} booked` : ''
            : v.online ? 'Online' : 'By the salon'}
        </span>
      </span>
    </li>
  );
}

function ClientRow({ c }: { c: MissedClient }) {
  return (
    <li>
      <details className="group">
        <summary className="flex cursor-pointer list-none items-baseline gap-3 py-2 [&::-webkit-details-marker]:hidden">
          <span className="min-w-0 flex-1 font-semibold underline-offset-2 group-open:underline">{c.name}</span>
          <span className="text-right text-xs">
            <span className="block font-semibold">{counts(c.noShows, c.lateCancels)}</span>
            <span className="block opacity-60">Last {formatDate(c.lastMissed)}</span>
          </span>
        </summary>
        <ul className="mb-2 divide-y divide-[var(--rule)] border-l-2 border-[var(--ink)] pl-3 text-sm">
          {c.visits.map((v, i) => <Visit key={i} v={v} />)}
        </ul>
      </details>
    </li>
  );
}

/**
 * Numbers menu, for roles given "See missed appointments" on the Settings page: clients who don't show up or cancel less than a day
 * before, from Salon Ultimate's appointment book and Appointment Audits report.
 */
export default function MissedPage() {
  const [days, setDays] = useState(90);
  const [data, setData] = useState<MissedView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [repeatOnly, setRepeatOnly] = useState(true);
  const [showAll, setShowAll] = useState(false);

  useEffect(() => {
    let live = true;
    api.missed(days).then((d) => { if (live) { setData(d); setError(null); } }).catch((e) => { if (live) setError(e.message); });
    return () => { live = false; };
  }, [days]);

  const clients = useMemo(() => {
    const list = data?.clients ?? [];
    return repeatOnly ? list.filter((c) => c.noShows + c.lateCancels >= 2) : list;
  }, [data, repeatOnly]);

  async function refresh() {
    setRefreshing(true);
    setError(null);
    try {
      setData(await api.refreshMissed(days));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Refresh failed');
    } finally {
      setRefreshing(false);
    }
  }

  const stillFilling = data?.coveredFrom != null && data.coveredFrom > data.from;
  const shown = showAll ? clients : clients.slice(0, FIRST_CLIENTS);

  return (
    <div className="max-w-3xl space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h1 className="text-2xl font-extrabold">Missed appointments</h1>
        <div className="flex flex-wrap gap-2">
          {RANGES.map((r) => (
            <button key={r} type="button" aria-pressed={days === r}
              className={days === r ? 'btn' : 'btn-ghost'} onClick={() => { setDays(r); setShowAll(false); }}>
              {r} days
            </button>
          ))}
        </div>
      </div>

      {error && <section className="card p-5 text-sm text-[var(--danger)]">{error}</section>}
      {!data && !error && <section className="card p-5 text-sm opacity-60">Loading missed appointments…</section>}

      {data && !data.configured && (
        <section className="card p-5 text-sm opacity-70">Salon Ultimate sign-in isn&apos;t set up on the server.</section>
      )}

      {data && data.configured && (
        <>
          <div className="grid grid-cols-3 gap-3">
            <div className="card figure-tile px-4 pb-3">
              <div className="figure-value tabular-nums">{data.noShows}</div>
              <div className="figure-label">No-shows</div>
            </div>
            <div className="card figure-tile px-4 pb-3">
              <div className="figure-value tabular-nums">{data.lateCancels}</div>
              <div className="figure-label">Cancelled under 24 hrs</div>
            </div>
            <div className="card figure-tile px-4 pb-3">
              <div className="figure-value tabular-nums">{money(data.noShowValue)}</div>
              <div className="figure-label">Booked for no-shows</div>
            </div>
          </div>

          {(data.bookedSoon.length > 0 || data.bookedSoonProblem) && (
            <section className="card space-y-2 p-5">
              <h2 className="text-lg font-extrabold">Booked today and tomorrow</h2>
              {data.bookedSoonProblem ? (
                <p className="text-sm text-[var(--warn)]">{data.bookedSoonProblem}</p>
              ) : (
                <>
                  <p className="text-xs opacity-60">Clients with a no-show, or two or more late cancels, in the last 180 days. Worth a confirmation call.</p>
                  <ul className="divide-y divide-[var(--rule)] text-sm">
                    {data.bookedSoon.map((b, i) => (
                      <li key={i} className="flex flex-wrap items-baseline justify-between gap-x-3 py-1.5">
                        <span className="min-w-0">
                          <span className="font-semibold">{b.clientName}</span>
                          <span className="block text-xs opacity-70">
                            {b.date === data.to ? 'Today' : 'Tomorrow'}{b.time && ` at ${clock(b.time)}`} · {[b.stylist, b.services].filter(Boolean).join(' · ')}
                          </span>
                        </span>
                        <span className="text-xs font-semibold">{counts(b.noShows, b.lateCancels)}</span>
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </section>
          )}

          <section className="card space-y-2 p-5">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h2 className="text-lg font-extrabold">Clients</h2>
              <label className="flex items-center gap-2 text-xs">
                <input type="checkbox" checked={repeatOnly} onChange={(e) => { setRepeatOnly(e.target.checked); setShowAll(false); }} />
                Only clients who missed more than once
              </label>
            </div>
            {clients.length === 0 ? (
              <p className="text-sm opacity-70">
                {data.clients.length === 0 ? 'No missed appointments in this range yet.' : 'Nobody missed more than once in this range.'}
              </p>
            ) : (
              <>
                <ul className="divide-y divide-[var(--rule)] text-sm">
                  {shown.map((c) => <ClientRow key={c.clientId} c={c} />)}
                </ul>
                {clients.length > shown.length && (
                  <button type="button" className="btn-ghost" onClick={() => setShowAll(true)}>
                    Show all {clients.length}
                  </button>
                )}
              </>
            )}
          </section>

          {data.stylists.length > 0 && (
            <section className="card space-y-2 p-5">
              <h2 className="text-lg font-extrabold">By stylist</h2>
              <table className="w-full text-sm">
                <thead>
                  <tr className="text-left text-xs uppercase tracking-wide opacity-60">
                    <th className="py-1 font-semibold">Stylist</th>
                    <th className="py-1 text-right font-semibold">No-shows</th>
                    <th className="py-1 text-right font-semibold">Late cancels</th>
                    <th className="py-1 text-right font-semibold">Booked for no-shows</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--rule)]">
                  {data.stylists.map((s) => (
                    <tr key={s.name}>
                      <td className="py-1.5 font-semibold">{s.name}</td>
                      <td className="py-1.5 text-right tabular-nums">{s.noShows}</td>
                      <td className="py-1.5 text-right tabular-nums">{s.lateCancels}</td>
                      <td className="py-1.5 text-right tabular-nums">{money(s.noShowValue)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </section>
          )}

          <section className="space-y-1 text-xs opacity-70">
            {data.problem && <p className="text-[var(--warn)] opacity-100">Last pull: {data.problem}</p>}
            {stillFilling && (
              <p className="text-[var(--warn)] opacity-100">
                Still filling in from Salon Ultimate: goes back to {formatDate(data.coveredFrom)} so far.
              </p>
            )}
            {data.coveredFrom == null && <p>The first pull from Salon Ultimate runs within 15 minutes.</p>}
            <p>
              No-shows are what&apos;s marked on the appointment book. Late cancels are cancellations made less than
              24 hours before the appointment, from the Appointment Audits report.
              {data.refreshedAt && <> Last pulled {formatDateTime(data.refreshedAt)}.</>}
            </p>
            <button type="button" className="btn-ghost mt-1" disabled={refreshing} onClick={refresh}>
              {refreshing ? 'Pulling…' : 'Pull the last few days now'}
            </button>
          </section>
        </>
      )}
    </div>
  );
}
