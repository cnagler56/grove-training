'use client';

import { useEffect, useState } from 'react';
import { api, type Celebration, type ClosedDayMark, type MarketingItem, type TimeOffCalendar, type TimeOffRequest } from '@/src/lib/api';
import { addDays, longDayLabel, timeOffRange, todayIso, weekday } from '@/src/lib/schedule';
import { marketingLanes, marketingRange, stripClass } from '@/src/lib/marketing';
import { canManageSite } from '@/src/lib/roles';
import { useUser } from '@/src/lib/UserContext';
import TimeOffApprovals from '@/src/components/TimeOffApprovals';
import MarketingPanel from '@/src/components/MarketingPanel';

const MONTH_NAMES = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October',
  'November', 'December'];
const DAY_HEADS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

/** What the calendar can show on its own. */
type View = 'ALL' | 'TIME_OFF' | 'MARKETING' | 'CELEBRATIONS';

const celebrationLabel = (c: Celebration) => (c.kind === 'BIRTHDAY' ? 'Birthday' : `${c.years}-year anniversary`);

/** Names shown in a day before "+2 more"; the day's panel lists everyone. */
const MAX_NAMES = 3;

/** Blacked-out days are dark so they stand out from the rest of the month. */
const DARK = 'bg-slate-800 text-white hover:bg-slate-700';
/** Days the salon is closed: a solid warm shade, plainly different from blacked-out days. */
const CLOSED = 'bg-rose-100 text-rose-950 hover:bg-rose-200';

/** Time off left out: this person can't see it, or picked something else to look at. */
const NO_TIME_OFF: TimeOffCalendar = { from: '', to: '', blackouts: [], timeOff: [], notes: [] };

/** "2026-11" → the first day "2026-11-01". */
const firstOf = (month: string) => `${month}-01`;
const shiftMonth = (month: string, n: number) => {
  const [y, m] = month.split('-').map(Number);
  const total = y * 12 + (m - 1) + n;
  return `${Math.floor(total / 12)}-${String((total % 12) + 1).padStart(2, '0')}`;
};

/** The Sunday the month's six-week grid starts on. */
function gridStart(month: string) {
  const first = firstOf(month);
  return addDays(first, -weekday(first));
}

/**
 * A month at a time: everyone's time off, for managers and up (people the owner's Settings
 * allow click a day to write a note, or to black it out so no one can ask for it off); ads as colored
 * strips from the day they go out until their offers expire, for whoever the owner's
 * Settings let see marketing; and birthdays and work anniversaries, for managers and up.
 * The filter shows one of those at a time. Days the salon is closed always show.
 */
export default function CalendarPage() {
  const { user, perms } = useUser();
  const managesDays = perms.approveTimeOff;
  const canTimeOff = managesDays || canManageSite(user?.roles);
  const canCelebrations = canManageSite(user?.roles);
  const [view, setView] = useState<View>('ALL');
  const views: { key: View; label: string }[] = [
    ...(canTimeOff ? [{ key: 'TIME_OFF' as const, label: 'Time off' }] : []),
    ...(perms.viewMarketing ? [{ key: 'MARKETING' as const, label: 'Marketing' }] : []),
    ...(canCelebrations ? [{ key: 'CELEBRATIONS' as const, label: 'Birthdays & anniversaries' }] : []),
  ];
  const shows = (v: View) => view === 'ALL' || view === v;
  const seesTimeOff = canTimeOff && shows('TIME_OFF');
  const seesMarketing = perms.viewMarketing && shows('MARKETING');
  const seesCelebrations = canCelebrations && shows('CELEBRATIONS');
  const today = todayIso();
  const [month, setMonth] = useState(today.slice(0, 7));
  const [timeOffCal, setCal] = useState<TimeOffCalendar | null>(null);
  const cal = seesTimeOff ? timeOffCal : NO_TIME_OFF;
  const [allMarketing, setMarketing] = useState<MarketingItem[]>([]);
  const marketing = seesMarketing ? allMarketing : [];
  const [celebrations, setCelebrations] = useState<Celebration[]>([]);
  // The ad under the pointer, and where, for its offers box.
  const [hover, setHover] = useState<{ m: MarketingItem; x: number; y: number } | null>(null);
  const [selected, setSelected] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const from = gridStart(month);
  const to = addDays(from, 41);
  const days = Array.from({ length: 42 }, (_, i) => addDays(from, i));

  // Reloads when the month changes, and after each change (version goes up).
  const [version, setVersion] = useState(0);
  const load = () => setVersion((v) => v + 1);
  const [closedMarks, setClosedMarks] = useState<ClosedDayMark[]>([]);
  useEffect(() => {
    if (canTimeOff) api.timeOffCalendar(from, to).then(setCal).catch((e) => setError(e.message));
    if (perms.viewMarketing) api.marketing(from, to).then(setMarketing).catch((e) => setError(e.message));
    if (canCelebrations) api.calendarCelebrations(from, to).then(setCelebrations).catch((e) => setError(e.message));
    api.closedDays(from, to).then(setClosedMarks).catch((e) => setError(e.message));
  }, [from, to, version, canTimeOff, canCelebrations, perms.viewMarketing]);

  const marketingOn = (d: string) => marketing.filter((m) => m.startDate <= d && m.endDate >= d);
  const celebrationsOn = (d: string) => (seesCelebrations ? celebrations.filter((c) => c.date === d) : []);
  const lanes = marketingLanes(marketing);

  const closedMark = (d: string) => closedMarks.find((c) => c.date === d) ?? null;
  const blackout = (d: string) => cal?.blackouts.find((b) => b.date === d) ?? null;
  const noteOn = (d: string) => cal?.notes.find((n) => n.date === d)?.text ?? null;
  const offOn = (d: string) => (cal?.timeOff ?? []).filter((r) => r.startDate <= d && r.endDate >= d);

  const [y, m] = month.split('-').map(Number);

  return (
    // Wide screens: controls in a column on the left, the month filling the rest of the
    // screen below the menu bar. Phones: stacked, and the month scrolls.
    <div className="space-y-4 lg:flex lg:h-[calc(100dvh-8.5rem)] lg:gap-5 lg:space-y-0">
      <aside className="space-y-4 lg:w-56 lg:shrink-0 lg:overflow-y-auto">
        <div>
          <h1 className="text-2xl font-extrabold tracking-tight">Calendar</h1>
          <p className="mt-1 text-sm opacity-70">
            {seesTimeOff
              ? managesDays
                ? 'Click a day to add a note, mark the salon closed, or black it out so no one can ask for it off.'
                : 'Click a day to see who is off and who approved it.'
              : seesMarketing
                ? 'Each ad runs from the day it goes out until its offers expire. Point at one to see its offers, or click a day.'
                : 'From birthdays and hire dates on the Employee info page.'}
          </p>
        </div>

        {views.length > 1 && (
          <label className="block text-sm">
            <span className="mb-1 block font-semibold opacity-80">Show</span>
            <select className="input" value={view} onChange={(e) => { setHover(null); setView(e.target.value as View); }}>
              <option value="ALL">Everything</option>
              {views.map((v) => <option key={v.key} value={v.key}>{v.label}</option>)}
            </select>
          </label>
        )}

        <div className="space-y-2">
          <h2 className="text-xl font-extrabold">{MONTH_NAMES[m - 1]} {y}</h2>
          <div className="flex flex-wrap gap-2">
            <button className="btn-ghost px-3 py-1.5" onClick={() => setMonth(shiftMonth(month, -1))}>Previous</button>
            <button className="btn-ghost px-3 py-1.5" onClick={() => setMonth(shiftMonth(month, 1))}>Next</button>
            {month !== today.slice(0, 7) && (
              <button className="btn-ghost px-3 py-1.5" onClick={() => setMonth(today.slice(0, 7))}>This month</button>
            )}
          </div>
        </div>

        <div className="flex flex-wrap gap-x-4 gap-y-1.5 text-xs lg:flex-col">
          {seesTimeOff && (
            <>
              <span className="flex items-center gap-1.5"><span className="h-3 w-3 rounded bg-[var(--accent)]" />Approved</span>
              <span className="flex items-center gap-1.5"><span className="h-3 w-3 rounded border-2 border-dashed border-[var(--warn)]" />Waiting for an answer</span>
              <span className="flex items-center gap-1.5"><span className="h-3 w-3 rounded bg-slate-800" />Blacked out</span>
            </>
          )}
          <span className="flex items-center gap-1.5"><span className="h-3 w-3 rounded border border-rose-300 bg-rose-100" />Salon closed</span>
          {seesMarketing && (
            <span className="flex items-center gap-1.5"><span className="h-3 w-5 rounded bg-amber-400" />Marketing: point at it for the offers</span>
          )}
          {seesCelebrations && (
            <span className="flex items-center gap-1.5"><span className="h-3 w-3 rounded border border-violet-300 bg-violet-100" />Birthday or anniversary</span>
          )}
        </div>

        {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
        {notice && <p className="text-sm font-semibold text-[var(--success)]">{notice}</p>}
        {seesTimeOff && !cal && !error && <p className="text-sm opacity-60">Loading…</p>}
      </aside>

      <div className="card flex flex-col overflow-hidden p-0 lg:min-w-0 lg:flex-1">
        <div className="grid grid-cols-7 border-b border-[var(--border)] text-center text-xs font-bold uppercase tracking-wide opacity-60">
          {DAY_HEADS.map((d) => <div key={d} className="py-1.5">{d}</div>)}
        </div>
        <div className="grid grid-cols-7 lg:min-h-0 lg:flex-1 lg:grid-rows-6">
          {days.map((d) => {
            const inMonth = d.slice(0, 7) === month;
            const b = blackout(d);
            const c = closedMark(d);
            const note = noteOn(d);
            const off = offOn(d);
            const parties = celebrationsOn(d);
            const namesLeft = Math.max(0, MAX_NAMES - parties.length);
            const isToday = d === today;
            return (
              <button key={d} type="button" onClick={() => { setNotice(null); setError(null); setSelected(d); }}
                className={`flex min-h-24 min-w-0 flex-col justify-start overflow-hidden border-b border-r border-[var(--border)] p-1.5 text-left transition-colors sm:min-h-28 lg:min-h-0 ${
                  c?.closed ? CLOSED : b ? DARK : 'hover:bg-[var(--surface-2)]'} ${inMonth ? '' : 'opacity-40'}`}>
                <div className="flex items-center justify-between gap-1">
                  <span className={`text-sm font-bold ${isToday ? 'rounded-full bg-[var(--accent)] px-1.5 text-white' : ''}`}>
                    {Number(d.slice(8, 10))}
                  </span>
                  {c?.closed
                    ? <span className="truncate text-[10px] font-bold uppercase tracking-wide">Closed</span>
                    : b && <span className="truncate text-[10px] font-bold uppercase tracking-wide">Blacked out</span>}
                </div>
                {lanes.count > 0 && (
                  <div className="mt-0.5 space-y-px">
                    {Array.from({ length: lanes.count }, (_, lane) => {
                      const ad = marketingOn(d).find((x) => lanes.lane.get(x.id) === lane);
                      if (!ad) return <div key={lane} className="h-4" />;
                      const starts = ad.startDate === d;
                      const ends = ad.endDate === d;
                      const show = (e: React.MouseEvent) => setHover({ m: ad, x: e.clientX, y: e.clientY });
                      // One strip across every day the ad runs: square ends where it carries on to the next day.
                      return (
                        <div key={lane} onMouseEnter={show} onMouseMove={show} onMouseLeave={() => setHover(null)}
                          className={`h-4 truncate text-[11px] font-bold leading-4 ${stripClass(ad.color)} ${
                            starts ? 'rounded-l pl-1' : '-ml-1.5 pl-1.5'} ${ends ? 'rounded-r' : '-mr-1.5'}`}>
                          {starts || d === from ? ad.medium : ''}
                        </div>
                      );
                    })}
                  </div>
                )}
                {c?.closed && c.reason && <div className="mt-0.5 truncate text-[11px] font-semibold">{c.reason}</div>}
                {c && !c.closed && <div className="mt-0.5 truncate text-[11px] font-semibold opacity-70">{c.holiday}: open</div>}
                {b?.note && <div className="mt-0.5 truncate text-[11px] font-semibold opacity-80">{b.note}</div>}
                {note && (
                  <div className={`mt-0.5 truncate rounded px-1 text-[11px] font-semibold ${b ? 'bg-white/15' : 'bg-[var(--surface-2)]'}`}
                    title={note}>
                    {note}
                  </div>
                )}
                <ul className="mt-0.5 space-y-px">
                  {parties.map((p) => (
                    <li key={`${p.kind}-${p.userId}`} title={`${p.name}: ${celebrationLabel(p)}`}
                      className="truncate rounded bg-violet-100 px-1 text-[11px] font-semibold leading-4 text-violet-950">
                      {p.name}: {p.kind === 'BIRTHDAY' ? 'Birthday' : p.years === 1 ? '1 year' : `${p.years} years`}
                    </li>
                  ))}
                  {off.slice(0, namesLeft).map((r) => <Person key={r.id} r={r} />)}
                  {off.length > namesLeft && (
                    <li className="text-[11px] font-semibold leading-4 opacity-70">+{off.length - namesLeft} {namesLeft ? 'more' : 'off'}</li>
                  )}
                </ul>
              </button>
            );
          })}
        </div>
      </div>

      {hover && (
        <div className="pointer-events-none fixed z-50 w-72 space-y-1 rounded-xl border border-[var(--border)] bg-[var(--surface)] p-3 text-sm shadow-lg"
          style={{ left: Math.max(8, Math.min(hover.x + 14, window.innerWidth - 296)), top: hover.y + 16 }}>
          <div className={`inline-block rounded px-2 py-0.5 text-xs font-bold ${stripClass(hover.m.color)}`}>{hover.m.medium}</div>
          <div className="text-xs opacity-70">{marketingRange(hover.m)}</div>
          <div className="whitespace-pre-line">{hover.m.offers || 'No offers written down.'}</div>
        </div>
      )}

      {selected && (
        <DayPanel
          key={selected}
          date={selected}
          seesTimeOff={seesTimeOff}
          managesDays={managesDays}
          marketing={seesMarketing ? marketingOn(selected) : null}
          celebrations={seesCelebrations ? celebrationsOn(selected) : null}
          canManageMarketing={perms.manageMarketing}
          closedMark={closedMark(selected)}
          blackoutNote={blackout(selected)?.note ?? null}
          blackedOut={!!blackout(selected)}
          note={noteOn(selected)}
          off={offOn(selected)}
          onClose={() => setSelected(null)}
          onSaved={(message) => { setNotice(message); setSelected(null); load(); }}
        />
      )}
    </div>
  );
}

/** The panel for one day: its birthdays and ads, who's off, its note, and its blackout. */
function DayPanel({ date, seesTimeOff, managesDays, marketing, celebrations, canManageMarketing, closedMark, blackedOut, blackoutNote, note, off, onClose, onSaved }: {
  date: string;
  /** The time off section. */
  seesTimeOff: boolean;
  /** With time off showing: the note, closed and blackout sections. */
  managesDays: boolean;
  /** Ads running this day; null = this person doesn't see marketing. */
  marketing: MarketingItem[] | null;
  /** Birthdays and anniversaries this day; null = not shown. */
  celebrations: Celebration[] | null;
  canManageMarketing: boolean;
  closedMark: ClosedDayMark | null;
  blackedOut: boolean;
  blackoutNote: string | null;
  note: string | null;
  off: TimeOffRequest[];
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [noteText, setNoteText] = useState(note ?? '');
  const [reason, setReason] = useState('');
  const [closedReason, setClosedReason] = useState('');
  // The request being sent back, and the message for it.
  const [sendingBack, setSendingBack] = useState<number | null>(null);
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const label = longDayLabel(date);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  async function act<T>(action: () => Promise<T>, message: string | ((result: T) => string)) {
    setBusy(true);
    setError(null);
    try {
      const result = await action();
      onSaved(typeof message === 'string' ? message : message(result));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
      setBusy(false);
    }
  }

  const noteChanged = noteText.trim() !== (note ?? '');

  return (
    <div className="fixed inset-0 z-40 flex items-center justify-center bg-black/40 p-4" onMouseDown={onClose}>
      <div role="dialog" aria-label={label} className="card max-h-[calc(100dvh-2rem)] w-full max-w-md space-y-4 overflow-y-auto p-5" onMouseDown={(e) => e.stopPropagation()}>
        <div className="flex items-start justify-between gap-3">
          <h2 className="text-xl font-extrabold">{label}</h2>
          <button className="text-sm font-semibold hover:underline" onClick={onClose}>Close</button>
        </div>

        {celebrations && (celebrations.length > 0 || (!marketing && !seesTimeOff)) && (
          <section className={marketing || seesTimeOff ? 'border-b border-[var(--border)] pb-4' : ''}>
            <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">Birthdays &amp; anniversaries</h3>
            {celebrations.length === 0 ? <p className="mt-1 text-sm opacity-70">None this day.</p> : (
              <ul className="mt-1 space-y-1 text-sm">
                {celebrations.map((c) => <li key={`${c.kind}-${c.userId}`}><b>{c.name}</b> · {celebrationLabel(c)}</li>)}
              </ul>
            )}
          </section>
        )}

        {marketing && (
          <div className={seesTimeOff ? 'border-b border-[var(--border)] pb-4' : ''}>
            <MarketingPanel date={date} items={marketing} canManage={canManageMarketing} onSaved={onSaved} />
          </div>
        )}

        {seesTimeOff && (<>
        <section>
          <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">Time off</h3>
          {off.length === 0 ? (
            <p className="mt-1 text-sm opacity-70">No one is off this day.</p>
          ) : (
            <ul className="mt-1 space-y-2 text-sm">
              {off.map((r) => (
                <li key={r.id}>
                  <b>{r.name}</b> · {timeOffRange(r.startDate, r.endDate)}
                  {r.status === 'PENDING' && <span className="font-semibold text-[var(--warn)]"> (waiting for an answer)</span>}
                  {r.note && <div className="text-xs opacity-70">{r.note}</div>}
                  <TimeOffApprovals r={r} />
                  {r.status === 'PENDING' && (r.canApprove || r.canSendBack) && (
                    sendingBack === r.id ? (
                      <div className="mt-1.5 space-y-1.5">
                        <textarea className="input min-h-16" maxLength={500} autoFocus value={message}
                          placeholder="Your message to them (they'll see it)" onChange={(e) => setMessage(e.target.value)} />
                        <div className="flex gap-2">
                          <button className="btn px-3 py-1 text-xs" disabled={busy || !message.trim()}
                            onClick={() => void act(() => api.sendBackTimeOff(r.id, message.trim()), `Sent back ${r.name}'s request.`)}>
                            Send back
                          </button>
                          <button className="btn-ghost px-3 py-1 text-xs" disabled={busy}
                            onClick={() => { setSendingBack(null); setMessage(''); }}>Cancel</button>
                        </div>
                      </div>
                    ) : (
                      <div className="mt-1.5 flex gap-2">
                        {r.canApprove && (
                          <button className="btn px-3 py-1 text-xs" disabled={busy}
                            onClick={() => void act(() => api.approveTimeOff(r.id), (saved) => (saved.status === 'APPROVED'
                              ? `${r.name}'s time off is approved. Those days are now RO on the schedule.`
                              : `Your approval is saved. ${r.name}'s time off needs one more.`))}>
                            Approve
                          </button>
                        )}
                        <button className="btn-ghost px-3 py-1 text-xs" disabled={busy}
                          onClick={() => { setSendingBack(r.id); setMessage(''); }}>Send back</button>
                      </div>
                    )
                  )}
                </li>
              ))}
            </ul>
          )}
        </section>

        {managesDays && (<>
        <section className="space-y-2">
          <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">Note</h3>
          <textarea className="input min-h-20" maxLength={500} value={noteText} placeholder="Staff meeting 9am, inventory, etc."
            onChange={(e) => setNoteText(e.target.value)} />
          <div className="flex gap-2">
            <button className="btn" disabled={busy || !noteChanged}
              onClick={() => void act(() => api.setDayNote(date, noteText.trim() || null),
                noteText.trim() ? `Saved the note on ${label}.` : `Removed the note on ${label}.`)}>
              Save note
            </button>
            {note && (
              <button className="btn-ghost" disabled={busy}
                onClick={() => void act(() => api.setDayNote(date, null), `Removed the note on ${label}.`)}>
                Remove note
              </button>
            )}
          </div>
        </section>

        <section className="space-y-2 border-t border-[var(--border)] pt-4">
          <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">Salon closed</h3>
          {closedMark?.closed ? (
            <>
              <p className="text-sm">
                The salon is closed{closedMark.reason ? `: ${closedMark.reason}` : ''}. It&apos;s left out of the
                month&apos;s projected sales and gets a daily goal of zero.
                {closedMark.holiday && ` ${closedMark.holiday} is closed every year (Settings); opening it here changes this year only.`}
              </p>
              <button className="btn-ghost" disabled={busy}
                onClick={() => void act(() => api.setClosedDay(date, false, null), `The salon is open on ${label}.`)}>
                Mark open
              </button>
            </>
          ) : (
            <>
              <p className="text-sm opacity-70">
                {closedMark?.holiday
                  ? `Usually closed for ${closedMark.holiday}, but open this year.`
                  : 'Mark the salon closed this day. It will be left out of the month\'s projected sales and get a daily goal of zero.'}
              </p>
              {!closedMark?.holiday && (
                <input className="input" maxLength={200} value={closedReason} placeholder='Reason (optional), like "Snow day"'
                  onChange={(e) => setClosedReason(e.target.value)} />
              )}
              <button className="btn" disabled={busy}
                onClick={() => void act(() => api.setClosedDay(date, true, closedReason.trim() || null), `The salon is closed on ${label}.`)}>
                Mark the salon closed
              </button>
            </>
          )}
        </section>

        <section className="space-y-2 border-t border-[var(--border)] pt-4">
          <h3 className="text-xs font-bold uppercase tracking-wide opacity-60">Blackout</h3>
          {blackedOut ? (
            <>
              <p className="text-sm">
                Blacked out{blackoutNote ? `: ${blackoutNote}` : ''}. No one can ask for this day off.
              </p>
              <button className="btn-ghost" disabled={busy}
                onClick={() => void act(() => api.clearBlackout(date), `${label} is open for time off requests again.`)}>
                Clear blackout
              </button>
            </>
          ) : (
            <>
              <p className="text-sm opacity-70">
                Black out this day so no one can ask for it off.
                {off.length > 0 && ' Time off already requested for it stays as it is.'}
              </p>
              <input className="input" maxLength={200} value={reason} placeholder='Reason staff will see (optional), like "Holiday rush"'
                onChange={(e) => setReason(e.target.value)} />
              <button className="btn bg-slate-800 hover:bg-slate-700" disabled={busy}
                onClick={() => void act(() => api.blackOutDay(date, reason.trim() || null), `${label} is blacked out.`)}>
                Black out this day
              </button>
            </>
          )}
        </section>
        </>)}
        </>)}

        {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      </div>
    </div>
  );
}

function Person({ r }: { r: TimeOffRequest }) {
  const waiting = r.status === 'PENDING';
  return (
    <li title={`${r.name}: ${timeOffRange(r.startDate, r.endDate)}${waiting ? ' (waiting for an answer)' : ''}${r.note ? ` - ${r.note}` : ''}`}
      className={`truncate rounded px-1 text-[11px] font-semibold leading-4 ${
        waiting
          ? 'border border-dashed border-[var(--warn)] text-[var(--warn)]'
          : 'bg-[var(--accent)] text-white'
      }`}>
      {r.name}
    </li>
  );
}
