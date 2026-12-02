import { revalidatePath } from 'next/cache';
import { BACKEND } from '@/src/lib/homeContentServer';

/**
 * Rebuilds the public home page right after the owner saves it, so customers
 * see the change on their next visit. Owners only: checked with the backend
 * using the caller's own sign-in.
 */
export async function POST(request: Request) {
  const me = await fetch(`${BACKEND}/me`, {
    headers: { cookie: request.headers.get('cookie') ?? '' },
    cache: 'no-store',
  }).catch(() => null);
  if (!me?.ok) return new Response(null, { status: 401 });
  const user = (await me.json()) as { roles?: string };
  if (user.roles !== 'OWNER') return new Response(null, { status: 403 });
  revalidatePath('/');
  return new Response(null, { status: 204 });
}
