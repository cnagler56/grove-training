import type { UserRole } from './roles';

/** Stylist new hire checklists. The items themselves come from the server (NewHireChecklistItems.java). */
export interface ChecklistRow {
  userId: number;
  name: string;
  role: UserRole;
  done: number;
  total: number;
  startedAt: string;
}

export interface Checklists {
  started: ChecklistRow[];
  notStarted: { userId: number; name: string; role: UserRole }[];
}

export interface ChecklistSection {
  title: string;
  /** Empty = one box per item. Otherwise one box per column, with keys like "cut.fade:training". */
  columns: { key: string; label: string }[];
  items: { key: string; label: string; sub: boolean }[];
}

export interface ChecklistMark {
  /** Who checked it, or for onboarding's own items, how it got done. */
  by: string | null;
  at: string;
  auto: boolean;
}

export interface Checklist {
  userId: number;
  name: string;
  role: UserRole;
  started: boolean;
  sections: ChecklistSection[];
  marks: Record<string, ChecklistMark>;
  done: number;
  total: number;
  classes: string | null;
  notes: string | null;
}

/** Every box in a section. */
export const boxKeys = (s: ChecklistSection): string[] =>
  s.items.flatMap((i) => (s.columns.length ? s.columns.map((c) => `${i.key}:${c.key}`) : [i.key]));
