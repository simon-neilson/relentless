import { describe, expect, it } from 'vitest';
import {
  isShown,
  keyCount,
  lateLine,
  looksWrong,
  noSourceLine,
  sourceLine,
  typeName,
  type MetricStateView,
} from './states';

/** Where each metric comes from, and the words about it (SPEC §4.28), with made-up states. */
describe('metric states', () => {
  const hub = 'Health Connect';

  it('shows Coming in and Late, and hides No source and Ignored', () => {
    expect(isShown({ state: 'COMING_IN' })).toBe(true);
    expect(isShown({ state: 'LATE' })).toBe(true);
    expect(isShown({ state: 'NO_SOURCE' })).toBe(false);
    expect(isShown({ state: 'IGNORED' })).toBe(false);
    // Not known: shown, so a failed check never hides a figure.
    expect(isShown(undefined)).toBe(true);
  });

  it('says where a figure comes from: a device, your logging, or a calculation', () => {
    const watch: MetricStateView = { types: [{ key: 'sleep' }], lastDevice: 'Example Watch', logged: false };
    expect(sourceLine(watch, hub)).toBe('From Example Watch through Health Connect');
    expect(sourceLine({ types: [], logged: true }, hub)).toBe('Logged by you');
    expect(sourceLine({ from: ['intake.kcal', 'energy.out'] }, hub, { 'intake.kcal': 'Intake' })).toBe(
      'Worked out from Intake, energy.out',
    );
  });

  it('says why a metric is late and why one has no source', () => {
    const late: MetricStateView = {
      label: 'Sleep',
      cause: 'STOPPED',
      lastOn: '2026-12-01',
      lastDevice: 'Example Watch',
    };
    expect(lateLine(late, hub)).toBe('Nothing new for Sleep since 1 Dec. It last came from Example Watch.');
    expect(noSourceLine({ cause: 'NOT_ALLOWED', types: [{ key: 'restingHeartRate' }] }, hub)).toBe(
      'Allow Resting heart rate in Health Connect on your phone to bring it in.',
    );
    expect(typeName('heartRate')).toBe('Heart rate');
  });

  it('flags a figure outside the plausible range', () => {
    expect(looksWrong({ plausibleMin: 20, plausibleMax: 400 }, 900)).toBe(true);
    expect(looksWrong({ plausibleMin: 20, plausibleMax: 400 }, 84)).toBe(false);
    expect(looksWrong({}, 900)).toBe(false);
  });

  it('counts key metrics that have come in, leaving out I don’t track this', () => {
    expect(
      keyCount({
        states: [
          { state: 'COMING_IN' },
          { state: 'LATE' },
          { state: 'NO_SOURCE' },
          { state: 'NO_SOURCE', notTracked: true },
        ],
      }),
    ).toEqual({ arrived: 2, total: 3 });
  });
});

describe('goals held by their metric’s source (FR-MET-07)', () => {
  it('says waiting for data and paused in words', async () => {
    const { goalHoldLine, goalStatusWord } = await import('../today/Cards');
    const view: MetricStateView = {
      metric: 'sleep.duration',
      label: 'Sleep',
      cause: 'NEVER',
      types: [{ key: 'sleep' }],
    };
    const waiting = { status: 'NO_DATA', source: { hold: 'WAITING_FOR_DATA', metric: view } } as const;
    expect(goalStatusWord(waiting)).toBe('Waiting for data');
    expect(goalHoldLine(waiting)).toMatch(/^Waiting for data\. Nothing yet/);
    const paused = { status: 'PAUSED', source: { hold: 'PAUSED', metric: view } } as const;
    expect(goalStatusWord(paused)).toBe('Paused');
    expect(goalHoldLine(paused)).toMatch(/^Paused: Sleep stopped coming in/);
  });
});
