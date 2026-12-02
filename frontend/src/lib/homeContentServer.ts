import { FALLBACK_HOME, withDefaults, type HomeContent } from './homeContent';

/** Same address next.config.ts forwards /api to. */
export const BACKEND = (process.env.BACKEND_URL ?? 'http://localhost:8084').replace(/\/+$/, '');

const building = () => process.env.NEXT_PHASE === 'phase-production-build';

/**
 * The home page content, read on the server when the page is built and when
 * it's refreshed. While building, or running locally without the backend, it
 * falls back to salon.ts. On the live site a failed read throws instead, so
 * the last good page stays up rather than going back to the old details.
 */
export async function loadHomeContent(): Promise<HomeContent> {
  try {
    const res = await fetch(`${BACKEND}/api/site-content/home`, {
      // A sleeping backend can take a while to wake up; there's more time while building.
      signal: AbortSignal.timeout(building() ? 30_000 : 8_000),
    });
    if (!res.ok) throw new Error(`Home page content: ${res.status} ${res.statusText}`);
    return withDefaults(await res.json());
  } catch (e) {
    if (building() || process.env.NODE_ENV !== 'production') {
      console.warn('Home page content unavailable; using salon.ts.', e);
      return FALLBACK_HOME;
    }
    throw e;
  }
}
