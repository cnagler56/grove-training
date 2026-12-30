'use client';

import { useEffect, useState } from 'react';
import { api, type BestDays } from '@/src/lib/api';

type Day = BestDays['days'][number];

/** One ranked list of days, best first. */
function DayList({ days, showWeekday }: { days: Day[]; showWeekday: boolean }) {
  return (
    <ol className="divide-y divide-[var(--border)] text-sm">
      {days.map((d, i) => (
        <li key={d.date} className="flex items-center gap-3 py-1.5">
          <span className="w-6 shrink-0 text-right font-semibold tabular-nums opacity-60">{i + 1}</span>
          <span className="min-w-0 flex-1">
            <span className="font-semibold">{formatDate(d.date)}</span>
            {showWeekday && <> <span className="opacity-70">{weekday(d.date)}</span></>}
          </span>
          <span className="text-right">
            <span className="block font-extrabold tabular-nums">{money(d.total)}</span>
            <span className="block text-[11px] tabular-nums opacity-60">{money(d.services)} services · {money(d.retail)} retail</span>
          </span>
        </li>
      ))}
    </ol>
  );
}
import { formatDate, money } from '@/src/lib/format';

const weekday = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-US', { weekday: 'long' });

/**
 * Numbers menu, for owners and the roles they pick on Settings: the ten highest sales days on record, from Salon Ultimate,
 * and the ten best Sundays on their own (shorter hours, so they never make the main list).
 */
export default function BestDaysPage() {
  const [data, setData] = useState<BestDays | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.bestDays().then(setData).catch((e) => setError(e.message));
  }, []);

  if (error) return <section className="card p-5 text-sm text-[var(--danger)]">{error}</section>;
  if (!data) return <section className="card p-5 text-sm opacity-60">Loading best days…</section>;

  return (
    <div className="max-w-2xl space-y-4">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h1 className="text-2xl font-extrabold">Top 10 days</h1>
        {data.since && <span className="text-xs opacity-60">Since {formatDate(data.since)}</span>}
      </div>
      <section className="card space-y-3 p-5">
      {data.days.length === 0 ? (
        <p className="text-sm opacity-70">
          {data.configured ? 'Past sales are still filling in from Salon Ultimate.' : 'Salon Ultimate sign-in isn’t set up on the server.'}
        </p>
      ) : (
        <DayList days={data.days} showWeekday />
      )}
      {data.days.length > 0 && !data.complete && (
        <p className="text-xs text-[var(--warn)]">Older months are still filling in, so this list can change.</p>
      )}
      <p className="text-xs opacity-50">Services after discounts plus retail, through yesterday, from Salon Ultimate.</p>
      </section>
      {data.sundays.length > 0 && (
        <section className="card space-y-3 p-5">
          <h2 className="text-lg font-extrabold">Top 10 Sundays</h2>
          <DayList days={data.sundays} showWeekday={false} />
          <p className="text-xs opacity-50">Sundays have shorter hours, so they&apos;re ranked on their own.</p>
        </section>
      )}
    </div>
  );
}
