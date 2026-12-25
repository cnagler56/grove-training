'use client';

import { useEffect, useState } from 'react';
import { api, type HaircutTimes as Times } from '@/src/lib/api';
import { formatDate } from '@/src/lib/format';

const minutes = (n: number | null) => (n === null ? 'None' : `${n} min`);

/** "6 min over", "4 min under" or "On time": the real average against the booked time. */
function Gap({ actual, set }: { actual: number | null; set: number | null }) {
  if (actual === null || set === null) return null;
  const diff = actual - set;
  if (diff === 0) return <span className="opacity-70">On time</span>;
  return <span className="font-bold">{Math.abs(diff)} min {diff > 0 ? 'over' : 'under'}</span>;
}

/**
 * How long a stylist's men's and women's cuts really take next to the time Salon Ultimate books
 * for them, so the manager can decide whether that time should change.
 */
export default function HaircutTimes({ employeeId, employeeName, mine = false }: { employeeId: number; employeeName: string; mine?: boolean }) {
  const [data, setData] = useState<Times | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.haircutTimes(employeeId).then(setData)
      .catch((e) => setError(e instanceof Error ? e.message : 'Could not load haircut times'));
  }, [employeeId]);

  if (error) return <p className="text-sm text-[var(--danger)]">{error}</p>;
  if (!data) return <p className="text-sm opacity-60">Loading haircut times…</p>;
  return <HaircutTimesTable data={data} employeeName={employeeName} mine={mine} />;
}

/** The table itself, also shown with a meeting already held. `mine`: the employee is looking at their own. */
export function HaircutTimesTable({ data, employeeName, mine = false }: { data: Times; employeeName: string; mine?: boolean }) {
  // Not matched to Salon Ultimate (the numbers above already say so), or someone who doesn't cut hair.
  if (!data.linked || (!data.problem && data.cuts.every((c) => c.actual === null && c.set === null))) return null;

  return (
    <section className="rounded-xl border border-[var(--border)] p-4 text-sm">
      <h3 className="font-extrabold">Haircut times</h3>
      {data.problem ? (
        <p className="mt-1 opacity-70">{data.problem}</p>
      ) : (
        <>
          <table className="mt-3 w-full text-xs sm:text-sm tabular-nums">
            <thead className="border-b border-[var(--border)] text-left align-bottom text-xs">
              <tr>
                <th className="py-2 pr-2 font-semibold opacity-60"><span className="sr-only">Cut</span></th>
                <th className="px-1 py-2 text-right font-semibold sm:px-2">
                  Average time
                  <span className="block font-normal opacity-60">{formatDate(data.from, false)} to {formatDate(data.to, false)}</span>
                </th>
                <th className="px-1 py-2 text-right font-semibold sm:px-2">Set time</th>
                <th className="py-2 pl-2 text-right font-semibold">Difference</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border)]">
              {data.cuts.map((c) => (
                <tr key={c.label}>
                  <th scope="row" className="py-2 pr-2 text-left font-semibold">{c.label}</th>
                  <td className="whitespace-nowrap px-1 py-2 text-right font-bold sm:px-2">{minutes(c.actual)}</td>
                  <td className="whitespace-nowrap px-1 py-2 text-right sm:px-2">{minutes(c.set)}</td>
                  <td className="whitespace-nowrap py-2 pl-2 text-right"><Gap actual={c.actual} set={c.set} /></td>
                </tr>
              ))}
            </tbody>
          </table>
          {data.setProblem && <p className="mt-2 text-xs text-[var(--danger)]">{data.setProblem}</p>}
          <p className="mt-2 text-xs opacity-60">
            Average time comes from Salon Ultimate&apos;s Employee Service Efficiency report. Set time is what Salon Ultimate
            books for {mine ? 'you' : `${employeeName}, from the Services tab of their employee record, where you can change it`}.
          </p>
        </>
      )}
    </section>
  );
}
