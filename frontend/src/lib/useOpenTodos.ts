'use client';

import { useEffect, useState } from 'react';
import { api, TODOS_CHANGED, type PendingWeek, type Todo } from './api';

const openTodos = () => api.myTodos().then((all) => all.filter((t) => !t.completedAt));

/** Submitted schedules this person still has to review. Reviewing one, or sending it back, takes it off. */
export const schedulesToReview = () => api.waitingSchedules().then((all) => all.filter((w) => !w.ready));

/**
 * A list kept current when a to-do is assigned, checked off, transferred, or removed here, a schedule
 * is reviewed, the app comes back into view, or `on` changes.
 */
function useCurrent<T>(load: () => Promise<T[]>, enabled: boolean, on?: string): T[] {
  const [list, setList] = useState<T[]>([]);
  useEffect(() => {
    if (!enabled) return;
    const refresh = () => { load().then(setList).catch(() => {}); };
    const onVisible = () => { if (document.visibilityState === 'visible') refresh(); };
    refresh();
    window.addEventListener(TODOS_CHANGED, refresh);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.removeEventListener(TODOS_CHANGED, refresh);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [load, enabled, on]);
  return enabled ? list : [];
}

/** The signed-in person's unfinished to-dos, soonest due first. */
export const useOpenTodos = (enabled: boolean, on?: string): Todo[] => useCurrent(openTodos, enabled, on);

export const useSchedulesToReview = (enabled: boolean, on?: string): PendingWeek[] => useCurrent(schedulesToReview, enabled, on);
