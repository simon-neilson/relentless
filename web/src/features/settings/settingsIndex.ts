// Search settings on the web (FR-SET-08, FR-SET-10): the categories, the web's own places, the
// server's settings and your own things, matched as on the phone. It runs in the browser: what's
// typed is never sent, logged or kept.

import type { Setting } from './data';

/** A category of settings, by its name in the server's list. */
export type CategoryId =
  'details' | 'coach' | 'notifications' | 'training' | 'devices' | 'privacy' | 'money' | 'help';

export interface SettingsCategory {
  id: CategoryId;
  label: string;
}

/**
 * The categories the web shows beside Settings, in the phone's order (FR-SET-10). Notifications
 * has nothing on the web, and Money keeps its own place in the sidebar.
 */
export const WEB_CATEGORIES: SettingsCategory[] = [
  { id: 'details', label: 'Your details' },
  { id: 'coach', label: 'Coach & AI' },
  { id: 'training', label: 'Sessions & training' },
  { id: 'devices', label: 'Apps & devices' },
  { id: 'privacy', label: 'Privacy & security' },
  { id: 'help', label: 'Help & advanced' },
];

/** Every category's name, for where a server setting lives. */
export const CATEGORY_LABELS: Record<CategoryId, string> = {
  details: 'Your details',
  coach: 'Coach & AI',
  notifications: 'Notifications',
  training: 'Sessions & training',
  devices: 'Apps & devices',
  privacy: 'Privacy & security',
  money: 'Money',
  help: 'Help & advanced',
};

/** Where a category of Settings is, landing on [at] when given. */
export function settingsPath(category: CategoryId, at?: string): string {
  const params = new URLSearchParams({ c: category });
  if (at) params.set('at', at);
  return `/you/settings?${params.toString()}`;
}

/**
 * A control or card on the web's Settings that isn't a server setting: the web's declarative list
 * for search. Every anchor must be on the page (a test checks).
 */
export interface Place {
  anchor: string;
  category: CategoryId;
  name: string;
  also: string[];
  description?: string;
  /** Hidden for a demo account (FR-ACC-12). */
  notInDemo?: boolean;
}

export const WEB_PLACES: Place[] = [
  { anchor: 'details.name', category: 'details', name: 'Name', also: ['preferred name', 'what to call me'] },
  {
    anchor: 'details.units',
    category: 'details',
    name: 'Units',
    also: ['metric', 'imperial', 'centimetres', 'feet'],
  },
  {
    anchor: 'details.gymWeight',
    category: 'details',
    name: 'Gym weights',
    also: ['pounds', 'kilograms', 'lb', 'kg', 'plates'],
  },
  {
    anchor: 'details.bodyWeight',
    category: 'details',
    name: 'Body weight',
    also: ['pounds', 'kilograms', 'lb', 'kg', 'stone', 'weigh-in'],
  },
  {
    anchor: 'details.weekStart',
    category: 'details',
    name: 'Week starts on',
    also: ['first day of the week', 'monday', 'sunday'],
  },
  {
    anchor: 'details.timezone',
    category: 'details',
    name: 'Time zone',
    also: ['timezone', 'clock', 'travel'],
  },
  { anchor: 'details.height', category: 'details', name: 'Height', also: ['tall', 'centimetres', 'cm'] },
  { anchor: 'details.dob', category: 'details', name: 'Date of birth', also: ['birthday', 'age'] },
  { anchor: 'details.sex', category: 'details', name: 'Sex', also: ['gender', 'female', 'male'] },
  {
    anchor: 'menu',
    category: 'training',
    name: 'In the menu',
    also: ['sidebar', 'imports', 'money', 'show', 'hide', 'navigation'],
    description: 'Add Imports or Money to the menu',
  },
  {
    anchor: 'ownAi',
    category: 'coach',
    name: 'Your own AI',
    also: ['api key', 'model', 'provider', 'bring your own'],
    notInDemo: true,
  },
  {
    anchor: 'whatsComingIn',
    category: 'devices',
    name: 'What’s coming in',
    also: ['key metrics', 'sleep', 'heart rate', 'missing data', 'health connect', 'sources'],
  },
  {
    anchor: 'calendarFeeds',
    category: 'devices',
    name: 'Calendar feeds',
    also: ['calendar', 'ical', 'ics', 'school', 'events'],
    notInDemo: true,
  },
  {
    anchor: 'yourKey',
    category: 'privacy',
    name: 'Your key',
    also: ['encryption', 'private', 'recovery'],
    notInDemo: true,
  },
  {
    anchor: 'signedInDevices',
    category: 'privacy',
    name: 'Signed-in devices',
    also: ['sign out everywhere', 'sessions', 'browsers', 'logged in'],
    notInDemo: true,
  },
  {
    anchor: 'sharing',
    category: 'privacy',
    name: 'Sharing',
    also: ['trainer', 'coach', 'manager', 'physio', 'people'],
    notInDemo: true,
  },
  {
    anchor: 'export',
    category: 'privacy',
    name: 'Download all your data',
    also: ['export', 'backup', 'copy of my data', 'your data'],
  },
  {
    anchor: 'everySetting',
    category: 'help',
    name: 'Every setting',
    also: ['all settings', 'advanced settings', 'engine'],
  },
];

/** Known misses, answered with no place: (name, also-called, answer). */
const ANSWERS: { id: string; name: string; also: string[]; answer: string }[] = [
  {
    id: 'answer.darkMode',
    name: 'Dark mode',
    also: ['theme', 'light mode', 'night mode', 'colours'],
    answer: 'Relentless is always dark, so there’s nothing to switch.',
  },
  {
    id: 'answer.reminders',
    name: 'Reminders',
    also: ['notifications', 'alerts', 'quiet hours'],
    answer: 'Reminders and notifications are set on the phone, under Notifications.',
  },
];

/** Something Search settings can find. */
export interface SettingsEntry {
  id: string;
  name: string;
  /** Where it lives: "Privacy & security", "Help & advanced › Every setting". */
  place: string;
  also: string[];
  description?: string;
  /** Where it opens, with `at` its anchor; absent for an answer. */
  path?: string;
  /** Its value now, where loaded. */
  value?: string;
  everyday: boolean;
  /** An answer with no place. */
  answer?: string;
}

/** One of your own things with settings, by its own name (FR-SET-08). */
export interface OwnThing {
  id: string;
  name: string;
  place: string;
  path: string;
}

/** A setting's description without its spec references. */
export function plainText(text: string | undefined): string {
  return (text ?? '').replace(/\s*\((?:FR-|SPEC|§|Appendix|D\d)[^)]*\)/g, '').trim();
}

/** Whether a server setting means something on the web. */
export function onWeb(setting: Setting): boolean {
  return !setting.clients?.length || setting.clients.includes('WEB');
}

/** The web's everyday settings in [category], listed under More on its page (FR-SET-09). */
export function moreSettings(all: Setting[], category: CategoryId): Setting[] {
  return all.filter((s) => s.level === 'EVERYDAY' && onWeb(s) && s.category?.toLowerCase() === category);
}

/** The web's advanced settings, for Every setting. */
export function advancedSettings(all: Setting[]): Setting[] {
  return all.filter((s) => s.level !== 'EVERYDAY' && onWeb(s));
}

/** Everything Search settings finds on the web, for this person now. */
export function buildIndex({
  settings,
  demo,
  own = [],
  valueOf,
}: {
  settings: Setting[];
  demo: boolean;
  own?: OwnThing[];
  valueOf: (setting: Setting) => string;
}): SettingsEntry[] {
  const shown = new Set<string>(WEB_CATEGORIES.map((c) => c.id));
  return [
    ...WEB_CATEGORIES.map((c): SettingsEntry => ({
      id: `category.${c.id}`,
      name: c.label,
      place: 'Settings',
      also: [],
      path: settingsPath(c.id),
      everyday: true,
    })),
    ...WEB_PLACES.filter((p) => !(demo && p.notInDemo)).map((p): SettingsEntry => ({
      id: `place.${p.anchor}`,
      name: p.name,
      place: CATEGORY_LABELS[p.category],
      also: p.also,
      description: p.description,
      path: settingsPath(p.category, p.anchor),
      everyday: true,
    })),
    ...settings
      .filter((s) => onWeb(s) && s.key && s.category)
      .flatMap((s): SettingsEntry[] => {
        const category = s.category!.toLowerCase() as CategoryId;
        const everyday = s.level === 'EVERYDAY';
        if (everyday && !shown.has(category)) return [];
        return [
          {
            id: `setting.${s.key}`,
            name: s.title ?? s.key!,
            place: everyday ? `${CATEGORY_LABELS[category]} › More` : 'Help & advanced › Every setting',
            also: s.also ?? [],
            description: plainText(s.description),
            path: everyday
              ? settingsPath(category, `setting.${s.key}`)
              : settingsPath('help', `setting.${s.key}`),
            value: valueOf(s),
            everyday,
          },
        ];
      }),
    ...own.map((t): SettingsEntry => ({ ...t, also: [], everyday: true })),
    ...ANSWERS.map((a): SettingsEntry => ({ ...a, place: 'Help & advanced', everyday: true })),
  ];
}

/** A found entry: its tier (0 the name starts with the words … 4 the description) and how. */
export interface SettingsHit {
  entry: SettingsEntry;
  tier: number;
  /** The also-called phrase that matched, when the name didn't. */
  alsoWord?: string;
}

export const MAX_RESULTS = 20;

const ACCENTS: Record<string, string> = { ß: 'ss', æ: 'ae', œ: 'oe', ø: 'o' };

/** Lower case, accents dropped, "&" as "and", split on anything that isn't a letter or digit. */
export function searchWords(text: string): string[] {
  return text
    .toLowerCase()
    .replace(/&/g, ' and ')
    .replace(/[’']/g, '')
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/[ßæœø]/g, (c) => ACCENTS[c] ?? c)
    .split(/[^a-z0-9]+/)
    .filter(Boolean);
}

/** Whether [a] and [b] are within one wrong, missing or extra letter. */
function withinOne(a: string, b: string): boolean {
  if (Math.abs(a.length - b.length) > 1) return false;
  let i = 0;
  let j = 0;
  let edits = 0;
  while (i < a.length && j < b.length) {
    if (a[i] === b[j]) {
      i++;
      j++;
      continue;
    }
    if (++edits > 1) return false;
    if (a.length > b.length) i++;
    else if (b.length > a.length) j++;
    else {
      i++;
      j++;
    }
  }
  return edits + (a.length - i) + (b.length - j) <= 1;
}

function nearPrefix(word: string, target: string): boolean {
  for (const length of [word.length - 1, word.length, word.length + 1]) {
    if (length < 1 || length > target.length) continue;
    if (withinOne(word, target.slice(0, length))) return true;
  }
  return false;
}

/**
 * Search's matching (FR-SET-08): every typed word must start a word in the name, also-called words,
 * place or description; from four letters, one wrong, missing or extra letter is forgiven in names
 * and also-called words. Name matches first, then also-called, place and description; ties go to
 * everyday, then the shorter name. At most twenty.
 */
export function searchEntries(entries: SettingsEntry[], query: string, limit = MAX_RESULTS): SettingsHit[] {
  const words = searchWords(query);
  if (!words.length) return [];
  const hits: SettingsHit[] = [];
  for (const entry of entries) {
    const name = searchWords(entry.name);
    const also = entry.also.map(searchWords);
    const place = searchWords(entry.place);
    const description = searchWords(entry.description ?? '');
    let worst = 0;
    let alsoWord: string | undefined;
    let matched = true;
    for (const [i, word] of words.entries()) {
      const starts = (w: string) => w.startsWith(word);
      const near = (w: string) => word.length >= 4 && nearPrefix(word, w);
      let tier: number;
      let alsoIndex = -1;
      if (name.some(starts)) tier = i === 0 && name[0]?.startsWith(word) ? 0 : 1;
      else if ((alsoIndex = also.findIndex((a) => a.some(starts))) >= 0) tier = 2;
      else if (place.some(starts)) tier = 3;
      else if (description.some(starts)) tier = 4;
      else if (name.some(near)) tier = 1;
      else if ((alsoIndex = also.findIndex((a) => a.some(near))) >= 0) tier = 2;
      else {
        matched = false;
        break;
      }
      if (alsoIndex >= 0) alsoWord ??= entry.also[alsoIndex];
      worst = Math.max(worst, tier);
    }
    if (matched) hits.push({ entry, tier: worst, alsoWord: worst === 2 ? alsoWord : undefined });
  }
  hits.sort(
    (a, b) =>
      a.tier - b.tier ||
      Number(b.entry.everyday) - Number(a.entry.everyday) ||
      a.entry.name.length - b.entry.name.length,
  );
  return hits.slice(0, limit);
}
