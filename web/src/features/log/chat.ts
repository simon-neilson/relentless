// The Log chat as the panel shows it (SPEC §4.16): what was said, what the coach did, its
// questions, and the effects a live turn has on the rest of the web app. Pure, so it's tested
// without a screen.

import type { MedicalAlert } from '../../api/types';
import type { AgentApplied, AgentEvent, AgentQuestion, ConversationView } from './data';

export type ChatItem =
  | {
      kind: 'said';
      key: number;
      text: string;
      /** The conversation it was said in, to remove it there if it got no reply. */
      conversationId?: string;
      /** It got no reply, or didn't get through: the note saying so. */
      failed?: string;
      /** A message in a photo conversation can't be sent again on its own. */
      canRetry?: boolean;
      /** Said while the coach was still working on the last one: it goes next. */
      waiting?: boolean;
    }
  | { kind: 'photos'; key: number; urls: string[]; text?: string; failed?: string }
  | { kind: 'coach'; key: number; text: string }
  | { kind: 'applied'; key: number; applied: AgentApplied; undone?: boolean }
  | { kind: 'draft'; key: number; draftId: string; summary: string }
  | {
      kind: 'question';
      key: number;
      question: AgentQuestion;
      conversationId: string;
      /** The answer as it reads, once given. */
      answered?: string;
    }
  | { kind: 'notice'; key: number; tone: 'error' | 'ask' | 'handoff' | 'backfill'; text?: string }
  | { kind: 'alert'; key: number; alert: MedicalAlert };

/** Hands out keys, so a chat item keeps its identity as the chat changes. */
export class Keys {
  private next = 1;
  take(): number {
    return this.next++;
  }
}

/** What a live turn asks of the rest of the app, besides the chat. */
export interface Effects {
  /** Something was saved or undone: refresh what shows it. */
  changed: boolean;
  /** A screen to open (FR-NLI-02). */
  navigate?: { screen: string; params: Record<string, string> };
  /** The photo or back-fill conversation has done its job. */
  endSide: boolean;
  /** Filling in past days, handed on by the assistant, to start once the turn is over. */
  backfill?: string;
}

export function noEffects(): Effects {
  return { changed: false, endSide: false };
}

/**
 * The chat items for some events. Live ones also have effects; from the history, only the
 * pending question is still open, and it's added separately.
 */
export function itemsFor(
  events: AgentEvent[],
  keys: Keys,
  options: { live: boolean; conversationId?: string; side?: Task | null },
): { items: ChatItem[]; effects: Effects } {
  const items: ChatItem[] = [];
  const effects = noEffects();
  for (const event of events) {
    switch (event.type) {
      case 'TEXT':
        if (event.text) items.push({ kind: 'coach', key: keys.take(), text: event.text });
        break;
      case 'APPLIED': {
        const applied = event.applied;
        if (!applied) break;
        const draftId = draftOf(applied);
        if (draftId) {
          items.push({ kind: 'draft', key: keys.take(), draftId, summary: applied.summary ?? '' });
          if (options.live) effects.endSide = true;
          break;
        }
        items.push({ kind: 'applied', key: keys.take(), applied });
        if (options.live) {
          effects.changed = true;
          // A photo's items save straight away, and that's its job done.
          if (options.side === 'photo') effects.endSide = true;
        }
        break;
      }
      case 'QUESTION':
      case 'CONFIRM':
        if (event.question && options.live && options.conversationId) {
          items.push({
            kind: 'question',
            key: keys.take(),
            question: event.question,
            conversationId: options.conversationId,
          });
        }
        break;
      case 'NAVIGATE':
        if (event.navigation?.screen && options.live) {
          effects.navigate = { screen: event.navigation.screen, params: event.navigation.params ?? {} };
        }
        break;
      case 'HANDOFF': {
        const task = event.handoff?.task;
        const input = event.handoff?.input ?? '';
        if (task === 'backfill') {
          if (options.live) effects.backfill = input;
        } else if (task === 'ask') {
          items.push({ kind: 'notice', key: keys.take(), tone: 'ask', text: input });
        } else {
          items.push({ kind: 'notice', key: keys.take(), tone: 'handoff' });
        }
        break;
      }
      case 'ALERT':
        if (event.alert) items.push({ kind: 'alert', key: keys.take(), alert: event.alert });
        break;
      case 'ERROR':
        items.push({ kind: 'notice', key: keys.take(), tone: 'error', text: event.text ?? undefined });
        break;
      default:
        break;
    }
  }
  return { items, effects };
}

export type Task = 'photo' | 'backfill';

/** For a draft proposed from a photo or a back-fill, the draft to review. */
export function draftOf(applied: AgentApplied): string | null {
  const detail = applied.detail as unknown;
  if (detail && typeof detail === 'object' && !Array.isArray(detail)) {
    const id = (detail as { draftId?: unknown }).draftId;
    if (typeof id === 'string') return id;
  }
  return null;
}

/** The chat as the server has it: the day's messages, then the question still waiting. */
export function historyItems(view: ConversationView, keys: Keys): ChatItem[] {
  const items: ChatItem[] = [];
  for (const message of view.messages ?? []) {
    const fromPerson = message.from === 'person';
    const text = message.text ?? '';
    const events = message.events ?? [];
    if (message.failed) {
      // What got no reply carries Try again and Remove; a prompt to seek care still shows.
      if (fromPerson && text) {
        items.push({
          kind: 'said',
          key: keys.take(),
          text,
          conversationId: message.conversationId,
          failed: 'No reply',
          canRetry: message.task !== 'photo',
        });
        items.push(...itemsFor(events, keys, { live: false }).items.filter((item) => item.kind === 'alert'));
      }
      continue;
    }
    if (text) {
      items.push(
        fromPerson ? { kind: 'said', key: keys.take(), text } : { kind: 'coach', key: keys.take(), text },
      );
    }
    items.push(...itemsFor(events, keys, { live: false }).items);
  }
  if (view.pendingQuestion && view.id) {
    items.push({
      kind: 'question',
      key: keys.take(),
      question: view.pendingQuestion,
      conversationId: view.id,
    });
  }
  return items;
}

/**
 * Whether a turn came to nothing but an error, besides any prompt to seek care, which is the
 * app's and not the coach's reply.
 */
export function onlyErrors(items: ChatItem[]): boolean {
  const reply = items.filter((item) => item.kind !== 'alert');
  return reply.length > 0 && reply.every((item) => item.kind === 'notice' && item.tone === 'error');
}

/** The conversation later messages go to: a turn with no reply carries on in a new one. */
export function followed(events: AgentEvent[], current: string): string {
  let id = current;
  for (const event of events) {
    if (event.type === 'STATUS' && event.text === 'continued' && event.conversationId)
      id = event.conversationId;
  }
  return id;
}

/** An answer as it reads in the chat, and the value the API takes. */
export function shownAnswer(question: AgentQuestion, value: unknown): string {
  const unit = question.unit ? ` ${question.unit}` : '';
  const label = (v: unknown) => question.options?.find((o) => o.value === v)?.label ?? String(v);
  switch (question.type) {
    case 'single_choice':
      return label(value);
    case 'multiple_choice':
      return Array.isArray(value) ? value.map(label).join(', ') : '';
    case 'yes_no':
      return value === true ? 'Yes' : 'No';
    case 'number':
      return `${String(value)}${unit}`;
    case 'range': {
      const range = value as { from?: number; to?: number };
      return `${range.from}–${range.to}${unit}`;
    }
    case 'date':
      return shownDate(String(value));
    case 'date_range': {
      const range = value as { from?: string; to?: string };
      return `${shownDate(range.from ?? '')} – ${shownDate(range.to ?? '')}`;
    }
    default:
      return String(value ?? '');
  }
}

function shownDate(iso: string): string {
  const [y, m, d] = iso.split('-').map(Number);
  if (!y || !m || !d) return iso;
  return new Date(y, m - 1, d).toLocaleDateString('en-AU', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

/** Why a number doesn't fit a question, or null when it does. */
export function numberProblem(question: AgentQuestion, value: number | null): string | null {
  if (value === null || Number.isNaN(value)) return 'Enter a number.';
  if (question.min != null && value < question.min) return `At least ${question.min}.`;
  if (question.max != null && value > question.max) return `At most ${question.max}.`;
  return null;
}

/** Where a screen the coach asks for is on the web, or null when the web doesn't have it. */
export function pathFor(screen: string, params: Record<string, string>): string | null {
  const date = params.date;
  switch (screen) {
    case 'today':
      return '/';
    case 'day':
      return date ? `/?day=${encodeURIComponent(date)}` : '/';
    case 'log':
      return date ? `/log?day=${encodeURIComponent(date)}` : '/log';
    case 'train':
      return '/train';
    case 'trends':
    case 'chart':
      return '/trends';
    case 'coach':
      return '/coach';
    case 'history':
      return '/you/history';
    case 'drafts':
      return params.id ? `/you/imports/drafts/${encodeURIComponent(params.id)}` : '/you/imports';
    case 'library':
    case 'measurement_types':
      return '/you/libraries';
    case 'your_coach':
      return '/you/coach';
    case 'settings':
    case 'usage':
      return '/you/settings';
    default:
      return null;
  }
}

/**
 * What's on screen, sent with a message so "add a latte" goes to the day being looked at
 * (FR-NLI-04): the day Today or the Log page shows when it's an earlier one, otherwise today.
 */
export function screenOf(pathname: string, search: string, today: string): Record<string, string> {
  const day = pathname === '/' || pathname === '/log' ? new URLSearchParams(search).get('day') : null;
  return { screen: 'log', date: day && /^\d{4}-\d{2}-\d{2}$/.test(day) ? day : today };
}

const ACTIONS: Record<string, string> = {
  CREATED: 'Add',
  CHANGED: 'Change',
  DELETED: 'Remove',
  RESTORED: 'Bring back',
};

/**
 * What a confirmation will change, as lines: a list of changes for a revert, the text for a
 * context addition, or the settings as they'd be.
 */
export function previewLines(preview: unknown): string[] {
  if (typeof preview === 'string') return preview ? [preview] : [];
  if (!preview || typeof preview !== 'object' || Array.isArray(preview)) return [];
  const map = preview as Record<string, unknown>;
  if (Array.isArray(map.changes)) {
    return map.changes
      .filter((c): c is Record<string, unknown> => !!c && typeof c === 'object')
      .map((c) =>
        `${ACTIONS[String(c.action)] ?? ''} ${typeof c.description === 'string' ? c.description : ''}`.trim(),
      );
  }
  if (typeof map.section === 'string' && typeof map.addition === 'string') {
    return [`Add to ${map.section}:`, map.addition];
  }
  return Object.entries(map).map(
    ([key, value]) => `${key}: ${typeof value === 'object' ? JSON.stringify(value) : String(value)}`,
  );
}
