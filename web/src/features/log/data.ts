// The Log's calls (SPEC §4.16, §8.5): the day's conversation with the assistant, its streamed
// turns, photos, and the favourites that log in one click. Nothing is kept in the browser
// (FR-WEB-11): the chat comes back from the server each time the panel opens.

import { useQuery } from '@tanstack/react-query';
import { api, authFetch, data } from '../../api/client';
import type { components } from '../../api/schema';
import { CoachProblem, openStream, parseFrames } from '../coach/stream';

type Schemas = components['schemas'];
export type AgentEvent = Schemas['AgentEvent'];
export type AgentApplied = Schemas['AgentApplied'];
export type AgentQuestion = Schemas['AgentQuestion'];
export type ConversationView = Schemas['ConversationView'];
export type ChatMessage = Schemas['ConversationChatMessage'];
export type TurnResult = Schemas['ConversationTurnResult'];
export type ChipsResponse = Schemas['ChipsResponse'];

/** An AI task with a conversation of its own: the assistant, a photo, or filling in past days. */
export type Task = 'assistant' | 'photo' | 'backfill';

/** Opens a conversation. For the assistant, today's is reused, with the whole day's chat. */
export async function startConversation(task: Task, fresh = false): Promise<ConversationView> {
  return data(await api.POST('/api/v1/conversations', { body: { task, fresh: fresh || undefined } }));
}

const base = (id: string) => `/api/v1/conversations/${encodeURIComponent(id)}`;

/** Sends what was typed, with what's on screen (FR-NLI-04), and yields the turn's events. */
export async function* streamMessage(
  conversationId: string,
  text: string,
  screen: Record<string, string>,
  signal?: AbortSignal,
): AsyncGenerator<AgentEvent> {
  yield* agentEvents(
    await openStream(`${base(conversationId)}/messages`, {
      body: { text, screen, clientId: crypto.randomUUID() },
      signal,
    }),
  );
}

/** An answer to a question, a skip, or a confirmation either way. */
export interface Answer {
  value?: unknown;
  skipped?: boolean;
  confirmed?: boolean;
}

export async function* streamAnswer(
  conversationId: string,
  toolUseId: string,
  answer: Answer,
  signal?: AbortSignal,
): AsyncGenerator<AgentEvent> {
  yield* agentEvents(
    await openStream(`${base(conversationId)}/answers`, { body: { toolUseId, ...answer }, signal }),
  );
}

/** Each event's data is one AgentEvent; ones that can't be read are skipped. */
export async function* agentEvents(chunks: AsyncIterable<string>): AsyncGenerator<AgentEvent> {
  for await (const frame of parseFrames(chunks)) {
    if (!frame.data.trim()) continue;
    try {
      const event = JSON.parse(frame.data) as AgentEvent;
      if (event && typeof event === 'object')
        yield { ...event, type: event.type ?? (frame.name as AgentEvent['type']) };
    } catch {
      // Skipped.
    }
  }
}

/** Up to four photos of a meal or a label, with what was said about them (FR-FOOD-04). */
export async function sendPhotos(conversationId: string, photos: Blob[], text?: string): Promise<TurnResult> {
  const form = new FormData();
  photos.forEach((photo, index) => form.append('photos', photo, `photo-${index + 1}.jpg`));
  if (text?.trim()) form.append('text', text.trim());
  form.append('clientId', crypto.randomUUID());
  const response = await authFetch(
    new Request(`${base(conversationId)}/photos`, { method: 'POST', body: form }),
  );
  if (!response.ok) {
    let detail: string | undefined;
    try {
      detail = ((await response.json()) as { detail?: string }).detail;
    } catch {
      // Not a problem document.
    }
    throw new CoachProblem('FAILED', response.status, detail);
  }
  return (await response.json()) as TurnResult;
}

/** Removes a message that got no reply from the chat. Best effort. */
export async function dismissFailure(conversationId: string): Promise<void> {
  try {
    await api.DELETE('/api/v1/conversations/{id}/failure', { params: { path: { id: conversationId } } });
  } catch {
    // It shows again next time.
  }
}

export async function undoChange(changesetId: string): Promise<void> {
  data(await api.POST('/api/v1/changesets/{id}/undo', { params: { path: { id: changesetId } } }));
}

/** A library item that logs in one click (FR-FOOD-05, FR-ACT-04). */
export interface Favourite {
  kind: 'meal' | 'food' | 'activity';
  id: string;
  name: string;
  /** A food's unit when it's measured by weight or volume, so a click asks how much first. */
  unit?: 'g' | 'ml';
  /**
   * A food's standard serve (D76), so a click asks how many: one piece or serving of a food counted
   * that way, or a size in its unit for a food measured by weight or volume.
   */
  serve?: { size?: number; note?: string };
}

/** How much of a food to log: a number of serves, or an amount in its unit. */
export interface FoodAmount {
  value: number;
  in: 'serves' | 'g' | 'ml';
}

/** The unit a food measured per 100 g or per 100 ml is logged in; none for a piece or a serving. */
export function amountUnit(basis: string | undefined): 'g' | 'ml' | undefined {
  return basis === 'PER_100G' ? 'g' : basis === 'PER_100ML' ? 'ml' : undefined;
}

/** What one serve of a food is, in words: "1 cup, 250 ml", "250 ml", "1 large", or nothing. */
export function serveInWords(favourite: Favourite): string {
  const { serve, unit } = favourite;
  if (!serve) return '';
  const size = serve.size !== undefined && unit ? `${serve.size} ${unit}` : '';
  return [serve.note, size].filter(Boolean).join(', ');
}

/** What a favourite logged in an amount is called: "2 × latte", "250 ml latte". */
export function described(favourite: Favourite, amount?: FoodAmount): string {
  if (amount === undefined) return favourite.name;
  if (amount.in === 'serves')
    return amount.value === 1 ? favourite.name : `${amount.value} × ${favourite.name}`;
  return `${amount.value} ${amount.in} ${favourite.name}`;
}

/** The one-click chips, meals first, then foods, then activities, most used first. */
export function useFavourites() {
  return useQuery({
    queryKey: ['library', 'chips'],
    queryFn: async () => favouritesOf(data(await api.GET('/api/v1/library/chips'))),
    staleTime: 60_000,
  });
}

type ChipItem = {
  id?: string;
  name?: string;
  basis?: string;
  servingNote?: string | null;
  serveSize?: number | null;
};

export function favouritesOf(chips: ChipsResponse): Favourite[] {
  const of = (kind: Favourite['kind'], items: ChipItem[] | undefined) =>
    (items ?? [])
      .filter((item) => item.id)
      .map((item) => {
        const favourite: Favourite = { kind, id: item.id!, name: item.name ?? '' };
        if (kind !== 'food') return favourite;
        const unit = amountUnit(item.basis);
        if (unit) favourite.unit = unit;
        const note = item.servingNote?.trim() || undefined;
        if (!unit) favourite.serve = note ? { note } : {};
        else if (item.serveSize != null)
          favourite.serve = { size: item.serveSize, ...(note ? { note } : {}) };
        return favourite;
      });
  return [...of('meal', chips.meals), ...of('food', chips.foods), ...of('activity', chips.activities)];
}

/**
 * Logs a favourite on a day, with no AI call (FR-FOOD-09). A food logs a number of serves, or an
 * amount in grams or millilitres; with neither, one serve, piece or serving.
 */
export async function logFavourite(favourite: Favourite, occurredOn: string, amount?: FoodAmount) {
  const path = { params: { path: { id: favourite.id } } };
  switch (favourite.kind) {
    case 'food': {
      const body =
        amount === undefined
          ? { occurredOn }
          : amount.in === 'serves'
            ? // A food measured by weight or volume logs its serves as "serve"; one counted logs pieces.
              favourite.unit
              ? { occurredOn, quantity: amount.value, unit: 'serve' }
              : { occurredOn, quantity: amount.value }
            : { occurredOn, quantity: amount.value, unit: amount.in };
      return data(await api.POST('/api/v1/library/foods/{id}/log', { ...path, body }));
    }
    case 'meal':
      return data(await api.POST('/api/v1/library/meals/{id}/log', { ...path, body: { occurredOn } }));
    case 'activity':
      return data(await api.POST('/api/v1/library/activities/{id}/log', { ...path, body: { occurredOn } }));
  }
}

export type FoodOnDay = components['schemas']['FoodOnDay'];

/** Each library food's entry on a day, by its id, for the chips' counts (D76). */
export function useFoodsOnDay(date: string) {
  return useQuery({
    queryKey: ['library', 'foods', 'day', date],
    queryFn: async () => {
      const day = data(await api.GET('/api/v1/library/foods/day', { params: { query: { date } } }));
      return new Map((day.foods ?? []).map((f) => [f.foodItemId, f] as const));
    },
  });
}

/**
 * A tap on a chip (D76): a food gets one serve more on the day's entry of it, or one serve
 * logged; a meal or an activity logs as it is.
 */
export async function tapFavourite(favourite: Favourite, occurredOn: string) {
  if (favourite.kind !== 'food') return logFavourite(favourite, occurredOn);
  return data(
    await api.POST('/api/v1/library/foods/{id}/tap', {
      params: { path: { id: favourite.id } },
      body: { occurredOn },
    }),
  );
}

/** Sets how much of a food the day holds, in serves or its unit, logging it when there's none (D76). */
export async function setFoodOnDay(favourite: Favourite, occurredOn: string, amount: FoodAmount) {
  const unit = amount.in === 'serves' ? (favourite.unit ? 'serve' : null) : amount.in;
  return data(
    await api.PUT('/api/v1/library/foods/{id}/day', {
      params: { path: { id: favourite.id } },
      body: { occurredOn, quantity: amount.value, unit },
    }),
  );
}

export async function deleteEntry(entryId: string) {
  return data(await api.DELETE('/api/v1/entries/{id}', { params: { path: { id: entryId } } }));
}

/** The longest edge a photo is sent at, as the phone sends it. */
export const PHOTO_EDGE = 1568;
export const MAX_PHOTOS = 4;
const PHOTO_TYPES = ['image/jpeg', 'image/png'];

/** Whether a file is a photo the coach can read. */
export function isPhoto(file: File): boolean {
  return PHOTO_TYPES.includes(file.type);
}

/**
 * Gets a photo ready to send (SPEC §9.2): turned the right way up, shrunk to PHOTO_EDGE on its
 * long edge and drawn again as a JPEG, which leaves its EXIF and location behind. Where the
 * browser can't, the file goes as it is, and the server re-encodes it.
 */
export async function preparePhoto(file: File): Promise<Blob> {
  try {
    const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' });
    const scale = Math.min(1, PHOTO_EDGE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    const context = canvas.getContext('2d');
    if (!context) return file;
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close();
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.82));
    return blob ?? file;
  } catch {
    return file;
  }
}
