'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type MeetingAssignment, type Todo, type TodoAssignOptions, type TodoHistory as History, type TodoPerson, type TodoTransfer } from '@/src/lib/api';
import { formatDateTime } from '@/src/lib/format';
import { assignsTodos, canManageSite, type UserRole } from '@/src/lib/roles';
import { useSchedulesToReview } from '@/src/lib/useOpenTodos';
import { useUser } from '@/src/lib/UserContext';
import DateField from '@/src/components/DateField';
import { useDialogs } from '@/src/components/Dialogs';
import MeetingTodos from '@/src/components/MeetingTodos';
import ScheduleTodos from '@/src/components/ScheduleTodos';
import TransferTodo, { TransferHistory } from '@/src/components/TransferTodo';
import TodoHistory from '@/src/components/TodoHistory';
import TodoChecklist, { TodoDue } from '@/src/components/TodoChecklist';

const NEW_ITEM = 'new';
const GROUPS: { label: string; roles: UserRole[] }[] = [
  { label: 'Owners', roles: ['OWNER'] },
  { label: 'Managers', roles: ['GENERAL_MANAGER', 'MANAGER'] },
  { label: 'Leads', roles: ['LEAD'] },
  { label: 'Stylists', roles: ['STYLIST'] },
  { label: 'Receptionists', roles: ['RECEPTIONIST'] },
];
const groupLabel = (role: UserRole) => GROUPS.find((g) => g.roles.includes(role))?.label ?? role;

/**
 * Your own checklist, plus assigning to-dos and seeing when they were done. Owners
 * assign to anyone; general managers and managers to owners and people ranked below
 * them; leads to owners. The server enforces this. Each group has its own saved
 * to-dos (general managers are with Managers), and only owners see the owners' ones. Managers and up can
 * transfer a to-do to someone else, and every transfer is kept on record. Anything done
 * leaves these lists for the History tab.
 */
export default function TodosPage() {
  const { user } = useUser();
  const dialogs = useDialogs();
  const canAssign = assignsTodos(user?.roles);
  // Transfers and birthday to-dos are for managers and up.
  const manages = canManageSite(user?.roles);
  const owner = user?.roles === 'OWNER';
  const [tab, setTab] = useState<'open' | 'history'>('open');
  const [history, setHistory] = useState<History | null>(null);
  // The one just checked off, in case it was a mistake.
  const [justDone, setJustDone] = useState<Todo | null>(null);
  const [mine, setMine] = useState<Todo[] | null>(null);
  // Employee meetings overdue or due within a week. Recording the meeting takes it off.
  const [meetings, setMeetings] = useState<MeetingAssignment[]>([]);
  // Submitted schedules to look over. Reviewing one takes it off.
  const reviews = useSchedulesToReview(true);
  const [assigned, setAssigned] = useState<Todo[] | null>(null);
  // Birthday and anniversary to-dos, whoever has them, and who new ones go to.
  const [celebrations, setCelebrations] = useState<Todo[]>([]);
  const [person, setPerson] = useState<TodoPerson | null>(null);
  const [transfers, setTransfers] = useState<TodoTransfer[]>([]);
  const [options, setOptions] = useState<TodoAssignOptions | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [groupRole, setGroupRole] = useState('');
  // '' = nothing picked yet; 'new' = typing one; otherwise a saved item's id.
  const [choice, setChoice] = useState('');
  const [newText, setNewText] = useState('');
  const [dueDate, setDueDate] = useState<string | null>(null);
  const [people, setPeople] = useState<number[]>([]);
  const [saving, setSaving] = useState(false);

  const loadAssigning = useCallback(() => {
    api.assignedTodos().then((all) => setAssigned(all.filter(isOpen))).catch((e) => setError(e.message));
    api.todoAssignOptions().then(setOptions).catch((e) => setError(e.message));
    if (!manages) return;
    api.celebrationTodos().then((all) => setCelebrations(all.filter(isOpen))).catch((e) => setError(e.message));
    api.celebrationTodoPerson().then((c) => setPerson(c.person)).catch((e) => setError(e.message));
    api.todoTransfers().then(setTransfers).catch((e) => setError(e.message));
  }, [manages]);
  const loadMine = useCallback(() => { api.myTodos().then((all) => setMine(all.filter(isOpen))).catch((e) => setError(e.message)); }, []);

  useEffect(() => {
    loadMine();
    if (canAssign) loadAssigning();
    if (manages) {
      api.meetingTodos().then(setMeetings).catch((e) => setError(e.message));
    }
  }, [canAssign, manages, loadAssigning, loadMine]);

  const loadHistory = useCallback(() => { api.todoHistory().then(setHistory).catch((e) => setError(e.message)); }, []);

  function openTab(next: 'open' | 'history') {
    setTab(next);
    setError(null);
    setNotice(null);
    setJustDone(null);
    if (next === 'history') loadHistory();
  }

  function reload() {
    loadMine();
    if (canAssign) loadAssigning();
    if (tab === 'history') loadHistory();
  }

  function finished(t: Todo) {
    setNotice(null);
    setJustDone(t);
    reload();
  }

  async function putBack(t: Todo) {
    setError(null);
    try {
      if (t.completedAt) await api.setTodoDone(t.id, false);
      setJustDone(null);
      setNotice(`"${t.text}" is back on your list.`);
      reload();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save that');
    }
  }

  // Someone who can only assign to one group doesn't need to choose it.
  const onlyGroup = options?.groups.length === 1;
  const group = onlyGroup ? options?.groups[0] : options?.groups.find((g) => g.role === groupRole);
  const savedItem = group?.items.find((i) => String(i.id) === choice);
  // With nothing saved yet, the only way to pick is to type.
  const typing = choice === NEW_ITEM || group?.items.length === 0;
  const inGroup = (t: Todo, roles: UserRole[]) => !!t.assigneeRole && roles.includes(t.assigneeRole);
  const assignedSections = [
    ...GROUPS.map((g) => ({ label: g.label, todos: (assigned ?? []).filter((t) => inGroup(t, g.roles)) })),
    { label: 'Others', todos: (assigned ?? []).filter((t) => !GROUPS.some((g) => inGroup(t, g.roles))) },
  ].filter((s) => s.todos.length > 0);

  const everyone = options?.everyone ?? [];

  function transferred(t: Todo) {
    setError(null);
    setNotice(`Transferred "${t.text}" to ${t.assigneeName}.`);
    loadMine();
    loadAssigning();
  }

  async function choosePerson(value: string) {
    setError(null);
    setNotice(null);
    try {
      const { person: next } = await api.setCelebrationTodoPerson(value ? Number(value) : null);
      setPerson(next);
      setNotice(next ? `New birthday and anniversary to-dos go to ${next.name}.` : 'New birthday and anniversary to-dos are off.');
      loadMine();
      loadAssigning();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save that');
    }
  }

  function togglePerson(id: number) {
    setPeople(people.includes(id) ? people.filter((p) => p !== id) : [...people, id]);
  }

  // People and saved to-dos belong to a group, so a new group starts over.
  function chooseGroup(role: string) {
    setGroupRole(role);
    setChoice('');
    setNewText('');
    setPeople([]);
  }

  async function assign(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setNotice(null);
    const text = typing ? newText.trim() : savedItem?.text ?? '';
    if (!text) { setError('Pick or type a to-do'); return; }
    if (people.length === 0) { setError('Pick at least one person'); return; }
    setSaving(true);
    try {
      const created = await api.assignTodo(text, people, dueDate);
      setNotice(`Assigned "${text}" to ${created.map((t) => t.assigneeName).join(', ')}.`);
      setChoice('');
      setNewText('');
      setDueDate(null);
      loadMine();
      loadAssigning();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not assign that');
    } finally {
      setSaving(false);
    }
  }

  async function removeSaved() {
    if (!savedItem) return;
    if (!(await dialogs.confirm({
      title: 'Remove from saved items?',
      message: `"${savedItem.text}" won't be in the dropdown anymore. Lists it's already on keep it.`,
      confirmLabel: 'Remove',
      danger: true,
    }))) return;
    setError(null);
    setNotice(null);
    try {
      await api.removeSavedTodoItem(savedItem.id);
      setChoice('');
      loadAssigning();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not remove that');
    }
  }

  /** Delete one finished to-do, or without `t` everything in that part of the history. */
  async function deleteDone(part: keyof History, t?: Todo) {
    const mineOnly = part === 'mine';
    const one = mineOnly ? 'If someone else assigned it, they still see that it was done.' : 'It also comes out of the history of whoever did it.';
    const all = mineOnly ? 'Anyone else who assigned them still sees that they were done.' : 'They also come out of the history of whoever did them.';
    if (!(await dialogs.confirm({
      title: t ? 'Delete this to-do?' : 'Delete all of these?',
      message: t ? `"${t.text}" is deleted and can't be brought back. ${one}`
        : `Every finished to-do in this section is deleted and can't be brought back. ${all}`,
      confirmLabel: t ? 'Delete' : 'Delete all',
      danger: true,
    }))) return;
    setError(null);
    setNotice(null);
    try {
      if (t) await api.deleteFinishedTodo(t.id);
      else await api.deleteTodoHistory(part);
      reload();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not delete that');
    }
  }

  async function takeBack(t: Todo) {
    if (!(await dialogs.confirm({
      title: 'Remove this to-do?',
      message: `"${t.text}" will come off ${t.assigneeName}'s list and off this one.`,
      confirmLabel: 'Remove',
      danger: true,
    }))) return;
    setError(null);
    setNotice(null);
    try {
      await api.removeTodo(t.id);
      reload();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not remove that');
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">To-do</h1>
        <p className="mt-1 text-sm opacity-70">Check things off as you finish them. They move to History, where whoever assigned it sees when it was done.</p>
      </div>

      <div className="flex gap-2" role="tablist">
        {([['open', 'To do'], ['history', 'History']] as const).map(([key, label]) => (
          <button key={key} type="button" role="tab" aria-selected={tab === key} className={tab === key ? 'btn' : 'btn-ghost'}
            onClick={() => openTab(key)}>{label}</button>
        ))}
      </div>

      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}
      {justDone && (
        <p className="text-sm font-semibold text-[var(--success)]">
          Done: {justDone.text}{' '}
          <button type="button" className="ml-2 text-[var(--accent-strong)] hover:underline" onClick={() => void putBack(justDone)}>Undo</button>
        </p>
      )}

      {tab === 'history' && (
        <TodoHistory history={history} transfers={transfers} onPutBack={(t) => void putBack(t)} onDelete={(t, part) => void deleteDone(part, t)}
          onDeleteAll={(part) => void deleteDone(part)} canDeleteCelebrations={owner}
          transfersNote={owner ? 'Every to-do that was moved to someone else.' : 'To-dos you moved, gave up, or were given.'} />
      )}

      {tab === 'open' && <>
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">My list</h2>
          {mine === null ? (
            <p className="mt-2 text-sm opacity-60">Loading…</p>
          ) : mine.length === 0 && meetings.length === 0 && reviews.length === 0 ? (
            <p className="mt-2 text-sm opacity-80">Nothing on your list right now.</p>
          ) : (
            <div className="mt-1">
              <ScheduleTodos weeks={reviews} />
              <MeetingTodos meetings={meetings} />
              {mine.length > 0 && (
                <TodoChecklist todos={mine}
                  onChange={finished}
                  actions={manages ? (t) => <TransferTodo todo={t} people={everyone} onDone={transferred} /> : undefined} />
              )}
            </div>
          )}
        </section>

      {canAssign && (
        <form onSubmit={assign} className="card space-y-4 p-5">
          <h2 className="text-lg font-extrabold">Assign a to-do</h2>
          {options === null ? (
            <p className="text-sm opacity-60">Loading…</p>
          ) : (
            <>
              {!onlyGroup && (
                <label className="block text-sm">
                  <span className="mb-1 block font-semibold opacity-80">Assign to</span>
                  <select className="input cursor-pointer" value={groupRole} onChange={(e) => chooseGroup(e.target.value)}>
                    <option value="">Choose a group</option>
                    {options.groups.map((g) => <option key={g.role} value={g.role}>{groupLabel(g.role)}</option>)}
                  </select>
                </label>
              )}

              {group && (
                <>
                  <div className="space-y-2">
                    {group.items.length > 0 && (
                      <label className="block text-sm">
                        <span className="mb-1 block font-semibold opacity-80">To-do</span>
                        <select className="input cursor-pointer" value={choice} onChange={(e) => setChoice(e.target.value)}>
                          <option value="">Choose a saved to-do</option>
                          {group.items.map((i) => <option key={i.id} value={i.id}>{i.text}</option>)}
                          <option value={NEW_ITEM}>Type a new one</option>
                        </select>
                      </label>
                    )}
                    {typing && (
                      <label className="block text-sm">
                        <span className="mb-1 block font-semibold opacity-80">New to-do</span>
                        <input className="input" value={newText} onChange={(e) => setNewText(e.target.value)} maxLength={200}
                          placeholder="Restock the retail shelves" />
                        {(owner || group.role !== 'OWNER') && (
                          <span className="mt-1 block text-xs opacity-60">It&apos;s saved so you can pick it from this group&apos;s list next time.</span>
                        )}
                      </label>
                    )}
                    {savedItem && (
                      <button type="button" className="text-sm font-bold text-[var(--danger)] hover:underline" onClick={() => void removeSaved()}>
                        Remove from saved to-dos
                      </button>
                    )}
                  </div>

                  <div className="sm:max-w-xs">
                    <DateField label="Due date (optional)" value={dueDate} onChange={setDueDate}
                      hint="If it isn't done by then, you both get a notification the next morning." />
                  </div>

                  <fieldset className="text-sm">
                    <legend className="mb-1 font-semibold opacity-80">{groupLabel(group.role)}</legend>
                    {group.people.length === 0 ? (
                      <p className="opacity-60">There&apos;s no one in this group yet.</p>
                    ) : (
                      <div className="grid gap-x-4 sm:grid-cols-2">
                        {group.people.map((p) => (
                          <label key={p.userId} className="flex cursor-pointer items-center gap-2 py-1.5">
                            <input type="checkbox" className="h-5 w-5 shrink-0 accent-[var(--accent)]"
                              checked={people.includes(p.userId)} onChange={() => togglePerson(p.userId)} />
                            <span className="min-w-0 break-words font-semibold">{p.name}</span>
                          </label>
                        ))}
                      </div>
                    )}
                  </fieldset>

                  <button type="submit" className="btn" disabled={saving}>{saving ? 'Assigning…' : 'Assign'}</button>
                </>
              )}
            </>
          )}
        </form>
      )}

      {manages && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Birthday and anniversary to-dos</h2>
          <p className="mt-1 text-sm opacity-70">
            Each birthday and anniversary gets three as it shows up on the Home page list: gift ordered (due a week before),
            Band post, and social media post (due that day).
          </p>
          {owner && options ? (
            <label className="mt-3 block text-sm sm:max-w-xs">
              <span className="mb-1 block font-semibold opacity-80">New ones go to</span>
              <select className="input cursor-pointer" value={person?.userId ?? ''} onChange={(e) => void choosePerson(e.target.value)}>
                <option value="">Nobody (off)</option>
                {everyone.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
              </select>
              <span className="mt-1 block text-xs opacity-60">Changing this doesn&apos;t move ones already assigned. Use Transfer for those.</span>
            </label>
          ) : (
            <p className="mt-3 text-sm">{person ? <>New ones go to <b>{person.name}</b>.</> : 'An owner hasn\'t picked who gets them yet.'}</p>
          )}
          <ul className="mt-2 divide-y divide-[var(--border)] text-sm">
            {celebrations.map((t) => (
              <AssignedRow key={t.id} todo={t} people={everyone} onTransfer={transferred} onRemove={owner ? () => void takeBack(t) : undefined} />
            ))}
          </ul>
        </section>
      )}

      {canAssign && (
        <section className="card p-5">
          <h2 className="text-lg font-extrabold">Assigned by me</h2>
          {assigned === null ? (
            <p className="mt-2 text-sm opacity-60">Loading…</p>
          ) : assigned.length === 0 ? (
            <p className="mt-2 text-sm opacity-80">Nothing waiting on anyone else.</p>
          ) : (
            <div className="mt-3 space-y-5">
              {assignedSections.map((section) => (
                <div key={section.label}>
                  <h3 className="text-sm font-extrabold opacity-80">{section.label}</h3>
                  <ul className="divide-y divide-[var(--border)] text-sm">
                    {section.todos.map((t) => (
                      <AssignedRow key={t.id} todo={t} people={everyone} onTransfer={manages ? transferred : undefined} onRemove={() => void takeBack(t)} />
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          )}
        </section>
      )}

      </>}
    </div>
  );
}

const isOpen = (t: Todo) => !t.completedAt;

/** An unfinished to-do on someone's list, as whoever oversees it sees it. */
function AssignedRow({ todo: t, people, onTransfer, onRemove }: {
  todo: Todo; people: TodoPerson[]; onTransfer?: (t: Todo) => void; onRemove?: () => void;
}) {
  return (
    <li className="py-3">
      <p className="break-words font-semibold">{t.text}</p>
      <TodoDue todo={t} />
      <p className="text-xs opacity-60">For {t.assigneeName}, assigned {formatDateTime(t.assignedAt)}</p>
      <TransferHistory todo={t} />
      <div className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-1">
        {onTransfer && <TransferTodo todo={t} people={people} onDone={onTransfer} />}
        {onRemove && <button type="button" className="text-sm font-bold text-[var(--danger)] hover:underline" onClick={onRemove}>Remove</button>}
      </div>
    </li>
  );
}
