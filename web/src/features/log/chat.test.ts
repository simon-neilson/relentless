import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import {
  followed,
  historyItems,
  itemsFor,
  Keys,
  numberProblem,
  onlyErrors,
  pathFor,
  previewLines,
  screenOf,
  shownAnswer,
  type ChatItem,
} from './chat';
import { agentEvents, favouritesOf, type AgentEvent } from './data';

// The Log chat's model, without a screen. Made-up messages.
async function collect(chunks: string[]): Promise<AgentEvent[]> {
  async function* source() {
    for (const chunk of chunks) yield chunk;
  }
  const events: AgentEvent[] = [];
  for await (const event of agentEvents(source())) events.push(event);
  return events;
}

describe('agentEvents', () => {
  it('reads AgentEvents split across chunks, skipping what it can’t read', async () => {
    const events = await collect([
      'event: STATUS\ndata: {"type":"STATUS","text":"working"}\n\nevent: DEL',
      'TA\ndata: {"type":"DELTA","text":"Lo"}\n\n: comment\n\nevent: TEXT\ndata: not json\n\n',
      'event: DONE\ndata: {"text":"ACTIVE"}',
    ]);
    expect(events).toEqual([
      { type: 'STATUS', text: 'working' },
      { type: 'DELTA', text: 'Lo' },
      { type: 'DONE', text: 'ACTIVE' },
    ]);
  });
});

describe('itemsFor', () => {
  it('turns a live turn into chat items and effects', () => {
    const { items, effects } = itemsFor(
      [
        { type: 'TEXT', text: 'Logged.' },
        { type: 'APPLIED', applied: { kind: 'entries_logged', summary: 'Logged toast', changesetId: 'c1' } },
        { type: 'NAVIGATE', navigation: { screen: 'trends', params: {} } },
        { type: 'QUESTION', question: fixture({ toolUseId: 't1', type: 'yes_no', prompt: 'With butter?' }) },
        { type: 'HANDOFF', handoff: { task: 'ask', input: 'Am I on track?' } },
        { type: 'HANDOFF', handoff: { task: 'backfill', input: 'last week' } },
      ],
      new Keys(),
      { live: true, conversationId: 'a1', side: null },
    );
    expect(items.map((item) => item.kind)).toEqual(['coach', 'applied', 'question', 'notice']);
    expect(effects).toEqual({
      changed: true,
      endSide: false,
      navigate: { screen: 'trends', params: {} },
      backfill: 'last week',
    });
  });

  it('ends a photo conversation once its items are saved or a draft is proposed', () => {
    const saved = itemsFor(
      [{ type: 'APPLIED', applied: { kind: 'entries_logged', summary: 's' } }],
      new Keys(),
      {
        live: true,
        side: 'photo',
      },
    );
    expect(saved.effects.endSide).toBe(true);
    const draft = itemsFor(
      [
        {
          type: 'APPLIED',
          applied: { kind: 'draft_proposed', summary: 'A draft', detail: { draftId: 'd1' } },
        },
      ],
      new Keys(),
      { live: true, side: 'backfill' },
    );
    expect(draft.items).toEqual([{ kind: 'draft', key: 1, draftId: 'd1', summary: 'A draft' }]);
    expect(draft.effects.endSide).toBe(true);
  });

  it('opens nothing and asks nothing from the history', () => {
    const { items, effects } = itemsFor(
      [
        { type: 'QUESTION', question: fixture({ toolUseId: 't1', type: 'yes_no', prompt: '?' }) },
        { type: 'NAVIGATE', navigation: fixture({ screen: 'trends' }) },
      ],
      new Keys(),
      { live: false },
    );
    expect(items).toEqual([]);
    expect(effects.navigate).toBeUndefined();
  });
});

describe('historyItems', () => {
  it('shows the day’s chat, a message with no reply, and the question still waiting', () => {
    const items = historyItems(
      fixture({
        id: 'a2',
        messages: [
          {
            seq: 1,
            from: 'person',
            text: 'toast',
            events: [],
            at: '',
            conversationId: 'a1',
            task: 'assistant',
            failed: false,
          },
          {
            seq: 2,
            from: 'coach',
            text: 'Logged toast.',
            events: [{ type: 'APPLIED', applied: { kind: 'entries_logged', summary: 'Logged toast' } }],
            at: '',
            conversationId: 'a1',
            task: 'assistant',
            failed: false,
          },
          {
            seq: 3,
            from: 'person',
            text: 'soup',
            events: [],
            at: '',
            conversationId: 'a2',
            task: 'photo',
            failed: true,
          },
          {
            seq: 4,
            from: 'coach',
            text: 'No reply',
            events: [],
            at: '',
            conversationId: 'a2',
            task: 'photo',
            failed: true,
          },
        ],
        pendingQuestion: fixture({ toolUseId: 't9', type: 'number', prompt: 'How much?' }),
      }),
      new Keys(),
    );
    expect(items.map((item) => item.kind)).toEqual(['said', 'coach', 'applied', 'said', 'question']);
    expect(items[3]).toMatchObject({ failed: 'No reply', conversationId: 'a2', canRetry: false });
    expect(items[4]).toMatchObject({ conversationId: 'a2' });
  });
});

describe('the rest of the model', () => {
  it('knows a turn that came to nothing but an error', () => {
    const keys = new Keys();
    const error = { kind: 'notice', key: keys.take(), tone: 'error' } as const;
    const alert: ChatItem = { kind: 'alert', key: keys.take(), alert: fixture({ level: 'URGENT' }) };
    expect(onlyErrors([error, alert])).toBe(true);
    expect(onlyErrors([alert])).toBe(false);
    expect(onlyErrors([error, { kind: 'coach', key: 9, text: 'x' }])).toBe(false);
  });

  it('follows a conversation that carries on in a new one', () => {
    expect(followed([{ type: 'STATUS', text: 'continued', conversationId: 'b' }], 'a')).toBe('b');
    expect(followed([{ type: 'STATUS', text: 'working' }], 'a')).toBe('a');
  });

  it('shows answers as they read', () => {
    const choice: Parameters<typeof shownAnswer>[0] = fixture({
      type: 'single_choice',
      options: [{ value: 'l', label: 'Large' }],
    });
    expect(shownAnswer(choice, 'l')).toBe('Large');
    expect(shownAnswer(fixture({ ...choice, type: 'multiple_choice' }), ['l', 'x'])).toBe('Large, x');
    expect(shownAnswer(fixture({ type: 'yes_no' }), false)).toBe('No');
    expect(shownAnswer(fixture({ type: 'number', unit: 'g' }), 30)).toBe('30 g');
    expect(shownAnswer(fixture({ type: 'range', unit: 'km' }), { from: 3, to: 5 })).toBe('3–5 km');
    expect(shownAnswer(fixture({ type: 'date' }), '2025-03-03')).toContain('2025');
    expect(shownAnswer(fixture({ type: 'short_text' }), 'oat')).toBe('oat');
  });

  it('checks a number against the question’s limits', () => {
    expect(numberProblem(fixture({ min: 1, max: 10 }), null)).toBe('Enter a number.');
    expect(numberProblem(fixture({ min: 1, max: 10 }), 0)).toBe('At least 1.');
    expect(numberProblem(fixture({ min: 1, max: 10 }), 11)).toBe('At most 10.');
    expect(numberProblem(fixture({ min: 1, max: 10 }), 5)).toBeNull();
  });

  it('opens the screens the web has, and none it hasn’t', () => {
    expect(pathFor('day', { date: '2025-03-03' })).toBe('/?day=2025-03-03');
    expect(pathFor('log', { date: '2025-03-03' })).toBe('/log?day=2025-03-03');
    expect(pathFor('drafts', { id: 'd1' })).toBe('/you/imports/drafts/d1');
    expect(pathFor('exercise_history', {})).toBeNull();
  });

  it('sends the day Today is showing, or today', () => {
    expect(screenOf('/', '?day=2025-03-03', '2025-03-10')).toEqual({ screen: 'log', date: '2025-03-03' });
    expect(screenOf('/trends', '?day=2025-03-03', '2025-03-10')).toEqual({
      screen: 'log',
      date: '2025-03-10',
    });
    expect(screenOf('/', '?day=nonsense', '2025-03-10').date).toBe('2025-03-10');
    expect(screenOf('/log', '?day=2025-03-04', '2025-03-10').date).toBe('2025-03-04');
  });

  it('reads a confirmation’s preview', () => {
    expect(previewLines({ changes: [{ action: 'DELETED', description: 'Toast' }] })).toEqual([
      'Remove Toast',
    ]);
    expect(previewLines({ section: 'Goals', addition: 'Run 10 km' })).toEqual(['Add to Goals:', 'Run 10 km']);
    expect(previewLines({ target: 2000 })).toEqual(['target: 2000']);
    expect(previewLines(null)).toEqual([]);
  });

  it('lists favourites, meals first', () => {
    expect(
      favouritesOf({
        foods: [{ id: 'f1', name: 'Toast' }],
        meals: [{ id: 'm1', name: 'Usual breakfast' }],
        activities: [{ id: 'a1', name: 'Walk' }, { name: 'no id' }],
      } as never).map((f) => f.kind),
    ).toEqual(['meal', 'food', 'activity']);
  });
});
