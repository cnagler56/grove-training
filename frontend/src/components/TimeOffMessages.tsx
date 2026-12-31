import type { TimeOffRequest } from '@/src/lib/api';
import { longDayLabel } from '@/src/lib/schedule';

/** The whole conversation on a time off request, oldest first, a bubble each. Your side is on the right. */
export default function TimeOffMessages({ r, own = false }: { r: TimeOffRequest; own?: boolean }) {
  // The site can go live a few minutes before the server does.
  const messages = r.messages ?? [];
  if (messages.length === 0) return null;
  return (
    <ul className="basis-full space-y-2" aria-label="Messages">
      {messages.map((m, i) => {
        const right = m.fromEmployee === own;
        return (
          <li key={i} className={`flex ${right ? 'justify-end' : 'justify-start'}`}>
            <div className={`max-w-[85%] rounded-2xl px-4 py-2 ${right ? 'rounded-br-sm bg-[var(--accent-soft)]' : 'rounded-bl-sm bg-[var(--surface-2)]'}`}>
              <div className="text-xs">
                <b>{m.mine ? 'You' : m.author}</b>
                {m.at && <span className="ml-2 opacity-60">{longDayLabel(m.at.slice(0, 10))}</span>}
              </div>
              {m.text && <div className="whitespace-pre-line break-words">{m.text}</div>}
              {m.datesChange && <div className="text-xs font-semibold opacity-80">{m.datesChange}</div>}
            </div>
          </li>
        );
      })}
    </ul>
  );
}
