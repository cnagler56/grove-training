'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type MyVisits, type Visit, type VisitClient } from '@/src/lib/api';
import { formatDate, formatDateTime } from '@/src/lib/format';
import { todayIso } from '@/src/lib/schedule';

const WEEKDAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

/** Whole days from one "YYYY-MM-DD" to another (positive when `to` is later). */
function daysBetween(from: string, to: string): number {
  const utc = (iso: string) => {
    const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
    return Date.UTC(y, m - 1, d);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

const weekday = (iso: string) => {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return WEEKDAYS[new Date(Date.UTC(y, m - 1, d)).getUTCDay()];
};

/** "today", "yesterday", "12 days ago". */
function ago(iso: string): string {
  const n = daysBetween(iso, todayIso());
  if (n <= 0) return 'today';
  if (n === 1) return 'yesterday';
  return `${n} days ago`;
}

/** 36 days: "5 weeks"; 10 days: "10 days". */
function spacing(days: number): string {
  if (days < 14) return `${days} day${days === 1 ? '' : 's'}`;
  const weeks = Math.round(days / 7);
  return `${weeks} weeks`;
}

/** "Men's Cut with Ava Stone, Men's Grey Blending with House": what each stylist did. */
function whoDidWhat(v: Visit): string {
  return v.services.map((s) => (s.stylist ? `${s.service} with ${s.stylist}` : s.service)).join(', ');
}

/**
 * Owners only: their own visits to the salon as a client, from their client record in
 * Salon Ultimate. Leads with the last visit and when the next one would usually be,
 * then each service's last time, then every visit in the last year with the stylists'
 * formula notes.
 */
export default function MyVisitsPage() {
  const [data, setData] = useState<MyVisits | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  /** Showing the "which client is you" box even though one was found. */
  const [choosing, setChoosing] = useState(false);

  const load = useCallback(async (refresh: boolean) => {
    setBusy(true);
    setError(null);
    try {
      setData(await api.myVisits(refresh));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load your visits');
    } finally {
      setBusy(false);
    }
  }, []);
  // The first look (the buttons use `load`, which also shows that it's busy).
  useEffect(() => {
    api.myVisits().then(setData).catch((e) => setError(e instanceof Error ? e.message : 'Could not load your visits'));
  }, []);

  async function choose(c: VisitClient) {
    setBusy(true);
    setError(null);
    try {
      setData(await api.chooseVisitClient(c.clientId, c.name));
      setChoosing(false);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not use that client');
    } finally {
      setBusy(false);
    }
  }

  const heading = (
    <>
      <h1 className="text-3xl font-extrabold tracking-tight">My visits</h1>
      <p className="mt-1 text-sm opacity-70">Your own visits to the salon as a client, from Salon Ultimate.</p>
    </>
  );

  if (!data) {
    return (
      <div className="mx-auto max-w-4xl">
        {heading}
        {error ? (
          <div className="card mt-6 p-5">
            <p className="text-sm text-[var(--danger)]">{error}</p>
            <button className="btn mt-3" onClick={() => void load(false)} disabled={busy}>Try again</button>
          </div>
        ) : (
          <p className="mt-6 opacity-60">Getting your visits from Salon Ultimate…</p>
        )}
      </div>
    );
  }

  const showChooser = data.status === 'CHOOSE' || data.status === 'NOT_FOUND' || choosing;

  return (
    <div className="mx-auto max-w-4xl">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>{heading}</div>
        {data.status === 'OK' && !choosing && (
          <button className="btn-ghost" onClick={() => void load(true)} disabled={busy}>
            {busy ? 'Pulling…' : 'Pull again'}
          </button>
        )}
      </div>

      {error && <p className="mt-4 text-sm text-[var(--danger)]">{error}</p>}

      {(data.status === 'NOT_SET_UP' || data.status === 'FAILED') && (
        <div className="card mt-6 p-5">
          <p className="text-sm">{data.problem}</p>
          <button className="btn mt-3" onClick={() => void load(true)} disabled={busy}>{busy ? 'Trying…' : 'Try again'}</button>
        </div>
      )}

      {showChooser && (
        <ClientChooser data={data} busy={busy} onChoose={choose}
          onCancel={data.status === 'OK' ? () => setChoosing(false) : undefined} />
      )}

      {data.status === 'OK' && !choosing && <History data={data} onNotMe={() => setChoosing(true)} />}
    </div>
  );
}

function History({ data, onNotMe }: { data: MyVisits; onNotMe: () => void }) {
  const last = data.lastVisit;
  const nextPassed = data.nextAbout ? daysBetween(data.nextAbout, todayIso()) : null;

  return (
    <>
      <section className="mt-6 rounded-2xl bg-[var(--accent)] p-6 text-[var(--accent-ink)]">
        <h2 className="text-sm font-bold uppercase tracking-wide opacity-90">Your last visit</h2>
        {last ? (
          <>
            <p className="mt-1 text-3xl font-extrabold">{weekday(last.date)}, {formatDate(last.date)}</p>
            <p className="mt-1 text-lg font-semibold">{ago(last.date)}</p>
            {last.services.length > 0 && <p className="mt-2">{whoDidWhat(last)}</p>}
            {data.usualDays != null && data.nextAbout && (
              <p className="mt-3 font-semibold">
                You usually come in every {spacing(data.usualDays)}, so your next visit{' '}
                {nextPassed != null && nextPassed > 0
                  ? `was due around ${formatDate(data.nextAbout)} (${nextPassed} day${nextPassed === 1 ? '' : 's'} ago).`
                  : `would be around ${formatDate(data.nextAbout)}.`}
              </p>
            )}
          </>
        ) : (
          <p className="mt-1 text-lg font-semibold">Salon Ultimate has no visits for you.</p>
        )}
      </section>

      {data.services.length > 0 && (
        <section className="card mt-6 p-5">
          <h2 className="text-lg font-extrabold">Each service, last time</h2>
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-[var(--border)] text-xs uppercase tracking-wide opacity-70">
                  <th className="py-2 pr-4 font-bold">Service</th>
                  <th className="py-2 pr-4 font-bold">Last done</th>
                  <th className="py-2 pr-4 font-bold">Stylist</th>
                  <th className="py-2 pr-4 font-bold">Usually every</th>
                  <th className="py-2 font-bold">Next about</th>
                </tr>
              </thead>
              <tbody>
                {data.services.map((s) => (
                  <tr key={s.service} className="border-b border-[var(--border)] last:border-0">
                    <td className="py-2 pr-4 font-semibold">{s.service}</td>
                    <td className="py-2 pr-4">
                      {formatDate(s.lastDate)}
                      <span className="block text-xs opacity-60">{ago(s.lastDate)}</span>
                    </td>
                    <td className="py-2 pr-4">{s.lastStylist}</td>
                    <td className="py-2 pr-4">{s.usualDays != null ? spacing(s.usualDays) : 'Once this year'}</td>
                    <td className="py-2">{s.nextAbout ? formatDate(s.nextAbout) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      <section className="card mt-6 p-5">
        <h2 className="text-lg font-extrabold">
          The last year: {data.visits.length} visit{data.visits.length === 1 ? '' : 's'}
        </h2>
        {data.from && data.to && (
          <p className="text-sm opacity-70">{formatDate(data.from)} to {formatDate(data.to)}</p>
        )}
        {data.visits.length === 0 ? (
          <p className="mt-3 text-sm opacity-70">No visits in the last year.</p>
        ) : (
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-[var(--border)] text-xs uppercase tracking-wide opacity-70">
                  <th className="py-2 pr-4 font-bold">Date</th>
                  <th className="py-2 pr-4 font-bold">Service</th>
                  <th className="py-2 pr-4 font-bold">Stylist</th>
                  <th className="py-2 font-bold">Notes</th>
                </tr>
              </thead>
              <tbody>
                {data.visits.map((v) => {
                  const rows = v.services.length > 0 ? v.services : [{ service: '', stylist: '' }];
                  return rows.map((s, i) => (
                    <tr key={`${v.date}-${i}`}
                      className={`align-top ${i === rows.length - 1 ? 'border-b border-[var(--border)] last:border-0' : ''}`}>
                      {i === 0 && (
                        <td className="whitespace-nowrap py-2 pr-4 font-semibold" rowSpan={rows.length}>
                          {formatDate(v.date)}
                          <span className="block text-xs font-normal opacity-60">{weekday(v.date)}</span>
                        </td>
                      )}
                      <td className="py-2 pr-4">{s.service}</td>
                      <td className="py-2 pr-4">{s.stylist}</td>
                      {i === 0 && (
                        <td className="py-2 whitespace-pre-line" rowSpan={rows.length}>
                          {v.notes.join('\n\n')}
                        </td>
                      )}
                    </tr>
                  ));
                })}
              </tbody>
            </table>
          </div>
        )}
        <p className="mt-4 text-xs opacity-60">
          Notes are the formula notes stylists saved in Salon Ultimate that day.
        </p>
      </section>

      <p className="mt-4 text-xs opacity-60">
        From Salon Ultimate client {data.clientName || `#${data.clientId}`}
        {data.pulledAt ? `, pulled ${formatDateTime(data.pulledAt)}` : ''}.{' '}
        <button className="underline" onClick={onNotMe}>Not you?</button>
      </p>
    </>
  );
}

/** Which Salon Ultimate client is the owner: the matches for her name, and a search for any other name. */
function ClientChooser({ data, busy, onChoose, onCancel }: {
  data: MyVisits;
  busy: boolean;
  onChoose: (c: VisitClient) => void;
  onCancel?: () => void;
}) {
  const [name, setName] = useState(data.searchedName ?? data.clientName ?? '');
  const [results, setResults] = useState<VisitClient[] | null>(data.status === 'CHOOSE' ? data.matches : null);
  const [searching, setSearching] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function search(e: React.FormEvent) {
    e.preventDefault();
    setSearching(true);
    setError(null);
    try {
      setResults(await api.searchVisitClients(name.trim()));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not search Salon Ultimate');
    } finally {
      setSearching(false);
    }
  }

  return (
    <section className="card mt-6 p-5">
      <h2 className="text-lg font-extrabold">Which client in Salon Ultimate is you?</h2>
      <p className="mt-1 text-sm opacity-70">
        {data.status === 'CHOOSE'
          ? `More than one client is named ${data.searchedName}. Pick yours; the site remembers it.`
          : data.status === 'NOT_FOUND'
            ? `${data.problem} Search for the name you're under as a client.`
            : 'Search for the name you\'re under as a client, then pick yours. The site remembers it.'}
      </p>

      <form onSubmit={search} className="mt-4 flex flex-wrap gap-2">
        <input className="input max-w-xs" value={name} onChange={(e) => setName(e.target.value)}
          placeholder="First and last name" aria-label="Client name" />
        <button type="submit" className="btn" disabled={searching || name.trim().length < 2}>
          {searching ? 'Searching…' : 'Search'}
        </button>
        {onCancel && <button type="button" className="btn-ghost" onClick={onCancel}>Cancel</button>}
      </form>
      {error && <p className="mt-2 text-sm text-[var(--danger)]">{error}</p>}

      {results && (
        results.length === 0 ? (
          <p className="mt-4 text-sm opacity-70">No clients start with that name.</p>
        ) : (
          <ul className="mt-4 divide-y divide-[var(--border)]">
            {results.map((c) => (
              <li key={c.clientId} className="flex flex-wrap items-center justify-between gap-3 py-2.5">
                <div className="text-sm">
                  <span className="font-semibold">{c.name}</span>
                  {data.clientId === c.clientId && <span className="ml-2 text-xs opacity-60">(the one used now)</span>}
                  {(c.email || c.phone) && (
                    <span className="block opacity-70">{[c.email, c.phone].filter(Boolean).join(', ')}</span>
                  )}
                </div>
                <button className="btn" disabled={busy} onClick={() => onChoose(c)}>
                  This is me
                </button>
              </li>
            ))}
          </ul>
        )
      )}
    </section>
  );
}
