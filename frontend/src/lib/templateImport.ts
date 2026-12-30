/**
 * Reads a schedule saved from a spreadsheet as a CSV file: a name, then Saturday through
 * Friday, then an optional note. Cells look like "9-5", "2-C" (to close),
 * "10-3r", "RO", or "-" for off. The "r" some shifts end with is ignored.
 */

type Named = { userId: number; name: string };
type ImportedCell = { start: string; end: string; note: string; off?: boolean };

export interface ImportedTemplate {
  /** Everyone found in the file. Their whole row comes from it. */
  people: number[];
  /** By "userId|day", where day 0 is Saturday. */
  cells: Record<string, ImportedCell>;
  notes: Record<number, string>;
  /** Manager on duty's id by day. */
  mods: Record<number, number>;
  /** What couldn't be read, in plain words. */
  problems: string[];
}

const DAYS = ['Saturday', 'Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday'];
const NOTE_COLUMN = 8;
const MAX_NOTE = 500;

/** Rows of cells, split on commas, or on tabs if the file uses those. Cells with a comma or line break are quoted. */
function toRows(text: string): string[][] {
  const separator = text.includes('\t') ? '\t' : ',';
  const rows: string[][] = [[]];
  let cell = '';
  let quoted = false;
  const endCell = () => { rows[rows.length - 1].push(cell.replace(/\s+/g, ' ').trim()); cell = ''; };
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (quoted) {
      if (ch !== '"') cell += ch;
      else if (text[i + 1] === '"') { cell += '"'; i++; } else quoted = false;
    } else if (ch === '"' && !cell) quoted = true;
    else if (ch === separator) endCell();
    else if (ch === '\n') { endCell(); rows.push([]); } else if (ch !== '\r') cell += ch;
  }
  endCell();
  return rows;
}

/** The one person this short name means, or null if it's nobody or could be two people. */
function findPerson(short: string, people: Named[]): Named | null {
  const want = short.toLowerCase();
  const first = (p: Named) => p.name.toLowerCase().split(' ')[0];
  const initials = (p: Named) => p.name.toLowerCase().split(' ').map((w) => w[0]).join('');
  const tests: ((p: Named) => boolean)[] = [
    (p) => p.name.toLowerCase() === want,
    (p) => first(p) === want,
    (p) => want.length > 2 && p.name.toLowerCase().startsWith(want),
    (p) => want.length === 2 && initials(p) === want,
  ];
  for (const test of tests) {
    const found = people.filter(test);
    if (found.length) return found.length === 1 ? found[0] : null;
  }
  return null;
}

const time = (minutes: number) => `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;

const MONTHS = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];

/** Excel turns a typed "10-3" into the date "3-Oct". Turn it back. */
function undoDate(text: string) {
  const m = /^(\d{1,2})-([a-z]{3})$/i.exec(text);
  const month = m ? MONTHS.indexOf(m[2].toLowerCase()) + 1 : 0;
  return m && month ? `${month}-${m[1]}` : text;
}

/** "1:30-Cr" → 13:30 to closing. Starts from 1 to 7 are afternoon. Null if it isn't a shift. */
function readShift(cell: string, close: string): ImportedCell | null {
  const text = undoDate(cell);
  const m = /^(\d{1,2})(?::([0-5]\d))?\s*[-–\uFFFD]\s*(?:c|(\d{1,2})(?::([0-5]\d))?)\s*r?$/i.exec(text);
  if (!m) return null;
  const hour = Number(m[1]);
  if (hour < 1 || hour > 12 || (m[3] && (Number(m[3]) < 1 || Number(m[3]) > 12))) return null;
  const start = (hour < 8 ? hour + 12 : hour) * 60 + Number(m[2] ?? 0);
  if (!m[3]) return time(start) < close ? { start: time(start), end: close, note: '' } : null;
  let end = (Number(m[3]) % 12) * 60 + Number(m[4] ?? 0);
  if (end <= start) end += 12 * 60;
  return end > start ? { start: time(start), end: time(end), note: '' } : null;
}

/** `closes` is each day's closing time, Saturday first. */
export function readTemplateFile(text: string, staff: Named[], modChoices: Named[], closes: string[]): ImportedTemplate {
  const out: ImportedTemplate = { people: [], cells: {}, notes: {}, mods: {}, problems: [] };
  const modNames: Record<number, string> = {};
  for (const row of toRows(text)) {
    const [name, ...rest] = row;
    const days = DAYS.map((_, i) => rest[i] ?? '');
    const note = row.slice(NOTE_COLUMN).filter(Boolean).join(' ');
    // Blank lines, heading rows, and names with nothing next to them.
    if (!name || /^sat/i.test(days[0]) || (days.every((d) => !d) && !note)) continue;

    if (/^mod$/i.test(name)) {
      days.forEach((who, day) => {
        if (!who || who === '-') return;
        if (modNames[day]) {
          if (modNames[day].toLowerCase() !== who.toLowerCase()) {
            out.problems.push(`${DAYS[day]} lists two managers on duty, ${modNames[day]} and ${who}. ${modNames[day]} was used.`);
          }
          return;
        }
        modNames[day] = who;
        const person = findPerson(who, modChoices);
        if (person) out.mods[day] = person.userId;
        else out.problems.push(`${who} (${DAYS[day]} manager on duty) isn't someone who can be picked as MOD.`);
      });
      continue;
    }

    const person = findPerson(name, staff);
    if (!person) {
      out.problems.push(`${name} doesn't match one person on the schedule.`);
      continue;
    }
    if (out.people.includes(person.userId)) {
      out.problems.push(`${name} is listed twice. The first row was used.`);
      continue;
    }
    out.people.push(person.userId);
    const notes = note ? [note] : [];
    days.forEach((cell, day) => {
      // "10-4r/RO" means one or the other: use the first and say so in the note.
      const [first, ...others] = cell.split('/').map((c) => c.trim());
      if (!first || first === '-' || /^off$/i.test(first)) return;
      const shift = /^ro$/i.test(first) ? { start: '', end: '', note: '', off: true } : readShift(first, closes[day]);
      if (!shift) {
        out.problems.push(`Couldn't read "${cell}" for ${name} on ${DAYS[day]}.`);
        return;
      }
      out.cells[`${person.userId}|${day}`] = shift;
      if (others.length) notes.push(`${DAYS[day]} is ${[first, ...others].join(' or ')}`);
    });
    if (notes.length) out.notes[person.userId] = notes.join('; ').slice(0, MAX_NOTE);
  }
  return out;
}
