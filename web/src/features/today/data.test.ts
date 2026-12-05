import { describe, expect, it } from 'vitest';
import { shownCards } from './data';

describe('shownCards (FR-TRD-12)', () => {
  it('holds the food cards back until the layout loads', () => {
    expect(shownCards(undefined)).toEqual(['recap', 'coach', 'metrics', 'session', 'timeline']);
  });

  it('follows the server once it has loaded', () => {
    const layout = {
      cards: [
        { key: 'budget', shown: false, auto: true },
        { key: 'coach', shown: true },
        { key: 'energy', shown: false, auto: true },
        { key: 'macros', shown: true, auto: false },
      ],
      metrics: [],
      foodInUse: false,
    };
    expect(shownCards(layout)).toEqual(['recap', 'coach', 'macros', 'metrics', 'session', 'timeline']);
  });
});
