'use client';

import { useEffect, useState } from 'react';
import { api, TODOS_CHANGED, type Todo } from './api';

/**
 * The signed-in person's unfinished to-dos, soonest due first. Kept current when one is assigned,
 * checked off, transferred, or removed here, when the app comes back into view, and when `on` changes.
 */
export function useOpenTodos(enabled: boolean, on?: string): Todo[] {
  const [todos, setTodos] = useState<Todo[]>([]);
  useEffect(() => {
    if (!enabled) return;
    const refresh = () => { api.myTodos().then((all) => setTodos(all.filter((t) => !t.completedAt))).catch(() => {}); };
    const onVisible = () => { if (document.visibilityState === 'visible') refresh(); };
    refresh();
    window.addEventListener(TODOS_CHANGED, refresh);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.removeEventListener(TODOS_CHANGED, refresh);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [enabled, on]);
  return enabled ? todos : [];
}
