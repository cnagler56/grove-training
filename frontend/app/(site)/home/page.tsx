'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { api, formatDuration, type Celebrations, type PendingWeek, type ShiftView, type TimeOffRequest, type VacationPayRequest, type VideoSummary } from '@/src/lib/api';
import { TodayCelebrations, UpcomingCelebrations } from '@/src/components/Celebrations';
import { addDays, isRequestedOff, longDayLabel, shiftLabel, timeOffRange, todayIso, weekRangeLabel } from '@/src/lib/schedule';
import { answersTimeOff, canManageSite, onSchedule, roleLabel } from '@/src/lib/roles';
import { SALON } from '@/src/lib/salon';
import { dayHoursLabel } from '@/src/lib/homeContent';
import { useHomeContent } from '@/src/lib/useHomeContent';
import { useUser } from '@/src/lib/UserContext';
import VideoCard from '@/src/components/VideoCard';
import InstallAppCard from '@/src/components/InstallAppCard';
import TeamBoard from '@/src/components/TeamBoard';
import NotificationsCard from '@/src/components/NotificationsCard';
import ContestHomeCard from '@/src/components/ContestHomeCard';
import CelebrationMoment from '@/src/components/CelebrationMoment';
import OwnerBusinessCard from '@/src/components/OwnerBusinessCard';
import GoalsCard from '@/src/components/GoalsCard';
import GoalsHomeCard from '@/src/components/GoalsHomeCard';
import TodosHomeCard, { TodosHomeLine } from '@/src/components/TodosHomeCard';
import ReviewsDueCard from '@/src/components/ReviewsDueCard';
import OnboardingHomeCard from '@/src/components/OnboardingHomeCard';

const DAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

function greeting() {
  const h = new Date().getHours();
  return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
}

/** Where staff land after signing in. */
export default function StaffHomePage() {
  const { user, perms } = useUser();
  const isStaff = user?.roles !== 'CUSTOMER';
  const isManager = canManageSite(user?.roles);
  const isOwner = user?.roles === 'OWNER';
  const seesSchedule = perms.viewSchedule || perms.editSchedule || perms.approveSchedule;
  // Hours, phone and address as the owner set them on the public home page.
  const salon = useHomeContent();

  const [videos, setVideos] = useState<VideoSummary[] | null>(null);
  const [myShifts, setMyShifts] = useState<ShiftView[] | null>(null);
  const [toApprove, setToApprove] = useState<PendingWeek[]>([]);
  const [celebrations, setCelebrations] = useState<Celebrations | null>(null);
  const answers = answersTimeOff(user?.roles);
  const [timeOffToAnswer, setTimeOffToAnswer] = useState<TimeOffRequest[]>([]);
  const [myTimeOff, setMyTimeOff] = useState<TimeOffRequest[]>([]);
  const [vacationPayToAnswer, setVacationPayToAnswer] = useState<VacationPayRequest[]>([]);

  useEffect(() => {
    if (isStaff) api.listVideos().then(setVideos).catch(() => setVideos([]));
    if (isStaff && !isOwner) api.mySchedule().then(setMyShifts).catch(() => setMyShifts([]));
  }, [isStaff, isOwner]);

  useEffect(() => {
    if (perms.editSchedule || perms.approveSchedule) api.waitingSchedules().then(setToApprove).catch(() => {});
  }, [perms.editSchedule, perms.approveSchedule]);

  useEffect(() => {
    if (answers) api.timeOffQueue().then((q) => setTimeOffToAnswer(q.waiting.filter((r) => r.canApprove))).catch(() => {});
  }, [answers]);

  useEffect(() => {
    if (isOwner) api.vacationPayQueue().then((q) => setVacationPayToAnswer(q.waiting)).catch(() => {});
  }, [isOwner]);

  const asksForTimeOff = onSchedule(user?.roles);
  useEffect(() => {
    if (asksForTimeOff) api.myTimeOff().then(setMyTimeOff).catch(() => {});
  }, [asksForTimeOff]);

  useEffect(() => {
    if (isStaff) api.celebrations().then(setCelebrations).catch(() => {});
  }, [isStaff]);

  /** They've seen the answer: it leaves Home (it stays on the Time off page). */
  async function dismissTimeOff(id: number) {
    try {
      const updated = await api.dismissTimeOff(id);
      setMyTimeOff((all) => all.map((r) => (r.id === id ? updated : r)));
    } catch {
      // Left as it was; they can try again.
    }
  }

  if (!user) return null;
  // Answers to their requests stay on Home for two weeks, or until they dismiss them.
  const twoWeeksAgo = addDays(todayIso(), -14);
  const timeOffAnswers = myTimeOff.filter((r) => r.status !== 'PENDING' && !r.dismissed && r.decidedAt && r.decidedAt >= twoWeeksAgo);
  const ready = (videos ?? []).filter((v) => v.status === 'READY');
  const watched = ready.filter((v) => v.completed).length;
  const pct = ready.length ? Math.round((watched / ready.length) * 100) : 0;
  // Oldest unwatched first: work through the library in the order it was built.
  const upNext = [...ready].reverse().find((v) => !v.completed);
  const newest = ready.slice(0, 2);
  const today = new Date().getDay();
  const todayHours = dayHoursLabel(salon.hours[today]);

  // Staff get these right after Your training, so the two stay together on a phone.
  const newestVideos = isStaff && newest.length > 0 && (
    <section>
      <div className="mb-3 flex items-end justify-between">
        <h2 className="text-lg font-extrabold">Newest videos</h2>
        <Link href="/videos" className="text-sm font-semibold text-[var(--accent-strong)] hover:underline">See all videos</Link>
      </div>
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        {newest.map((v) => <VideoCard key={v.id} video={v} />)}
      </div>
    </section>
  );

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">
          {greeting()}{user.firstName ? `, ${user.firstName}` : ''}
        </h1>
        <p className="mt-1 text-sm opacity-70">
          {roleLabel(user.roles)} at {SALON.name} · {DAYS[today]}, {new Date().toLocaleDateString(undefined, { month: 'long', day: 'numeric' })}
        </p>
      </div>

      {isOwner && <TodosHomeLine />}

      {/* The owner's page always opens with the business and today's goal; everything else goes below them.
          Side by side, the two stretch to the taller one so they line up. */}
      {isOwner && (
        <div className="grid gap-4 md:grid-cols-2">
          <OwnerBusinessCard />
          <GoalsCard isOwner />
        </div>
      )}

      {isStaff && <TodosHomeCard />}

      <TodayCelebrations items={celebrations?.todays ?? []} viewerId={user?.userId} />
      {/* Their own birthday or anniversary: fireworks and a toast, once that day. */}
      {celebrations && (
        <CelebrationMoment items={celebrations.todays} userId={user.userId} firstName={user.firstName || 'friend'} today={celebrations.today} />
      )}

      {/* Everything below "Celebrating today" is half width, two to a row. */}
      <div className="grid items-start gap-4 md:grid-cols-2">
      {onSchedule(user.roles) && <GoalsHomeCard userId={user.userId} />}
      {isStaff && <OnboardingHomeCard />}
      {isManager && <ReviewsDueCard />}
      {!isOwner && perms.viewGoals && <GoalsCard isOwner={false} />}
      {toApprove.length > 0 && (
        <section className="card border-2 border-[var(--accent)] bg-[var(--accent-soft)] p-5">
          <h2 className="text-lg font-extrabold">Schedules waiting for you</h2>
          <ul className="mt-3 divide-y divide-[var(--border)] text-sm">
            {toApprove.map((w) => (
              <li key={w.weekStart} className="flex flex-wrap items-center justify-between gap-3 py-2">
                <span>
                  <b>Week of {weekRangeLabel(w.weekStart)}</b>
                  {w.ready ? <span className="opacity-70">: everyone says it looks good</span>
                    : w.submittedByName && <span className="opacity-70"> from {w.submittedByName}</span>}
                </span>
                <Link href={`/schedule/edit?week=${w.weekStart}`} className="btn">{w.ready ? 'Open to post' : 'Review'}</Link>
              </li>
            ))}
          </ul>
        </section>
      )}

        {timeOffToAnswer.length > 0 && (
        <section className="card border-2 border-[var(--accent)] bg-[var(--accent-soft)] p-5">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-lg font-extrabold">Time off waiting for your answer</h2>
            <Link href="/time-off" className="btn shrink-0">Review</Link>
          </div>
          <ul className="mt-2 space-y-1 text-sm">
            {timeOffToAnswer.map((r) => (
              <li key={r.id}><b>{r.name}</b> · {timeOffRange(r.startDate, r.endDate)}</li>
            ))}
          </ul>
        </section>
      )}

      {vacationPayToAnswer.length > 0 && (
        <section className="card border-2 border-[var(--accent)] bg-[var(--accent-soft)] p-5">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-lg font-extrabold">Paid time off waiting for your answer</h2>
            <Link href="/paid-time-off" className="btn shrink-0">Review</Link>
          </div>
          <ul className="mt-2 space-y-1 text-sm">
            {vacationPayToAnswer.map((r) => (
              <li key={r.id}><b>{r.name}</b> · {r.hours} {r.hours === 1 ? 'hour' : 'hours'} · check date {longDayLabel(r.checkDate)}</li>
            ))}
          </ul>
        </section>
      )}

      {timeOffAnswers.length > 0 && (
        <section className="card p-5">
          <div className="flex items-end justify-between gap-2">
            <h2 className="text-lg font-extrabold">Your time off</h2>
            <Link href="/time-off" className="text-sm font-semibold text-[var(--accent-strong)] hover:underline">See all</Link>
          </div>
          <ul className="mt-2 divide-y divide-[var(--border)] text-sm">
            {timeOffAnswers.map((r) => (
              <li key={r.id} className="flex items-start justify-between gap-3 py-2">
                <div className="min-w-0">
                  <b>{timeOffRange(r.startDate, r.endDate)}</b>:{' '}
                  <span className={`font-semibold ${r.status === 'APPROVED' ? 'text-[var(--success)]' : 'text-[var(--danger)]'}`}>
                    {r.status === 'APPROVED' ? 'Approved' : 'Sent back'}
                  </span>
                  {r.responseNote && <div className="mt-0.5 whitespace-pre-line opacity-80">{r.responseNote}</div>}
                  {r.status === 'SENT_BACK' && (
                    <Link href="/time-off" className="mt-1 inline-block font-semibold text-[var(--accent-strong)] hover:underline">Change the dates or reply</Link>
                  )}
                </div>
                <button className="shrink-0 text-xs font-semibold opacity-70 hover:underline" onClick={() => void dismissTimeOff(r.id)}
                  title="Clears it from Home. It stays on your Time off page.">
                  Dismiss
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}

      {isStaff && <ContestHomeCard userId={user.userId} />}
      {isStaff && <NotificationsCard />}
      {isStaff && <TeamBoard />}

      {/* Owners don't work shifts or take the training, so they skip both cards. */}
        {isStaff && !isOwner && (
          <section className="card p-5">
            <h2 className="text-lg font-extrabold">Your training</h2>
            {videos === null ? (
              <p className="mt-3 text-sm opacity-60">Loading…</p>
            ) : ready.length === 0 ? (
              <p className="mt-3 text-sm opacity-70">No training videos yet. Check back soon.</p>
            ) : (
              <>
                <div className="mt-3 flex items-baseline justify-between text-sm">
                  <span><b className="text-2xl">{watched}</b> of {ready.length} videos watched</span>
                  <span className="font-bold text-[var(--accent-strong)]">{pct}%</span>
                </div>
                <div className="mt-2 h-3 overflow-hidden rounded-full bg-[var(--accent-soft)]">
                  <div className="h-full rounded-full bg-[var(--accent)] transition-all" style={{ width: `${pct}%` }} />
                </div>
                {upNext ? (
                  <Link href={`/videos/${upNext.id}`}
                    className="mt-4 flex items-center justify-between gap-3 rounded-2xl bg-[var(--surface-2)] p-4 hover:bg-[var(--accent-soft)]">
                    <div className="min-w-0">
                      <div className="text-xs font-bold uppercase tracking-wide text-[var(--accent-strong)]">Up next</div>
                      <div className="truncate font-bold">{upNext.title}</div>
                      <div className="text-xs opacity-60">
                        {[upNext.category, formatDuration(upNext.durationSeconds)].filter(Boolean).join(' · ')}
                      </div>
                    </div>
                    <span className="shrink-0 rounded-full bg-[var(--accent)] px-4 py-1.5 text-sm font-bold text-white">Watch</span>
                  </Link>
                ) : (
                  <p className="mt-4 rounded-2xl bg-[var(--success-soft)] p-4 text-sm font-semibold text-[var(--success)]">
                    You&apos;re all caught up. Nice work!
                  </p>
                )}
              </>
            )}
          </section>
        )}

        {!isOwner && newestVideos}

        {isOwner ? null : isStaff ? (
          <section className="card p-5">
            <div className="flex items-end justify-between gap-2">
              <h2 className="text-lg font-extrabold">Your schedule</h2>
              {seesSchedule && <Link href="/schedule" className="text-sm font-semibold text-[var(--accent-strong)] hover:underline">
                Full schedule
              </Link>}
            </div>
            {myShifts === null ? (
              <p className="mt-3 text-sm opacity-60">Loading…</p>
            ) : myShifts.length === 0 ? (
              <p className="mt-3 text-sm opacity-70">No upcoming shifts posted yet.</p>
            ) : (
              <ul className="mt-3 divide-y divide-[var(--border)] text-sm">
                {myShifts.map((s) => {
                  const isToday = s.date === todayIso();
                  return (
                    <li key={s.id} className={`flex flex-wrap justify-between gap-x-2 py-2 ${isToday ? 'font-bold text-[var(--accent-strong)]' : ''}`}>
                      <span>{isToday ? 'Today' : longDayLabel(s.date)}</span>
                      <span className="whitespace-nowrap">{isRequestedOff(s) ? 'Requested off' : shiftLabel(s.start!, s.end!)}</span>
                      {s.note && <span className="w-full text-xs opacity-60">{s.note}</span>}
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        ) : (
          // Customers don't have a schedule; they get the salon's details instead.
          <section className="card p-5">
            <h2 className="text-lg font-extrabold">The salon</h2>
            <div className="mt-3 text-sm">
              <div className="text-xs font-bold uppercase tracking-wide opacity-60">Open today</div>
              <div className="font-semibold">{todayHours || 'Closed'}</div>
            </div>
            {salon.phone && (
              <div className="mt-3 text-sm">
                <div className="text-xs font-bold uppercase tracking-wide opacity-60">Phone</div>
                <a href={`tel:${salon.phone}`} className="font-semibold hover:underline">{salon.phone}</a>
              </div>
            )}
            {salon.address.length > 0 && (
              <div className="mt-3 text-sm">
                <div className="text-xs font-bold uppercase tracking-wide opacity-60">Address</div>
                {salon.address.map((l) => <div key={l}>{l}</div>)}
              </div>
            )}
            <Link href="/#visit" className="mt-3 inline-block text-sm font-semibold text-[var(--accent-strong)] underline underline-offset-4">
              All hours
            </Link>
          </section>
        )}

      {isManager && celebrations && <UpcomingCelebrations items={celebrations.upcoming} until={celebrations.upcomingUntil} />}

      {isOwner && newestVideos}

      {isStaff && <InstallAppCard />}

      {!isStaff && (
        <p className="card p-5 text-sm opacity-80">
          Thanks for being a {SALON.name} customer! Need an appointment? Give us a call.
        </p>
      )}
      </div>
    </div>
  );
}
