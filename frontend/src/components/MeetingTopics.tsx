'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type MeetingTopic, type PendingTopic, type Person } from '@/src/lib/api';
import { useDialogs } from '@/src/components/Dialogs';
import { formatDate } from '@/src/lib/format';

/** Names past this many are counted instead of listed, so a long staff list stays easy to scan. */
const NAMES_SHOWN = 6;

function Waiting({ topic }: { topic: MeetingTopic }) {
  const left = topic.waitingWith;
  if (left.length === 0) {
    return <span className="font-semibold text-[var(--success)]">{topic.employeeId ? 'Discussed' : 'Discussed with everyone'}</span>;
  }
  if (topic.employeeId) return <span className="opacity-70">Not discussed yet</span>;
  const more = left.length - NAMES_SHOWN;
  return (
    <span className="opacity-70">
      Still to discuss with {left.slice(0, NAMES_SHOWN).join(', ')}{more > 0 ? ` and ${more} more` : ''}
    </span>
  );
}

/**
 * Owners: topics they want managers to bring up in meetings, with one person or with everyone.
 * Each shows on the manager's meeting form until a meeting with that person is recorded.
 */
export default function OwnerMeetingTopics() {
  const { confirm } = useDialogs();
  const [topics, setTopics] = useState<MeetingTopic[] | null>(null);
  // Every employee, whoever meets with them.
  const [people, setPeople] = useState<Person[]>([]);
  const [text, setText] = useState('');
  const [who, setWho] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api.meetingTopics().then((r) => { setTopics(r.topics); setPeople(r.people); }).catch((e) => setError(e instanceof Error ? e.message : 'Could not load the topics'));
  }, []);
  useEffect(load, [load]);

  async function add(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.addMeetingTopic(text, who ? Number(who) : null);
      setText('');
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not add that');
    } finally {
      setBusy(false);
    }
  }

  async function remove(t: MeetingTopic) {
    const ok = await confirm({
      title: 'Remove this topic?',
      message: `"${t.text}" will no longer show on managers' meeting forms.`,
      confirmLabel: 'Remove',
      danger: true,
    });
    if (!ok) return;
    try {
      await api.deleteMeetingTopic(t.id);
      load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not remove that');
    }
  }

  return (
    <section className="card p-5">
      <h2 className="text-lg font-extrabold">Topics for meetings</h2>
      <p className="mt-1 text-sm opacity-70">
        For any employee, or everyone. The manager who meets with them sees it on the meeting form until a meeting with that person is recorded.
      </p>
      <form onSubmit={add} className="mt-3 space-y-3">
        <div className="grid gap-3 sm:grid-cols-[1fr_14rem]">
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">What to discuss</span>
            <input className="input" maxLength={500} value={text} onChange={(e) => setText(e.target.value)} />
          </label>
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">With</span>
            <select className="input cursor-pointer" value={who} onChange={(e) => setWho(e.target.value)}>
              <option value="">Everyone</option>
              {people.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
            </select>
          </label>
        </div>
        <button type="submit" className="btn" disabled={busy || !text.trim()}>{busy ? 'Adding…' : 'Add topic'}</button>
        {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      </form>
      {topics && topics.length > 0 && (
        <ul className="mt-4 divide-y divide-[var(--border)] border-t border-[var(--border)] text-sm">
          {topics.map((t) => (
            <li key={t.id} className="flex items-start justify-between gap-3 py-3">
              <div className="min-w-0">
                <div className="break-words font-semibold">{t.text}</div>
                <div className="mt-1 text-xs">
                  <b>{t.employeeName ?? 'Everyone'}</b>
                  <span className="opacity-60"> · Added {formatDate(t.createdAt.slice(0, 10), false)}</span>
                </div>
                <div className="mt-1 text-xs"><Waiting topic={t} /></div>
              </div>
              <button type="button" className="shrink-0 text-sm font-semibold text-[var(--danger)] hover:underline" onClick={() => void remove(t)}>
                Remove
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

/**
 * On the manager's meeting form: what the owner wants brought up with this person. Checking one
 * takes it off the list and adds it to the notes; it's marked covered when the meeting is saved.
 * Nothing shows when there's nothing left. Without `onCheck` (the meeting hasn't started) it's just the list.
 */
export function TopicsToDiscuss({ topics, onCheck }: { topics: PendingTopic[]; onCheck?: (t: PendingTopic) => void }) {
  if (topics.length === 0) return null;
  return (
    <section className="rounded-xl border-2 border-[var(--accent)] p-4 text-sm">
      <h3 className="font-extrabold">Topics to discuss</h3>
      <p className="mt-1 text-xs opacity-60">
        From the owner, only for you to see.{' '}
        {onCheck ? <>Check one off once you&apos;ve talked about it: it goes into your notes. Ones you don&apos;t check stay for the next meeting.</>
          : 'You can check them off once the meeting starts.'}
      </p>
      <ul className="mt-2 space-y-1">
        {topics.map((t) => (
          <li key={t.id}>
            {onCheck ? (
              <label className="flex cursor-pointer items-start gap-2 py-1">
                <input type="checkbox" className="mt-0.5 h-5 w-5 shrink-0 accent-[var(--accent)]" checked={false} onChange={() => onCheck(t)} />
                <span className="min-w-0 break-words font-semibold">{t.text}</span>
              </label>
            ) : <span className="block break-words py-1 font-semibold">{t.text}</span>}
          </li>
        ))}
      </ul>
    </section>
  );
}

/** The owner's topics still waiting for this person; empty while loading or if they can't load. */
export function usePendingTopics(employeeId: number | null) {
  const [topics, setTopics] = useState<PendingTopic[]>([]);
  useEffect(() => {
    if (!employeeId) return;
    let live = true;
    api.meetingTopicsFor(employeeId).then((t) => { if (live) setTopics(t); }).catch(() => { if (live) setTopics([]); });
    return () => { live = false; setTopics([]); };
  }, [employeeId]);
  return topics;
}
