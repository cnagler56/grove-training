'use client';

import { useState } from 'react';
import type { ReviewLine, ReviewNumbers } from '@/src/lib/api';
import { showReviewNumber } from '@/src/lib/reviews';
import { addDays, weekRangeLabel } from '@/src/lib/schedule';

/** One hue, as on the Home charts: darker for the weeks since the last review, lighter for the ones before. */
const SINCE_COLOR = '#3f74a3';
const EARLIER_COLOR = '#8ab4d9';
/** The tallest bar, in pixels; the rest of the space is for its number. */
const BAR_HEIGHT = 120;
const monthOf = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-US', { month: 'short' });

/** One number at a time, week by week over the last two months, oldest on the left, each bar with its number on top. */
export default function ReviewTrend({ data }: { data: ReviewNumbers }) {
  const lines = data.lines.filter((l): l is ReviewLine & { weekly: (number | null)[] } => !!l.weekly?.some((v) => v));
  const [label, setLabel] = useState<string | null>(null);
  const [asTable, setAsTable] = useState(false);
  const line = lines.find((l) => l.label === label) ?? lines[0];
  if (!line) return null;

  const { weekly } = line;
  const max = Math.max(...weekly.map((v) => v ?? 0));
  // A week counts toward the review period its Friday falls in, the same as in the table above.
  const isSince = (week: string) => data.lastMeeting !== null && addDays(week, 6) >= data.since.from;
  const anySince = data.weeks.some(isSince);
  const word = (v: number | null) => (v === null ? 'No numbers' : showReviewNumber(line, v));

  return (
    <div className="mt-5 border-t border-[var(--border)] pt-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h4 className="font-extrabold">Week by week, last two months</h4>
        <button type="button" className="text-xs font-semibold hover:underline" onClick={() => setAsTable(!asTable)}>
          {asTable ? 'Show as a chart' : 'Show as a table'}
        </button>
      </div>
      <label className="mt-2 block">
        <span className="sr-only">Number to show</span>
        <select className="input sm:max-w-60" value={line.label} onChange={(e) => setLabel(e.target.value)}>
          {lines.map((l) => <option key={l.label}>{l.label}</option>)}
        </select>
      </label>

      {asTable ? (
        <table className="mt-3 w-full tabular-nums">
          <thead className="border-b border-[var(--border)] text-xs">
            <tr>
              <th className="py-2 text-left font-semibold">Week</th>
              <th className="py-2 text-right font-semibold">{line.label}</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[var(--border)]">
            {data.weeks.map((w, i) => (
              <tr key={w}>
                <th scope="row" className="py-1.5 text-left font-normal">{weekRangeLabel(w)}</th>
                <td className={`py-1.5 text-right ${weekly[i] === null ? 'opacity-60' : 'font-bold'}`}>{word(weekly[i])}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        <div className="mt-3">
          {anySince && (
            <div className="mb-1 flex flex-wrap gap-x-4 gap-y-1 text-xs">
              <span className="flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-sm" style={{ background: EARLIER_COLOR }} />Before the last review
              </span>
              <span className="flex items-center gap-1.5">
                <span className="h-2.5 w-2.5 rounded-sm" style={{ background: SINCE_COLOR }} />Since the last review
              </span>
            </div>
          )}
          <ul className="flex">
            {data.weeks.map((w, i) => {
              const v = weekly[i];
              return (
                <li key={w} className="min-w-0 flex-1 text-center text-[11px] leading-tight">
                  <span className="sr-only">{weekRangeLabel(w)}: {word(v)}</span>
                  <span aria-hidden="true">
                    <span className="flex h-36 flex-col items-center justify-end border-b border-[var(--border)]">
                      <span className={`mb-1 whitespace-nowrap text-[10px] tabular-nums tracking-tight sm:text-xs ${v === null ? 'opacity-60' : 'font-bold'}`}>
                        {v === null ? 'None' : showReviewNumber(line, v)}
                      </span>
                      <span className="w-3/5 max-w-6 shrink-0 rounded-t"
                        style={{ height: v && v > 0 ? Math.max(2, (v / max) * BAR_HEIGHT) : 0, background: isSince(w) ? SINCE_COLOR : EARLIER_COLOR }} />
                    </span>
                    <span className="mt-1 block opacity-70">{monthOf(w)}</span>
                    <span className="block tabular-nums">{Number(w.slice(8, 10))}</span>
                  </span>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </div>
  );
}
