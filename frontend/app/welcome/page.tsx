'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { api } from '@/src/lib/api';
import { SALON } from '@/src/lib/salon';

/** Where a new hire's private link goes: pick a password, then on to their information. No sign-in needed. */
export default function WelcomePage() {
  const [token, setToken] = useState('');
  const [who, setWho] = useState<{ firstName: string | null; email: string } | null>(null);
  const [password, setPassword] = useState('');
  const [shown, setShown] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // The code is after the # so it's never sent as part of a web address.
  useEffect(() => {
    const code = window.location.hash.slice(1);
    api.checkInvite(code).then((w) => { setToken(code); setWho(w); }).catch((e) => setError(e.message));
  }, []);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.acceptInvite(token, password);
      window.location.replace('/onboarding');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Something went wrong');
      setBusy(false);
    }
  }

  return (
    <>
      <header className="bg-[var(--header-from)] text-white">
        <div className="mx-auto max-w-md px-4 py-8">
          <p className="text-sm font-bold">{SALON.name}</p>
          <h1 className="mt-1 text-4xl">Welcome{who?.firstName ? `, ${who.firstName}` : ''}</h1>
        </div>
      </header>
      <main className="mx-auto max-w-md px-4 py-8">
        {!who ? (
          <div className="card p-5">
            <p className="text-sm">{error ?? 'Loading…'}</p>
            {error && <Link href="/signin" className="btn mt-4 inline-block">Sign in</Link>}
          </div>
        ) : (
          <form onSubmit={submit} className="card space-y-4 p-5">
            <h2 className="text-lg">Pick a password</h2>
            <p className="text-sm">You&apos;ll sign in to the team site with this and your email, <b>{who.email}</b>. Next, you&apos;ll fill out your new hire information.</p>
            <input type="hidden" autoComplete="username" value={who.email} readOnly />
            <label className="block text-sm">
              <span className="mb-1 block font-semibold opacity-80">Password (8 or more characters)</span>
              <input className="input" type={shown ? 'text' : 'password'} value={password} minLength={8} required
                autoComplete="new-password" onChange={(e) => setPassword(e.target.value)} />
            </label>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={shown} onChange={(e) => setShown(e.target.checked)} /> Show password
            </label>
            {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
            <button type="submit" className="btn w-full" disabled={busy}>{busy ? 'Please wait…' : 'Continue'}</button>
          </form>
        )}
      </main>
    </>
  );
}
