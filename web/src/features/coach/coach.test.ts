import { describe, expect, it } from 'vitest';
import { digest, withoutReferences } from './markdown';
import { parseEvents, type CoachEvent } from './stream';
import { step } from './useCoachRun';

async function collect(chunks: string[]): Promise<CoachEvent[]> {
  async function* source() {
    for (const chunk of chunks) yield chunk;
  }
  const events: CoachEvent[] = [];
  for await (const event of parseEvents(source())) events.push(event);
  return events;
}

describe('parseEvents', () => {
  it('reads events split anywhere across chunks', async () => {
    const events = await collect([
      'event: phase\ndata: {"phase":"CHECKING_DATA"}\n\nevent: te',
      'xt\ndata: {"delta":"Protein "}\n\nevent: text\r\ndata: {"delta":"first."}\r\n\r\n',
      'event: reset\ndata: {}\n\nevent: mystery\ndata: {}\n\nevent: error\ndata: {"code":"X","message":"m"}',
    ]);
    expect(events).toEqual([
      { type: 'phase', phase: 'CHECKING_DATA' },
      { type: 'text', delta: 'Protein ' },
      { type: 'text', delta: 'first.' },
      { type: 'reset' },
      { type: 'error', code: 'X', message: 'm' },
    ]);
  });

  it('folds events into what the screen shows', () => {
    let run = { text: '', running: true };
    run = step(run, { type: 'text', delta: 'a' });
    run = step(run, { type: 'reset' });
    run = step(run, { type: 'text', delta: 'b' });
    expect(run.text).toBe('b');
  });
});

describe('digest', () => {
  it('leads with the callout, never the goals table, and lists the topics', () => {
    const result = digest(
      [
        '## 🎯 Goals',
        '| Goal | Status |',
        '|---|---|',
        '| Protein | On track |',
        '',
        '> **Protein** is the one to watch {{stat:abc}} today.',
        '',
        '## 🍽️ Today’s food',
        'Dinner needs about 45 g.',
        '{{chart:weight:2026-11-01:2026-12-01}}',
      ].join('\n'),
    );
    expect(result.headline).toBe('**Protein** is the one to watch today.');
    expect(result.topics).toEqual(['Goals', 'Today’s food']);
  });

  it('falls back to the first paragraph or bullet', () => {
    expect(digest('## Training\n- **Push** day: add a set\n- rest').headline).toBe('**Push** day: add a set');
    expect(digest('Steady week.\n\nMore.').headline).toBe('Steady week.');
    expect(digest('').headline).toBeNull();
  });

  it('drops stat and context markers', () => {
    expect(withoutReferences('84.6 kg {{stat:x1}} and {{ctx:goals}}.')).toBe('84.6 kg and.');
  });
});
