import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import type { TrendResponse } from './data';
import { earlyRead } from './TrendsPage';

const trend = (over: Partial<TrendResponse>): TrendResponse =>
  ({ window: { from: '2026-03-01', to: '2026-03-28' }, ...over }) as TrendResponse;

describe('early reads (FR-COACH-13)', () => {
  it('says a trend on a few readings is early, and nothing once it is firm', () => {
    expect(earlyRead(trend({ confidence: fixture({ tier: 'EARLY', readings: 4 }) }))).toBe(' · early read');
    expect(earlyRead(trend({ confidence: fixture({ tier: 'FEW', readings: 2 }) }))).toBe(
      ' · too few readings for a direction yet',
    );
    expect(earlyRead(trend({ confidence: fixture({ tier: 'FIRM', readings: 12 }) }))).toBe('');
    expect(earlyRead(trend({}))).toBe('');
  });

  it('says when the trend started again inside the period', () => {
    expect(
      earlyRead(trend({ confidence: fixture({ tier: 'EARLY', readings: 4 }), restartedOn: '2026-03-23' })),
    ).toBe(' · early read, trend started again 23 Mar');
    expect(
      earlyRead(trend({ confidence: fixture({ tier: 'FIRM', readings: 9 }), restartedOn: '2026-03-10' })),
    ).toBe(' · trend started again 10 Mar');
    expect(
      earlyRead(trend({ confidence: fixture({ tier: 'FIRM', readings: 9 }), restartedOn: '2026-02-10' })),
    ).toBe('');
  });
});
