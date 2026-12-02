'use client';

import { Suspense, useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { api, type RosterEntry, type ShiftInput, type WeekSchedule } from '@/src/lib/api';
import CoverageRows from '@/src/components/CoverageRows';
import { SALON } from '@/src/lib/salon';
import { dayHoursLabel, openCloseList } from '@/src/lib/homeContent';
import { useHomeContent } from '@/src/lib/useHomeContent';
import { useUser } from '@/src/lib/UserContext';
import { useDialogs } from '@/src/components/Dialogs';
import { confirmLeave, useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import {
  addDays, addMinutes, dayLabel, maxAtOnce, hhmm, hoursLabel, shiftHours, shiftLabel, startsReceptionists, TIME_STEP_MINUTES, timeLabel,
  longDayLabel, timeOptions, todayIso, weekDates, weekRangeLabel, weekStartOf, weekday,
} from '@/src/lib/schedule';

/** A day for one person: a shift, or RO (requested off: no times). */
type Cell = { start: string; end: string; note: string; off?: boolean };
const key = (userId: number, date: string) => `${userId}|${date}`;
/** The note on a day that's RO because its time off was approved. */
const APPROVED_NOTE = 'Approved time off';
/** Room left under the grid for the hint line and page margin. */
const GRID_BOTTOM_SPACE = 96;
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

export default function EditSchedulePage() {
  // useSearchParams needs a Suspense boundary in the app router.
  return (
    <Suspense fallback={<p className="opacity-60">Loading…</p>}>
      <ScheduleEditor />
    </Suspense>
  );
}

/** Owners and general managers fill in a Saturday–Friday week and post it to staff. */
function ScheduleEditor() {
  const router = useRouter();
  const params = useSearchParams();
  const weekStart = weekStartOf(params.get('week') ?? todayIso());

  const [staff, setStaff] = useState<RosterEntry[] | null>(null);
  const [week, setWeek] = useState<WeekSchedule | null>(null);
  const [cells, setCells] = useState<Record<string, Cell>>({});
  const [editing, setEditing] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [approverId, setApproverId] = useState<number | null>(null);
  // Private notes by employee id: only people who build or approve the schedule see them.
  const [notes, setNotes] = useState<Record<number, string>>({});
  // The MOD row: the manager on duty's id by date.
  const [mods, setMods] = useState<Record<string, number>>({});
  const { user } = useUser();
  // The hours the owner set on the public home page (a closed day allows the week's widest hours).
  const salonHours = useHomeContent().hours;
  const openClose = openCloseList(salonHours);
  const dialogs = useDialogs();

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

  // Load the week (its roster is the Name column) whenever the week changes.
  useEffect(() => {
    let cancelled = false;
    api.schedule(weekStart)
      .then((w) => {
        if (cancelled) return;
        // Former employees can't be saved onto a schedule, so they're left off the editor.
        const active = w.roster.filter((r) => r.active);
        const ids = new Set(active.map((m) => m.userId));
        const next: Record<string, Cell> = {};
        for (const s of w.shifts) {
          if (ids.has(s.userId)) next[key(s.userId, s.date)] = s.type === 'REQUESTED_OFF'
            ? { start: '', end: '', note: s.note ?? '', off: true }
            : { start: hhmm(s.start ?? ''), end: hhmm(s.end ?? ''), note: s.note ?? '' };
        }
        setStaff(active);
        setWeek(w);
        setCells(next);
        setNotes(w.builderNotes ?? {});
        setMods(Object.fromEntries((w.managersOnDuty ?? []).map((m) => [m.date, m.userId])));
        // Default "send to": whoever it was last sent to, or the only approver.
        setApproverId(w.submittedToId ?? (w.approvers.length === 1 ? w.approvers[0].userId : null));
        setDirty(false);
        setEditing(null);
        setError(null);
        setNotice(null);
      })
      .catch((e) => { if (!cancelled) setError(e instanceof Error ? e.message : 'Could not load the schedule'); });
    return () => { cancelled = true; };
  }, [weekStart]);

  // Our "leave without saving?" dialog for tabs, links, and Sign out.
  useUnsavedChangesGuard(dirty, { message: 'You have unsaved changes on this week.' });

  async function goToWeek(start: string) {
    if (!(await confirmLeave())) return;
    router.replace(`/schedule/edit?week=${start}`);
  }

  function update(k: string, cell: Cell | null) {
    setCells((c) => {
      const next = { ...c };
      if (cell) next[k] = cell; else delete next[k];
      return next;
    });
    setDirty(true);
    setNotice(null);
  }

  /** Pick (or clear, with null) the manager on duty for one day. */
  function setMod(date: string, userId: number | null) {
    setMods((m) => {
      const next = { ...m };
      if (userId) next[date] = userId; else delete next[date];
      return next;
    });
    setDirty(true);
    setNotice(null);
  }

  /** The most stylists on at once that day, with one person's shift swapped for the given times. */
  function peakOn(date: string, userId: number, shift: { start: string; end: string } | null) {
    const others = (staff ?? []).filter((m) => m.role !== 'RECEPTIONIST' && m.userId !== userId).flatMap((m) => {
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
    const person = (staff ?? []).find((m) => m.userId === userId);
    if (!person || person.role === 'RECEPTIONIST') return true;
    const existing = cells[key(userId, date)];
    const before = peakOn(date, userId, existing && !existing.off ? existing : null);
    const after = peakOn(date, userId, shift);
    if (after <= SALON.stations || after <= before) return true;
    return dialogs.confirm({
      title: `That's ${after} stylists at once`,
      message: `${person.name} from ${shiftLabel(shift.start, shift.end)} would put ${after} stylists on at the same time on ${longDayLabel(date)}, and there are only ${SALON.stations} stations.`,
      confirmLabel: 'Assign anyway',
      cancelLabel: 'Keep it as it was',
      danger: true,
    });
  }

  /** Change a shift's times, once any over-the-stations question is answered. */
  async function setShift(userId: number, date: string, c: Cell) {
    if (await roomFor(userId, date, c)) update(key(userId, date), c);
  }

  async function openCell(userId: number, date: string) {
    const k = key(userId, date);
    if (!cells[k]) {
      const [open, close] = openClose[weekday(date)];
      if (!(await roomFor(userId, date, { start: open, end: close }))) return;
      update(k, { start: open, end: close, note: '' });
    }
    setEditing(k);
  }

  /** Days this week with approved time off, which stay RO through Copy last week and Clear week. */
  function approvedDays() {
    const ids = new Set((staff ?? []).map((m) => m.userId));
    const days: Record<string, Cell> = {};
    for (const d of week?.timeOff ?? []) {
      if (ids.has(d.userId)) days[key(d.userId, d.date)] = { start: '', end: '', note: APPROVED_NOTE, off: true };
    }
    return days;
  }

  async function copyLastWeek() {
    if ((Object.keys(cells).length || Object.keys(mods).length) && !(await dialogs.confirm({
      title: 'Copy last week?',
      message: 'This replaces everything on this week with last week’s shifts and managers on duty.',
      confirmLabel: 'Replace',
    }))) return;
    try {
      const prev = await api.schedule(addDays(weekStart, -7));
      const ids = new Set((staff ?? []).map((m) => m.userId));
      const next: Record<string, Cell> = {};
      for (const s of prev.shifts) {
        // Time-off requests are for specific dates, so they aren't copied forward.
        if (ids.has(s.userId) && s.type !== 'REQUESTED_OFF' && s.start && s.end) {
          next[key(s.userId, addDays(s.date, 7))] = { start: hhmm(s.start), end: hhmm(s.end), note: s.note ?? '' };
        }
      }
      setCells({ ...next, ...approvedDays() });
      // Managers on duty carry over too, as long as they can still be picked.
      const allowed = new Set((week?.modChoices ?? []).map((p) => p.userId));
      setMods(Object.fromEntries((prev.managersOnDuty ?? [])
        .filter((m) => allowed.has(m.userId))
        .map((m) => [addDays(m.date, 7), m.userId])));
      setDirty(true);
      setEditing(null);
      setNotice(prev.shifts.length ? 'Copied last week. Review it, then save.' : 'Last week had no shifts to copy.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not copy last week');
    }
  }

  async function save(): Promise<boolean> {
    setBusy(true);
    setError(null);
    try {
      const shifts: ShiftInput[] = Object.entries(cells).map(([k, c]) => {
        const [userId, date] = k.split('|');
        return c.off
          ? { userId: Number(userId), date, type: 'REQUESTED_OFF' as const, note: c.note || null }
          : { userId: Number(userId), date, type: 'WORK' as const, start: c.start, end: c.end, note: c.note || null };
      });
      const managersOnDuty = Object.entries(mods).map(([date, userId]) => ({ date, userId }));
      setWeek(await api.saveSchedule(weekStart, shifts, notes, managersOnDuty));
      setDirty(false);
      setEditing(null);
      setNotice('Saved.');
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save');
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function setPosted(published: boolean) {
    if (published && dirty && !(await save())) return;
    setBusy(true);
    try {
      setWeek(await api.publishSchedule(weekStart, published));
      setNotice(published ? 'Posted. Staff can see this week now.' : 'Taken down. Staff can’t see this week.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not update');
    } finally {
      setBusy(false);
    }
  }

  /** Save (if needed) and send the week to the chosen approver. */
  async function sendForApproval() {
    if (!approverId) { setError('Pick who should approve it.'); return; }
    if (dirty && !(await save())) return;
    setBusy(true);
    setError(null);
    try {
      const w = await api.submitSchedule(weekStart, approverId);
      setWeek(w);
      setNotice(`Sent to ${w.submittedToName} for approval.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send');
    } finally {
      setBusy(false);
    }
  }

  async function sendBack() {
    const note = await dialogs.prompt({
      title: 'Send back',
      message: 'What should they change? They’ll see this note.',
      placeholder: 'e.g. We need a closer on Monday',
      multiline: true,
      confirmLabel: 'Send back',
    });
    if (!note) return;
    setBusy(true);
    setError(null);
    try {
      setWeek(await api.sendBackSchedule(weekStart, note));
      setNotice('Sent back with your note.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send back');
    } finally {
      setBusy(false);
    }
  }

  const days = weekDates(weekStart);
  if (!staff || !week) return <p className="opacity-60">{error ?? 'Loading…'}</p>;

  const readOnly = !week.canEdit;
  const pending = week.state === 'PENDING';
  const waitingOnMe = pending && week.submittedToId === user?.userId;
  // Builders who can't approve send the week on; approvers post it themselves.
  const canSend = week.canEdit && !week.canApprove && !week.published;
  const STATE_BADGE = {
    DRAFT: ['Draft', 'bg-amber-100 text-[var(--warn)]'],
    PENDING: ['Waiting for approval', 'bg-[var(--accent-soft)] text-[var(--accent-strong)]'],
    POSTED: ['Posted', 'bg-[var(--success-soft)] text-[var(--success)]'],
  } as const;
  const [badgeText, badgeClass] = STATE_BADGE[week.state];
  // Days with more stylists on at once than there are stations.
  const overStations = days.flatMap((d) => {
    const most = maxAtOnce(staff.filter((m) => m.role !== 'RECEPTIONIST').flatMap((m) => {
      const c = cells[key(m.userId, d)];
      return c && !c.off ? [{ start: c.start, end: c.end }] : [];
    }));
    return most > SALON.stations ? [`${longDayLabel(d)} (${most})`] : [];
  });
  const conflicts = (week.timeOff ?? []).filter((d) => {
    const c = cells[key(d.userId, d.date)];
    return c && !c.off;
  });
  // The MOD row's picker lists only people the owner allows as manager on duty.
  const modChoiceIds = new Set(week.modChoices.map((p) => p.userId));
  const modName = (id: number) => week.modChoices.find((p) => p.userId === id)?.name
    ?? week.managersOnDuty.find((m) => m.userId === id)?.name
    ?? staff.find((m) => m.userId === id)?.name
    ?? 'Former employee';
  // Days whose manager on duty has no working shift that day. Owners aren't on the
  // schedule, so an owner as MOD never has a shift and isn't flagged.
  const modNotWorking = days.flatMap((d) => {
    const id = mods[d];
    if (!id || !staff.some((m) => m.userId === id)) return [];
    const c = cells[key(id, d)];
    return c && !c.off ? [] : [`${modName(id)} on ${longDayLabel(d)}`];
  });

  return (
    <div className="-mt-4">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
        <h1 className="text-2xl font-extrabold tracking-tight">{readOnly ? 'Schedule' : 'Edit schedule'}</h1>
        <span className={`rounded-full px-3 py-1 text-xs font-bold ${badgeClass}`}>{badgeText}</span>
        {dirty && <span className="text-sm font-semibold text-[var(--warn)]">Unsaved changes</span>}
        <span className="flex-1" />
        <button className="btn-ghost" onClick={() => goToWeek(addDays(weekStart, -7))}>Previous week</button>
        <span className="text-lg font-extrabold">{weekRangeLabel(weekStart)}</span>
        <button className="btn-ghost" onClick={() => goToWeek(addDays(weekStart, 7))}>Next week</button>
        <Link href="/schedule" className="text-sm opacity-70 hover:opacity-100">Back to salon schedule</Link>
      </div>

      {/* Where this week stands in the approval process. */}
      {waitingOnMe ? (
        <Banner tone="accent">
          <b>{week.submittedByName}</b> sent this week for your approval{week.submittedAt && ` on ${longDayLabel(week.submittedAt.slice(0, 10))}`}.
          Review it, then approve and post it, or send it back with a note.
        </Banner>
      ) : pending ? (
        <Banner tone="accent">
          Waiting for approval from <b>{week.submittedToName}</b>
          {week.submittedByName && <> (sent by {week.submittedByName})</>}. You can still make changes; they&apos;ll see the latest version.
        </Banner>
      ) : week.returnNote && !week.published ? (
        <Banner tone="warn">
          <b>{week.returnedByName ?? 'An approver'}</b> sent this back: &ldquo;{week.returnNote}&rdquo;
        </Banner>
      ) : week.published && readOnly ? (
        <Banner tone="muted">This week is posted. Only someone who can approve the schedule can change it now.</Banner>
      ) : null}

      {overStations.length > 0 && (
        <Banner tone="warn">
          <b>More stylists than the {SALON.stations} stations:</b> {overStations.join(', ')}.
        </Banner>
      )}

      {conflicts.length > 0 && (
        <Banner tone="warn">
          <b>Approved time off with a shift:</b>{' '}
          {conflicts.map((d) => `${d.name} on ${longDayLabel(d.date)}`).join(', ')}. Change these days to RO or Off.
        </Banner>
      )}

      {modNotWorking.length > 0 && (
        <Banner tone="warn">
          <b>Manager on duty without a shift:</b> {modNotWorking.join(', ')}. Give them a shift that day or pick someone else.
        </Banner>
      )}

      {!readOnly && (
        <div className="mt-2 flex flex-wrap items-center gap-2">
          <button className="btn-ghost" onClick={() => void copyLastWeek()} disabled={busy}>Copy last week</button>
          <button
            className="btn-ghost"
            onClick={() => void dialogs.confirm({
              title: 'Clear this week?',
              message: 'This removes every shift, RO, and manager on duty on this week, except approved time off. Nothing is saved until you click Save.',
              confirmLabel: 'Clear week',
              danger: true,
            }).then((ok) => { if (ok) { setCells(approvedDays()); setMods({}); setDirty(true); setEditing(null); } })}
            disabled={busy}
          >
            Clear week
          </button>
          <span className="flex-1" />
          <button className="btn-ghost" onClick={() => void save()} disabled={busy || !dirty}>Save</button>

          {canSend && (
            <>
              <select
                className="input w-auto"
                aria-label="Send to"
                value={approverId ?? ''}
                onChange={(e) => setApproverId(e.target.value ? Number(e.target.value) : null)}
              >
                <option value="">Send to…</option>
                {week.approvers.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
              </select>
              <button className="btn" onClick={() => void sendForApproval()} disabled={busy || !approverId}>
                {pending ? 'Send again' : dirty ? 'Save and send for approval' : 'Send for approval'}
              </button>
            </>
          )}

          {week.canApprove && pending && (
            <button className="btn-ghost" onClick={() => void sendBack()} disabled={busy}>Send back</button>
          )}
          {week.canApprove && (week.published ? (
            <button className="btn-ghost" onClick={() => void setPosted(false)} disabled={busy}>Take down</button>
          ) : (
            <button className="btn" onClick={() => void setPosted(true)} disabled={busy}>
              {pending ? 'Approve and post' : dirty ? 'Save and post to staff' : 'Post to staff'}
            </button>
          ))}
        </div>
      )}
      {canSend && week.approvers.length === 0 && (
        <p className="mt-2 text-sm text-[var(--danger)]">
          Nobody can approve the schedule yet. Ask the owner to give a role approval rights on the Settings page.
        </p>
      )}
      {week.published && dirty && (
        <p className="mt-2 text-sm opacity-70">This week is already posted. Staff will see your changes as soon as you save.</p>
      )}

      {error && <p className="mt-2 text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p className="mt-2 text-sm font-semibold text-[var(--success)]">{notice}</p>}

      {/* Dates and coverage stay pinned; only the employee rows scroll between them. */}
      <div ref={gridRef} className="card mt-2 scroll-pb-28 scroll-pt-16 overflow-auto">
        <table className="w-full min-w-[1060px] text-left text-sm">
          <thead className="sticky top-0 z-20 text-xs uppercase tracking-wide [&_th]:bg-[var(--surface)] [&_th]:shadow-[0_1px_0_var(--border)]">
            <tr>
              <th className="sticky left-0 z-30 px-4 py-2 font-semibold"><span className="opacity-60">Name</span></th>
              {days.map((d) => (
                <th key={d} className="px-2 py-2 font-semibold">
                  <div className="opacity-60">
                    {dayLabel(d)}
                    <div className="font-normal normal-case">{dayHoursLabel(salonHours[weekday(d)]) || 'Closed'}</div>
                  </div>
                </th>
              ))}
              <th className="px-3 py-2 text-right font-semibold"><span className="opacity-60">Hours</span></th>
              <th className="w-44 px-2 py-2 font-semibold">
                <span className="opacity-60">Notes</span>
                <div className="font-normal normal-case opacity-60">Not on the posted schedule</div>
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[var(--border)]">
            {/* The MOD row: one manager on duty per day, picked from the owner's list. */}
            <tr className="border-b-2 border-b-[var(--accent)]/40 bg-[var(--accent-soft)]">
              <td className="sticky left-0 z-10 whitespace-nowrap bg-[var(--accent-soft)] px-4 py-1">
                <div className="font-bold">MOD</div>
                <div className="text-xs opacity-60">Manager on duty</div>
              </td>
              {days.map((d) => {
                const id = mods[d];
                return (
                  <td key={d} className="px-1 py-1 align-middle">
                    {readOnly ? (
                      <span className="px-2 text-xs font-bold">{id ? modName(id) : ''}</span>
                    ) : (
                      <select
                        className="input px-2 py-1 text-xs"
                        aria-label={`Manager on duty, ${longDayLabel(d)}`}
                        value={id ?? ''}
                        onChange={(e) => setMod(d, e.target.value ? Number(e.target.value) : null)}
                      >
                        <option value="">No MOD</option>
                        {/* Someone saved earlier who's no longer on the list stays shown so they aren't lost. */}
                        {id && !modChoiceIds.has(id) && <option value={id}>{modName(id)} (not on the MOD list)</option>}
                        {week.modChoices.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
                      </select>
                    )}
                  </td>
                );
              })}
              <td />
              <td className="px-2 py-1 text-xs opacity-60">
                {!readOnly && week.modChoices.length === 0 && 'No one can be MOD yet. The owner picks who on the Settings page.'}
              </td>
            </tr>
            {staff.map((m, i) => {
              const total = days.reduce((h, d) => {
                const c = cells[key(m.userId, d)];
                return h + (c && !c.off ? shiftHours(c.start, c.end) : 0);
              }, 0);
              return (
                <tr key={m.userId} className={startsReceptionists(staff, i) ? 'border-t-2 border-t-[var(--accent)]/40' : ''}>
                  <td className="sticky left-0 z-10 whitespace-nowrap bg-[var(--surface)] px-4 py-1 font-bold">{m.name}</td>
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
                              aria-label="Note" onChange={(e) => update(k, { ...c, note: e.target.value })} />
                            <button className="rounded-full bg-[var(--accent)] px-2 py-1 text-xs font-bold text-white"
                              onClick={() => setEditing(null)}>Done</button>
                            <div className="flex gap-1">
                              {c.off ? (
                                <button className="flex-1 rounded-full border border-[var(--border)] bg-[var(--surface)] px-2 py-1 text-xs font-bold"
                                  onClick={() => void setShift(m.userId, d, { ...c, off: false, start: open, end: close })}>Times</button>
                              ) : (
                                <button className="flex-1 rounded-full bg-amber-100 px-2 py-1 text-xs font-bold text-[var(--warn)]"
                                  onClick={() => { update(k, { ...c, off: true }); setEditing(null); }}>RO</button>
                              )}
                              <button className="flex-1 rounded-full border border-[var(--border)] bg-[var(--surface)] px-2 py-1 text-xs font-bold"
                                onClick={() => { update(k, null); setEditing(null); }}>Off</button>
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
                          className={`w-full rounded-lg px-2 py-1 text-left hover:brightness-95 ${
                            c ? (c.off ? 'bg-amber-100 text-[var(--warn)]' : invalid ? 'bg-red-50 text-[var(--danger)]' : shiftShade(openClose, d, c.start, c.end)) : 'hover:bg-[var(--surface-2)]'
                          }`}
                        >
                          {c ? (
                            <>
                              <div className="whitespace-nowrap text-xs font-bold">{c.off ? 'RO' : shiftLabel(c.start, c.end)}</div>
                              {c.note && <div className="truncate text-xs opacity-60">{c.note}</div>}
                            </>
                          ) : (
                            <span className="text-xs opacity-30">Off</span>
                          )}
                        </button>
                      </td>
                    );
                  })}
                  <td className="px-3 py-1 text-right font-semibold">{total ? hoursLabel(total) : ''}</td>
                  <td className="px-2 py-0.5 align-top">
                    <textarea
                      className="input min-h-0 resize-y px-2 py-1 text-xs"
                      rows={1}
                      maxLength={500}
                      aria-label={`Notes about ${m.name}`}
                      value={notes[m.userId] ?? ''}
                      disabled={readOnly}
                      onChange={(e) => {
                        setNotes({ ...notes, [m.userId]: e.target.value });
                        setDirty(true);
                        setNotice(null);
                      }}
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
      <div className="mt-2 flex flex-wrap items-center gap-1.5 text-xs">
        <span className="rounded bg-green-100 px-2 py-0.5">Opens</span>
        <span className="rounded bg-red-100 px-2 py-0.5">Closes</span>
        <span className="rounded bg-blue-100 px-2 py-0.5">Opens and closes</span>
        <span className="rounded bg-gray-200 px-2 py-0.5">Mid-day</span>
        <span className="rounded bg-amber-100 px-2 py-0.5 text-[var(--warn)]">RO</span>
      </div>
      <p className="mt-1 text-xs opacity-60">
        Click a day to add or change a shift. New shifts start with the salon&apos;s hours for that day. Click RO for a day someone requested off. Approved time off shows as RO on its own. Pick each day&apos;s manager on duty in the MOD row.
      </p>
    </div>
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

/** A one-line status message above the schedule grid. */
function Banner({ tone, children }: { tone: 'accent' | 'warn' | 'muted'; children: React.ReactNode }) {
  const style = {
    accent: 'border-[var(--accent)]/40 bg-[var(--accent-soft)]',
    warn: 'border-amber-300 bg-amber-50',
    muted: 'border-[var(--border)] bg-[var(--surface)] opacity-80',
  }[tone];
  return <div className={`mt-4 rounded-xl border px-4 py-3 text-sm ${style}`}>{children}</div>;
}
