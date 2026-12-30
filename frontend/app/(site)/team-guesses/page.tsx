'use client';

import { useEffect, useState } from 'react';
import { api, type GuessQuestionResult, type GuessResults } from '@/src/lib/api';
import { formatDate, money } from '@/src/lib/format';

const monthName = (iso: string) => new Date(`${iso}T12:00:00`).toLocaleDateString('en-US', { month: 'long' });

function amount(key: string, value: number | null) {
  if (value === null) return '';
  if (key === 'PPG' || key === 'AVERAGE_TICKET') return `$${value.toFixed(2)}`;
  if (key === 'SALES') return money(value);
  return value.toLocaleString('en-US', { maximumFractionDigits: 0 });
}

/** Owners only (Numbers menu): what the team guessed, the real numbers, and who came closest. */
export default function TeamGuessesPage() {
  const [data, setData] = useState<GuessResults | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.guessResults().then(setData).catch((e) => setError(e.message));
  }, []);

  async function setAnswer(key: string, userId: number | null) {
    setError(null);
    try {
      setData(await api.setGuessAnswer(key, userId));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save');
    }
  }

  if (!data) {
    return <section className={`card p-5 text-sm ${error ? 'text-[var(--danger)]' : 'opacity-60'}`}>{error ?? 'Loading guesses…'}</section>;
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">Team guesses for {data.year}</h1>
        <p className="mt-1 text-sm opacity-70">
          {data.through ? `Real numbers through ${formatDate(data.through)}.` : 'The real numbers aren’t in yet.'}
          {data.missing.length > 0 && ` Still waiting on ${data.missing.map(monthName).join(', ')}.`}
        </p>
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}

      <section className="card p-5">
        <h2 className="text-lg font-extrabold">Who came closest</h2>
        <p className="mt-1 text-xs opacity-60">3 points for picking the leader, 2 for second place, 1 for third.</p>
        {data.scores.length === 0 ? (
          <p className="mt-3 text-sm opacity-70">No one has guessed yet. Everyone is asked the next time they open the site.</p>
        ) : (
          <ol className="mt-3 divide-y divide-[var(--border)] text-sm">
            {data.scores.map((s, i) => (
              <li key={`${s.name}-${i}`} className="flex items-center gap-3 py-1.5">
                <span className="min-w-0 flex-1 font-semibold">{s.name}</span>
                <span className="tabular-nums opacity-70">{s.right} of {data.answered} right</span>
                <span className="w-20 text-right font-extrabold tabular-nums">{s.points} {s.points === 1 ? 'point' : 'points'}</span>
              </li>
            ))}
          </ol>
        )}
        {data.notAnswered.length > 0 && (
          <p className="mt-3 text-xs opacity-60">Hasn&apos;t guessed yet: {data.notAnswered.join(', ')}</p>
        )}
      </section>

      <div className="grid items-start gap-4 md:grid-cols-2">
        {data.questions.map((q) => <QuestionCard key={q.key} q={q} data={data} onAnswer={setAnswer} />)}
      </div>
    </div>
  );
}

function QuestionCard({ q, data, onAnswer }: {
  q: GuessQuestionResult;
  data: GuessResults;
  onAnswer: (key: string, userId: number | null) => Promise<void>;
}) {
  return (
    <section className="card p-5 text-sm">
      <h2 className="text-lg font-extrabold">{q.label}</h2>
      {q.counted ? (
        q.top.length === 0 ? <p className="mt-2 opacity-70">No numbers yet.</p> : (
          <ol className="mt-2">
            {q.top.map((t) => (
              <li key={t.userId} className={`flex gap-3 py-0.5 ${t.rank === 1 ? 'font-extrabold' : ''}`}>
                <span className="w-4 text-right tabular-nums opacity-60">{t.rank}</span>
                <span className="min-w-0 flex-1">{t.name}</span>
                <span className="tabular-nums">{amount(q.key, t.value)}</span>
              </li>
            ))}
          </ol>
        )
      ) : (
        <label className="mt-2 block">
          <span className="mb-1 block opacity-70">Clock-in times aren&apos;t on this site, so you pick the answer.</span>
          <select className="input" value={q.answerId ?? ''} onChange={(e) => void onAnswer(q.key, e.target.value ? Number(e.target.value) : null)}>
            <option value="">Not picked yet</option>
            {data.people.map((p) => <option key={p.userId} value={p.userId}>{p.name}</option>)}
          </select>
        </label>
      )}
      {q.picks.length > 0 && (
        <table className="mt-3 w-full border-t border-[var(--border)]">
          <thead>
            <tr className="text-left text-xs opacity-60">
              <th className="pt-2 font-semibold">Who guessed</th>
              <th className="pt-2 font-semibold">Picked</th>
              <th className="pt-2 text-right font-semibold">Points</th>
            </tr>
          </thead>
          <tbody>
            {q.picks.map((p, i) => (
              <tr key={`${p.name}-${i}`} className={p.points === 3 ? 'font-bold' : ''}>
                <td className="py-0.5 pr-2">{p.name}</td>
                <td className="py-0.5 pr-2">{p.picked}</td>
                <td className="py-0.5 text-right tabular-nums">{p.points}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
