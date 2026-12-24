'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { useParams, useRouter } from 'next/navigation';
import { api } from '@/src/lib/api';
import { boxKeys, type Checklist, type ChecklistMark, type ChecklistSection } from '@/src/lib/checklists';
import { employeeName, formatDate } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { useUser } from '@/src/lib/UserContext';

/** One stylist's checklist. Each box saves as it's checked. */
export default function ChecklistPage() {
  const userId = Number(useParams<{ id: string }>().id);
  const { user } = useUser();
  const router = useRouter();
  const [list, setList] = useState<Checklist | null>(null);
  const [saving, setSaving] = useState<Set<string>>(new Set());
  const [error, setError] = useState<string | null>(null);
  useEffect(() => { api.checklist(userId).then(setList).catch((e) => setError(e.message)); }, [userId]);

  if (!list) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  const done = Object.keys(list.marks).length;

  /** Only this box is changed here, so quick checks in a row can't undo each other on screen. */
  const put = (key: string, mark: ChecklistMark | undefined) => setList((l) => {
    if (!l) return l;
    const marks = { ...l.marks };
    if (mark) marks[key] = mark; else delete marks[key];
    return { ...l, marks };
  });

  async function toggle(key: string) {
    const before = list?.marks[key];
    setError(null);
    setSaving((s) => new Set(s).add(key));
    put(key, before ? undefined : { by: user ? employeeName(user) : null, at: new Date().toLocaleDateString('en-CA'), auto: false });
    try {
      put(key, (await api.markChecklist(userId, key, !before)).marks[key]);
    } catch (e) {
      put(key, before);
      setError(e instanceof Error ? e.message : 'Could not save that');
    } finally {
      setSaving((s) => { const next = new Set(s); next.delete(key); return next; });
    }
  }

  async function run(action: () => Promise<void>) {
    setError(null);
    try { await action(); } catch (e) { setError(e instanceof Error ? e.message : 'Something went wrong'); }
  }

  const empty = done === 0 && !list.classes && !list.notes;
  return (
    <div>
      <Link href="/admin/checklists" className="text-sm opacity-70 hover:opacity-100">Back to checklists</Link>
      <h1 className="mt-2 text-3xl font-extrabold tracking-tight">{list.name}</h1>
      <p className="mt-1 text-sm opacity-70">
        New hire checklist. {list.started ? `${done} of ${list.total} done. ` : 'Not started. '}
        <Link href={`/admin/team/${userId}`} className="underline underline-offset-4">Team profile</Link>
      </p>
      {error && <p role="alert" className="sticky top-0 z-10 mt-3 border border-[var(--danger)] bg-[var(--surface)] px-3 py-2 text-sm text-[var(--danger)]">{error}</p>}

      {!list.started ? (
        <button className="btn mt-4" onClick={() => void run(async () => setList(await api.startChecklist(userId)))}>Start checklist</button>
      ) : (
        <>
          <div className="mt-5 grid items-start gap-4 md:grid-cols-2">
            {list.sections.filter((s) => s.columns.length === 0).map((s) => (
              <SectionCard key={s.title} section={s} marks={list.marks} saving={saving} toggle={toggle} />
            ))}
          </div>
          <h2 className="mt-8 text-xl">Services</h2>
          <div className="mt-3 grid items-start gap-4 lg:grid-cols-2">
            {list.sections.filter((s) => s.columns.length > 0).map((s) => (
              <SectionCard key={s.title} section={s} marks={list.marks} saving={saving} toggle={toggle} />
            ))}
          </div>
          <Notes list={list} onSaved={(n) => setList((l) => l && { ...l, classes: n.classes, notes: n.notes })} />
          {empty && (
            <button className="btn-ghost mt-4" onClick={() => void run(async () => { await api.removeChecklist(userId); router.push('/admin/checklists'); })}>
              Remove this checklist
            </button>
          )}
        </>
      )}
    </div>
  );
}

function SectionCard({ section, marks, saving, toggle }: {
  section: ChecklistSection; marks: Record<string, ChecklistMark>; saving: Set<string>; toggle: (key: string) => void;
}) {
  const keys = boxKeys(section);
  const done = keys.filter((k) => marks[k]).length;
  const box = (key: string, label: string) => (
    <input type="checkbox" className="h-5 w-5 shrink-0 accent-[var(--accent)]" aria-label={label}
      checked={!!marks[key]} disabled={saving.has(key) || marks[key]?.auto} onChange={() => toggle(key)}
      title={marks[key] ? doneBy(marks[key]) : undefined} />
  );

  return (
    <section className="card p-5">
      <div className="flex items-baseline justify-between gap-3">
        <h2 className="text-lg font-extrabold">{section.title}</h2>
        <span className={`text-sm font-semibold ${done === keys.length ? 'text-[var(--success)]' : 'text-[var(--muted)]'}`}>
          {done === keys.length ? 'Done' : `${done} of ${keys.length}`}
        </span>
      </div>
      {section.columns.length === 0 ? (
        <ul className="divide-y divide-[var(--rule)]">
          {section.items.map((i) => (
            <li key={i.key}>
              <label className={`flex items-start gap-3 py-2.5 text-sm ${marks[i.key]?.auto ? '' : 'cursor-pointer'} ${i.sub ? 'pl-8' : ''}`}>
                {box(i.key, i.label)}
                <span>
                  <span className="block font-semibold">{i.label}</span>
                  {marks[i.key] && <span className="block text-xs text-[var(--muted)]">{doneBy(marks[i.key])}</span>}
                </span>
              </label>
            </li>
          ))}
        </ul>
      ) : (
        <div className="divide-y divide-[var(--rule)] text-sm">
          {section.items.map((i) => (
            <div key={i.key} className="py-2.5" role="group" aria-label={i.label}>
              <span className="block font-semibold">{i.label}</span>
              <div className="mt-1 grid grid-cols-2 gap-x-3 sm:grid-cols-4">
                {section.columns.map((c) => (
                  <label key={c.key} className="flex cursor-pointer items-center gap-2 py-1">
                    {box(`${i.key}:${c.key}`, `${i.label}: ${c.label}`)}
                    <span>{c.label}</span>
                  </label>
                ))}
              </div>
            </div>
          ))}
        </div>
      )}
    </section>
  );
}

const doneBy = (m: ChecklistMark) => (m.auto ? `Finished in onboarding, ${formatDate(m.at)}` : `${m.by}, ${formatDate(m.at)}`);

function Notes({ list, onSaved }: { list: Checklist; onSaved: (c: Checklist) => void }) {
  const [classes, setClasses] = useState(list.classes ?? '');
  const [notes, setNotes] = useState(list.notes ?? '');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const dirty = classes.trim() !== (list.classes ?? '') || notes.trim() !== (list.notes ?? '');
  useUnsavedChangesGuard(dirty);

  async function save(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    try {
      onSaved(await api.saveChecklistNotes(list.userId, classes, notes));
      setMessage({ ok: true, text: 'Saved.' });
    } catch (err) {
      setMessage({ ok: false, text: err instanceof Error ? err.message : 'Could not save' });
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={save} className="card mt-4 space-y-4 p-5">
      <h2 className="text-lg font-extrabold">Classes and notes</h2>
      <label className="block text-sm">
        <span className="mb-1 block font-semibold opacity-80">In person and online classes</span>
        <textarea className="input min-h-24" maxLength={4000} value={classes} onChange={(e) => { setClasses(e.target.value); setMessage(null); }} />
      </label>
      <label className="block text-sm">
        <span className="mb-1 block font-semibold opacity-80">Notes</span>
        <textarea className="input min-h-24" maxLength={4000} value={notes} onChange={(e) => { setNotes(e.target.value); setMessage(null); }} />
      </label>
      {message && <p role={message.ok ? 'status' : 'alert'} className={`text-sm font-semibold ${message.ok ? 'text-[var(--success)]' : 'text-[var(--danger)]'}`}>{message.text}</p>}
      <button className="btn" disabled={busy || !dirty}>{busy ? 'Saving…' : 'Save notes'}</button>
    </form>
  );
}
