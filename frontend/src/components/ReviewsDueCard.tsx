'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { api, type MeetingAssignment } from '@/src/lib/api';
import MeetingTodos from './MeetingTodos';

/** Home page: the employee reviews assigned to you that are overdue or due within a week. Hidden when there are none. */
export default function ReviewsDueCard() {
  const [reviews, setReviews] = useState<MeetingAssignment[]>([]);
  useEffect(() => {
    api.meetingTodos().then(setReviews).catch(() => {});
  }, []);

  if (reviews.length === 0) return null;
  return (
    <section className="card border-2 border-[var(--accent)] p-5">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-lg font-extrabold">Employee reviews due</h2>
        <Link href="/meetings" className="text-sm font-semibold text-[var(--accent-strong)] hover:underline">See all</Link>
      </div>
      <div className="mt-1"><MeetingTodos meetings={reviews} /></div>
    </section>
  );
}
