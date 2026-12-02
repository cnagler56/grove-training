import Link from 'next/link';
import { SALON } from '@/src/lib/salon';
import { hoursRows, money, type HomeContent } from '@/src/lib/homeContent';

/**
 * The public home page below the navigation bar, drawn from the owner's
 * content (or salon.ts if the backend can't be reached). The owner's editor
 * uses it to preview changes before saving.
 */
export default function HomeView({ content: c }: { content: HomeContent }) {
  const hours = c.hours.some(Boolean) ? hoursRows(c.hours) : [];
  const hasVisitInfo = c.address.length > 0 || hours.length > 0 || c.phone;
  const showCareers = c.careersTitle || c.careersText;

  return (
    <>
      {c.announcement && (
        <div className="bg-[var(--accent-strong)] px-4 py-2.5 text-center text-sm font-bold text-white sm:text-base">
          {c.announcement}
        </div>
      )}

      {/* Hero */}
      <header className="bg-gradient-to-br from-[var(--header-from)] to-[var(--header-to)] text-white">
        <div className="mx-auto max-w-5xl px-4 py-16 sm:py-24">
          <p className="text-sm font-bold uppercase tracking-widest opacity-90">{SALON.name}</p>
          {c.tagline && (
            <h1 className="mt-2 max-w-2xl text-4xl font-extrabold leading-tight tracking-tight sm:text-6xl">
              {c.tagline}
            </h1>
          )}
          {c.intro && <p className="mt-4 max-w-xl whitespace-pre-line text-lg opacity-95">{c.intro}</p>}
          <div className="mt-8 flex flex-wrap gap-3">
            {c.bookingUrl && (
              <a href={c.bookingUrl} target="_blank" rel="noreferrer noopener"
                className="rounded-full bg-white px-6 py-3 font-bold text-[var(--accent-strong)] shadow hover:bg-white/90">
                Book an appointment
              </a>
            )}
            {c.phone && (
              <a href={`tel:${c.phone}`}
                className="rounded-full bg-white/20 px-6 py-3 font-bold ring-1 ring-white/50 hover:bg-white/30">
                Call {c.phone}
              </a>
            )}
            <Link href="#services"
              className="rounded-full bg-white/20 px-6 py-3 font-bold ring-1 ring-white/50 hover:bg-white/30">
              See services &amp; prices
            </Link>
          </div>
        </div>
      </header>

      <main>
        {/* Services & prices */}
        <section id="services" className="mx-auto max-w-5xl scroll-mt-20 px-4 py-16">
          <h2 className="text-3xl font-extrabold tracking-tight">Services &amp; prices</h2>
          {c.pricesIntro && <p className="mt-2 opacity-70">{c.pricesIntro}</p>}

          {/* Two balanced columns on wider screens; each section card stays in one piece. */}
          <div className="mt-8 gap-6 md:columns-2">
            {c.priceList.map((sec, si) => (
              <div key={si} className="card mb-6 break-inside-avoid p-5">
                <h3 className="text-lg font-extrabold uppercase tracking-wide text-[var(--accent-strong)]">{sec.section}</h3>
                {sec.note && <p className="text-xs italic opacity-60">{sec.note}</p>}
                <ul className="mt-3 divide-y divide-[var(--border)]">
                  {sec.items.map((item, ii) => (
                    <li key={ii} className="flex items-start justify-between gap-4 py-2.5">
                      <div className="min-w-0">
                        <div className="font-semibold leading-snug">{item.name}</div>
                        {item.detail && <div className="text-xs opacity-60">{item.detail}</div>}
                      </div>
                      <div className="shrink-0 text-right">
                        {item.prices.map((p, pi) => (
                          <div key={pi} className="whitespace-nowrap leading-snug">
                            {p.label && <span className="mr-1.5 text-xs italic opacity-60">{p.label}</span>}
                            <span className="font-bold">{money(p.amount)}</span>
                          </div>
                        ))}
                      </div>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-4">
            <p className="max-w-xl text-xs opacity-60">
              {c.pricesAsOf && <>Prices as of {c.pricesAsOf}. </>}{c.pricesFootnote}
            </p>
            {c.bookingUrl && (
              <a href={c.bookingUrl} target="_blank" rel="noopener noreferrer" className="btn">Book an appointment</a>
            )}
          </div>
        </section>

        {/* Visit */}
        <section id="visit" className="scroll-mt-20 bg-[var(--surface)]">
          <div className="mx-auto grid max-w-5xl gap-8 px-4 py-16 md:grid-cols-2">
            <div>
              <h2 className="text-3xl font-extrabold tracking-tight">Come see us</h2>
              {c.visitText && <p className="mt-2 opacity-75">{c.visitText}</p>}
              {c.address.length > 0 && (
                <address className="mt-6 not-italic">
                  <div className="text-xs font-bold uppercase tracking-wide opacity-60">Address</div>
                  {c.address.map((line, i) => <div key={i} className="font-semibold">{line}</div>)}
                  <a
                    href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(c.address.join(', '))}`}
                    target="_blank" rel="noreferrer noopener"
                    className="mt-1 inline-block text-sm font-semibold text-[var(--accent-strong)] underline underline-offset-4"
                  >
                    Get directions
                  </a>
                </address>
              )}
              {c.phone && (
                <div className="mt-4">
                  <div className="text-xs font-bold uppercase tracking-wide opacity-60">Phone</div>
                  <a href={`tel:${c.phone}`} className="font-semibold hover:underline">{c.phone}</a>
                </div>
              )}
              {(c.instagram || c.facebook) && (
                <div className="mt-4 flex gap-3 text-sm font-semibold">
                  {c.instagram && <a href={c.instagram} target="_blank" rel="noreferrer noopener" className="text-[var(--accent-strong)] hover:underline">Instagram</a>}
                  {c.facebook && <a href={c.facebook} target="_blank" rel="noreferrer noopener" className="text-[var(--accent-strong)] hover:underline">Facebook</a>}
                </div>
              )}
            </div>
            {hours.length > 0 ? (
              <div className="card p-6">
                <h3 className="text-lg font-extrabold">Hours</h3>
                <dl className="mt-3 divide-y divide-[var(--border)] text-sm">
                  {hours.map(([days, time]) => (
                    <div key={days} className="flex justify-between gap-4 py-2">
                      <dt className="font-semibold">{days}</dt>
                      <dd className="opacity-80">{time}</dd>
                    </div>
                  ))}
                </dl>
              </div>
            ) : !hasVisitInfo ? (
              <div className="card flex items-center justify-center p-6 text-center opacity-70">
                Stop by anytime. We&apos;d love to meet you.
              </div>
            ) : null}
          </div>
        </section>

        {/* Careers */}
        {showCareers && (
          <section className="mx-auto max-w-5xl px-4 py-16">
            <div className="flex flex-wrap items-center justify-between gap-6 rounded-3xl bg-[var(--accent-soft)] p-8">
              <div className="max-w-xl">
                {c.careersTitle && <h2 className="text-2xl font-extrabold tracking-tight">{c.careersTitle}</h2>}
                {c.careersText && <p className="mt-2 opacity-80">{c.careersText}</p>}
              </div>
              <Link href="/apply" className="btn">Apply now</Link>
            </div>
          </section>
        )}
      </main>

      <footer className="border-t border-[var(--border)]">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-3 px-4 py-6 text-sm opacity-70">
          <span>© {new Date().getFullYear()} {SALON.name}</span>
          <Link href="/signin" className="hover:underline">Staff sign in</Link>
        </div>
      </footer>
    </>
  );
}
