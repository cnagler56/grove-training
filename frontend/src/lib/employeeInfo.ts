/**
 * The questions on the onboarding forms, from the salon's "Personal and Payroll Information"
 * sheet and "My Favorite Things" form. Field names must match backend EmployeeInfoFields.java,
 * which decides what's actually required.
 */
export type InfoSection = 'PERSONAL' | 'EMERGENCY' | 'FAVORITES' | 'HIRING';
export type InfoValues = Record<string, string>;
export type InfoStatus = 'NOT_ASKED' | 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETE';

export interface EmployeeInfo {
  userId: number;
  name: string;
  email: string;
  role: import('./roles').UserRole;
  active: boolean;
  status: InfoStatus;
  /** Sections the viewer may not see are null. */
  personal: InfoValues | null;
  /** Last four digits of each ID number on file ('' = on file, too short to show any). */
  idsLast4: InfoValues | null;
  emergency: InfoValues | null;
  favorites: InfoValues | null;
  /** Owner's side only; employees get `terms`. */
  hiring: InfoValues | null;
  personalDone: boolean;
  emergencyDone: boolean;
  favoritesDone: boolean;
  ssnRequired: boolean;
  /** False until EMPLOYEE_INFO_KEY is set on the server. */
  idsReady: boolean;
  idsStored: boolean;
  enteredInAdpAt: string | null;
  idViews: { field: string; viewedBy: string; viewedAt: string }[] | null;
  termsWaiting: boolean;
  termsChanged: boolean;
  termsVersion: string | null;
  terms: InfoValues | null;
  signature: { name: string; signedAt: string; terms: InfoValues } | null;
  invitePending: boolean;
  inviteExpiresAt: string | null;
  canEdit: boolean;
}

export interface EmployeeInfoRow {
  userId: number;
  name: string;
  role: import('./roles').UserRole;
  status: InfoStatus;
  invitePending: boolean;
  termsWaiting: boolean;
  /** Full ID numbers are waiting to go into ADP (only for people who may see them). */
  idsStored: boolean;
}

export interface EmployeeInfoPeople {
  people: EmployeeInfoRow[];
  idsReady: boolean;
  canEdit: boolean;
}

/** `path` holds the private link's code; the server only ever gives it out once. */
export interface Invite {
  path: string;
  expiresAt: string;
  emailed: boolean;
  canEmail: boolean;
}

export type FieldKind = 'text' | 'long' | 'yesno' | 'date' | 'phone' | 'money' | 'id';
export interface FieldDef {
  name: string;
  label: string;
  kind?: FieldKind;
  required?: boolean;
  hint?: string;
  autoComplete?: string;
  /** Takes the whole row. */
  wide?: boolean;
}

export const PERSONAL_FIELDS: FieldDef[] = [
  { name: 'firstName', label: 'First name', required: true, autoComplete: 'given-name' },
  { name: 'middleName', label: 'Middle name (optional)', autoComplete: 'additional-name' },
  { name: 'lastName', label: 'Last name', required: true, autoComplete: 'family-name' },
  { name: 'phone', label: 'Phone', kind: 'phone', required: true, autoComplete: 'tel' },
  { name: 'address', label: 'Home address', required: true, wide: true, hint: 'Street, apartment, city, state, and ZIP', autoComplete: 'street-address' },
  { name: 'county', label: 'County', required: true, hint: 'The county you live in, like Hennepin' },
  { name: 'birthday', label: 'Birthday', kind: 'date', required: true },
  { name: 'gender', label: 'Gender (optional)' },
  { name: 'citizenship', label: 'Citizenship (optional)' },
  { name: 'cosmetologyLicense', label: 'Cosmetology license number', hint: 'If you have one' },
];

export const ID_FIELDS: FieldDef[] = [
  { name: 'ssn', label: 'Social Security number', kind: 'id' },
  { name: 'passport', label: 'Passport number (optional)', kind: 'id' },
  { name: 'driversLicense', label: "Driver's license or state ID number (optional)", kind: 'id' },
];

export const EMERGENCY_FIELDS: FieldDef[] = [
  { name: 'name', label: 'Name', required: true },
  { name: 'relationship', label: 'Relationship', required: true, hint: 'Like mother, partner, or friend' },
  { name: 'phone', label: 'Phone', kind: 'phone', required: true },
  { name: 'phone2', label: 'Second phone (optional)', kind: 'phone' },
  { name: 'address', label: 'Address (optional)', wide: true },
];

export const FAVORITE_FIELDS: FieldDef[] = [
  { name: 'shirtSize', label: 'Shirt size', required: true },
  { name: 'color', label: 'Color' },
  { name: 'sportsTeam', label: 'Sports team' },
  { name: 'snack', label: 'Snack' },
  { name: 'restaurant', label: 'Restaurant' },
  { name: 'indulgence', label: 'Indulgence' },
  { name: 'drink', label: 'Drink' },
  { name: 'food', label: 'Food' },
  { name: 'holiday', label: 'Holiday' },
  { name: 'scent', label: 'Scent' },
  { name: 'hobby', label: 'Hobby' },
  { name: 'store', label: 'Store' },
  { name: 'giftCards', label: 'Gift cards' },
  { name: 'flower', label: 'Flower or plant' },
  { name: 'candy', label: 'Candy' },
];

export const LIKE_FIELDS: FieldDef[] = [
  ['coffee', 'Coffee'], ['tea', 'Tea'], ['books', 'Books'], ['candles', 'Candles'], ['blankets', 'Blankets'],
  ['homeDecor', 'Home decor'], ['bodyLotion', 'Body lotion'], ['movies', 'Movies'], ['chocolate', 'Chocolate'],
  ['allergies', 'Allergies (optional)'],
].map(([name, label]) => ({ name, label, kind: 'yesno' }));

export const ALLERGY_FIELD: FieldDef = { name: 'allergyList', label: 'What are you allergic to?', wide: true };

export const ABOUT_FIELDS: FieldDef[] = [
  ['happiestWhen', "I'm happiest when"], ['rechargeBy', 'I recharge by'], ['workBest', 'I work best when/with'],
  ['rewardedBy', 'I like to be rewarded by'], ['dislikes', 'Dislikes'], ['needMoreOf', 'Need more of'], ['dontNeed', "Don't need"],
].map(([name, label]) => ({ name, label, wide: true }));

/** The "Manager Complete" half of the sheet. */
export const HIRING_FIELDS: FieldDef[] = [
  { name: 'startDate', label: 'Start date', kind: 'date', required: true },
  { name: 'position', label: 'Salon and position (non-exempt)', required: true },
  { name: 'hoursPerWeek', label: 'Hours per week' },
  { name: 'firstCheckDate', label: 'First check date', kind: 'date', hint: 'Every other Friday' },
  { name: 'payRate', label: 'Guaranteed pay rate per hour', kind: 'money', required: true },
  { name: 'schedule', label: 'Schedule considerations', kind: 'long', wide: true, hint: 'The employee sees this.' },
  { name: 'sickTime', label: 'Earned sick and safe time', kind: 'long', wide: true },
  { name: 'allowances', label: 'Allowances (meals, lodging)', kind: 'long', wide: true },
  { name: 'deductions', label: 'Deductions', kind: 'long', wide: true },
];

/** Never shown to the employee. */
export const HIRING_PRIVATE_FIELDS: FieldDef[] = [
  { name: 'leadFrom', label: 'Lead from' },
  { name: 'interviewedBy', label: 'Interviewed by' },
];

/** What the salon's sheet already says for everyone. */
export const HIRING_DEFAULTS: InfoValues = {
  sickTime: 'Earn 1 hour for every 30 hours worked, up to 48 hours a year. Minnesota Paid Leave.',
  allowances: 'None',
  deductions: 'Optional Life, AD&D, Dental, and Vision if taken by the employee (working 20 hours or more).',
};

/** The hiring terms as the employee reads them, in order. */
export const TERM_LABELS: [string, string][] = [
  ['startDate', 'Start date'], ['position', 'Position'], ['hoursPerWeek', 'Hours per week'], ['payRate', 'Guaranteed pay rate'],
  ['overtime', 'Overtime'], ['payday', 'Payday'], ['firstCheckDate', 'First check date'], ['sickTime', 'Earned sick and safe time'],
  ['allowances', 'Allowances'], ['deductions', 'Deductions'], ['schedule', 'Schedule considerations'],
];

export const STATUS_LABEL: Record<InfoStatus, string> = {
  NOT_ASKED: 'Not asked yet', NOT_STARTED: 'Not started', IN_PROGRESS: 'In progress', COMPLETE: 'Complete',
};
