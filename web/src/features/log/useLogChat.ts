import { useCallback, useEffect, useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { CoachProblem } from '../coach/stream';
import {
  dismissFailure,
  deleteEntry,
  setFoodOnDay,
  tapFavourite,
  described,
  preparePhoto,
  sendPhotos as postPhotos,
  startConversation,
  streamAnswer,
  streamMessage,
  undoChange,
  type AgentEvent,
  type AgentQuestion,
  type Answer,
  type Favourite,
  type FoodAmount,
} from './data';
import {
  followed,
  historyItems,
  itemsFor,
  Keys,
  noEffects,
  onlyErrors,
  pathFor,
  type ChatItem,
  type Effects,
  type Task,
} from './chat';

/** Where the messages waiting their turn begin: the first one, or the end of the chat. */
export function waitingFrom(items: ChatItem[]): number {
  const at = items.findIndex((item) => item.kind === 'said' && item.waiting);
  return at < 0 ? items.length : at;
}

/** A photo or back-fill conversation the chat carries on in until it's done its job. */
export interface Side {
  task: Task;
  id: string;
}

/** The reply being written: its text so far, and what the coach is doing. */
export interface Reply {
  text: string;
  status?: string;
}

/** Why a turn didn't get through, in words. */
export function problemInWords(error: unknown): string {
  if (!(error instanceof CoachProblem))
    return 'Couldn’t reach Relentless. Check the connection and try again.';
  switch (error.code) {
    case 'AI_CONSENT_NEEDED':
      return 'Your coach needs your agreement to AI processing first. You can give it in the app.';
    case 'BUDGET_PAUSED':
      return 'This month’s AI budget is used up, so your coach is paused. You can raise the budget in Settings.';
    case 'OFFLINE':
      return 'Couldn’t reach Relentless. Check the connection and try again.';
    default:
      return error.detail ?? 'That didn’t go through. Try again.';
  }
}

/**
 * The Log chat (SPEC §4.16): today's conversation with the assistant, loaded from the server,
 * with what's typed streamed to it, photos, favourites, answers and undo. Held in memory only
 * (FR-WEB-11).
 */
export function useLogChat(day: () => { screen: Record<string, string>; date: string }) {
  const client = useQueryClient();
  const navigate = useNavigate();
  const [keys] = useState(() => new Keys());
  const [items, setItems] = useState<ChatItem[]>([]);
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading');
  const [sending, setSending] = useState(false);
  const [reply, setReply] = useState<Reply | null>(null);
  const [side, setSideState] = useState<Side | null>(null);
  const conversation = useRef<string | null>(null);
  const sideRef = useRef<Side | null>(null);
  const running = useRef<AbortController | null>(null);
  const urls = useRef<string[]>([]);
  /** Whether a turn is running now: read without waiting for a render. */
  const busy = useRef(false);
  /** What was said while the coach worked, oldest first, to send in turn. */
  const waiting = useRef<{ key: number; run: () => Promise<void> }[]>([]);
  const drainRef = useRef<() => Promise<void>>(async () => {});

  const setSide = useCallback((next: Side | null) => {
    sideRef.current = next;
    setSideState(next);
  }, []);

  const open = useCallback(async () => {
    setState('loading');
    try {
      const view = await startConversation('assistant');
      conversation.current = view.id ?? null;
      setItems(historyItems(view, keys));
      setState('ready');
    } catch {
      setState('failed');
    }
  }, [keys]);

  useEffect(() => {
    void open();
    const shown = urls.current;
    return () => {
      running.current?.abort();
      shown.forEach((url) => URL.revokeObjectURL(url));
    };
  }, [open]);

  /**
   * Adds what was said or came of it, in the order it happened: before anything still waiting
   * its turn, which stays at the end, in its own order. So a reply sits under its own message,
   * not under one said while the coach worked on it.
   */
  const add = useCallback((more: ChatItem[]) => {
    if (!more.length) return;
    setItems((all) => {
      const at = waitingFrom(all);
      return [...all.slice(0, at), ...more, ...all.slice(at)];
    });
  }, []);

  const change = useCallback((key: number, update: (item: ChatItem) => ChatItem) => {
    setItems((all) => all.map((item) => (item.key === key ? update(item) : item)));
  }, []);

  /** Takes a message and what came after it out, prompts to seek care included. */
  const without = useCallback((key: number) => {
    setItems((all) => {
      const at = all.findIndex((item) => item.key === key);
      if (at < 0) return all;
      let end = at + 1;
      while (end < all.length && all[end]!.kind === 'alert') end++;
      return [...all.slice(0, at), ...all.slice(end)];
    });
  }, []);

  /** The conversation the next message goes to. */
  const target = () => sideRef.current?.id ?? conversation.current;

  const retarget = (id: string) => {
    const current = sideRef.current;
    if (current) setSide({ ...current, id });
    else conversation.current = id;
  };

  /** Questions left unanswered are closed when the conversation moves on. */
  const closeQuestions = () =>
    setItems((all) =>
      all.map((item) =>
        item.kind === 'question' && !item.answered ? { ...item, answered: 'Not answered' } : item,
      ),
    );

  const startBackfill = useCallback(
    async (input?: string) => {
      try {
        const view = await startConversation('backfill', true);
        setSide({ task: 'backfill', id: view.id! });
        add([{ kind: 'notice', key: keys.take(), tone: 'backfill' }]);
      } catch (error) {
        add([{ kind: 'notice', key: keys.take(), tone: 'error', text: problemInWords(error) }]);
        return;
      }
      if (input?.trim()) await sendRef.current?.(input);
    },
    // sendRef is stable.
    [add, keys, setSide],
  );

  /** Acts on what a live turn asked of the rest of the app. */
  const after = useCallback(
    (effects: Effects) => {
      if (effects.changed) void client.invalidateQueries();
      if (effects.endSide) setSide(null);
      if (effects.navigate) {
        const path = pathFor(effects.navigate.screen, effects.navigate.params);
        if (path) void navigate(path);
      }
      if (effects.backfill !== undefined) void startBackfill(effects.backfill);
    },
    [client, navigate, setSide, startBackfill],
  );

  /**
   * Follows a turn's events into the chat. A turn that came to nothing but an error marks what
   * was said as having got no reply, with Try again and Remove.
   */
  const follow = useCallback(
    async (open: (signal: AbortSignal) => Promise<AsyncGenerator<AgentEvent>>, said?: number) => {
      running.current?.abort();
      const controller = new AbortController();
      running.current = controller;
      busy.current = true;
      setSending(true);
      setReply({ text: '' });
      const turn: ChatItem[] = [];
      const effects = noEffects();
      try {
        for await (const event of await open(controller.signal)) {
          if (controller.signal.aborted) return;
          if (event.type === 'STATUS') {
            if (event.text === 'continued' && event.conversationId) retarget(event.conversationId);
            else if (event.text === 'reset' || event.text === 'escalated')
              setReply({ text: '', status: event.text });
            continue;
          }
          if (event.type === 'DELTA') {
            setReply((r) => ({ text: (r?.text ?? '') + (event.text ?? '') }));
            continue;
          }
          if (event.type === 'DONE') continue;
          if (event.type === 'TEXT') setReply(null);
          const conversationId = followed([event], target() ?? '');
          const result = itemsFor([event], keys, {
            live: true,
            conversationId,
            side: sideRef.current?.task ?? null,
          });
          turn.push(...result.items);
          add(result.items);
          Object.assign(effects, {
            changed: effects.changed || result.effects.changed,
            endSide: effects.endSide || result.effects.endSide,
            navigate: result.effects.navigate ?? effects.navigate,
            backfill: result.effects.backfill ?? effects.backfill,
          });
        }
      } catch (error) {
        if (controller.signal.aborted) return;
        if (said !== undefined) {
          change(said, (item) => ({ ...item, failed: problemInWords(error) }) as ChatItem);
          return;
        }
        add([{ kind: 'notice', key: keys.take(), tone: 'error', text: problemInWords(error) }]);
        return;
      } finally {
        if (running.current === controller) {
          running.current = null;
          busy.current = false;
          setReply(null);
          setSending(false);
        }
      }
      if (said !== undefined && onlyErrors(turn)) {
        const errors = new Set(turn.filter((item) => item.kind === 'notice').map((item) => item.key));
        const note = turn.findLast((item) => item.kind === 'notice');
        setItems((all) =>
          all
            .filter((item) => !errors.has(item.key))
            .map((item) =>
              item.key === said && item.kind === 'said'
                ? { ...item, failed: (note?.kind === 'notice' && note.text) || 'No reply' }
                : item,
            ),
        );
      }
      after(effects);
    },
    // retarget and target read refs only.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [add, after, change, keys],
  );

  /** Sends a message already shown as said. */
  const sendShown = useCallback(
    async (key: number, text: string, screen: Record<string, string>) => {
      const id = target();
      if (!id) {
        change(key, (item) => ({ ...item, waiting: false, failed: 'Couldn’t send this' }) as ChatItem);
        return;
      }
      closeQuestions();
      change(key, (item) => ({ ...item, waiting: false, conversationId: id }) as ChatItem);
      await follow(async (signal) => streamMessage(id, text, screen, signal), key);
    },
    [change, follow],
  );

  /**
   * Sends a message. While the coach is still working on the last one, it's taken at once and
   * waits its turn, so logging never waits on the coach. A photo or back-fill conversation needs
   * each reply before the next, so there it isn't taken until the reply is in.
   */
  const send = useCallback(
    async (text: string) => {
      const trimmed = text.trim();
      const id = target();
      if (!trimmed || !id) return;
      if (busy.current && sideRef.current) return;
      const key = keys.take();
      const { screen } = day();
      const queue = busy.current || waiting.current.length > 0;
      const said: ChatItem = {
        kind: 'said',
        key,
        text: trimmed,
        conversationId: id,
        canRetry: sideRef.current?.task !== 'photo',
        waiting: queue || undefined,
      };
      // One that waits its turn goes last, behind any others waiting.
      if (queue) setItems((all) => [...all, said]);
      else add([said]);
      if (queue) {
        waiting.current.push({ key, run: () => sendShown(key, trimmed, screen) });
        return;
      }
      await sendShown(key, trimmed, screen);
      await drainRef.current();
    },
    [add, day, keys, sendShown],
  );

  /** Sends what waited while the coach worked, one at a time. */
  const drain = useCallback(async () => {
    while (!busy.current && !sideRef.current && waiting.current.length > 0) {
      const next = waiting.current.shift()!;
      await next.run();
    }
  }, []);
  useEffect(() => {
    drainRef.current = drain;
  }, [drain]);
  const sendRef = useRef(send);
  useEffect(() => {
    sendRef.current = send;
  }, [send]);

  const answer = useCallback(
    async (item: Extract<ChatItem, { kind: 'question' }>, value: Answer, shown: string) => {
      change(item.key, (current) => ({ ...current, answered: shown }) as ChatItem);
      await follow(async (signal) =>
        streamAnswer(item.conversationId, item.question.toolUseId ?? '', value, signal),
      );
      await drainRef.current();
    },
    [change, follow],
  );

  /** Photos of a meal or a label, with what was said about them, in a photo conversation. */
  const sendPhotos = useCallback(
    async (files: File[], text: string) => {
      if (!files.length) return;
      closeQuestions();
      const shown = files.map((file) => URL.createObjectURL(file));
      urls.current.push(...shown);
      const key = keys.take();
      add([{ kind: 'photos', key, urls: shown, text: text.trim() || undefined }]);
      busy.current = true;
      setSending(true);
      setReply({ text: '' });
      try {
        const photos = await Promise.all(files.map(preparePhoto));
        const view = await startConversation('photo', true);
        setSide({ task: 'photo', id: view.id! });
        const turn = await postPhotos(view.id!, photos, text);
        const id = turn.conversationId ?? view.id!;
        retarget(id);
        const events = turn.events ?? [];
        const result = itemsFor(events, keys, { live: true, conversationId: id, side: 'photo' });
        add(result.items);
        // A photo turn that failed can't carry on; later messages go to the assistant again.
        if (events.some((event) => event.type === 'ERROR')) result.effects.endSide = true;
        after(result.effects);
      } catch (error) {
        setSide(null);
        change(key, (item) => ({ ...item, failed: problemInWords(error) }) as ChatItem);
      } finally {
        busy.current = false;
        setReply(null);
        setSending(false);
      }
      await drainRef.current();
    },
    // closeQuestions and retarget read refs and set state only.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [add, after, change, keys, setSide],
  );

  /** Sends a message that got no reply again; the failed one goes, here and on the server. */
  const retry = useCallback(
    async (item: Extract<ChatItem, { kind: 'said' }>) => {
      without(item.key);
      if (item.conversationId && item.failed === 'No reply') void dismissFailure(item.conversationId);
      await send(item.text);
    },
    [send, without],
  );

  const remove = useCallback(
    (item: ChatItem) => {
      without(item.key);
      if (item.kind === 'said' && item.conversationId && item.failed === 'No reply') {
        void dismissFailure(item.conversationId);
      }
    },
    [without],
  );

  const undo = useCallback(
    async (item: Extract<ChatItem, { kind: 'applied' }>) => {
      if (!item.applied.changesetId) return;
      try {
        await undoChange(item.applied.changesetId);
        change(item.key, (current) => ({ ...current, undone: true }) as ChatItem);
        void client.invalidateQueries();
      } catch (error) {
        add([{ kind: 'notice', key: keys.take(), tone: 'error', text: problemInWords(error) }]);
      }
    },
    [add, change, client, keys],
  );

  /**
   * Logs a favourite on the day being looked at, with no AI call (FR-FOOD-09). A tap on a food adds
   * a serve to the day's entry of it; with an [amount], the day's entry is set to it (D76).
   */
  const logOne = useCallback(
    async (favourite: Favourite, amount?: FoodAmount) => {
      try {
        const date = day().date;
        const result = amount
          ? await setFoodOnDay(favourite, date, amount)
          : await tapFavourite(favourite, date);
        const entry = favourite.kind === 'food' ? result.entries?.[0]?.description : undefined;
        add([
          {
            kind: 'applied',
            key: keys.take(),
            applied: {
              kind: 'entries_logged',
              summary: `Logged ${entry ?? described(favourite, amount)}`,
              changesetId: result.changesetId,
            },
          },
        ]);
        void client.invalidateQueries();
      } catch (error) {
        add([{ kind: 'notice', key: keys.take(), tone: 'error', text: problemInWords(error) }]);
      }
    },
    [add, client, day, keys],
  );

  /** Deletes the day's entry of a food, from its chip (D76). */
  const removeOne = useCallback(
    async (favourite: Favourite, entryId: string) => {
      try {
        const result = await deleteEntry(entryId);
        add([
          {
            kind: 'applied',
            key: keys.take(),
            applied: {
              kind: 'entries_deleted',
              summary: `Deleted ${favourite.name}`,
              changesetId: result.changesetId,
            },
          },
        ]);
        void client.invalidateQueries();
      } catch (error) {
        add([{ kind: 'notice', key: keys.take(), tone: 'error', text: problemInWords(error) }]);
      }
    },
    [add, client, keys],
  );

  return {
    items,
    state,
    sending,
    /** Whether a message can be taken now: anything but mid-reply in a photo or back-fill conversation. */
    canSend: !(sending && side),
    reply,
    side,
    open,
    send,
    answer,
    sendPhotos,
    retry,
    remove,
    undo,
    logOne,
    removeOne,
    /** The day being looked at, as yyyy-MM-dd. */
    logDate: () => day().date,
    endSide: () => setSide(null),
    startBackfill,
  };
}

export type LogChat = ReturnType<typeof useLogChat>;
export type { AgentQuestion };
