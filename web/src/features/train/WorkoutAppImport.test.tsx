import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { signedInApi, testClient, withClient, type FakeApi } from '../../test/fakeApi';
import { WorkoutAppImport } from './WorkoutAppImport';

// Made-up figures.
const result = (dryRun: boolean, unit: string) => ({
  dryRun,
  weightUnit: unit,
  unitFromFile: false,
  sessionsInFile: 4,
  sessionsAdded: 3,
  setsAdded: 18,
  first: '2026-05-04',
  last: '2026-05-12',
  duplicates: [{ date: '2026-05-08', name: 'Upper', reason: 'IN_TRAIN', matched: 'Push' }],
  duplicateCount: 1,
  exercises: [
    { name: 'Bench Press (Barbell)', source: 'EXISTING', matched: 'Flat bench', sets: 9 },
    { name: 'Dragon Crunch', source: 'NEW', matched: null, sets: 3 },
  ],
  leftOut: [],
  burnsPending: 3,
});

describe('Import from another app (FR-TRN-50)', () => {
  let server: FakeApi;
  afterEach(() => server.restore());

  it('previews the file, rereads it in pounds, then imports it and starts the burns', async () => {
    server = await signedInApi({
      'GET /api/v1/me': () => ({ units: 'METRIC' }),
      'POST /api/v1/training/history/workout-app': (call) =>
        result(call.query.get('dryRun') === 'true', call.query.get('weightUnit') ?? 'KG'),
      'POST /api/v1/workouts/burns/start': () => ({ remaining: 3 }),
    });
    const onClose = vi.fn();
    render(<WorkoutAppImport onClose={onClose} />, { wrapper: withClient(testClient()) });

    const file = new File(['Date,Workout Name'], 'workouts.csv', { type: 'text/csv' });
    await userEvent.upload(screen.getByLabelText('Choose a workout export'), file);

    expect(await screen.findByText(/3 sessions · 18 sets/)).toBeInTheDocument();
    expect(screen.getByText('1 session already here, left out')).toBeInTheDocument();
    expect(screen.getByText(/same as Push in Train/)).toBeInTheDocument();
    expect(screen.getByText(/yours: Flat bench/)).toBeInTheDocument();
    const checks = server.to('POST /api/v1/training/history/workout-app');
    expect(checks).toHaveLength(1);
    expect(checks[0]!.query.get('dryRun')).toBe('true');
    expect(checks[0]!.query.get('weightUnit')).toBe('KG');

    await userEvent.click(screen.getByRole('radio', { name: 'lb', hidden: true }));
    await expect.poll(() => server.to('POST /api/v1/training/history/workout-app')).toHaveLength(2);
    expect(server.to('POST /api/v1/training/history/workout-app')[1]!.query.get('weightUnit')).toBe('LB');

    await userEvent.click(await screen.findByRole('button', { name: 'Import 3 sessions', hidden: true }));
    expect(await screen.findByText(/Added 3 sessions\./)).toBeInTheDocument();
    const sent = server.to('POST /api/v1/training/history/workout-app').at(-1)!;
    expect(sent.query.get('dryRun')).toBe('false');
    expect(sent.query.get('weightUnit')).toBe('LB');
    await expect.poll(() => server.to('POST /api/v1/workouts/burns/start')).toHaveLength(1);
  });
});
