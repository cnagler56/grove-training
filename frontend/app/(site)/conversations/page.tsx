'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type Conversation, type Conversations } from '@/src/lib/api';
import DateField from '@/src/components/DateField';
import { useDialogs } from '@/src/components/Dialogs';
import { formatDate } from '@/src/lib/format';
import { useUnsavedChangesGuard } from '@/src/lib/leaveGuard';
import { todayIso } from '@/src/lib/schedule';

const MAX_NOTES = 4000;
/** How many show at first, and with each Show more. */
const PAGE = 10;

/**
 * Write down a conversation with an employee, and read the others. The owner decides on Settings who
 * gets this page, and the server only sends those about people ranked below the person looking.
 */
export default function ConversationsPage() {
  const [data, setData] = useState<Conversations | null>(null);
  const [employeeId, setEmployeeId] = useState<number | null>(null);
  const [date, setDate] = useState<string | null>(todayIso());
  const [notes, setNotes] = useState('');
  const [showOnly, setShowOnly] = useState<number | null>(null);
  const [limit, setLimit] = useState(PAGE);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  useUnsavedChangesGuard(notes.trim() !== '', {
    title: 'Leave without saving?', message: "The conversation you're writing hasn't been saved.",
  });

  const load = useCallback(() => {
    api.conversations().then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load the conversations'));
  }, []);
  useEffect(load, [load]);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!employeeId || !date) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const saved = await api.addConversation(employeeId, date, notes);
      setNotice(`Saved your conversation with ${saved.employeeName}.`);
      setEmployeeId(null);
      setDate(todayIso());
      setNotes('');
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save the conversation');
    } finally {
      setBusy(false);
    }
  }

  if (!data) return <p className="opacity-60">{error ?? 'Loading…'}</p>;
  // Only people there's something to read about, including ones who have left.
  const names = [...new Map(data.conversations.map((c) => [c.employeeId, c.employeeName]))].sort((a, b) => a[1].localeCompare(b[1]));
  const shown = showOnly ? data.conversations.filter((c) => c.employeeId === showOnly) : data.conversations;

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">Conversations</h1>
        <p className="mt-1 text-sm opacity-70">
          Write down a conversation with an employee. They can&apos;t see it. Only people ranked above them who can open this page can.
        </p>
      </div>

      {data.people.length > 0 && (
        <form onSubmit={submit} className="card space-y-3 p-5">
          <h2 className="text-lg font-extrabold">Write one down</h2>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block text-sm">
              <span className="mb-1 block font-semibold opacity-80">Who you talked with</span>
              <select className="input cursor-pointer" value={employeeId ?? ''} required
                onChange={(e) => { setNotice(null); setEmployeeId(e.target.value ? Number(e.target.value) : null); }}>
                <option value="">Pick an employee</option>
                {data.people.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
              </select>
            </label>
            <DateField label="Date" value={date} onChange={setDate} max={todayIso()} />
          </div>
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">What you talked about</span>
            <textarea className="input min-h-32" required maxLength={MAX_NOTES} value={notes} onChange={(e) => setNotes(e.target.value)} />
          </label>
          <div className="flex flex-wrap items-center gap-3">
            <button type="submit" className="btn" disabled={busy || !employeeId || !date || !notes.trim()}>{busy ? 'Saving…' : 'Save conversation'}</button>
            {notice && <span className="text-sm font-semibold text-[var(--success)]">{notice}</span>}
          </div>
          {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
        </form>
      )}

      <section className="card p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-lg font-extrabold">Past conversations</h2>
          {names.length > 1 && (
            <select className="input w-auto cursor-pointer" aria-label="Show conversations with" value={showOnly ?? ''}
              onChange={(e) => { setLimit(PAGE); setShowOnly(e.target.value ? Number(e.target.value) : null); }}>
              <option value="">Everyone</option>
              {names.map(([id, name]) => <option key={id} value={id}>{name}</option>)}
            </select>
          )}
        </div>
        {shown.length === 0 ? <p className="mt-2 text-sm opacity-60">None yet.</p> : (
          <ul className="mt-2 divide-y divide-[var(--border)]">
            {shown.slice(0, limit).map((c) => <Row key={c.id} item={c} onChanged={load} />)}
          </ul>
        )}
        {shown.length > limit && (
          <button type="button" className="btn-ghost mt-3" onClick={() => setLimit(limit + PAGE)}>Show more</button>
        )}
      </section>
    </div>
  );
}

function Row({ item: c, onChanged }: { item: Conversation; onChanged: () => void }) {
  const dialogs = useDialogs();
  const [draft, setDraft] = useState<{ date: string | null; notes: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function run(action: () => Promise<unknown>) {
    setBusy(true);
    setError(null);
    try {
      await action();
      setDraft(null);
      onChanged();
    } catch (e) {
      setError(e instanceof Error ? e.message : "That didn't save. Try again in a moment.");
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    if (await dialogs.confirm({
      title: 'Delete this conversation?',
      message: `${c.employeeName}, ${formatDate(c.date)}. This can't be undone.`,
      confirmLabel: 'Delete it',
      cancelLabel: 'Keep it',
      danger: true,
    })) void run(() => api.deleteConversation(c.id));
  }

  return (
    <li className="py-3 text-sm">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3">
        <span className="font-bold">{c.employeeName}</span>
        <span className="opacity-70">{formatDate(c.date)}</span>
      </div>
      {draft ? (
        <div className="mt-2 space-y-3">
          <div className="sm:max-w-52"><DateField label="Date" value={draft.date} onChange={(date) => setDraft({ ...draft, date })} max={todayIso()} /></div>
          <textarea className="input min-h-32" aria-label="What you talked about" maxLength={MAX_NOTES} value={draft.notes}
            onChange={(e) => setDraft({ ...draft, notes: e.target.value })} />
          <div className="flex gap-2">
            <button type="button" className="btn" disabled={busy || !draft.date || !draft.notes.trim()}
              onClick={() => void run(() => api.changeConversation(c.id, draft.date!, draft.notes))}>{busy ? 'Saving…' : 'Save'}</button>
            <button type="button" className="btn-ghost" onClick={() => setDraft(null)}>Cancel</button>
          </div>
        </div>
      ) : (
        <>
          <p className="mt-1 whitespace-pre-wrap break-words">{c.notes}</p>
          <div className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs">
            <span className="opacity-60">Written by {c.writtenByName}{c.changedAt && `, changed ${formatDate(c.changedAt.slice(0, 10), false)}`}</span>
            {c.canChange && (
              <button type="button" className="font-bold text-[var(--accent-strong)] hover:underline" disabled={busy}
                onClick={() => setDraft({ date: c.date, notes: c.notes })}>Change</button>
            )}
            {c.canDelete && (
              <button type="button" className="font-bold text-[var(--danger)] hover:underline" disabled={busy} onClick={() => void remove()}>Delete</button>
            )}
          </div>
        </>
      )}
      {error && <p className="mt-1 text-[var(--danger)]">{error}</p>}
    </li>
  );
}
