'use client';

import { useEffect, useState } from 'react';
import { api, type LoyaltyHome, type RateDay } from '@/src/lib/api';
import { longDayLabel, todayIso } from '@/src/lib/schedule';

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October',
  'November', 'December'];
const BAR_COLOR = '#3f74a3';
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
  const days = [...data.days].reverse();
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

      {days.length > 0 && (
        <div>
          <h3 className="mb-1 text-sm font-bold">Open days, last two weeks</h3>
          <ul className="divide-y divide-[var(--border)] text-sm">
            {days.map((d) => <DayRow key={d.date} day={d} today={today} />)}
          </ul>
        </div>
      )}

      <p className="text-xs opacity-50">
        Check-ins are different phone numbers at the kiosk that day, reward visits included. Clients are from Salon Ultimate.
      </p>
    </section>
  );
}

function DayRow({ day, today }: { day: RateDay; today: string }) {
  const rate = day.visitors != null && day.clients ? Math.min(1, day.visitors / day.clients) : null;
  return (
    <li className="flex items-center gap-3 py-1">
      <span className="w-28 shrink-0">{day.date === today ? 'Today' : longDayLabel(day.date)}</span>
      <span className="h-2 min-w-0 flex-1 overflow-hidden rounded bg-[var(--surface-2)]">
        {rate != null && <span className="block h-full rounded" style={{ width: `${rate * 100}%`, background: BAR_COLOR }} />}
      </span>
      <span className="w-20 shrink-0 text-right tabular-nums opacity-70">
        {day.visitors != null && day.clients != null ? `${day.visitors} / ${day.clients}` : 'Not in yet'}
      </span>
      <span className="w-10 shrink-0 text-right font-semibold tabular-nums">{pct(day.visitors, day.clients)}</span>
    </li>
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
