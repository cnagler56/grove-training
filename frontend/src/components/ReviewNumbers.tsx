'use client';

import { useEffect, useState } from 'react';
import { api, type ReviewLine, type ReviewNumbers as Numbers } from '@/src/lib/api';
import { formatDate } from '@/src/lib/format';
import { showReviewNumber } from '@/src/lib/reviews';
import ReviewTrend from './ReviewTrend';

const show = (l: ReviewLine, n: number | null) => (n === null ? 'None yet' : showReviewNumber(l, n));

/** "Up 12%", "Down 8%", or for plain counts "1 more". */
function Change({ line }: { line: ReviewLine }) {
  const { since, before, unit } = line;
  if (since === null || before === null) return null;
  const diff = since - before;
  if (unit === 'COUNT') {
    return <span className="opacity-70">{diff === 0 ? 'Same' : `${Math.abs(diff)} ${diff > 0 ? 'more' : 'fewer'}`}</span>;
  }
  const pct = before > 0 ? Math.round((diff / before) * 100) : null;
  if (diff === 0 || pct === 0) return <span className="opacity-70">Same</span>;
  return (
    <span className={`font-bold ${diff > 0 ? 'text-[var(--success)]' : 'text-[var(--danger)]'}`}>
      {diff > 0 ? 'Up' : 'Down'}{pct !== null && ` ${Math.abs(pct)}%`}
    </span>
  );
}

const range = (from: string, to: string) =>
  (from === to ? formatDate(from, false) : `${formatDate(from, false)} to ${formatDate(to, false)}`);

/**
 * How an employee has done since their last meeting, next to the period before. For the manager who meets
 * with them, and with `mine` for the employee while their meeting is going on.
 */
export default function ReviewNumbers({ employeeId, employeeName, mine = false }: { employeeId: number; employeeName: string; mine?: boolean }) {
  const [data, setData] = useState<Numbers | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.reviewNumbers(employeeId).then(setData)
      .catch((e) => setError(e instanceof Error ? e.message : 'Could not load the numbers'));
  }, [employeeId]);

  if (error) return <p className="text-sm text-[var(--danger)]">{error}</p>;
  if (!data) return <p className="text-sm opacity-60">Loading the numbers…</p>;
  return <ReviewNumbersTable data={data} employeeName={employeeName} mine={mine} />;
}

/** The table and trend themselves, also shown with a meeting already held (`past`). */
export function ReviewNumbersTable({ data, employeeName, mine = false, past = false }: {
  data: Numbers;
  employeeName: string;
  mine?: boolean;
  past?: boolean;
}) {
  // Numbers with nothing in either period are only here for the trend.
  const compared = data.lines.filter((l) => l.unit === 'COUNT' || l.since || l.before);
  const who = mine ? 'You' : employeeName;
  const metToday = data.since.from > data.since.to;

  return (
    <section className="rounded-xl border border-[var(--border)] p-4 text-sm">
      <h3 className="font-extrabold">
        {data.lastMeeting ? `${who} since the ${past ? 'review before, on' : 'last review on'} ${formatDate(data.lastMeeting, false)}` : `${who} lately`}
      </h3>
      {!data.linked ? (
        <p className="mt-1 opacity-70">
          Sales numbers aren&apos;t showing because this account isn&apos;t matched to a Salon Ultimate name.{' '}
          {mine ? 'Ask a manager to set it.' : 'Set it on their Employee info profile.'}
        </p>
      ) : data.since.weeks === 0 && (
        <p className="mt-1 opacity-70">
          {data.lastMeeting ? 'No full week of sales numbers since the last review yet.' : 'No sales numbers for this time yet.'}
        </p>
      )}
      <table className="mt-3 w-full text-xs sm:text-sm tabular-nums">
        <thead className="border-b border-[var(--border)] text-left align-bottom text-xs">
          <tr>
            <th className="py-2 pr-2 font-semibold opacity-60"><span className="sr-only">Number</span></th>
            <th className="px-1 py-2 text-right sm:px-2 font-semibold">
              {data.lastMeeting ? 'Since last review' : 'Latest'}
              {!metToday && <span className="block font-normal opacity-60">{range(data.since.from, data.since.to)}</span>}
            </th>
            <th className="px-1 py-2 text-right sm:px-2 font-semibold">
              {data.beforeIsReview ? 'Previous review period' : 'Time before that'}
              <span className="block font-normal opacity-60">{range(data.before.from, data.before.to)}</span>
            </th>
            <th className="py-2 pl-2 text-right font-semibold">Change</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--border)]">
          {compared.map((l) => (
            <tr key={l.label}>
              <th scope="row" className="py-2 pr-2 text-left font-semibold">{l.label}</th>
              <td className="px-1 py-2 text-right sm:px-2 font-bold">{show(l, l.since)}</td>
              <td className="px-1 py-2 text-right sm:px-2 opacity-70">{l.before === null ? 'None' : show(l, l.before)}</td>
              <td className="whitespace-nowrap py-2 pl-2 text-right"><Change line={l} /></td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="mt-2 text-xs opacity-60">
        Sales numbers are weekly averages, from the full Saturday to Friday weeks that ended in each period.
        {!mine && !past && ` ${employeeName} sees these too once you start the meeting${data.lines.some((l) => l.label === 'Call ins') ? ', except call ins' : ''}.`}
      </p>
      <ReviewTrend data={data} />
    </section>
  );
}
