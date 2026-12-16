'use client';

import { useEffect, useState } from 'react';
import { api, type LoyaltyHome, type RateDay } from '@/src/lib/api';
import { addDays, longDayLabel, todayIso } from '@/src/lib/schedule';

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October',
  'November', 'December'];
/** Clients and check-ins count the same people, so one hue: lighter for all clients, darker for those who checked in. */
const CHECKED_IN_COLOR = '#3f74a3';
const CLIENTS_COLOR = '#8ab4d9';
const DAY_LETTER = ['Su', 'M', 'Tu', 'W', 'Th', 'F', 'Sa'];
/** Days on the chart, today included. */
const CHART_DAYS = 14;
const n = (x: number | null | undefined) => (x ?? 0).toLocaleString('en-US');

/** "77%", or "-" when there's nothing to divide by. */
const pct = (part: number | null | undefined, whole: number | null | undefined) =>
  part != null && whole ? `${Math.round((part / whole) * 100)}%` : '-';

/** "8:30 PM" from "2026-11-18T20:30:00". */
const clock = (iso: string) => new Date(iso).toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' });

/**
 * Home: how many of each day's clients checked in at the iVision kiosk, this month and last,
 * and coupons redeemed over the last 30 days. Check-ins are pulled with the day's sales,
 * 30 minutes after closing.
 */
export default function CheckInCard() {
  const [data, setData] = useState<LoyaltyHome | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.loyaltyHome().then(setData).catch((e) => setError(e.message));
  }, []);

  if (error) return <section className="card p-5 text-sm text-[var(--danger)]">{error}</section>;
  if (!data) return <section className="card p-5 text-sm opacity-60">Loading check-ins…</section>;

  if (!data.configured) {
    return (
      <section className="card space-y-1 p-5">
        <h2 className="text-lg font-extrabold">Check-ins</h2>
        <p className="text-sm opacity-70">iVision sign-in isn’t set up on the server yet.</p>
      </section>
    );
  }

  const today = todayIso();
  const monthIndex = Number(today.slice(5, 7)) - 1;
  const month = MONTHS[monthIndex];
  const lastMonth = MONTHS[(monthIndex + 11) % 12];
  const latest = data.latest;
  const todayIn = data.days.some((d) => d.date === today && d.visitors != null);

  return (
    <section className="card space-y-4 p-5">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-lg font-extrabold">Check-ins</h2>
        <span className="text-xs opacity-60">
          {todayIn ? 'Today’s check-ins are in' : `Today’s check-ins come in at ${clock(data.todayPullsAt)}`}
        </span>
      </div>

      {latest ? (
        <div>
          <div className="text-xs font-semibold uppercase tracking-wide opacity-60">
            {latest.date === today ? 'Today' : longDayLabel(latest.date)}
          </div>
          <div className="text-3xl font-extrabold tabular-nums">{pct(latest.visitors, latest.clients)}</div>
          <div className="text-sm opacity-70">{latest.visitors} of {latest.clients} clients checked in</div>
        </div>
      ) : (
        <p className="text-sm opacity-70">No days with both check-ins and clients yet. They fill in after closing.</p>
      )}

      <div className="grid grid-cols-3 gap-2">
        <Tile label={`${month} so far`} value={pct(data.monthVisitors, data.monthClients)}
          note={data.monthClients ? `${n(data.monthVisitors)} of ${n(data.monthClients)}` : undefined} />
        <Tile label={lastMonth} value={pct(data.lastMonthVisitors, data.lastMonthClients)}
          note={data.lastMonthClients ? `${n(data.lastMonthVisitors)} of ${n(data.lastMonthClients)}` : undefined} />
        <Tile label="Coupons, last 30 days" value={pct(data.couponsRedeemed, data.couponsIssued)}
          note={data.couponsIssued != null ? `${n(data.couponsRedeemed)} of ${n(data.couponsIssued)} redeemed` : undefined} />
      </div>
      {data.problem && <p className="text-xs text-[var(--warn)]">Coupons: {data.problem}</p>}

      <div>
        <h3 className="mb-1 text-sm font-bold">Check-ins, last two weeks</h3>
        <Legend />
        <CheckInChart days={data.days} today={today} />
      </div>

      <p className="text-xs opacity-50">
        Check-ins are different phone numbers at the kiosk that day, reward visits included. Clients are from Salon Ultimate.
      </p>
    </section>
  );
}

function Legend() {
  return (
    <div className="mb-1 flex flex-wrap gap-x-4 gap-y-1 text-xs">
      <span className="flex items-center gap-1.5"><span className="h-2.5 w-2.5 rounded-sm" style={{ background: CLIENTS_COLOR }} />Clients</span>
      <span className="flex items-center gap-1.5"><span className="h-2.5 w-2.5 rounded-sm" style={{ background: CHECKED_IN_COLOR }} />Checked in</span>
    </div>
  );
}

/**
 * Two bars per day, like the Business card's sales chart: the day's clients, then how many of them
 * checked in, oldest day on the left. Closed days and days not in yet have no bars.
 */
function CheckInChart({ days, today }: { days: RateDay[]; today: string }) {
  const [hover, setHover] = useState<string | null>(null);
  const byDate = new Map(days.map((d) => [d.date, d]));
  const dates = Array.from({ length: CHART_DAYS }, (_, i) => addDays(today, i - (CHART_DAYS - 1)));
  const max = Math.max(1, ...days.map((d) => Math.max(d.clients ?? 0, d.visitors ?? 0)));
  const height = (v: number | null | undefined) => (v ? Math.max(2, (v / max) * 100) : 0);
  const band = (date: string, i: number) =>
    hover === date ? 'bg-[var(--accent-soft)]' : i % 2 === 0 ? 'bg-[var(--surface-2)]' : '';
  const word = (date: string) => {
    const d = byDate.get(date);
    if (!d) return date === today ? 'Not in yet' : 'Closed';
    if (d.visitors == null || d.clients == null) return 'Not in yet';
    return null;
  };
  const hovered = hover ? byDate.get(hover) : undefined;

  return (
    <div>
      <div className="relative">
        <div className="pointer-events-none absolute inset-x-0 top-0 border-t border-dashed border-[var(--border)]" />
        <div className="flex h-36 items-end border-b border-[var(--border)]" onMouseLeave={() => setHover(null)}>
          {dates.map((date, i) => {
            const d = byDate.get(date);
            const w = word(date);
            return (
              <div key={date} className={`flex h-full min-w-0 flex-1 cursor-default items-end gap-[2px] px-[3px] ${band(date, i)}`}
                onMouseEnter={() => setHover(date)} onClick={() => setHover(date)}
                aria-label={`${longDayLabel(date)}: ${w ?? `${d?.visitors} of ${d?.clients} clients checked in, ${pct(d?.visitors, d?.clients)}`}`}>
                <div className="w-1/2 rounded-t" style={{ height: `${w ? 0 : height(d?.clients)}%`, background: CLIENTS_COLOR }} />
                <div className="w-1/2 rounded-t" style={{ height: `${w ? 0 : height(d?.visitors)}%`, background: CHECKED_IN_COLOR }} />
              </div>
            );
          })}
        </div>
      </div>
      <div className="flex" onMouseLeave={() => setHover(null)}>
        {dates.map((date, i) => {
          const d = byDate.get(date);
          return (
            <div key={date} className={`min-w-0 flex-1 rounded-b pb-0.5 pt-0.5 text-center text-[10px] leading-tight ${band(date, i)}`}
              onMouseEnter={() => setHover(date)} onClick={() => setHover(date)}>
              <div className={`font-semibold ${date === today ? '' : 'opacity-60'}`}>{DAY_LETTER[new Date(`${date}T12:00:00`).getDay()]}</div>
              <div className={`tabular-nums ${date === today ? 'font-semibold' : 'opacity-60'}`}>{Number(date.slice(8, 10))}</div>
              <div className="font-semibold tabular-nums">{word(date) ? '' : pct(d?.visitors, d?.clients)}</div>
            </div>
          );
        })}
      </div>
      <div className="mt-1 flex justify-end text-[10px] opacity-60">
        <span className="tabular-nums">Dashed line: busiest day, {max} clients</span>
      </div>
      <div className="mt-1 min-h-10 rounded-lg bg-[var(--surface-2)] px-2.5 py-1.5 text-xs">
        {hover ? (
          <>
            <b>{longDayLabel(hover)}</b>{' '}
            {word(hover) ? (
              <span className="opacity-70">{word(hover)}</span>
            ) : (
              <>
                <span className="font-semibold tabular-nums">{pct(hovered?.visitors, hovered?.clients)}</span>
                <span className="opacity-70"> · {hovered?.visitors} of {hovered?.clients} clients checked in</span>
              </>
            )}
          </>
        ) : (
          <span className="opacity-60">Point at a day to see its numbers.</span>
        )}
      </div>
    </div>
  );
}

function Tile({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div className="rounded-lg bg-[var(--surface-2)] p-2.5">
      <div className="text-[11px] font-semibold uppercase leading-tight tracking-wide opacity-60">{label}</div>
      <div className="mt-0.5 text-lg font-extrabold tabular-nums">{value}</div>
      {note && <div className="text-[11px] opacity-60">{note}</div>}
    </div>
  );
}
