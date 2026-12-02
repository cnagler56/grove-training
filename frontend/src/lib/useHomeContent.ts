'use client';

import { useSyncExternalStore } from 'react';
import { api } from './api';
import { FALLBACK_HOME, type HomeContent } from './homeContent';

// Loaded once per tab and shared by every page that needs it.
let current: HomeContent | null = null;
let loading = false;
const listeners = new Set<() => void>();

function load() {
  if (current || loading) return;
  loading = true;
  // If the backend can't be reached, pages keep the built-in details from salon.ts.
  api.homeContent().then(setHomeContent).catch(() => {});
}

/** After the owner saves, every page open in this tab uses the new content. */
export function setHomeContent(c: HomeContent) {
  current = c;
  listeners.forEach((l) => l());
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  load();
  return () => { listeners.delete(listener); };
}

function subscribeNever() {
  return () => {};
}

const latest = () => current ?? FALLBACK_HOME;
const builtIn = () => FALLBACK_HOME;

/**
 * The home page's hours, contact details and prices as the owner last saved
 * them (salon.ts until they load, or if they can't). `load` false skips the
 * request, for a page that was handed the content already.
 */
export function useHomeContent(load = true): HomeContent {
  return useSyncExternalStore(load ? subscribe : subscribeNever, latest, builtIn);
}
