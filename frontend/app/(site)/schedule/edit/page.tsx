'use client';

import { Suspense, useEffect, useState } from 'react';
import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { api, type RosterEntry, type ShiftInput, type WeekSchedule } from '@/src/lib/api';
import ScheduleGrid, { cellKey as key, templateCell, type Cell } from '@/src/components/ScheduleGrid';
import { SALON } from '@/src/lib/salon';
import { useUser } from '@/src/lib/UserContext';
import { useDialogs } from '@/src/components/Dialogs';
import { confirmLeave, useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import {
  addDays, hhmm, longDayLabel, maxAtOnce, todayIso, weekDates, weekRangeLabel, weekStartOf,
} from '@/src/lib/schedule';

/** The note on a day that's RO because its time off was approved. */
const APPROVED_NOTE = 'Approved time off';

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
  const dialogs = useDialogs();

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

  /** Days this week with approved time off, which stay RO through Copy last week, Apply template, and Clear week. */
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

  /** Fill the days that are still empty from the saved template. Anything already on the week stays. */
  async function applyTemplate() {
    setBusy(true);
    setError(null);
    try {
      const t = await api.scheduleTemplate();
      const ids = new Set((staff ?? []).map((m) => m.userId));
      const next: Record<string, Cell> = { ...approvedDays(), ...cells };
      let added = 0;
      for (const s of t.shifts) {
        const k = key(s.userId, addDays(weekStart, s.day));
        if (!ids.has(s.userId) || next[k]) continue;
        next[k] = templateCell(s);
        added++;
      }
      const nextMods = { ...mods };
      for (const m of t.managersOnDuty) {
        const date = addDays(weekStart, m.day);
        if (nextMods[date]) continue;
        nextMods[date] = m.userId;
        added++;
      }
      const nextNotes = { ...notes };
      for (const [id, note] of Object.entries(t.notes)) {
        if (!ids.has(Number(id)) || nextNotes[Number(id)]?.trim()) continue;
        nextNotes[Number(id)] = note;
        added++;
      }
      if (!added) {
        setNotice(t.shifts.length ? 'Nothing to add: every day in the template already has something on this week.'
          : 'The template is empty. Click Edit template to fill it in.');
        return;
      }
      setCells(next);
      setMods(nextMods);
      setNotes(nextNotes);
      setDirty(true);
      setEditing(null);
      setNotice('Filled the empty days from the template. Review the week, then save.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not apply the template');
    } finally {
      setBusy(false);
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
          <button className="btn-ghost" onClick={() => void applyTemplate()} disabled={busy}>Apply template</button>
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
          <Link href={`/schedule/edit/template?week=${weekStart}`} className="text-sm opacity-70 hover:opacity-100">Edit template</Link>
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

      <ScheduleGrid
        hint="Click a day to add or change a shift. New shifts start with the salon's hours for that day. Click RO for a day someone requested off. Approved time off shows as RO on its own. Pick each day's manager on duty in the MOD row."
        days={days}
        staff={staff}
        cells={cells}
        notes={notes}
        mods={mods}
        modChoices={week.modChoices}
        modName={modName}
        readOnly={readOnly}
        editing={editing}
        setEditing={setEditing}
        onCell={update}
        onMod={setMod}
        onNote={(userId, note) => { setNotes({ ...notes, [userId]: note }); setDirty(true); setNotice(null); }}
      />
    </div>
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
