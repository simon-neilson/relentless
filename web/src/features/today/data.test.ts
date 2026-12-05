import { describe, expect, it } from 'vitest';
import type { SyncStatus, TypeStatus } from '../../api/types';
import { emptyTileReason, shownCards, syncTypeOf } from './data';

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

describe('why a tile synced from the phone is empty', () => {
  const status = (types: Partial<TypeStatus>[]): SyncStatus =>
    ({ hub: 'HEALTH_CONNECT', lastSyncedAt: '2026-12-05T03:00:00Z', types }) as SyncStatus;

  it('names the phone sync type of sleep and heart rate, and nothing else', () => {
    expect(syncTypeOf('sleep.duration')).toBe('sleep');
    expect(syncTypeOf('heart.resting')).toBe('restingHeartRate');
    expect(syncTypeOf('heart.avg')).toBe('heartRate');
    expect(syncTypeOf('measurement.weight')).toBeNull();
  });

  it('says when nothing has reached Health Connect, the type is off, or it has gone quiet', () => {
    expect(emptyTileReason('sleep', status([{ key: 'sleep', health: 'NO_DATA' }]))).toBe(
      'None in Health Connect on your phone yet',
    );
    expect(emptyTileReason('sleep', status([{ key: 'sleep', health: 'OFF' }]))).toBe(
      'Off in the phone app’s sync settings',
    );
    expect(
      emptyTileReason(
        'sleep',
        status([{ key: 'sleep', health: 'STALE', lastArrivedAt: '2026-12-01T20:00:00Z' }]),
      ),
    ).toMatch(/^Last from your phone \d+ Dec$/);
  });

  it('says nothing when syncing is fine and there is just none for the day', () => {
    expect(emptyTileReason('sleep', status([{ key: 'sleep', health: 'OK' }]))).toBeNull();
    expect(emptyTileReason(null, status([]))).toBeNull();
  });

  it('says when the phone has never synced', () => {
    expect(emptyTileReason('sleep', { hub: 'HEALTH_CONNECT', types: [] } as unknown as SyncStatus)).toBe(
      'Your phone hasn’t synced yet',
    );
  });
});
