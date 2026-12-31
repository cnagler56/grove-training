'use client';

import { useLayoutEffect, useRef, useState } from 'react';
import type { StatLine } from '@/src/lib/api';
import { hours, money, moneyCents } from '@/src/lib/format';
import { weekRangeLabel } from '@/src/lib/schedule';

/**
 * The "Every week" table from My week: one row per Saturday–Friday week, newest first.
 * Columns only appear when some week has them, so pay columns (rate, tips) show up only
 * when the server sent them: to the employee themselves, or on an Employee info profile to people
 * who can see the Payroll tab. With `onPick`, rows can be clicked to pick a week.
 * Shows {@link VISIBLE_WEEKS} weeks, then scrolls under a header that stays put.
 */
const VISIBLE_WEEKS = 10;

export default function EveryWeekTable({ weeks, picked, onPick }: {
  weeks: StatLine[];
  picked?: number;
  onPick?: (i: number) => void;
}) {
  const showServices = weeks.some((w) => w.colors !== null);
  const showPay = weeks.some((w) => w.payRate !== null);
  const showTips = weeks.some((w) => w.tips !== null);
  const showCounts = weeks.some((w) => w.services !== null);

  // Tall enough for the header and the first ten rows, measured so it fits whatever the rows hold.
  const tableRef = useRef<HTMLTableElement>(null);
  const [maxHeight, setMaxHeight] = useState<number | undefined>(undefined);
  useLayoutEffect(() => {
    const table = tableRef.current;
    if (!table || weeks.length <= VISIBLE_WEEKS) {
      setMaxHeight(undefined);
      return;
    }
    const head = table.tHead?.getBoundingClientRect().height ?? 0;
    const row = table.tBodies[0]?.rows[VISIBLE_WEEKS - 1]?.getBoundingClientRect();
    const top = table.tBodies[0]?.getBoundingClientRect().top ?? 0;
    setMaxHeight(row ? Math.ceil(head + row.bottom - top) : undefined);
  }, [weeks]);

  return (
    <div className="mt-3 overflow-auto" style={{ maxHeight }}>
    <table ref={tableRef} className="w-full text-left text-sm">
      <thead className="sticky top-0 z-10 whitespace-nowrap bg-[var(--surface)] text-xs uppercase tracking-wide shadow-[inset_0_-1px_0_var(--border)] [color:color-mix(in_srgb,var(--foreground)_60%,transparent)]">
        <tr>
          <th className="px-4 py-2 font-semibold">Week of</th>
          {showCounts && <th className="px-2 py-2 text-right font-semibold">Services</th>}
          {showCounts && <th className="px-2 py-2 text-right font-semibold">Clients</th>}
          {showServices && <th className="px-2 py-2 text-right font-semibold">Colors</th>}
          {showServices && <th className="px-2 py-2 text-right font-semibold">Treatments</th>}
          {showServices && <th className="px-2 py-2 text-right font-semibold">Waxes</th>}
          <th className="px-2 py-2 text-right font-semibold">Service</th>
          <th className="px-2 py-2 text-right font-semibold">Retail</th>
          <th className="px-2 py-2 text-right font-semibold">Per guest</th>
          <th className="px-2 py-2 text-right font-semibold">PPH</th>
          {showPay && <th className="px-2 py-2 text-right font-semibold">Rate</th>}
          {showTips && <th className="px-2 py-2 text-right font-semibold">Card tips</th>}
          {showTips && <th className="px-2 py-2 text-right font-semibold">Card tips/hr</th>}
          {showPay && showTips && <th className="px-2 py-2 text-right font-semibold">Total/hr</th>}
          <th className="px-4 py-2 text-right font-semibold">Hours</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-[var(--border)]">
        {weeks.map((w, i) => (
          <tr
            key={w.weekStart}
            onClick={onPick ? () => onPick(i) : undefined}
            className={onPick
              ? `cursor-pointer ${i === picked ? 'bg-[var(--accent-soft)] font-semibold' : 'hover:bg-[var(--surface-2)]'}`
              : ''}
          >
            <td className="whitespace-nowrap px-4 py-2">{weekRangeLabel(w.weekStart)}</td>
            {showCounts && <td className="px-2 py-2 text-right">{w.services ?? ''}</td>}
            {showCounts && <td className="px-2 py-2 text-right">{w.clients ?? ''}</td>}
            {showServices && <td className="px-2 py-2 text-right">{w.colors ?? ''}</td>}
            {showServices && <td className="px-2 py-2 text-right">{w.treatments ?? ''}</td>}
            {showServices && <td className="px-2 py-2 text-right">{w.waxes ?? ''}</td>}
            <td className="px-2 py-2 text-right">{money(w.serviceSales)}</td>
            <td className="px-2 py-2 text-right">{money(w.retailSales)}</td>
            <td className="px-2 py-2 text-right">{moneyCents(w.productPerGuest)}</td>
            <td className="px-2 py-2 text-right">{w.floorHours > 0 ? moneyCents(w.pph) : ''}</td>
            {showPay && <td className="px-2 py-2 text-right">{w.payRate === null ? '' : moneyCents(w.payRate)}</td>}
            {showTips && <td className="px-2 py-2 text-right">{w.tips === null ? '' : money(w.tips)}</td>}
            {showTips && <td className="px-2 py-2 text-right">{w.tipsPerHour === null ? '' : moneyCents(w.tipsPerHour)}</td>}
            {showPay && showTips && (
              <td className="px-2 py-2 text-right font-semibold">{w.totalPerHour === null ? '' : moneyCents(w.totalPerHour)}</td>
            )}
            <td className="px-4 py-2 text-right">{hours(w.floorHours)}</td>
          </tr>
        ))}
      </tbody>
    </table>
    </div>
  );
}
