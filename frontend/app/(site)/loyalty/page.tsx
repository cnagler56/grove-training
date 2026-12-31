'use client';

import { useEffect, useState } from 'react';
import {
  api, type CampaignReport, type CouponReport, type KioskClient, type SalonClientMatch, type Slice, type StylistCheckIns, type TextList,
} from '@/src/lib/api';
import CheckInCard from '@/src/components/CheckInCard';
import DateField from '@/src/components/DateField';
import { formatDate } from '@/src/lib/format';
import { todayIso } from '@/src/lib/schedule';
import { useUser } from '@/src/lib/UserContext';

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October',
  'November', 'December'];

const pct = (part: number | null | undefined, whole: number | null | undefined) =>
  part != null && whole ? `${Math.round((part / whole) * 100)}%` : '-';
const num = (n: number | null | undefined) => (n == null ? '-' : n.toLocaleString('en-US'));
/** "(763) 555-0100" from 10 digits. */
const phoneText = (d: string) => `(${d.slice(0, 3)}) ${d.slice(3, 6)}-${d.slice(6)}`;
/** A US number's 10 digits, or null. */
const tenDigits = (s: string) => {
  const d = s.replace(/\D/g, '');
  const t = d.length === 11 && d.startsWith('1') ? d.slice(1) : d;
  return /^[\d\s()+.-]+$/.test(s.trim()) && t.length === 10 ? t : null;
};
/** "Dec 14, 2026, 12:55 PM" from "2026-12-14T12:55:00". */
const when = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('en-US', { month: 'short', day: 'numeric', year: 'numeric', hour: 'numeric', minute: '2-digit' }) : '-';

/**
 * Numbers from iVision (the check-in kiosk, coupons and texting): look up one client's kiosk
 * visits by name (from Salon Ultimate) or phone, each day's check-in rate, check-ins by stylist, how each coupon did, and
 * how the text list is doing. The owner decides
 * on Settings who can open this tab, and separately who can look up clients.
 */
export default function LoyaltyPage() {
  const { perms } = useUser();
  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-extrabold">Loyalty</h1>
      <CheckInCard />
      {perms.lookUpClients && <ClientLookup />}
      <StylistCheckInsSection />
      <CouponResults />
      <TextListHealth />
      <CampaignResults />
    </div>
  );
}

function ClientLookup() {
  const [q, setQ] = useState('');
  const [matches, setMatches] = useState<SalonClientMatch[] | null>(null);
  const [searched, setSearched] = useState('');
  const [picked, setPicked] = useState<string | null>(null);
  const [client, setClient] = useState<KioskClient | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  /** The kiosk history for one number; {@code name} is who was picked from the search. */
  async function lookUp(digits: string, name: string | null) {
    setBusy(true);
    setError(null);
    setClient(null);
    setPicked(name);
    try {
      setClient(await api.kioskClient(digits));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Couldn’t look that up');
    } finally {
      setBusy(false);
    }
  }

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    const digits = tenDigits(q);
    setMatches(null);
    if (digits) {
      await lookUp(digits, null);
      return;
    }
    setBusy(true);
    setError(null);
    setClient(null);
    try {
      const found = await api.searchClients(q.trim());
      setSearched(q.trim());
      // One client with one number: straight to their history.
      if (found.length === 1 && found[0].phones.length === 1) {
        setBusy(false);
        await lookUp(found[0].phones[0].digits, found[0].name);
        return;
      }
      setMatches(found);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Couldn’t search');
    } finally {
      setBusy(false);
    }
  }

  const names = client ? (client.names.length > 0 ? client.names.join(', ') : picked) : null;

  const t = client?.totals;
  return (
    <section className="card space-y-4 p-5">
      <div>
        <h2 className="text-lg font-extrabold">Look up a client</h2>
        <p className="text-sm opacity-70">
          Search Salon Ultimate by name, or type the phone number they check in with, to see their kiosk visits and rewards.
        </p>
      </div>
      <form onSubmit={submit} className="flex flex-wrap items-end gap-2">
        <label className="block">
          <span className="text-xs font-semibold opacity-70">Name or phone number</span>
          <input className="input mt-1 w-64" autoComplete="off" value={q}
            onChange={(e) => setQ(e.target.value)} placeholder="Jane Smith or (763) 555-0100" />
        </label>
        <button className="btn" disabled={busy || q.trim().length < 2}>{busy ? 'Looking…' : 'Look up'}</button>
      </form>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}

      {matches && matches.length === 0 && (
        <p className="text-sm">No Salon Ultimate clients start with “{searched}”.</p>
      )}
      {matches && matches.length > 0 && (
        <div>
          <p className="mb-1 text-xs opacity-60">
            {matches.length >= 15 ? 'The first 15 matches. Type more of the name to narrow it down.' : 'Pick a phone number to see their kiosk visits.'}
          </p>
          <ul className="divide-y divide-[var(--border)] text-sm">
            {matches.map((m) => (
              <li key={m.id} className="flex flex-wrap items-center gap-2 py-1.5">
                <span className="min-w-40 flex-1 font-semibold">{m.name}</span>
                {m.phones.length === 0 && <span className="text-xs opacity-60">No phone number in Salon Ultimate</span>}
                {m.phones.map((p) => (
                  <button key={p.digits} type="button" className="btn-ghost px-2 py-1 text-xs" disabled={busy}
                    onClick={() => void lookUp(p.digits, m.name)}>
                    {p.kind} {phoneText(p.digits)}
                  </button>
                ))}
              </li>
            ))}
          </ul>
        </div>
      )}

      {client && !client.found && (
        <p className="text-sm">The kiosk has no visits for {names ? `${names}, ` : ''}{client.phone}.</p>
      )}
      {client && client.found && (
        <div className="space-y-3">
          <div>
            {names && <div className="text-base font-extrabold">{names}</div>}
            <div className={names ? 'text-sm opacity-70' : 'text-sm font-bold'}>{client.phone}</div>
          </div>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            <Tile label="Visits, last 12 months" value={String(client.visitsLastYear)} />
            <Tile label="Last check-in" value={t?.lastCheckIn ? formatDate(t.lastCheckIn) : '-'} />
            <Tile label="Rewards earned" value={num(t?.rewards)} note={t?.lastReward ? `Last ${formatDate(t.lastReward)}` : undefined} />
            <Tile label="Member since" value={t?.joined ? formatDate(t.joined) : '-'}
              note={t?.lastRedemption ? `Last coupon used ${formatDate(t.lastRedemption)}` : undefined} />
          </div>
          {client.entries.length > 0 && (
            <div className="max-h-72 overflow-y-auto">
              <table className="w-full text-sm">
                <thead className="sticky top-0 bg-[var(--surface)]">
                  <tr className="text-left text-xs uppercase tracking-wide opacity-60">
                    <th className="py-1">When</th>
                    <th className="py-1">What happened</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--border)]">
                  {client.entries.map((e, i) => (
                    <tr key={i}>
                      <td className="whitespace-nowrap py-1 pr-3 tabular-nums">{when(e.at)}</td>
                      <td className="py-1">{e.what}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </section>
  );
}

function StylistCheckInsSection() {
  const today = todayIso();
  const [from, setFrom] = useState<string | null>(`${today.slice(0, 8)}01`);
  const [to, setTo] = useState<string | null>(today);
  const [data, setData] = useState<StylistCheckIns | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function load(f: string | null, t: string | null) {
    if (!f || !t) return;
    setBusy(true);
    setError(null);
    try {
      setData(await api.stylistCheckIns(f, t));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Couldn’t load check-ins by stylist');
    } finally {
      setBusy(false);
    }
  }

  // This month to start.
  useEffect(() => {
    api.stylistCheckIns(`${today.slice(0, 8)}01`, today).then(setData).catch((e) => setError(e.message));
  }, [today]);

  const total = data?.stylists.reduce((s, c) => ({ clients: s.clients + c.clients, checkedIn: s.checkedIn + c.checkedIn }),
    { clients: 0, checkedIn: 0 });

  return (
    <section className="card space-y-4 p-5">
      <div>
        <h2 className="text-lg font-extrabold">Check-ins by stylist</h2>
        <p className="text-sm opacity-70">How many of each stylist’s clients used the kiosk.</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <DateField label="From" value={from} onChange={setFrom} max={today} />
        <DateField label="To" value={to} onChange={setTo} max={today} />
        <button className="btn" disabled={busy || !from || !to} onClick={() => void load(from, to)}>
          {busy ? 'Loading…' : 'Show'}
        </button>
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      {data?.problem && <p className="text-sm text-[var(--danger)]">{data.problem}</p>}
      {data && data.daysWaiting > 0 && (
        <p className="text-sm opacity-70">
          {data.daysWaiting === 1 ? '1 day is' : `${data.daysWaiting} days are`} still being worked out, a few at a time.
          Check back in a little while.
        </p>
      )}
      {data && data.stylists.length === 0 && !data.problem && (
        <p className="text-sm opacity-70">No days counted yet for these dates.</p>
      )}
      {data && data.stylists.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full text-sm tabular-nums">
            <thead>
              <tr className="text-left text-xs uppercase tracking-wide opacity-60">
                <th className="py-1">Stylist</th>
                <th className="py-1 text-right">Clients</th>
                <th className="py-1 text-right">Checked in</th>
                <th className="py-1 pl-3">Rate</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border)]">
              {data.stylists.map((s) => (
                <tr key={s.stylist}>
                  <td className="py-1 pr-3">{s.stylist}</td>
                  <td className="py-1 text-right">{num(s.clients)}</td>
                  <td className="py-1 text-right">{num(s.checkedIn)}</td>
                  <td className="py-1 pl-3">
                    <span className="flex items-center gap-2">
                      <span className="h-2 w-24 shrink-0 overflow-hidden rounded bg-[var(--surface-2)] sm:w-40">
                        <span className="block h-full rounded bg-[#3f74a3]"
                          style={{ width: `${s.clients ? Math.min(100, (s.checkedIn / s.clients) * 100) : 0}%` }} />
                      </span>
                      <span className="w-10 text-right font-semibold">{pct(s.checkedIn, s.clients)}</span>
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="mt-1 text-[11px] opacity-60">
            {data.daysCounted} open {data.daysCounted === 1 ? 'day' : 'days'} counted.
            A client counts as checked in when a phone number on their Salon Ultimate file used the kiosk that day.
            A client two stylists worked on counts for both, so these add up to more than the salon’s{total ? ` ${pct(total.checkedIn, total.clients)}` : ''}.
          </p>
        </div>
      )}
    </section>
  );
}

function CouponResults() {
  const today = todayIso();
  const [from, setFrom] = useState<string | null>(`${today.slice(0, 8)}01`);
  const [to, setTo] = useState<string | null>(today);
  const [report, setReport] = useState<CouponReport | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function load(f: string | null, t: string | null) {
    if (!f || !t) return;
    setBusy(true);
    setError(null);
    try {
      setReport(await api.coupons(f, t));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Couldn’t load coupons');
    } finally {
      setBusy(false);
    }
  }

  // This month to start.
  useEffect(() => {
    api.coupons(`${today.slice(0, 8)}01`, today).then(setReport).catch((e) => setError(e.message));
  }, [today]);

  const totals = report?.coupons.reduce(
    (s, c) => ({ issued: s.issued + c.issued, issuedRedeemed: s.issuedRedeemed + c.issuedRedeemed, redeemed: s.redeemed + c.redeemed }),
    { issued: 0, issuedRedeemed: 0, redeemed: 0 });

  return (
    <section className="card space-y-4 p-5">
      <div>
        <h2 className="text-lg font-extrabold">Coupon results</h2>
        <p className="text-sm opacity-70">Which texted coupons bring people in.</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <DateField label="From" value={from} onChange={setFrom} max={today} />
        <DateField label="To" value={to} onChange={setTo} max={today} />
        <button className="btn" disabled={busy || !from || !to} onClick={() => void load(from, to)}>
          {busy ? 'Loading…' : 'Show'}
        </button>
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      {report && (
        report.coupons.length === 0 ? (
          <p className="text-sm opacity-70">No coupons sent or used from {formatDate(report.from)} to {formatDate(report.to)}.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm tabular-nums">
              <thead>
                <tr className="text-left text-xs uppercase tracking-wide opacity-60">
                  <th className="py-1">Coupon</th>
                  <th className="py-1 text-right">Sent</th>
                  <th className="py-1 text-right">Opened</th>
                  <th className="py-1 text-right">Used</th>
                  <th className="py-1 text-right">Used rate</th>
                  <th className="py-1 text-right" title="Every coupon used in these dates, including ones sent earlier">All used</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border)]">
                {report.coupons.map((c) => (
                  <tr key={c.id}>
                    <td className="py-1 pr-3">{c.name}</td>
                    <td className="py-1 text-right">{num(c.issued)}</td>
                    <td className="py-1 text-right">{num(c.issuedViewed)}</td>
                    <td className="py-1 text-right">{num(c.issuedRedeemed)}</td>
                    <td className="py-1 text-right font-semibold">{pct(c.issuedRedeemed, c.issued)}</td>
                    <td className="py-1 text-right">{num(c.redeemed)}</td>
                  </tr>
                ))}
                {totals && (
                  <tr className="font-bold">
                    <td className="py-1">All coupons</td>
                    <td className="py-1 text-right">{num(totals.issued)}</td>
                    <td className="py-1 text-right" />
                    <td className="py-1 text-right">{num(totals.issuedRedeemed)}</td>
                    <td className="py-1 text-right">{pct(totals.issuedRedeemed, totals.issued)}</td>
                    <td className="py-1 text-right">{num(totals.redeemed)}</td>
                  </tr>
                )}
              </tbody>
            </table>
            <p className="mt-1 text-[11px] opacity-60">
              Sent, Opened and Used count coupons sent in these dates. All used counts every coupon used in these dates, even ones sent earlier.
            </p>
          </div>
        )
      )}
    </section>
  );
}

function TextListHealth() {
  const [data, setData] = useState<TextList | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.textList().then(setData).catch((e) => setError(e.message));
  }, []);

  const now = data?.now;
  return (
    <section className="card space-y-4 p-5">
      <div>
        <h2 className="text-lg font-extrabold">Text list</h2>
        <p className="text-sm opacity-70">Who’s on the list, who left, and how many texts get through.</p>
      </div>
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      {!data && !error && <p className="text-sm opacity-60">Loading…</p>}
      {now && (
        <>
          <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
            <Tile label="On the list" value={num(now.supportedContacts)} note={`${num(now.joinedLast30Days)} joined in 30 days`} />
            <Tile label="Texts sent this month" value={num(now.sentThisMonth)} />
            <Tile label="Didn’t get through" value={num(now.failedThisMonth)}
              note={now.sentThisMonth ? `${pct(now.failedThisMonth, now.sentThisMonth)} of this month’s texts` : undefined} />
            <Tile label="Coupons used, 30 days" value={pct(now.couponsRedeemedLast30Days, now.couponsIssuedLast30Days)}
              note={`${num(now.couponsRedeemedLast30Days)} of ${num(now.couponsIssuedLast30Days)}`} />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <Breakdown title="This month’s texts" slices={now.delivery} />
            <Breakdown title="Why texts didn’t get through" slices={now.failures} />
          </div>
        </>
      )}
      {data && data.months.length > 0 && (
        <div className="overflow-x-auto">
          <h3 className="mb-1 text-sm font-bold">By month</h3>
          <table className="w-full text-sm tabular-nums">
            <thead>
              <tr className="text-left text-xs uppercase tracking-wide opacity-60">
                <th className="py-1">Month</th>
                <th className="py-1 text-right">Joined</th>
                <th className="py-1 text-right">Left</th>
                <th className="py-1 text-right">Net</th>
                <th className="py-1 text-right">Texts sent</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border)]">
              {data.months.map((m) => {
                const net = m.added != null && m.removed != null ? m.added - m.removed : null;
                return (
                  <tr key={m.month}>
                    <td className="py-1">{MONTHS[Number(m.month.slice(5, 7)) - 1]} {m.month.slice(0, 4)}</td>
                    <td className="py-1 text-right">{num(m.added)}</td>
                    <td className="py-1 text-right">{num(m.removed)}</td>
                    <td className={`py-1 text-right font-semibold ${net != null && net < 0 ? 'text-[var(--danger)]' : ''}`}>
                      {net == null ? '-' : net > 0 ? `+${net}` : String(net)}
                    </td>
                    <td className="py-1 text-right">{num(m.sent)}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
          <p className="mt-1 text-[11px] opacity-60">Left includes people who texted STOP. This month is so far.</p>
        </div>
      )}
    </section>
  );
}

function CampaignResults() {
  const today = todayIso();
  const [from, setFrom] = useState<string | null>(`${today.slice(0, 8)}01`);
  const [to, setTo] = useState<string | null>(today);
  const [report, setReport] = useState<CampaignReport | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState<string | null>(null);

  async function load(f: string | null, t: string | null) {
    if (!f || !t) return;
    setBusy(true);
    setError(null);
    try {
      setReport(await api.campaigns(f, t));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Couldn’t load the texts');
    } finally {
      setBusy(false);
    }
  }

  // This month to start.
  useEffect(() => {
    api.campaigns(`${today.slice(0, 8)}01`, today).then(setReport).catch((e) => setError(e.message)).finally(() => setBusy(false));
  }, [today]);

  const short = (iso: string) => new Date(iso).toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
  const sentWhen = (c: { firstSent: string; lastSent: string }) =>
    c.firstSent.slice(0, 10) === c.lastSent.slice(0, 10) ? short(c.firstSent) : `${short(c.firstSent)} to ${short(c.lastSent)}`;
  const messages = report?.campaigns.filter((c) => c.kind === 'message') ?? [];
  const notices = report?.campaigns.filter((c) => c.kind === 'notice') ?? [];

  return (
    <section className="card space-y-4 p-5">
      <div>
        <h2 className="text-lg font-extrabold">Texts by campaign</h2>
        <p className="text-sm opacity-70">
          Every text sent, grouped by message, and how many of the people who got each one came back to the kiosk,
          redeemed a coupon, or opted out.
        </p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <DateField label="From" value={from} onChange={setFrom} max={today} />
        <DateField label="To" value={to} onChange={setTo} max={today} />
        <button className="btn" disabled={busy || !from || !to} onClick={() => void load(from, to)}>
          {busy ? 'Loading…' : 'Show'}
        </button>
      </div>
      {busy && <p className="text-sm opacity-60">Reading every text from iVision. This can take a little while.</p>}
      {error && <p className="text-sm text-[var(--danger)]">{error}</p>}
      {report && !busy && (
        report.texts === 0 ? (
          <p className="text-sm opacity-70">No texts sent from {formatDate(report.from)} to {formatDate(report.to)}.</p>
        ) : (
          <div className="space-y-3">
            <p className="text-sm">
              <span className="font-bold">{num(report.texts)}</span> texts from {formatDate(report.from)} to {formatDate(report.to)}.
            </p>
            <div className="overflow-x-auto">
              <table className="w-full text-sm tabular-nums">
                <thead>
                  <tr className="text-left text-xs uppercase tracking-wide opacity-60">
                    <th className="py-1">Campaign</th>
                    <th className="whitespace-nowrap py-1 pl-3 text-right">People</th>
                    <th className="whitespace-nowrap py-1 pl-3 text-right">Delivered</th>
                    <th className="whitespace-nowrap py-1 pl-3 text-right">Came back</th>
                    <th className="whitespace-nowrap py-1 pl-3 text-right">Redeemed</th>
                    <th className="whitespace-nowrap py-1 pl-3 text-right">Opted out</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--border)]">
                  {messages.map((c) => (
                    <tr key={c.name} className="align-top">
                      <td className="max-w-md py-1.5 pr-3">
                        <div className="line-clamp-2" title={c.name}>{c.name}</div>
                        <div className="text-[11px] opacity-60">{sentWhen(c)} · {num(c.texts)} texts</div>
                      </td>
                      <td className="py-1.5 pl-3 text-right">{num(c.people)}</td>
                      <td className="py-1.5 pl-3 text-right">
                        {pct(c.delivered, c.texts)}
                        {c.notDelivered > 0 && <div className="text-[11px] opacity-60">{num(c.notDelivered)} didn’t</div>}
                      </td>
                      <td className="py-1.5 pl-3 text-right font-semibold">
                        {num(c.cameBack)}<div className="text-[11px] font-normal opacity-60">{pct(c.cameBack, c.people)}</div>
                      </td>
                      <td className="py-1.5 pl-3 text-right">
                        {num(c.redeemed)}<div className="text-[11px] opacity-60">{pct(c.redeemed, c.people)}</div>
                      </td>
                      <td className={`py-1.5 pl-3 text-right ${c.optedOut ? 'text-[var(--danger)]' : ''}`}>{num(c.optedOut)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {notices.length > 0 && (
              <p className="text-sm opacity-70">
                Also sent: {notices.map((n) => `${num(n.texts)} ${n.name.toLowerCase()}`).join(', ')}.
              </p>
            )}
            <p className="text-[11px] opacity-60">
              Came back: checked in at the kiosk within 14 days after their text. Redeemed: redeemed a coupon at the kiosk within
              30 days. Opted out: opted out within 3 days. Clients who came in without using the kiosk aren’t counted, and the
              newest texts are still inside those windows.
            </p>
          </div>
        )
      )}
    </section>
  );
}

function Breakdown({ title, slices }: { title: string; slices: Slice[] }) {
  const total = slices.reduce((s, x) => s + x.count, 0);
  return (
    <div>
      <h3 className="mb-1 text-sm font-bold">{title}</h3>
      {slices.length === 0 ? (
        <p className="text-sm opacity-60">Nothing yet.</p>
      ) : (
        <ul className="space-y-1 text-sm">
          {slices.map((s) => (
            <li key={s.label} className="flex items-center gap-2">
              <span className="w-36 shrink-0 truncate">{s.label}</span>
              <span className="h-2 min-w-0 flex-1 overflow-hidden rounded bg-[var(--surface-2)]">
                <span className="block h-full rounded bg-[#3f74a3]" style={{ width: `${total ? (s.count / total) * 100 : 0}%` }} />
              </span>
              <span className="w-24 shrink-0 text-right tabular-nums opacity-70">{num(s.count)} ({pct(s.count, total)})</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

function Tile({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div className="figure-tile">
      <div className="figure-value">{value}</div>
      <div className="figure-label">{label}</div>
      {note && <div className="text-[11px] text-[var(--muted)]">{note}</div>}
    </div>
  );
}
