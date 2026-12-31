'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type BlackoutDay, type TimeOffQueue, type TimeOffRequest } from '@/src/lib/api';
import { answersTimeOff, canManageSite, onSchedule } from '@/src/lib/roles';
import { longDayLabel, timeOffRange } from '@/src/lib/schedule';
import { useUser } from '@/src/lib/UserContext';
import { useDialogs } from '@/src/components/Dialogs';
import TimeOffApprovals from '@/src/components/TimeOffApprovals';
import TimeOffNotes from '@/src/components/TimeOffNotes';
import TimeOffResend from '@/src/components/TimeOffResend';
import DateField from '@/src/components/DateField';

const STATUS: Record<TimeOffRequest['status'], [string, string]> = {
  PENDING: ['Waiting for an answer', 'bg-amber-100 text-[var(--warn)]'],
  APPROVED: ['Approved', 'bg-[var(--success-soft)] text-[var(--success)]'],
  SENT_BACK: ['Sent back', 'bg-red-50 text-[var(--danger)]'],
};

const today = () => new Date().toLocaleDateString('en-CA');

/**
 * Employees ask for days off and see what happened to their requests. An owner and a
 * general manager both approve each one here; managers can see them and who has approved.
 */
export default function TimeOffPage() {
  const { user, perms } = useUser();
  const dialogs = useDialogs();
  const asks = onSchedule(user?.roles);
  const answers = answersTimeOff(user?.roles);
  const sees = canManageSite(user?.roles) || perms.approveTimeOff;
  const isOwner = user?.roles === 'OWNER';

  const [mine, setMine] = useState<TimeOffRequest[] | null>(null);
  const [queue, setQueue] = useState<TimeOffQueue | null>(null);
  const [start, setStart] = useState<string | null>(null);
  const [end, setEnd] = useState<string | null>(null);
  const [note, setNote] = useState('');
  // The sent-back request being changed or replied to.
  const [answering, setAnswering] = useState<number | null>(null);
  // Bumped after sending, to clear the typed dates.
  const [formKey, setFormKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  // Days no one can ask for, so the form can say so before they send.
  const [blackouts, setBlackouts] = useState<BlackoutDay[]>([]);
  useEffect(() => {
    if (asks) api.timeOffBlackouts().then(setBlackouts).catch(() => {});
  }, [asks]);
  const blockedPicked = blockedBetween(blackouts, start, end);

  /** The popup for dates that can't be requested. False when there was nothing to say. */
  function sayBlocked(blocked: BlackoutDay[]) {
    if (blocked.length === 0) return false;
    const one = blocked.length === 1;
    void dialogs.alert({
      title: 'That time is not available',
      message: `${one ? 'This day is' : 'These days are'} blocked, so ${one ? 'it' : 'they'} can't be requested off:\n\n`
        + `${blocked.map((b) => longDayLabel(b.date) + (b.note ? ` (${b.note})` : '')).join('\n')}\n\nPlease pick different dates.`,
    });
    return true;
  }

  function pick(first: string | null, last: string | null) {
    setStart(first);
    setEnd(last);
    sayBlocked(blockedBetween(blackouts, first, last));
  }

  const load = useCallback(() => {
    if (asks) api.myTimeOff().then(setMine).catch((e) => setError(e.message));
    if (sees) api.timeOffQueue().then(setQueue).catch((e) => setError(e.message));
  }, [asks, sees]);
  useEffect(load, [load]);

  async function run<T>(action: () => Promise<T>, done: string | ((result: T) => string)) {
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const result = await action();
      setNotice(typeof done === 'string' ? done : done(result));
      load();
      return true;
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
      return false;
    } finally {
      setBusy(false);
    }
  }

  /** Says so if any of these days is blocked, checking again in case one was blocked while this page was open. */
  async function nowBlocked(first: string, last: string) {
    setBusy(true);
    const latest = await api.timeOffBlackouts().catch(() => blackouts);
    setBusy(false);
    setBlackouts(latest);
    return sayBlocked(blockedBetween(latest, first, last));
  }

  async function sendAgain(r: TimeOffRequest, first: string, last: string, reply: string | null) {
    if (await nowBlocked(first, last)) return false;
    return run(() => api.sendTimeOffAgain(r.id, { startDate: first, endDate: last, reply }), 'Sent again. You\'ll see the answer here.');
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    if (!start) return;
    const last = end ?? start;
    if (await nowBlocked(start, last)) return;
    const sent = await run(() => api.requestTimeOff({ startDate: start, endDate: last, note: note.trim() || null }),
      'Sent. You\'ll see the answer here.');
    if (sent) {
      setStart(null);
      setEnd(null);
      setNote('');
      setFormKey(formKey + 1);
    }
  }

  async function sendBack(r: TimeOffRequest, undoing: boolean) {
    const message = await dialogs.prompt({
      title: undoing ? `Undo ${r.name}'s approved time off?` : `Send back ${r.name}'s request?`,
      message: `${timeOffRange(r.startDate, r.endDate)}. They'll see your message${undoing ? ', and these days come off the schedule as RO' : ''}.`,
      placeholder: 'Your message to them',
      multiline: true,
      confirmLabel: undoing ? 'Undo approval' : 'Send back',
    });
    if (message) void run(() => api.sendBackTimeOff(r.id, message), `Sent back to ${r.name}.`);
  }

  /** Owners: remove a request completely (a test or a mistake). Nobody is told. */
  async function remove(r: TimeOffRequest) {
    if (!(await dialogs.confirm({
      title: `Delete ${r.name}'s request?`,
      message: `${timeOffRange(r.startDate, r.endDate)}. It's removed completely, any RO days it put on the schedule come off, `
        + `and ${r.name} isn't told. Use this for test requests or mistakes.`,
      confirmLabel: 'Delete it',
      cancelLabel: 'Keep it',
      danger: true,
    }))) return;
    void run(() => api.removeTimeOff(r.id), `Deleted ${r.name}'s request.`);
  }

  async function cancelApproved(r: TimeOffRequest) {
    if (!(await dialogs.confirm({
      title: 'Cancel your approved time off?',
      message: `${timeOffRange(r.startDate, r.endDate)}. These days come off the schedule as RO, and whoever approves time off will be told.`,
      confirmLabel: 'Cancel it',
      cancelLabel: 'Keep it',
      danger: true,
    }))) return;
    void run(() => api.cancelTimeOff(r.id), 'Approved time off cancelled. Those days came off the schedule.');
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">Time off</h1>
        <p className="mt-1 text-sm opacity-70">
          {asks ? 'Ask for days off.' : 'Answer your team\'s requests.'} An owner and a general manager both have to approve. Then the days show as RO on the schedule automatically.
        </p>
      </div>

      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}

      {sees && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Waiting for approval</h2>
          {!queue ? (
            <p className="mt-2 text-sm opacity-60">Loading…</p>
          ) : queue.waiting.length === 0 ? (
            <p className="mt-2 text-sm opacity-70">Nothing waiting right now.</p>
          ) : (
            <ul className="mt-2 divide-y divide-[var(--border)]">
              {queue.waiting.map((r) => (
                <li key={r.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                  <div className="min-w-0">
                    <div><b>{r.name}</b> · {timeOffRange(r.startDate, r.endDate)}</div>
                    {r.note && <div className="mt-0.5 whitespace-pre-line opacity-80">{r.note}</div>}
                    <SentAgain r={r} name={r.name} />
                    <TimeOffApprovals r={r} />
                    {r.createdAt && <div className="mt-0.5 text-xs opacity-60">Asked {longDayLabel(r.createdAt.slice(0, 10))}</div>}
                  </div>
                  <div className="flex shrink-0 gap-2">
                    {r.canApprove && (
                      <button className="btn" disabled={busy}
                        onClick={() => void run(() => api.approveTimeOff(r.id), (saved) => approvedNotice(saved))}>Approve</button>
                    )}
                    {r.canSendBack && <button className="btn-ghost" disabled={busy} onClick={() => void sendBack(r, false)}>Send back</button>}
                    {isOwner && <DeleteButton busy={busy} onClick={() => void remove(r)} />}
                  </div>
                  <TimeOffNotes r={r} onChanged={load} open />
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      {asks && (
        <form onSubmit={submit} className="card space-y-3 p-5">
          <h2 className="text-lg font-extrabold">Ask for time off</h2>
          {blackouts.length > 0 && (
            <div className="rounded-xl bg-red-50 px-3 py-2 text-sm">
              <div className="font-semibold text-[var(--danger)]">These days are blacked out and can&apos;t be requested:</div>
              <ul className="mt-1 space-y-0.5">
                {blackouts.map((b) => (
                  <li key={b.date}>{longDayLabel(b.date)}{b.date.slice(0, 4) !== today().slice(0, 4) ? `, ${b.date.slice(0, 4)}` : ''}
                    {b.note && <span className="opacity-70"> · {b.note}</span>}
                  </li>
                ))}
              </ul>
            </div>
          )}
          <div key={formKey} className="grid gap-3 sm:grid-cols-2">
            <DateField label="First day off" value={start} onChange={(d) => pick(d, end)} />
            <DateField label="Last day off" value={end} onChange={(d) => pick(start, d)} hint="Leave blank for just one day" />
          </div>
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">Note (optional)</span>
            <textarea className="input min-h-16" value={note} maxLength={500} onChange={(e) => setNote(e.target.value)}
              placeholder="Anything they should know" />
          </label>
          {blockedPicked.length > 0 && (
            <p className="text-sm font-semibold text-[var(--danger)]">
              Your dates include {blockedPicked.map((b) => longDayLabel(b.date)).join(', ')}, which{' '}
              {blockedPicked.length === 1 ? 'is' : 'are'} blacked out. Pick dates around {blockedPicked.length === 1 ? 'it' : 'them'}.
            </p>
          )}
          <button type="submit" className="btn" disabled={busy || !start}>
            {busy ? 'Sending…' : 'Send request'}
          </button>
        </form>
      )}

      {asks && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Your requests</h2>
          {!mine ? (
            <p className="mt-2 text-sm opacity-60">Loading…</p>
          ) : mine.length === 0 ? (
            <p className="mt-2 text-sm opacity-70">You haven&apos;t asked for any time off yet.</p>
          ) : (
            <ul className="mt-2 divide-y divide-[var(--border)]">
              {mine.map((r) => (
                <li key={r.id} className="flex flex-wrap items-start justify-between gap-3 py-3 text-sm">
                  <div className="min-w-0">
                    <div className="font-bold">{timeOffRange(r.startDate, r.endDate)}</div>
                    {r.note && <div className="mt-0.5 whitespace-pre-line opacity-70">{r.note}</div>}
                    <SentAgain r={r} name="You" />
                    {r.status !== 'SENT_BACK' && <TimeOffApprovals r={r} />}
                    {r.responseNote && (
                      <div className="mt-1 whitespace-pre-line rounded-lg bg-[var(--surface-2)] px-3 py-2">
                        <b>{r.decidedByName ?? 'Your manager'}:</b> {r.responseNote}
                      </div>
                    )}
                  </div>
                  <div className="flex shrink-0 items-center gap-3">
                    <span className={`rounded-full px-3 py-1 text-xs font-bold ${STATUS[r.status][1]}`}>{STATUS[r.status][0]}</span>
                    {r.status === 'PENDING' && (
                      <button className="text-sm font-semibold text-[var(--danger)] hover:underline" disabled={busy}
                        onClick={() => void run(() => api.cancelTimeOff(r.id), 'Request cancelled.')}>Cancel</button>
                    )}
                    {r.status === 'APPROVED' && r.startDate >= today() && (
                      <button className="text-sm font-semibold text-[var(--danger)] hover:underline" disabled={busy}
                        onClick={() => void cancelApproved(r)}>Cancel</button>
                    )}
                    {r.status === 'SENT_BACK' && answering !== r.id && (
                      <button className="btn-ghost" disabled={busy} onClick={() => setAnswering(r.id)}>Change or reply</button>
                    )}
                  </div>
                  {r.status === 'SENT_BACK' && answering === r.id && (
                    <TimeOffResend r={r} busy={busy} onClose={() => setAnswering(null)}
                      onSend={(first, last, reply) => sendAgain(r, first, last, reply)} />
                  )}
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      {sees && queue && queue.approved.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Approved, coming up</h2>
          <ul className="mt-2 divide-y divide-[var(--border)]">
            {queue.approved.map((r) => (
              <li key={r.id} className="flex flex-wrap items-center justify-between gap-3 py-2 text-sm">
                <div className="min-w-0"><b>{r.name}</b> · {timeOffRange(r.startDate, r.endDate)}<TimeOffApprovals r={r} /></div>
                <div className="flex shrink-0 items-center gap-2">
                  {answers && r.canSendBack && <button className="btn-ghost" disabled={busy} onClick={() => void sendBack(r, true)}>Undo</button>}
                  {isOwner && <DeleteButton busy={busy} onClick={() => void remove(r)} />}
                </div>
                <TimeOffNotes r={r} onChanged={load} />
              </li>
            ))}
          </ul>
        </section>
      )}

      {sees && queue && queue.sentBack.length > 0 && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Sent back lately</h2>
          <p className="mt-1 text-sm opacity-70">The last 30 days.</p>
          <ul className="mt-2 divide-y divide-[var(--border)]">
            {queue.sentBack.map((r) => (
              <li key={r.id} className="flex flex-wrap items-center justify-between gap-3 py-2 text-sm">
                <div className="min-w-0">
                  <div><b>{r.name}</b> · {timeOffRange(r.startDate, r.endDate)}</div>
                  <TimeOffApprovals r={r} />
                  {r.responseNote && <div className="mt-0.5 whitespace-pre-line opacity-70">{r.responseNote}</div>}
                </div>
                {isOwner && <DeleteButton busy={busy} onClick={() => void remove(r)} />}
                <TimeOffNotes r={r} onChanged={load} />
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

/** The blocked days in a request from `first` through `last` (or just `first`). */
const blockedBetween = (blackouts: BlackoutDay[], first: string | null, last: string | null) =>
  (first ? blackouts.filter((b) => b.date >= first && b.date <= (last && last >= first ? last : first)) : []);

/** After an approval: done, or whose is still needed. */
const approvedNotice = (r: TimeOffRequest) => (r.status === 'APPROVED'
  ? `${r.name}'s time off is approved.`
  : `Your approval is saved. ${r.name}'s time off still needs the ${r.approvals.find((a) => !a.name)?.roleLabel.toLowerCase() ?? 'other approval'}.`);

/** On a request that was sent back and sent again: the message, the reply, and the old dates. */
function SentAgain({ r, name }: { r: TimeOffRequest; name: string }) {
  if (!r.again) return null;
  return (
    <div className="mt-1 whitespace-pre-line rounded-lg bg-[var(--surface-2)] px-3 py-2">
      <div><b>{r.again.sentBackByName ?? 'Sent back'}:</b> {r.again.sentBackNote}</div>
      {r.again.reply && <div><b>{name}:</b> {r.again.reply}</div>}
      {r.again.previousStart && r.again.previousEnd && (
        <div className="text-xs opacity-70">Dates changed from {timeOffRange(r.again.previousStart, r.again.previousEnd)}</div>
      )}
    </div>
  );
}

/** Owners only: delete a request outright. */
function DeleteButton({ busy, onClick }: { busy: boolean; onClick: () => void }) {
  return (
    <button className="text-sm font-semibold text-[var(--danger)] hover:underline" disabled={busy} onClick={onClick}
      title="Removes it completely and quietly, for test requests or mistakes">
      Delete
    </button>
  );
}
