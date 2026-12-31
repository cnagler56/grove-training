'use client';

import { useEffect, useRef, useState } from 'react';
import type { Person, RosterEntry, TemplateShift } from '@/src/lib/api';
import CoverageRows from '@/src/components/CoverageRows';
import { useDialogs } from '@/src/components/Dialogs';
import { SALON } from '@/src/lib/salon';
import { dayHoursLabel, openCloseList } from '@/src/lib/homeContent';
import { useHomeContent } from '@/src/lib/useHomeContent';
import {
  addMinutes, dayLabel, hhmm, longDayLabel, maxAtOnce, hoursLabel, shiftHours, shiftLabel, startsReceptionists,
  TIME_STEP_MINUTES, timeLabel, timeOptions, weekday,
} from '@/src/lib/schedule';

/** A day for one person: a shift, or RO (requested off: no times). */
export type Cell = { start: string; end: string; note: string; off?: boolean };
export const cellKey = (userId: number, date: string) => `${userId}|${date}`;
const key = cellKey;
export const templateCell = (s: TemplateShift): Cell => (s.type === 'REQUESTED_OFF'
  ? { start: '', end: '', note: s.note ?? '', off: true }
  : { start: hhmm(s.start ?? ''), end: hhmm(s.end ?? ''), note: s.note ?? '' });
/** Room left under the grid for the color key and page margin. */
const GRID_BOTTOM_SPACE = 44;
/** On a very short screen, keep the grid usable and let the page scroll instead. */
const GRID_MIN_HEIGHT = 340;

/** Shift color: green opens, red closes, blue does both, gray neither. Same rule as the Openers and Closers counts. */
function shiftShade(openClose: [string, string][], date: string, start: string, end: string) {
  const [open, close] = openClose[weekday(date)];
  const opens = start <= open;
  const closes = end >= close;
  if (opens && closes) return 'bg-blue-100';
  if (opens) return 'bg-green-100';
  if (closes) return 'bg-red-100';
  return 'bg-gray-200';
}

/**
 * The grid for filling in a Saturday-to-Friday week: the MOD row, a row per
 * person, and coverage. Used for a real week and for the schedule template,
 * whose days are any week's dates shown by `dayName` alone.
 */
export default function ScheduleGrid({
  days, staff, cells, notes, mods, modChoices, modName, readOnly = false, editing, setEditing, onCell, onMod, onNote, onRemove, removed = [], onAddBack, hint,
  dayName = dayLabel, longDayName = longDayLabel,
}: {
  days: string[];
  staff: RosterEntry[];
  cells: Record<string, Cell>;
  /** Private notes by employee id. */
  notes: Record<number, string>;
  /** The manager on duty's id by date. */
  mods: Record<string, number>;
  modChoices: Person[];
  modName: (id: number) => string;
  readOnly?: boolean;
  /** The open cell's key, if any. */
  editing: string | null;
  setEditing: (k: string | null) => void;
  /** A cell changed; null clears the day to Off. */
  onCell: (k: string, cell: Cell | null) => void;
  onMod: (date: string, userId: number | null) => void;
  onNote: (userId: number, note: string) => void;
  /** Take someone's row off. Without it there's no x by their name. */
  onRemove?: (person: RosterEntry) => void;
  /** People who were taken off, to pick from under the grid. */
  removed?: RosterEntry[];
  onAddBack?: (userId: number) => void;
  /** How to use it, under the grid behind How this works. */
  hint: string;
  dayName?: (date: string) => string;
  longDayName?: (date: string) => string;
}) {
  const dialogs = useDialogs();
  const [showHint, setShowHint] = useState(false);
  const salonHours = useHomeContent().hours;
  const openClose = openCloseList(salonHours);
  // The MOD row's picker lists only people the owner allows as manager on duty.
  const modChoiceIds = new Set(modChoices.map((p) => p.userId));

  // Size the grid to end at the bottom of the window, whatever banners sit above it,
  // so the dates and coverage rows are always on screen. Re-checked after every render.
  const gridRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const fit = () => {
      const grid = gridRef.current;
      if (!grid) return;
      const top = grid.getBoundingClientRect().top + window.scrollY;
      grid.style.maxHeight = `${Math.max(GRID_MIN_HEIGHT, window.innerHeight - top - GRID_BOTTOM_SPACE)}px`;
    };
    fit();
    window.addEventListener('resize', fit);
    return () => window.removeEventListener('resize', fit);
  });

  /** The most stylists on at once that day, with one person's shift swapped for the given times. */
  function peakOn(date: string, userId: number, shift: { start: string; end: string } | null) {
    const others = staff.filter((m) => m.role !== 'RECEPTIONIST' && m.userId !== userId).flatMap((m) => {
      const c = cells[key(m.userId, date)];
      return c && !c.off ? [{ start: c.start, end: c.end }] : [];
    });
    return maxAtOnce(shift ? [...others, shift] : others);
  }

  /**
   * Before a shift goes in: if it would add to the most stylists on at once and
   * pass the number of stations, ask first. Receptionists don't use a station.
   */
  async function roomFor(userId: number, date: string, shift: { start: string; end: string }) {
    const person = staff.find((m) => m.userId === userId);
    if (!person || person.role === 'RECEPTIONIST') return true;
    const existing = cells[key(userId, date)];
    const before = peakOn(date, userId, existing && !existing.off ? existing : null);
    const after = peakOn(date, userId, shift);
    if (after <= SALON.stations || after <= before) return true;
    return dialogs.confirm({
      title: `That's ${after} stylists at once`,
      message: `${person.name} from ${shiftLabel(shift.start, shift.end)} would put ${after} stylists on at the same time on ${longDayName(date)}, and there are only ${SALON.stations} stations.`,
      confirmLabel: 'Assign anyway',
      cancelLabel: 'Keep it as it was',
      danger: true,
    });
  }

  /** Change a shift's times, once any over-the-stations question is answered. */
  async function setShift(userId: number, date: string, c: Cell) {
    if (await roomFor(userId, date, c)) onCell(key(userId, date), c);
  }

  async function openCell(userId: number, date: string) {
    const k = key(userId, date);
    if (!cells[k]) {
      const [open, close] = openClose[weekday(date)];
      if (!(await roomFor(userId, date, { start: open, end: close }))) return;
      onCell(k, { start: open, end: close, note: '' });
    }
    setEditing(k);
  }

  return (
    <>
      {/* Dates and coverage stay pinned; only the employee rows scroll between them. */}
      <div ref={gridRef} className="card mt-2 scroll-pb-28 scroll-pt-16 overflow-auto">
        <table className="w-full min-w-[1060px] text-left text-sm">
          <thead className="sticky top-0 z-20 text-xs uppercase tracking-wide [&_th]:bg-[var(--surface)] [&_th]:py-1 [&_th]:shadow-[0_1px_0_var(--border)]">
            <tr>
              <th className="sticky left-0 z-30 px-4 font-semibold"><span className="opacity-60">Name</span></th>
              {days.map((d) => (
                <th key={d} className="px-2 font-semibold">
                  <div className="opacity-60">
                    {dayName(d)}
                    <div className="font-normal normal-case">{dayHoursLabel(salonHours[weekday(d)]) || 'Closed'}</div>
                  </div>
                </th>
              ))}
              <th className="px-3 text-right font-semibold"><span className="opacity-60">Hours</span></th>
              <th className="w-44 px-2 font-semibold">
                <span className="opacity-60">Notes</span>
                <div className="font-normal normal-case opacity-60">Not on the posted schedule</div>
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[var(--border)]">
            {/* The MOD row: one manager on duty per day, picked from the owner's list. */}
            <tr className="border-b-2 border-b-[var(--accent)]/40 bg-[var(--accent-soft)]">
              <td className="sticky left-0 z-10 whitespace-nowrap bg-[var(--accent-soft)] px-4 py-0.5">
                <span className="font-bold">MOD</span> <span className="text-xs opacity-60">Manager on duty</span>
              </td>
              {days.map((d) => {
                const id = mods[d];
                return (
                  <td key={d} className="px-1 py-0.5 align-middle">
                    {readOnly ? (
                      <span className="px-2 text-xs font-bold">{id ? modName(id) : ''}</span>
                    ) : (
                      <select
                        className="input block px-2 py-0.5 text-xs"
                        aria-label={`Manager on duty, ${longDayName(d)}`}
                        value={id ?? ''}
                        onChange={(e) => onMod(d, e.target.value ? Number(e.target.value) : null)}
                      >
                        <option value="">No MOD</option>
                        {/* Someone saved earlier who's no longer on the list stays shown so they aren't lost. */}
                        {id && !modChoiceIds.has(id) && <option value={id}>{modName(id)} (not on the MOD list)</option>}
                        {modChoices.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
                      </select>
                    )}
                  </td>
                );
              })}
              <td />
              <td className="px-2 py-1 text-xs opacity-60">
                {!readOnly && modChoices.length === 0 && 'No one can be MOD yet. The owner picks who on the Settings page.'}
              </td>
            </tr>
            {staff.map((m, i) => {
              const total = days.reduce((h, d) => {
                const c = cells[key(m.userId, d)];
                return h + (c && !c.off ? shiftHours(c.start, c.end) : 0);
              }, 0);
              return (
                <tr key={m.userId} className={startsReceptionists(staff, i) ? 'border-t-2 border-t-[var(--accent)]/40' : ''}>
                  <td className="sticky left-0 z-10 whitespace-nowrap bg-[var(--surface)] px-4 py-0.5 font-bold">
                    {m.name}
                    {onRemove && (
                      <button type="button" className="ml-1 px-1.5 font-normal opacity-40 hover:text-[var(--danger)] hover:opacity-100 focus-visible:opacity-100"
                        title={`Take ${m.name} off the list`} aria-label={`Take ${m.name} off the list`} onClick={() => onRemove(m)}>x</button>
                    )}
                  </td>
                  {days.map((d) => {
                    const k = key(m.userId, d);
                    const c = cells[k];
                    if (editing === k && c) {
                      // Only times the salon is open that day; the end always comes after the start.
                      const [open, close] = openClose[weekday(d)];
                      const startChoices = timeOptions(open, addMinutes(close, -TIME_STEP_MINUTES));
                      const endChoices = c.off ? [] : timeOptions(addMinutes(c.start, TIME_STEP_MINUTES), close);
                      return (
                        <td key={d} ref={(el) => el?.scrollIntoView({ block: 'nearest' })} className="bg-[var(--surface-2)] px-2 py-2 align-top">
                          <div className="flex flex-col gap-1">
                            {c.off ? (
                              <div className="rounded-lg bg-amber-100 px-2 py-1.5 text-center text-xs font-bold text-[var(--warn)]">RO: requested off</div>
                            ) : (
                              <>
                                <TimeSelect label="Start" value={c.start} choices={startChoices}
                                  onChange={(v) => void setShift(m.userId, d, { ...c, start: v, end: c.end > v ? c.end : close })} />
                                <TimeSelect label="End" value={c.end} choices={endChoices}
                                  onChange={(end) => void setShift(m.userId, d, { ...c, end })} />
                              </>
                            )}
                            <input className="input px-2 py-1 text-xs" value={c.note} placeholder="Note" maxLength={100}
                              aria-label="Note" onChange={(e) => onCell(k, { ...c, note: e.target.value })} />
                            <button className="rounded-full bg-[var(--accent)] px-2 py-1 text-xs font-bold text-white"
                              onClick={() => setEditing(null)}>Done</button>
                            <div className="flex gap-1">
                              {c.off ? (
                                <button className="flex-1 rounded-full border border-[var(--border)] bg-[var(--surface)] px-2 py-1 text-xs font-bold"
                                  onClick={() => void setShift(m.userId, d, { ...c, off: false, start: open, end: close })}>Times</button>
                              ) : (
                                <button className="flex-1 rounded-full bg-amber-100 px-2 py-1 text-xs font-bold text-[var(--warn)]"
                                  onClick={() => { onCell(k, { ...c, off: true }); setEditing(null); }}>RO</button>
                              )}
                              <button className="flex-1 rounded-full border border-[var(--border)] bg-[var(--surface)] px-2 py-1 text-xs font-bold"
                                onClick={() => { onCell(k, null); setEditing(null); }}>Off</button>
                            </div>
                          </div>
                        </td>
                      );
                    }
                    const invalid = c && !c.off && shiftHours(c.start, c.end) <= 0;
                    return (
                      <td key={d} className="px-1 py-0.5 align-top">
                        <button
                          onClick={() => { if (!readOnly) void openCell(m.userId, d); }}
                          disabled={readOnly}
                          title={c?.note || undefined}
                          className={`block w-full rounded-lg px-2 py-2 text-left hover:brightness-95 md:py-1 ${
                            c ? (c.off ? 'bg-amber-100 text-[var(--warn)]' : invalid ? 'bg-red-50 text-[var(--danger)]' : shiftShade(openClose, d, c.start, c.end)) : 'hover:bg-[var(--surface-2)]'
                          }`}
                        >
                          {c ? (
                            // The note shares the line, cut to fit. Pointing at it or clicking shows all of it.
                            <span className="flex gap-1.5 text-xs">
                              <span className="whitespace-nowrap font-bold">{c.off ? 'RO' : shiftLabel(c.start, c.end)}</span>
                              {c.note && <span className="w-0 min-w-0 flex-1 truncate opacity-60">{c.note}</span>}
                            </span>
                          ) : (
                            <span className="block text-xs opacity-30">Off</span>
                          )}
                        </button>
                      </td>
                    );
                  })}
                  <td className="px-3 py-0.5 text-right font-semibold">{total ? hoursLabel(total) : ''}</td>
                  <td className="px-2 py-0.5 align-top">
                    <textarea
                      className="input block min-h-6 resize-y px-2 py-0.5 text-xs"
                      rows={1}
                      maxLength={500}
                      aria-label={`Notes about ${m.name}`}
                      value={notes[m.userId] ?? ''}
                      disabled={readOnly}
                      onChange={(e) => onNote(m.userId, e.target.value)}
                    />
                  </td>
                </tr>
              );
            })}
          </tbody>
          <CoverageRows
            extraColumn
            days={days}
            shiftsOn={(d) => staff.flatMap((m) => {
              const c = cells[key(m.userId, d)];
              return c && !c.off ? [{ name: m.name, role: m.role, start: c.start, end: c.end }] : [];
            })}
          />
        </table>
      </div>
      <div className="mt-1.5 flex flex-wrap items-center gap-1.5 text-xs">
        <span className="rounded bg-green-100 px-2 py-0.5">Opens</span>
        <span className="rounded bg-red-100 px-2 py-0.5">Closes</span>
        <span className="rounded bg-blue-100 px-2 py-0.5">Opens and closes</span>
        <span className="rounded bg-gray-200 px-2 py-0.5">Mid-day</span>
        <span className="rounded bg-amber-100 px-2 py-0.5 text-[var(--warn)]">RO</span>
        <button type="button" className="ml-2 font-semibold text-[var(--accent-strong)] hover:underline" aria-expanded={showHint}
          onClick={() => setShowHint(!showHint)}>{showHint ? 'Hide help' : 'How this works'}</button>
        {onAddBack && removed.length > 0 && (
          <select className="input ml-auto w-auto cursor-pointer px-2 py-0 text-xs" aria-label="Add someone back" value=""
            onChange={(e) => onAddBack(Number(e.target.value))}>
            <option value="">Add someone back ({removed.length} off the list)</option>
            {removed.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
          </select>
        )}
      </div>
      {showHint && <p className="mt-1 text-xs opacity-70">{hint}</p>}
    </>
  );
}

/**
 * A time dropdown limited to the salon's open hours. A value outside them (say
 * a shift saved before the hours changed) stays listed so it isn't silently lost.
 */
function TimeSelect({ label, value, choices, onChange }: {
  label: string;
  value: string;
  choices: string[];
  onChange: (v: string) => void;
}) {
  const options = choices.includes(value) ? choices : [value, ...choices];
  return (
    <select className="input px-2 py-1 text-xs" aria-label={label} value={value} onChange={(e) => onChange(e.target.value)}>
      {options.map((t) => <option key={t} value={t}>{timeLabel(t)}</option>)}
    </select>
  );
}
