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
        <div className="bg-[var(--ink)] px-4 py-2.5 text-center text-sm font-bold text-white sm:text-base">
          {c.announcement}
        </div>
      )}

      {/* The opening: the salon's own label. Steel-blue field with the tagline and the
          booking buttons, and a white spec panel with hours and how to reach us. */}
      <header className="bg-[var(--header-from)] text-white">
        <div className="mx-auto grid max-w-5xl gap-8 px-4 py-12 sm:py-16 md:grid-cols-[1fr_20rem] md:items-end">
          <div>
            {c.tagline ? (
              <h1 className="max-w-2xl text-5xl font-extrabold sm:text-7xl">{c.tagline}</h1>
            ) : (
              <h1 className="text-5xl font-extrabold sm:text-7xl">{SALON.name}</h1>
            )}
            {c.intro && <p className="mt-5 max-w-xl whitespace-pre-line text-lg text-white/90">{c.intro}</p>}
            <div className="mt-8 flex flex-wrap gap-3">
              {c.bookingUrl && (
                <a href={c.bookingUrl} target="_blank" rel="noreferrer noopener"
                  className="bg-white px-6 py-3.5 text-sm font-bold uppercase tracking-[0.07em] text-[var(--ink)] hover:bg-[var(--accent-soft)]">
                  Book an appointment
                </a>
              )}
              <Link href="#services"
                className="border border-white px-6 py-3.5 text-sm font-bold uppercase tracking-[0.07em] hover:bg-white hover:text-[var(--ink)]">
                Services and prices
              </Link>
            </div>
          </div>

          {hasVisitInfo && (
            <div className="border border-[var(--ink)] bg-[var(--surface)] text-[var(--foreground)]">
              <div className="border-b-2 border-[var(--ink)] px-5 py-3">
                <h2 className="text-xl">{SALON.name}</h2>
              </div>
              {hours.length > 0 && (
                <dl className="text-sm">
                  {hours.map(([days, time]) => (
                    <div key={days} className="flex justify-between gap-4 border-b border-[var(--rule)] px-5 py-2">
                      <dt className="font-semibold">{days}</dt>
                      <dd className="text-[var(--muted)]">{time}</dd>
                    </div>
                  ))}
                </dl>
              )}
              {c.phone && (
                <a href={`tel:${c.phone}`} className="flex items-baseline justify-between gap-4 border-b border-[var(--rule)] px-5 py-3 hover:bg-[var(--surface-2)]">
                  <span className="caption">Call</span>
                  <span className="text-2xl font-bold [font-stretch:75%]">{c.phone}</span>
                </a>
              )}
              {c.address.length > 0 && (
                <a href={`https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(c.address.join(', '))}`}
                  target="_blank" rel="noreferrer noopener" className="block px-5 py-3 text-sm hover:bg-[var(--surface-2)]">
                  {c.address.map((line, i) => <div key={i} className="font-semibold">{line}</div>)}
                  <span className="mt-1 inline-block font-semibold text-[var(--accent-strong)] underline">Get directions</span>
                </a>
              )}
            </div>
          )}
        </div>
      </header>

      <main>
        {/* Services and prices: one price menu, sections ruled in ink, two columns on wide screens. */}
        <section id="services" className="mx-auto max-w-5xl scroll-mt-20 px-4 py-16">
          <div className="flex flex-wrap items-end justify-between gap-4 border-b-2 border-[var(--ink)] pb-3">
            <h2 className="text-4xl">Services and prices</h2>
            {c.pricesAsOf && <span className="caption">Prices as of {c.pricesAsOf}</span>}
          </div>
          {c.pricesIntro && <p className="mt-3 max-w-2xl text-[var(--muted)]">{c.pricesIntro}</p>}

          <div className="mt-8 border border-[var(--border)] bg-[var(--surface)] px-5 md:columns-2 md:gap-10 md:px-8">
            {c.priceList.map((sec, si) => (
              <div key={si} className="break-inside-avoid pb-4 pt-6">
                <div className="flex items-baseline justify-between gap-3 border-b border-[var(--ink)] pb-1.5">
                  <h3 className="text-xl font-extrabold uppercase tracking-wide text-[var(--accent-strong)] [font-stretch:75%]">{sec.section}</h3>
                </div>
                {sec.note && <p className="mt-1.5 text-xs text-[var(--muted)]">{sec.note}</p>}
                <ul>
                  {sec.items.map((item, ii) => (
                    <li key={ii} className="flex items-start justify-between gap-4 border-b border-[var(--rule)] py-2.5 last:border-b-0">
                      <div className="min-w-0">
                        <div className="font-semibold leading-snug">{item.name}</div>
                        {item.detail && <div className="text-xs text-[var(--muted)]">{item.detail}</div>}
                      </div>
                      <div className="shrink-0 text-right">
                        {item.prices.map((p, pi) => (
                          <div key={pi} className="whitespace-nowrap leading-snug">
                            {p.label && <span className="mr-1.5 text-xs text-[var(--muted)]">{p.label}</span>}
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

          <div className="mt-6 flex flex-wrap items-center justify-between gap-4">
            <p className="max-w-xl text-xs text-[var(--muted)]">{c.pricesFootnote}</p>
            {c.bookingUrl && (
              <a href={c.bookingUrl} target="_blank" rel="noopener noreferrer" className="btn">Book an appointment</a>
            )}
          </div>
        </section>

        {/* Visit */}
        {(c.visitText || c.instagram || c.facebook || !hasVisitInfo) && (
          <section id="visit" className="scroll-mt-20 border-y border-[var(--border)] bg-[var(--surface)]">
            <div className="mx-auto flex max-w-5xl flex-wrap items-end justify-between gap-6 px-4 py-12">
              <div className="max-w-xl">
                <h2 className="text-3xl">Come see us</h2>
                <p className="mt-2 text-[var(--muted)]">{c.visitText || "Stop by anytime. We'd love to meet you."}</p>
              </div>
              {(c.instagram || c.facebook) && (
                <div className="flex gap-3">
                  {c.instagram && <a href={c.instagram} target="_blank" rel="noreferrer noopener" className="btn-ghost">Instagram</a>}
                  {c.facebook && <a href={c.facebook} target="_blank" rel="noreferrer noopener" className="btn-ghost">Facebook</a>}
                </div>
              )}
            </div>
          </section>
        )}

        {/* Careers */}
        {showCareers && (
          <section className="mx-auto max-w-5xl px-4 py-16">
            <div className="flex flex-wrap items-center justify-between gap-6 border-2 border-[var(--ink)] bg-[var(--surface)] p-8">
              <div className="max-w-xl">
                {c.careersTitle && <h2 className="text-3xl">{c.careersTitle}</h2>}
                {c.careersText && <p className="mt-2 text-[var(--muted)]">{c.careersText}</p>}
              </div>
              <Link href="/apply" className="btn">Apply now</Link>
            </div>
          </section>
        )}
      </main>

      <footer className="bg-[var(--ink)] text-white/80">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-3 px-4 py-6 text-sm">
          <span>© {new Date().getFullYear()} {SALON.name}</span>
          <Link href="/signin" className="hover:underline">Staff sign in</Link>
        </div>
      </footer>
    </>
  );
}
