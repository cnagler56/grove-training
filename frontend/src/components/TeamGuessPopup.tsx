'use client';

import { useEffect, useState } from 'react';
import { api, type GuessForm } from '@/src/lib/api';
import { useUser } from '@/src/lib/UserContext';

const LATER_KEY = 'grove_guesses_later_for';

/** Asks everyone on staff once who they think leads the year. "Not now" asks again next time they open the site. */
export default function TeamGuessPopup() {
  const { user, loading } = useUser();
  const [form, setForm] = useState<GuessForm | null>(null);
  const [picks, setPicks] = useState<Record<string, number>>({});
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const userId = user && user.roles !== 'CUSTOMER' ? user.userId : null;

  useEffect(() => {
    if (loading) return;
    try {
      if (userId === null) { sessionStorage.removeItem(LATER_KEY); return; }
      if (sessionStorage.getItem(LATER_KEY) === String(userId)) return;
    } catch { if (userId === null) return; }
    let live = true;
    api.guessForm().then((f) => {
      if (!live) return;
      setPicks({});
      setSent(false);
      setError(null);
      setForm(f.ask ? f : null);
    }).catch(() => {});
    return () => { live = false; setForm(null); };
  }, [userId, loading]);

  if (!form || form.people.length === 0) return null;
  const left = form.questions.filter((q) => !picks[q.key]).length;

  function close() {
    try { sessionStorage.setItem(LATER_KEY, String(userId)); } catch { /* It may show again on reload. */ }
    setForm(null);
  }

  async function send(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.sendGuesses(picks);
      setSent(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not send your guesses');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4 print:hidden">
      <form onSubmit={send} role="dialog" aria-modal="true" aria-labelledby="guess-popup-title"
        className="card flex max-h-full w-full max-w-md flex-col p-6 text-sm">
        <h2 id="guess-popup-title" className="text-lg font-extrabold">
          {sent ? 'Thanks, your guesses are in' : `Who do you think leads ${form.year}?`}
        </h2>
        {sent ? (
          <div className="mt-6 flex justify-end">
            <button type="button" className="btn" onClick={close}>Close</button>
          </div>
        ) : (
          <>
            <p className="mt-1 opacity-70">Pick someone for each one. You can&apos;t change them after you send, and owners will see your answers.</p>
            <div className="mt-3 min-h-0 space-y-3 overflow-y-auto">
              {form.questions.map((q) => (
                <label key={q.key} className="block">
                  <span className="mb-1 block font-semibold opacity-80">{q.label}</span>
                  <select className="input" value={picks[q.key] ?? ''}
                    onChange={(e) => {
                      const next = { ...picks };
                      if (e.target.value) next[q.key] = Number(e.target.value); else delete next[q.key];
                      setPicks(next);
                    }}>
                    <option value="">Pick someone</option>
                    {form.people.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
                  </select>
                </label>
              ))}
            </div>
            {error && <p className="mt-3 text-[var(--danger)]">{error}</p>}
            <div className="mt-4 flex items-center justify-end gap-2">
              {left > 0 && <span className="mr-auto opacity-60">{left} left</span>}
              <button type="button" className="btn-ghost" disabled={busy} onClick={close}>Not now</button>
              <button type="submit" className="btn" disabled={busy || left > 0}>{busy ? 'Sending…' : 'Send'}</button>
            </div>
          </>
        )}
      </form>
    </div>
  );
}
