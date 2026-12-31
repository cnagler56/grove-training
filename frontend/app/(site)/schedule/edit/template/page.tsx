'use client';

import { Suspense, useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { api, type RosterEntry, type ScheduleTemplate } from '@/src/lib/api';
import { useDialogs } from '@/src/components/Dialogs';
import ScheduleGrid, { cellKey, templateCell, type Cell } from '@/src/components/ScheduleGrid';
import { openCloseList } from '@/src/lib/homeContent';
import { useHomeContent } from '@/src/lib/useHomeContent';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { weekDates, weekday } from '@/src/lib/schedule';
import { readTemplateFile } from '@/src/lib/templateImport';

/** The template has weekdays, not dates. Any Saturday-to-Friday week stands in for them in the grid. */
const DAYS = weekDates('2026-01-03');
const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
const longDay = (d: string) => DAY_NAMES[weekday(d)];
const shortDay = (d: string) => longDay(d).slice(0, 3);

export default function ScheduleTemplatePage() {
  // useSearchParams needs a Suspense boundary in the app router.
  return (
    <Suspense fallback={<p className="opacity-60">Loading…</p>}>
      <TemplateEditor />
    </Suspense>
  );
}

/** The usual week that Apply template fills a schedule in from. */
function TemplateEditor() {
  const week = useSearchParams().get('week');
  const [template, setTemplate] = useState<ScheduleTemplate | null>(null);
  const [cells, setCells] = useState<Record<string, Cell>>({});
  const [notes, setNotes] = useState<Record<number, string>>({});
  const [mods, setMods] = useState<Record<string, number>>({});
  const [removed, setRemoved] = useState<number[]>([]);
  const dialogs = useDialogs();
  const [editing, setEditing] = useState<string | null>(null);
  const [dirty, setDirty] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const [problems, setProblems] = useState<string[]>([]);
  const openClose = openCloseList(useHomeContent().hours);

  function show(t: ScheduleTemplate) {
    setTemplate(t);
    setCells(Object.fromEntries(t.shifts.map((s) => [cellKey(s.userId, DAYS[s.day]), templateCell(s)])));
    setNotes(t.notes);
    setMods(Object.fromEntries(t.managersOnDuty.map((m) => [DAYS[m.day], m.userId])));
    setRemoved(t.removed);
    setDirty(false);
    setEditing(null);
  }

  useEffect(() => {
    let cancelled = false;
    api.scheduleTemplate()
      .then((t) => { if (!cancelled) show(t); })
      .catch((e) => { if (!cancelled) setError(e instanceof Error ? e.message : 'Could not load the template'); });
    return () => { cancelled = true; };
  }, []);

  useUnsavedChangesGuard(dirty, { message: 'You have unsaved changes on the template.' });

  function changed() {
    setDirty(true);
    setNotice(null);
  }

  async function save() {
    setBusy(true);
    setError(null);
    try {
      show(await api.saveScheduleTemplate({
        shifts: Object.entries(cells).map(([k, c]) => {
          const [userId, date] = k.split('|');
          return {
            userId: Number(userId), day: DAYS.indexOf(date), type: c.off ? 'REQUESTED_OFF' as const : 'WORK' as const,
            start: c.off ? null : c.start, end: c.off ? null : c.end, note: c.note || null,
          };
        }),
        notes,
        managersOnDuty: Object.entries(mods).map(([date, userId]) => ({ day: DAYS.indexOf(date), userId })),
        removed,
      }));
      setProblems([]);
      setNotice('Template saved. Weeks already filled in don’t change.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save the template');
    } finally {
      setBusy(false);
    }
  }

  /** Take someone's row off, with their days, notes, and MOD days. Nothing is saved until Save template. */
  async function remove(person: RosterEntry) {
    const id = person.userId;
    const mine = (k: string) => Number(k.split('|')[0]) === id;
    const filled = Object.keys(cells).some(mine) || !!notes[id]?.trim() || Object.values(mods).includes(id);
    if (filled && !(await dialogs.confirm({
      title: `Remove ${person.name} from the template?`,
      message: 'Their shifts, RO days, notes, and manager on duty days come off the template. Weeks already filled in don’t change. Nothing is saved until you click Save template.',
      confirmLabel: 'Remove',
      cancelLabel: 'Keep them',
      danger: true,
    }))) return;
    setCells((c) => Object.fromEntries(Object.entries(c).filter(([k]) => !mine(k))));
    setNotes((n) => Object.fromEntries(Object.entries(n).filter(([k]) => Number(k) !== id)));
    setMods((m) => Object.fromEntries(Object.entries(m).filter(([, who]) => who !== id)));
    setRemoved((r) => [...r, id]);
    setEditing(null);
    changed();
  }

  /** Fill in the rows found in a CSV file. People who aren't in it keep what they have. */
  async function importFile(file: File) {
    if (!template) return;
    const read = readTemplateFile(await file.text(), template.roster, template.modChoices, DAYS.map((d) => openClose[weekday(d)][1]));
    setProblems(read.problems);
    if (!read.people.length) {
      setNotice(null);
      setError('No one on the schedule was found in that file. It needs names in the first column, then Saturday through Friday.');
      return;
    }
    const replaced = new Set(read.people);
    // Being in the file puts someone back on the template.
    setRemoved(removed.filter((id) => !replaced.has(id)));
    setCells({
      ...Object.fromEntries(Object.entries(cells).filter(([k]) => !replaced.has(Number(k.split('|')[0])))),
      ...Object.fromEntries(Object.entries(read.cells).map(([k, c]) => {
        const [userId, day] = k.split('|').map(Number);
        return [cellKey(userId, DAYS[day]), c];
      })),
    });
    setNotes({ ...notes, ...read.notes });
    setMods({ ...mods, ...Object.fromEntries(Object.entries(read.mods).map(([day, id]) => [DAYS[Number(day)], id])) });
    setDirty(true);
    setEditing(null);
    setError(null);
    setNotice(`Filled in ${read.people.length} ${read.people.length === 1 ? 'person' : 'people'}. Review it, then save.`);
  }

  if (!template) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const off = template.roster.filter((p) => removed.includes(p.userId));
  const modName = (id: number) => template.modChoices.find((p) => p.userId === id)?.name ?? 'Former employee';

  return (
    <div className="-mt-4">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
        <h1 className="text-2xl font-extrabold tracking-tight">Schedule template</h1>
        {dirty && <span className="text-sm font-semibold text-[var(--warn)]">Unsaved changes</span>}
        <span className="flex-1" />
        <Link href={`/schedule/edit${week ? `?week=${week}` : ''}`} className="text-sm opacity-70 hover:opacity-100">Back to edit schedule</Link>
      </div>
      <p className="mt-1 text-sm opacity-70">
        Your usual week. Apply template on a week fills in the days that are still empty. Leave a day Off if it changes from week to week.
      </p>
      <div className="mt-2 flex flex-wrap items-center gap-2">
        <button className="btn-ghost" onClick={() => fileRef.current?.click()} disabled={busy}>Import CSV file</button>
        <input
          ref={fileRef}
          type="file"
          accept=".csv,.txt,text/csv"
          className="hidden"
          aria-label="CSV file"
          onChange={(e) => {
            const file = e.target.files?.[0];
            // Cleared so picking the same file again still counts as a change.
            e.target.value = '';
            if (file) void importFile(file).catch(() => setError('Could not read that file.'));
          }}
        />
        <span className="text-xs opacity-60">One row per person: name, Saturday through Friday, then notes.</span>
        <span className="flex-1" />
        <button className="btn" onClick={() => void save()} disabled={busy || !dirty}>Save template</button>
      </div>

      {problems.length > 0 && (
        <div className="mt-2 rounded-xl border border-amber-300 bg-amber-50 px-4 py-3 text-sm">
          <b>Check these by hand:</b>
          <ul className="list-disc pl-5">{problems.map((p) => <li key={p}>{p}</li>)}</ul>
        </div>
      )}
      {error && <p className="mt-2 text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p className="mt-2 text-sm font-semibold text-[var(--success)]">{notice}</p>}

      {off.length > 0 && (
        <label className="mt-2 flex flex-wrap items-center gap-2 text-sm">
          <span className="font-semibold">Not on the template: {off.length}</span>
          <select className="input w-auto cursor-pointer py-1" value=""
            onChange={(e) => { setRemoved(removed.filter((id) => id !== Number(e.target.value))); changed(); }}>
            <option value="">Add someone back</option>
            {off.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
          </select>
        </label>
      )}

      <ScheduleGrid
        onRemove={(p) => void remove(p)}
        hint="Click a day to add or change a shift. RO marks a day someone always has off. Notes go into the Notes column of each week you apply this to."
        days={DAYS}
        dayName={shortDay}
        longDayName={longDay}
        staff={template.roster.filter((p) => !removed.includes(p.userId))}
        cells={cells}
        notes={notes}
        mods={mods}
        modChoices={template.modChoices}
        modName={modName}
        editing={editing}
        setEditing={setEditing}
        onCell={(k, cell) => {
          setCells((c) => {
            const next = { ...c };
            if (cell) next[k] = cell; else delete next[k];
            return next;
          });
          changed();
        }}
        onMod={(date, userId) => {
          setMods((m) => {
            const next = { ...m };
            if (userId) next[date] = userId; else delete next[date];
            return next;
          });
          changed();
        }}
        onNote={(userId, note) => { setNotes({ ...notes, [userId]: note }); changed(); }}
      />
    </div>
  );
}
