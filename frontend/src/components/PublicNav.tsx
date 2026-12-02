'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { api } from '@/src/lib/api';
import { SALON } from '@/src/lib/salon';
import { useHomeContent } from '@/src/lib/useHomeContent';

/**
 * Navigation bar for the public pages (home, apply). "Sign in" always reads
 * the same, but goes straight to the staff Home when someone is signed in.
 * The home page passes its booking link; other pages load it.
 */
export default function PublicNav({ bookingUrl: given }: { bookingUrl?: string }) {
  const live = useHomeContent(given === undefined);
  const bookingUrl = given ?? live.bookingUrl;
  const [signedIn, setSignedIn] = useState(false);
  useEffect(() => {
    api.getMe().then(() => setSignedIn(true)).catch(() => {});
  }, []);

  return (
    <nav className="sticky top-0 z-10 border-b border-[var(--border)] bg-[var(--surface)]/90 backdrop-blur">
      <div className="mx-auto flex max-w-5xl items-center justify-between gap-3 px-4 py-3">
        <Link href="/" className="text-lg font-extrabold tracking-tight">{SALON.name}</Link>
        <div className="flex items-center gap-1 text-sm sm:gap-2">
          <Link href="/#services" className="hidden rounded-full px-3 py-1.5 font-semibold opacity-75 hover:bg-[var(--surface-2)] hover:opacity-100 sm:inline">
            Services
          </Link>
          <Link href="/#visit" className="hidden rounded-full px-3 py-1.5 font-semibold opacity-75 hover:bg-[var(--surface-2)] hover:opacity-100 sm:inline">
            Visit
          </Link>
          <Link href="/apply" className="hidden rounded-full px-3 py-1.5 font-semibold opacity-75 hover:bg-[var(--surface-2)] hover:opacity-100 sm:inline">
            Join our team
          </Link>
          {bookingUrl && (
            <a href={bookingUrl} target="_blank" rel="noopener noreferrer" className="btn">Book now</a>
          )}
          <Link href={signedIn ? '/home' : '/signin'} className="btn-ghost">
            Sign in
          </Link>
        </div>
      </div>
    </nav>
  );
}
