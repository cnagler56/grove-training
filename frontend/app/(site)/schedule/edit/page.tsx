'use client';

import { Suspense, useEffect, useState } from 'react';
import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { api, type RosterEntry, type ShiftInput, type WeekSchedule } from '@/src/lib/api';
import ScheduleGrid, { cellKey as key, templateCell, type Cell } from '@/src/components/ScheduleGrid';
import DateField from '@/src/components/DateField';
import { SALON } from '@/src/lib/salon';
import { useDialogs } from '@/src/components/Dialogs';
import { confirmLeave, useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import {
  addDays, hhmm, longDayLabel, maxAtOnce, timeLabel, timeOptions, todayIso, weekDates, weekRangeLabel, weekStartOf,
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

  const [everyone, setEveryone] = useState<RosterEntry[] | null>(null);
  // Ids taken off this week's list. Everyone else has a row.
  const [removed, setRemoved] = useState<number[]>([]);
  const staff = everyone && everyone.filter((m) => !removed.includes(m.userId));
  const [week, setWeek] = useState<WeekSchedule | null>(null);
  const [cells, setCells] = useState<Record<string, Cell>>({});
  const [editing, setEditing] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  // Private notes by employee id: only people who build or approve the schedule see them.
  const [notes, setNotes] = useState<Record<number, string>>({});
  // The MOD row: the manager on duty's id by date.
  const [mods, setMods] = useState<Record<string, number>>({});
  const dialogs = useDialogs();
  // What's picked for Post later (starting at tomorrow, 9am): null while it's closed.
  const [showChecks, setShowChecks] = useState(false);
  // Covers the site's menus so more of the team fits.
  const [full, setFull] = useState(false);
  const [later, setLater] = useState<{ date: string | null; time: string } | null>(null);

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
        setEveryone(active);
        setRemoved(w.removed);
        setWeek(w);
        setCells(next);
        setNotes(w.builderNotes ?? {});
        setMods(Object.fromEntries((w.managersOnDuty ?? []).map((m) => [m.date, m.userId])));
        setDirty(false);
        setEditing(null);
        setLater(null);
        setError(null);
        setNotice(null);
      })
      .catch((e) => { if (!cancelled) setError(e instanceof Error ? e.message : 'Could not load the schedule'); });
    return () => { cancelled = true; };
  }, [weekStart]);

  // Our "leave without saving?" dialog for tabs, links, and Sign out.
  useUnsavedChangesGuard(dirty, { message: 'You have unsaved changes on this week.' });

  useEffect(() => {
    if (!full) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape' && !e.defaultPrevented && !document.querySelector('[role="dialog"], [role="alertdialog"]')) setFull(false); };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [full]);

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

  /** Take someone off this week's list, with their days, notes, and MOD days. Nothing is saved until Save. */
  async function remove(person: RosterEntry) {
    const id = person.userId;
    const mine = (k: string) => Number(k.split('|')[0]) === id;
    const filled = Object.keys(cells).some(mine) || !!notes[id]?.trim() || Object.values(mods).includes(id);
    if (filled && !(await dialogs.confirm({
      title: `Take ${person.name} off this week?`,
      message: 'Their shifts, RO days, notes, and manager on duty days come off this week. Other weeks don’t change. Nothing is saved until you click Save.',
      confirmLabel: 'Take off',
      cancelLabel: 'Keep them',
      danger: true,
    }))) return;
    setCells((c) => Object.fromEntries(Object.entries(c).filter(([k]) => !mine(k))));
    setNotes((n) => Object.fromEntries(Object.entries(n).filter(([k]) => Number(k) !== id)));
    setMods((m) => Object.fromEntries(Object.entries(m).filter(([, who]) => who !== id)));
    setRemoved((r) => [...r, id]);
    setEditing(null);
    setDirty(true);
    setNotice(null);
  }

  /** Back on the list, with any approved time off. */
  function addBack(id: number) {
    setRemoved(removed.filter((r) => r !== id));
    setCells({ ...cells, ...approvedDays([id]) });
    setDirty(true);
    setNotice(null);
  }

  /** Days this week with approved time off, which stay RO through Copy last week, Apply template, and Clear week. */
  function approvedDays(people = (staff ?? []).map((m) => m.userId)) {
    const ids = new Set(people);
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
      // Whoever was off last week's list is off this one too.
      const ids = new Set((everyone ?? []).map((m) => m.userId).filter((id) => !prev.removed.includes(id)));
      const next: Record<string, Cell> = {};
      for (const s of prev.shifts) {
        // Time-off requests are for specific dates, so they aren't copied forward.
        if (ids.has(s.userId) && s.type !== 'REQUESTED_OFF' && s.start && s.end) {
          next[key(s.userId, addDays(s.date, 7))] = { start: hhmm(s.start), end: hhmm(s.end), note: s.note ?? '' };
        }
      }
      setRemoved(prev.removed);
      setCells({ ...next, ...approvedDays([...ids]) });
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
      // People off the template come off this week too, unless they have something on it.
      const off = t.removed.filter((id) => ids.has(id) && !nextNotes[id]?.trim() && !Object.values(nextMods).includes(id)
        && !Object.keys(next).some((k) => Number(k.split('|')[0]) === id));
      if (!added && !off.length) {
        setNotice(t.shifts.length ? 'Nothing to add: every day in the template already has something on this week.'
          : 'The template is empty. Click Edit template to fill it in.');
        return;
      }
      setRemoved([...removed, ...off]);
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
      setWeek(await api.saveSchedule(weekStart, shifts, notes, managersOnDuty, removed));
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
    setBusy(true);
    setError(null);
    try {
      setWeek(await api.publishSchedule(weekStart, published));
      setNotice(published ? 'Posted. Staff can see this week now.' : 'Taken down. Staff can’t see this week.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not update');
    } finally {
      setBusy(false);
    }
  }

  /** Have it post on its own at a time, or (null) cancel that. */
  async function postLater(at: string | null) {
    setBusy(true);
    setError(null);
    try {
      const w = await api.postScheduleAt(weekStart, at);
      setWeek(w);
      setLater(null);
      setNotice(w.postAt ? `Scheduled. It posts ${dateTimeLabel(w.postAt)}.` : 'Cancelled. It won’t post until someone posts it.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not schedule the post');
    } finally {
      setBusy(false);
    }
  }

  /** Save (if needed) and submit the week to the other two roles. */
  async function submitDraft() {
    if (dirty && !(await save())) return;
    setBusy(true);
    setError(null);
    try {
      setWeek(await api.submitSchedule(weekStart));
      setNotice('Submitted. The others have been told it’s ready to review.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not submit');
    } finally {
      setBusy(false);
    }
  }

  async function looksGood() {
    if (dirty && !(await save())) return;
    setBusy(true);
    setError(null);
    try {
      setWeek(await api.scheduleLooksGood(weekStart));
      setNotice('Saved that it looks good to you.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save your review');
    } finally {
      setBusy(false);
    }
  }

  async function sendBack() {
    const note = await dialogs.prompt({
      title: 'Send back with comments',
      message: 'What should they change? They’ll see your comments and submit it again.',
      placeholder: 'e.g. We need a closer on Monday',
      multiline: true,
      confirmLabel: 'Send back',
    });
    if (!note) return;
    setBusy(true);
    setError(null);
    try {
      setWeek(await api.sendBackSchedule(weekStart, note));
      setNotice('Sent back with your comments.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send back');
    } finally {
      setBusy(false);
    }
  }

  const days = weekDates(weekStart);
  if (!everyone || !staff || !week) return <p className="opacity-60">{error ?? 'Loading…'}</p>;

  const readOnly = !week.canEdit;
  const pending = week.state === 'PENDING';
  const missing = week.reviews.filter((r) => !r.signedByName).map((r) => r.roleLabel.toLowerCase());
  const signed = week.reviews.filter((r) => r.signedByName);
  const others = missing.join(' and ');
  // With nobody else to review it, a draft goes straight to posting.
  const canSubmit = !readOnly && week.state === 'DRAFT' && week.reviews.length > 0;
  const STATE_BADGE = {
    DRAFT: ['Draft', 'bg-amber-100 text-[var(--warn)]'],
    PENDING: [missing.length ? 'Submitted for review' : week.postAt ? 'Scheduled to post' : 'Ready to post', 'bg-[var(--accent-soft)] text-[var(--accent-strong)]'],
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
    ?? everyone.find((m) => m.userId === id)?.name
    ?? 'Former employee';
  // Days whose manager on duty has no working shift that day. Owners aren't on the
  // schedule, so an owner as MOD never has a shift and isn't flagged.
  const modNotWorking = days.flatMap((d) => {
    const id = mods[d];
    if (!id || !everyone.some((m) => m.userId === id)) return [];
    const c = cells[key(id, d)];
    return c && !c.off ? [] : [`${modName(id)} on ${longDayLabel(d)}`];
  });

  // Things worth fixing. They sit behind one button so they don't push the schedule down.
  const checks: { title: string; text: string }[] = [
    ...(overStations.length ? [{ title: `More stylists than the ${SALON.stations} stations`, text: `${overStations.join(', ')}.` }] : []),
    ...(conflicts.length ? [{
      title: 'Approved time off with a shift',
      text: `${conflicts.map((d) => `${d.name} on ${longDayLabel(d.date)}`).join(', ')}. Change these days to RO or Off.`,
    }] : []),
    ...(modNotWorking.length ? [{
      title: 'Manager on duty without a shift', text: `${modNotWorking.join(', ')}. Give them a shift that day or pick someone else.`,
    }] : []),
  ];

  return (
    <div className={full ? 'fixed inset-0 z-40 overflow-auto bg-[var(--background)] px-4 py-2' : ''}>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
        <h1 className="text-2xl font-extrabold tracking-tight">{readOnly ? 'Schedule' : 'Edit schedule'}</h1>
        <span className={`rounded-full px-3 py-1 text-xs font-bold ${badgeClass}`}>{badgeText}</span>
        {dirty && (
          <span className="text-sm font-semibold text-[var(--warn)]">
            {week.published ? 'Unsaved changes. Staff see them once you save.' : 'Unsaved changes'}
          </span>
        )}
        {checks.length > 0 && (
          <button type="button" aria-expanded={showChecks} onClick={() => setShowChecks(!showChecks)}
            className="border border-amber-300 bg-amber-50 px-3 py-1 text-xs font-bold text-[var(--warn)] hover:brightness-95">
            {checks.length} {checks.length === 1 ? 'thing' : 'things'} to check{showChecks ? ': hide' : ''}
          </button>
        )}
        <span className="flex-1" />
        <button className="btn-ghost" onClick={() => goToWeek(addDays(weekStart, -7))}>Previous week</button>
        <span className="text-lg font-extrabold">{weekRangeLabel(weekStart)}</span>
        <button className="btn-ghost" onClick={() => goToWeek(addDays(weekStart, 7))}>Next week</button>
        <button type="button" className="hidden text-sm opacity-70 hover:opacity-100 md:inline" onClick={() => { window.scrollTo(0, 0); setFull(!full); }}>
          {full ? 'Exit full screen' : 'Full screen'}
        </button>
        {!full && <Link href="/schedule" className="text-sm opacity-70 hover:opacity-100">Back to salon schedule</Link>}
      </div>

      {showChecks && checks.length > 0 && (
        <ul className="mt-2 space-y-1 border border-amber-300 bg-amber-50 px-3 py-2 text-sm">
          {checks.map((c) => <li key={c.title}><b>{c.title}:</b> {c.text}</li>)}
        </ul>
      )}

      {/* Where this week stands: submitted, looked over by the others, then posted. */}
      {pending ? (
        <Banner tone="accent">
          <b>{week.submittedByName}</b> submitted this week{week.submittedAt && ` on ${longDayLabel(week.submittedAt.slice(0, 10))}`}.
          {signed.map((r) => <span key={r.role}> <b>{r.signedByName}</b> ({r.roleLabel.toLowerCase()}) says it looks good.</span>)}
          {missing.length > 0 ? ` Still needs a looks good from the ${others}.` 
            : week.postAt ? ` It posts to staff ${dateTimeLabel(week.postAt)}${week.postByName ? ` (set by ${week.postByName})` : ''}.` : ' It can be posted now.'}
          {signed.length > 0 && !readOnly && (week.postAt ? ' Changing it cancels that, and they have to look again.' : ' Changing it means they have to look again.')}
        </Banner>
      ) : week.returnNote && !week.published ? (
        <Banner tone="warn">
          <b>{week.returnedByName ?? 'A reviewer'}</b> sent this back: &ldquo;{week.returnNote}&rdquo; Make the changes, then submit it again.
        </Banner>
      ) : week.published && readOnly ? (
        <Banner tone="muted">This week is posted. Only someone who can post the schedule can change it now.</Banner>
      ) : null}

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
          <span className="flex-1 text-sm font-semibold text-[var(--success)]">{notice}</span>
          <button className="btn-ghost" onClick={() => void save()} disabled={busy || !dirty}>Save</button>

          {canSubmit && (
            <button className="btn" onClick={() => void submitDraft()} disabled={busy}>
              {dirty ? 'Save and submit draft' : 'Submit draft'}
            </button>
          )}
          {week.canSendBack && (
            <button className="btn-ghost" onClick={() => void sendBack()} disabled={busy}>Send back with comments</button>
          )}
          {week.canSignOff && (
            <button className="btn" onClick={() => void looksGood()} disabled={busy}>
              {dirty ? 'Save, looks good' : 'Looks good'}
            </button>
          )}
          {week.canApprove && week.published && (
            <button className="btn-ghost" onClick={() => void setPosted(false)} disabled={busy}>Take down</button>
          )}
          {/* Changes have to be saved first: they can send the week back for another look. */}
          {week.canPost && (
            <>
              {week.postAt && <button className="btn-ghost" onClick={() => void postLater(null)} disabled={busy}>Cancel time</button>}
              <button className="btn-ghost" onClick={() => setLater(later ? null : { date: (week.postAt ?? addDays(todayIso(), 1)).slice(0, 10), time: week.postAt?.slice(11, 16) ?? '09:00' })} disabled={busy || dirty}>
                {week.postAt ? 'Change time' : 'Post later'}
              </button>
              <button className="btn" onClick={() => void setPosted(true)} disabled={busy || dirty}>{week.postAt ? 'Post now' : 'Post to staff'}</button>
            </>
          )}
        </div>
      )}
      {week.canPost && later && (
        <div className="card mt-2 flex flex-wrap items-end gap-3 p-4 text-sm">
          <DateField label="Post to staff on" value={later.date} onChange={(date) => setLater({ ...later, date })} />
          <label className="block">
            <span className="mb-1 block font-semibold opacity-80">Time</span>
            <select className="input w-auto" value={later.time} onChange={(e) => setLater({ ...later, time: e.target.value })}>
              {timeOptions('00:00', '23:30').map((t) => <option key={t} value={t}>{timeLabel(t)}</option>)}
            </select>
          </label>
          <button className="btn" onClick={() => void postLater(`${later.date}T${later.time}`)} disabled={busy || dirty || !later.date}>Schedule post</button>
          <button className="btn-ghost" onClick={() => setLater(null)}>Never mind</button>
          <span className="py-2 opacity-60">Staff are notified when it posts.</span>
        </div>
      )}

      {error && <p className="mt-2 text-sm text-[var(--danger)]">{error}</p>}
      {notice && readOnly && <p className="mt-2 text-sm font-semibold text-[var(--success)]">{notice}</p>}

      <ScheduleGrid
        hint={`Click a day to add or change a shift, or to read all of a long note. New shifts start with the salon's hours for that day. Click RO for a day someone requested off. Approved time off shows as RO on its own. Pick each day's manager on duty in the MOD row.${
          canSubmit ? ` Submitting sends it to the ${others} to look over. Once they say it looks good, it can be posted.` : ''}`}
        days={days}
        staff={staff}
        onRemove={readOnly ? undefined : (p) => void remove(p)}
        removed={everyone.filter((m) => removed.includes(m.userId))}
        onAddBack={readOnly ? undefined : addBack}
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

/** "2027-01-02T18:00:00" → "Sat, Jan 2 at 6pm". */
const dateTimeLabel = (at: string) => `${longDayLabel(at.slice(0, 10))} at ${timeLabel(at.slice(11, 16))}`;

/** Where the week stands, in one slim line above the schedule grid. */
function Banner({ tone, children }: { tone: 'accent' | 'warn' | 'muted'; children: React.ReactNode }) {
  const style = {
    accent: 'border-[var(--accent)]/40 bg-[var(--accent-soft)]',
    warn: 'border-amber-300 bg-amber-50',
    muted: 'border-[var(--border)] bg-[var(--surface)] opacity-80',
  }[tone];
  return <div className={`mt-2 border px-3 py-1 text-sm ${style}`}>{children}</div>;
}
