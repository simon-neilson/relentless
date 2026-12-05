import { describe, expect, it } from 'vitest';
import { choicesFor, readsAsQuestion, type Destination } from './findOrAdd';

// Made-up names.
const all: Destination[] = [
  { kind: 'Goal', label: 'Lighter by spring', path: '/goals/a' },
  { kind: 'Chart', label: 'Steps', path: '/trends?metrics=activity.steps' },
  { kind: 'Category', label: 'Kitecraft', path: '/train?category=kitecraft' },
  { kind: 'Screen', label: 'Your week', path: '/your-week' },
];

describe('Find or add (FR-WEB-15)', () => {
  it('lists what a name matches to jump to, then logging it and asking', () => {
    const choices = choicesFor('step', all);

    expect(choices[0]).toEqual({ type: 'go', to: all[1] });
    expect(choices.slice(1).map((c) => c.type)).toEqual(['log', 'ask']);
  });

  it('matches every typed word anywhere in a name', () => {
    expect(choicesFor('by light', all)[0]).toEqual({ type: 'go', to: all[0] });
  });

  it('offers asking first when the text reads as a question', () => {
    const choices = choicesFor('how did I sleep?', all);

    expect(choices.map((c) => c.type)).toEqual(['ask', 'log']);
    expect(choices[0]).toEqual({ type: 'ask', text: 'how did I sleep?' });
  });

  it('offers logging first for anything else', () => {
    expect(choicesFor('walked 40 minutes', all).map((c) => c.type)).toEqual(['log', 'ask']);
  });

  it('lists settings found after the rest, before logging and asking', () => {
    const setting: Destination = { kind: 'Setting', label: 'Gym weights', path: '/you/settings?c=details' };
    const choices = choicesFor('pounds', [], 6, [setting]);
    expect(choices.map((c) => c.type)).toEqual(['go', 'log', 'ask']);
    expect(choices[0]).toEqual({ type: 'go', to: setting });
  });

  it('offers nothing for nothing typed', () => {
    expect(choicesFor('   ', all)).toEqual([]);
  });

  it('reads a question by its mark or its first word', () => {
    expect(readsAsQuestion('should I rest today')).toBe(true);
    expect(readsAsQuestion('two eggs on toast')).toBe(false);
    expect(readsAsQuestion('isotonic drink')).toBe(false);
  });
});
