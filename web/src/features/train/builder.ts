// The block builder's state (FR-TRN-04 to FR-TRN-06, FR-TRN-23, FR-TRN-24), as the phone keeps it:
// nothing is saved until Save block. Kept apart from the screen so the rules can be tested.

import type { components } from '../../api/schema';
import type { BlockItem } from '../../api/types';

type Schemas = components['schemas'];
export type SaveBlockRequest = Schemas['SaveBlockRequest'];
export type BlockDraft = Schemas['BlockDraft'];
export type ExerciseItem = Schemas['ExerciseItem'];

export const MAX_SESSIONS = 7;
export const MAX_EXERCISES = 30;
export const MAX_WEEKS = 12;
export const MAX_SETS = 6;
export const NAME_LENGTH = 60;
export const SESSION_NAME_LENGTH = 40;
export const NEW_BLOCK_NAME = 'New block';

export interface BuilderItem {
  /** This screen's own key for the row, stable while it moves. */
  key: string;
  /** The saved row's id; none for a new row or a copy. */
  id?: string;
  exerciseId: string;
  name: string;
  /** The exercise's own rest, used when [rest] is null. */
  defaultRest: number;
  sets: number;
  repMin: number;
  repMax: number;
  /** Null for the exercise's default. */
  rest: number | null;
  startLoad: number | null;
  superset: boolean;
  /** "Rest after each set": the default for its sets' Rest tick (FR-TRN-05). */
  restAfter: boolean;
  notes: string;
}

export interface BuilderSession {
  key: string;
  id?: string;
  name: string;
  items: BuilderItem[];
}

export interface BuilderState {
  blockId: string | null;
  name: string;
  /** Until you name it, a new block is named after its sessions. */
  nameTouched: boolean;
  weeks: number;
  sessions: BuilderSession[];
  copiedFrom: string | null;
  copiedFromName: string | null;
  /** For a new block while another runs: end that one and start this today. */
  startNow: boolean;
  /** Rows copied, to paste into a session. */
  clipboard: BuilderItem[];
  dirty: boolean;
}

let counter = 0;
export const newKey = () => `k${++counter}`;

export const sessionName = (n: number) => `Session ${n}`;

export function emptyState(): BuilderState {
  return {
    blockId: null,
    name: NEW_BLOCK_NAME,
    nameTouched: false,
    weeks: 4,
    sessions: [{ key: newKey(), name: sessionName(1), items: [] }],
    copiedFrom: null,
    copiedFromName: null,
    startNow: true,
    clipboard: [],
    dirty: false,
  };
}

/** A saved block, to edit; or as a copy, whose rows carry no ids so saving makes new ones. */
export function fromBlock(
  block: BlockItem,
  library: Map<string, ExerciseItem>,
  asCopy = false,
): BuilderState {
  const sessions = (block.sessions ?? []).map((s) => ({
    key: newKey(),
    id: asCopy ? undefined : s.id,
    name: s.name ?? '',
    items: (s.exercises ?? []).map((e) => ({
      key: newKey(),
      id: asCopy ? undefined : e.id,
      exerciseId: e.exerciseId ?? '',
      name: e.exerciseName ?? '',
      defaultRest: library.get(e.exerciseId ?? '')?.defaultRestSeconds ?? e.restSeconds ?? 90,
      sets: e.sets ?? 3,
      repMin: e.repMin ?? 8,
      repMax: e.repMax ?? 12,
      rest: e.restIsDefault ? null : (e.restSeconds ?? null),
      startLoad: e.startLoad ?? null,
      superset: e.supersetWithNext ?? false,
      restAfter: e.restAfter ?? true,
      notes: e.notes ?? '',
    })),
  }));
  return {
    ...emptyState(),
    blockId: asCopy ? null : (block.id ?? null),
    name: asCopy ? copyName(block.name ?? NEW_BLOCK_NAME) : (block.name ?? ''),
    nameTouched: true,
    weeks: block.weeks ?? 4,
    sessions: sessions.length ? sessions : emptyState().sessions,
    copiedFrom: asCopy ? (block.id ?? null) : (block.copiedFromBlockId ?? null),
    copiedFromName: asCopy ? (block.name ?? null) : null,
    dirty: asCopy,
  };
}

/** A split's or the coach's draft, named after it. */
export function fromDraft(draft: BlockDraft, fallbackName: string): BuilderState {
  const sessions = (draft.sessions ?? []).map((s) => ({
    key: newKey(),
    name: s.name ?? '',
    items: (s.exercises ?? []).map((e) => ({
      key: newKey(),
      exerciseId: e.exerciseId ?? '',
      name: e.exerciseName ?? '',
      defaultRest: e.defaultRestSeconds ?? 90,
      sets: e.sets ?? 3,
      repMin: e.repMin ?? 8,
      repMax: e.repMax ?? 12,
      rest: e.restSeconds ?? null,
      startLoad: null,
      superset: false,
      restAfter: true,
      notes: '',
    })),
  }));
  return {
    ...emptyState(),
    name: (draft.name ?? fallbackName).slice(0, NAME_LENGTH),
    nameTouched: true,
    weeks: draft.weeks ?? 4,
    sessions: sessions.length ? sessions : emptyState().sessions,
    dirty: true,
  };
}

/** A copy's name: "Block 2", or the next number when it already ends in one ("Block 4" makes "Block 5"). */
export function copyName(name: string): string {
  const numbered = /^(.*\S) (\d+)$/.exec(name.trim());
  const base = numbered ? numbered[1]! : name.trim();
  const suffix = ` ${numbered ? Number(numbered[2]) + 1 : 2}`;
  const room = NAME_LENGTH - suffix.length;
  return `${base.length > room ? base.slice(0, room).trimEnd() : base}${suffix}`;
}

export type Where = { session: string; index: number };

export type Action =
  | { type: 'load'; state: BuilderState }
  | { type: 'name'; name: string }
  | { type: 'weeks'; weeks: number }
  | { type: 'startNow'; on: boolean }
  | { type: 'addSession' }
  | { type: 'renameSession'; session: string; name: string }
  | { type: 'removeSession'; session: string }
  | { type: 'duplicateSession'; session: string }
  | { type: 'moveSession'; session: string; by: -1 | 1 }
  | { type: 'addExercise'; exercise: ExerciseItem; to: Where }
  | { type: 'update'; session: string; item: string; patch: Partial<BuilderItem> }
  | { type: 'remove'; session: string; item: string }
  | { type: 'move'; session: string; item: string; to: Where }
  | { type: 'copy'; session: string; items: string[] }
  | { type: 'paste'; session: string }
  | { type: 'copyAsNew' }
  | { type: 'saved' };

export function reduce(state: BuilderState, action: Action): BuilderState {
  const next = apply(state, action);
  if (next === state) return state;
  const clean = action.type === 'load' || action.type === 'saved' || action.type === 'copy';
  return followSessions({ ...next, dirty: clean ? next.dirty : true });
}

type Act<T extends Action['type']> = Extract<Action, { type: T }>;

function apply(state: BuilderState, action: Action): BuilderState {
  switch (action.type) {
    case 'load':
      return action.state;
    case 'saved':
      return { ...state, dirty: false };
    case 'name':
      return { ...state, name: action.name.slice(0, NAME_LENGTH), nameTouched: true };
    case 'weeks':
      return { ...state, weeks: clamp(Math.round(action.weeks), 1, MAX_WEEKS) };
    case 'startNow':
      return { ...state, startNow: action.on };
    case 'addSession':
      return addSession(state);
    case 'renameSession':
      return withSession(state, action.session, (s) => ({
        ...s,
        name: action.name.slice(0, SESSION_NAME_LENGTH),
      }));
    case 'removeSession':
      return removeSession(state, action);
    case 'duplicateSession':
      return duplicateSession(state, action);
    case 'moveSession':
      return moveSession(state, action);
    case 'addExercise':
      return addExercise(state, action);
    case 'update':
      return withSession(state, action.session, (s) => ({
        ...s,
        items: s.items.map((item) => (item.key === action.item ? tidy({ ...item, ...action.patch }) : item)),
      }));
    case 'remove':
      return withSession(state, action.session, (s) => ({
        ...s,
        items: s.items.filter((i) => i.key !== action.item),
      }));
    case 'move':
      return moveItem(state, action);
    case 'copy': {
      const from = state.sessions.find((s) => s.key === action.session);
      const picked = from?.items.filter((i) => action.items.includes(i.key)) ?? [];
      return picked.length ? { ...state, clipboard: picked } : state;
    }
    case 'paste':
      return paste(state, action);
    case 'copyAsNew':
      return copyAsNew(state);
  }
}

/** [state] with the session [key] changed. */
function withSession(
  state: BuilderState,
  key: string,
  change: (s: BuilderSession) => BuilderSession,
): BuilderState {
  return { ...state, sessions: state.sessions.map((s) => (s.key === key ? change(s) : s)) };
}

function addSession(state: BuilderState): BuilderState {
  const sessions = state.sessions;
  if (sessions.length >= MAX_SESSIONS) return state;
  return {
    ...state,
    sessions: [...sessions, { key: newKey(), name: sessionName(sessions.length + 1), items: [] }],
  };
}

/** Removing the last session leaves an empty one. */
function removeSession(state: BuilderState, action: Act<'removeSession'>): BuilderState {
  const left = state.sessions.filter((s) => s.key !== action.session);
  return { ...state, sessions: left.length ? left : emptyState().sessions };
}

/** A copy goes right after the session, as new rows. */
function duplicateSession(state: BuilderState, action: Act<'duplicateSession'>): BuilderState {
  const sessions = state.sessions;
  if (sessions.length >= MAX_SESSIONS) return state;
  const index = sessions.findIndex((s) => s.key === action.session);
  if (index < 0) return state;
  const source = sessions[index]!;
  const copy = {
    key: newKey(),
    name: `${source.name} copy`.slice(0, SESSION_NAME_LENGTH),
    items: source.items.map(copyItem),
  };
  return { ...state, sessions: [...sessions.slice(0, index + 1), copy, ...sessions.slice(index + 1)] };
}

/** Swaps a session with the one before or after it. */
function moveSession(state: BuilderState, action: Act<'moveSession'>): BuilderState {
  const sessions = state.sessions;
  const index = sessions.findIndex((s) => s.key === action.session);
  const target = index + action.by;
  if (index < 0 || target < 0 || target >= sessions.length) return state;
  const list = [...sessions];
  [list[index], list[target]] = [list[target]!, list[index]!];
  return { ...state, sessions: list };
}

/** A library exercise as a new row, with three sets of 8 to 12 to start. */
function addExercise(state: BuilderState, action: Act<'addExercise'>): BuilderState {
  const target = state.sessions.find((s) => s.key === action.to.session);
  if (!target || target.items.length >= MAX_EXERCISES || !action.exercise.id) return state;
  const item: BuilderItem = {
    key: newKey(),
    exerciseId: action.exercise.id,
    name: action.exercise.name ?? '',
    defaultRest: action.exercise.defaultRestSeconds ?? 90,
    sets: 3,
    repMin: 8,
    repMax: 12,
    rest: null,
    startLoad: null,
    superset: false,
    restAfter: true,
    notes: '',
  };
  return withSession(state, target.key, (s) => ({ ...s, items: insertAt(s.items, action.to.index, item) }));
}

/** Moves a row within its session or to another, while there's room. */
function moveItem(state: BuilderState, action: Act<'move'>): BuilderState {
  const sessions = state.sessions;
  const from = sessions.find((s) => s.key === action.session);
  const to = sessions.find((s) => s.key === action.to.session);
  const item = from?.items.find((i) => i.key === action.item);
  if (!from || !to || !item) return state;
  if (from !== to && to.items.length >= MAX_EXERCISES) return state;
  const fromIndex = from.items.indexOf(item);
  // Dropping below itself in the same session counts from the list without it.
  const index = from === to && action.to.index > fromIndex ? action.to.index - 1 : action.to.index;
  if (from === to && index === fromIndex) return state;
  const removed = sessions.map((s) => (s === from ? { ...s, items: s.items.filter((i) => i !== item) } : s));
  // A row moved to another session is a new row there.
  const moved = from === to ? item : { ...item, id: undefined };
  return {
    ...state,
    sessions: removed.map((s) => (s.key === to.key ? { ...s, items: insertAt(s.items, index, moved) } : s)),
  };
}

/** The copied rows at the end of a session, as many as there's room for. */
function paste(state: BuilderState, action: Act<'paste'>): BuilderState {
  const target = state.sessions.find((s) => s.key === action.session);
  if (!target || !state.clipboard.length) return state;
  const room = MAX_EXERCISES - target.items.length;
  if (room <= 0) return state;
  return withSession(state, target.key, (s) => ({
    ...s,
    items: [...s.items, ...state.clipboard.slice(0, room).map(copyItem)],
  }));
}

/** A saved block as the start of a new one, which starts now (FR-TRN-24). */
function copyAsNew(state: BuilderState): BuilderState {
  return {
    ...state,
    blockId: null,
    name: copyName(state.name),
    nameTouched: true,
    copiedFrom: state.blockId,
    copiedFromName: state.name,
    startNow: true,
    sessions: state.sessions.map((s) => ({ key: newKey(), name: s.name, items: s.items.map(copyItem) })),
  };
}

/** Until it's named, a block takes its sessions' names: "Push/Pull/Legs". */
function followSessions(state: BuilderState): BuilderState {
  if (state.nameTouched) return state;
  const named = state.sessions.filter((s, i) => s.name !== sessionName(i + 1)).map((s) => s.name);
  const name = (named.length ? named.join('/') : NEW_BLOCK_NAME).slice(0, NAME_LENGTH);
  return name === state.name ? state : { ...state, name };
}

function copyItem(item: BuilderItem): BuilderItem {
  return { ...item, key: newKey(), id: undefined };
}

/** Keeps a row's numbers in range: 1 to 6 sets, reps 1 to 100 with the low end first, rest 0 to 900 s. */
function tidy(item: BuilderItem): BuilderItem {
  const repMin = clamp(Math.round(item.repMin || 1), 1, 100);
  const repMax = clamp(Math.round(item.repMax || 1), 1, 100);
  return {
    ...item,
    sets: clamp(Math.round(item.sets || 1), 1, MAX_SETS),
    repMin: Math.min(repMin, repMax),
    repMax: Math.max(repMin, repMax),
    rest: item.rest == null ? null : clamp(Math.round(item.rest), 0, 900),
    startLoad: item.startLoad == null ? null : clamp(item.startLoad, 0, 9999),
    notes: item.notes.slice(0, 300),
  };
}

function insertAt<T>(list: T[], index: number, value: T): T[] {
  const at = clamp(index, 0, list.length);
  return [...list.slice(0, at), value, ...list.slice(at)];
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value));
}

/** What Save block sends, as the phone sends it. */
export function toRequest(state: BuilderState, anotherRunning: boolean): SaveBlockRequest {
  const name = state.name.trim() || NEW_BLOCK_NAME;
  const request: SaveBlockRequest = {
    name,
    weeks: state.weeks,
    sessions: state.sessions.map((s, i) => ({
      ...(s.id ? { id: s.id } : {}),
      name: s.name.trim() || sessionName(i + 1),
      exercises: s.items.map((item) => ({
        ...(item.id ? { id: item.id } : {}),
        exerciseId: item.exerciseId,
        sets: item.sets,
        repMin: item.repMin,
        repMax: item.repMax,
        ...(item.rest != null ? { restSeconds: item.rest } : {}),
        ...(item.startLoad != null ? { startLoad: item.startLoad } : {}),
        ...(item.superset ? { supersetWithNext: true } : {}),
        ...(item.restAfter ? {} : { restAfter: false }),
        ...(item.notes ? { notes: item.notes } : {}),
      })),
    })),
  };
  if (state.blockId == null) {
    if (state.copiedFrom) request.copiedFromBlockId = state.copiedFrom;
    if (anotherRunning) request.activate = state.startNow;
  }
  return request;
}

const GROUPS: Record<string, string> = {
  chest: 'Chest',
  back: 'Back',
  shoulders: 'Shoulders',
  arms: 'Arms',
  legs: 'Legs',
  core: 'Core',
};

export const GROUP_ORDER = Object.keys(GROUPS);

export function groupLabel(key: string | null | undefined): string {
  if (!key) return 'Other';
  return GROUPS[key] ?? key.charAt(0).toUpperCase() + key.slice(1).replace(/_/g, ' ');
}

export function primaryGroup(exercise: ExerciseItem): string | null {
  const muscles = exercise.muscles ?? [];
  return (muscles.find((m) => m.role === 'PRIMARY') ?? muscles[0])?.groupKey ?? null;
}

export const EQUIPMENT: { value: string; label: string }[] = [
  { value: 'MACHINE', label: 'Machine' },
  { value: 'CABLE', label: 'Cable' },
  { value: 'BARBELL', label: 'Barbell' },
  { value: 'DUMBBELL', label: 'Dumbbell' },
  { value: 'SMITH', label: 'Smith' },
  { value: 'BODYWEIGHT', label: 'Bodyweight' },
  { value: 'OTHER', label: 'Other' },
];

/** The library, filtered and listed under muscle groups, as the phone's picker does. */
export function libraryGroups(
  exercises: ExerciseItem[],
  query: string,
  group: string | null,
  equipment: string | null,
): { group: string; exercises: ExerciseItem[] }[] {
  const words = query.trim().toLowerCase().split(/\s+/).filter(Boolean);
  const matches = exercises.filter((e) => {
    if (e.archivedAt || e.mergedIntoId) return false;
    if (group && !(e.muscles ?? []).some((m) => m.groupKey === group)) return false;
    if (equipment && e.equipment !== equipment) return false;
    const text = [e.name, ...(e.aliases ?? []), ...(e.muscles ?? []).map((m) => m.name)]
      .join(' ')
      .toLowerCase();
    return words.every((w) => text.includes(w));
  });
  const byGroup = new Map<string, ExerciseItem[]>();
  for (const e of matches) {
    const key = group ?? primaryGroup(e) ?? 'other';
    byGroup.set(key, [...(byGroup.get(key) ?? []), e]);
  }
  const order = (key: string) => {
    const index = GROUP_ORDER.indexOf(key);
    return index < 0 ? GROUP_ORDER.length : index;
  };
  return [...byGroup.entries()]
    .sort(([a], [b]) => order(a) - order(b) || a.localeCompare(b))
    .map(([key, list]) => ({
      group: key,
      exercises: list.sort((a, b) => (a.name ?? '').localeCompare(b.name ?? '')),
    }));
}
