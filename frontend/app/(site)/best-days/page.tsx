'use client';

import { useEffect, useState } from 'react';
import { api, type BestDays } from '@/src/lib/api';
import { formatDate, money } from '@/src/lib/format';

const weekday = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-US', { weekday: 'long' });

/** Owners only (Numbers menu): the ten highest sales days on record, from Salon Ultimate. */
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
        <ol className="divide-y divide-[var(--border)] text-sm">
          {data.days.map((d, i) => (
            <li key={d.date} className="flex items-center gap-3 py-1.5">
              <span className="w-6 shrink-0 text-right font-semibold tabular-nums opacity-60">{i + 1}</span>
              <span className="min-w-0 flex-1">
                <span className="font-semibold">{formatDate(d.date)}</span> <span className="opacity-70">{weekday(d.date)}</span>
              </span>
              <span className="text-right">
                <span className="block font-extrabold tabular-nums">{money(d.total)}</span>
                <span className="block text-[11px] tabular-nums opacity-60">{money(d.services)} services · {money(d.retail)} retail</span>
              </span>
            </li>
          ))}
        </ol>
      )}
      {data.days.length > 0 && !data.complete && (
        <p className="text-xs text-[var(--warn)]">Older months are still filling in, so this list can change.</p>
      )}
      <p className="text-xs opacity-50">Services after discounts plus retail, through yesterday, from Salon Ultimate.</p>
      </section>
    </div>
  );
}
