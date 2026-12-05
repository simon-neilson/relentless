import { fixture } from '../../test/fixture';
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
    expect(isShown(fixture({ state: 'COMING_IN' }))).toBe(true);
    expect(isShown(fixture({ state: 'LATE' }))).toBe(true);
    expect(isShown(fixture({ state: 'NO_SOURCE' }))).toBe(false);
    expect(isShown(fixture({ state: 'IGNORED' }))).toBe(false);
    // Not known: shown, so a failed check never hides a figure.
    expect(isShown(undefined)).toBe(true);
  });

  it('says where a figure comes from: a device, your logging, or a calculation', () => {
    const watch: MetricStateView = fixture({
      types: [fixture({ key: 'sleep' })],
      lastDevice: 'Example Watch',
      logged: false,
    });
    expect(sourceLine(watch, hub)).toBe('From Example Watch through Health Connect');
    expect(sourceLine(fixture({ types: [], logged: true }), hub)).toBe('Logged by you');
    expect(
      sourceLine(fixture({ from: ['intake.kcal', 'energy.out'] }), hub, { 'intake.kcal': 'Intake' }),
    ).toBe('Worked out from Intake, energy.out');
  });

  it('says why a metric is late and why one has no source', () => {
    const late: MetricStateView = fixture({
      label: 'Sleep',
      cause: 'STOPPED',
      lastOn: '2026-12-01',
      lastDevice: 'Example Watch',
    });
    expect(lateLine(late, hub)).toBe('Nothing new for Sleep since 1 Dec. It last came from Example Watch.');
    expect(
      noSourceLine(fixture({ cause: 'NOT_ALLOWED', types: [fixture({ key: 'restingHeartRate' })] }), hub),
    ).toBe('Allow Resting heart rate in Health Connect on your phone to bring it in.');
    expect(typeName('heartRate')).toBe('Heart rate');
  });

  it('flags a figure outside the plausible range', () => {
    expect(looksWrong(fixture({ plausibleMin: 20, plausibleMax: 400 }), 900)).toBe(true);
    expect(looksWrong(fixture({ plausibleMin: 20, plausibleMax: 400 }), 84)).toBe(false);
    expect(looksWrong(fixture({}), 900)).toBe(false);
  });

  it('counts key metrics that have come in, leaving out I don’t track this', () => {
    expect(
      keyCount(
        fixture({
          states: [
            fixture({ state: 'COMING_IN' }),
            fixture({ state: 'LATE' }),
            fixture({ state: 'NO_SOURCE' }),
            fixture({ state: 'NO_SOURCE', notTracked: true }),
          ],
        }),
      ),
    ).toEqual({ arrived: 2, total: 3 });
  });
});

describe('goals held by their metric’s source (FR-MET-07)', () => {
  it('says waiting for data and paused in words', async () => {
    const { goalHoldLine, goalStatusWord } = await import('../today/Cards');
    const view: MetricStateView = fixture({
      metric: 'sleep.duration',
      label: 'Sleep',
      cause: 'NEVER',
      types: [fixture({ key: 'sleep' })],
    });
    const waiting: Parameters<typeof goalStatusWord>[0] = fixture({
      status: 'NO_DATA',
      source: { hold: 'WAITING_FOR_DATA', metric: view },
    });
    expect(goalStatusWord(waiting)).toBe('Waiting for data');
    expect(goalHoldLine(waiting)).toMatch(/^Waiting for data\. Nothing yet/);
    const paused: Parameters<typeof goalStatusWord>[0] = fixture({
      status: 'PAUSED',
      source: { hold: 'PAUSED', metric: view },
    });
    expect(goalStatusWord(paused)).toBe('Paused');
    expect(goalHoldLine(paused)).toMatch(/^Paused: Sleep stopped coming in/);
  });
});
