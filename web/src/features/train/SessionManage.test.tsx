import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import type { WorkoutView } from '../../api/types';
import { signedInApi, testClient, withClient, type FakeApi } from '../../test/fakeApi';
import { instantOf, SessionManage } from './SessionManage';

// Made-up sessions and types.
const catalog = {
  categories: [
    { id: 'c1', name: 'Made-up', types: [{ id: 't1', name: 'Timed thing', setRecords: ['time'] }] },
  ],
};

const finished = {
  id: 'w1',
  name: 'Timed thing',
  status: 'FINISHED',
  sessionTypeId: 't1',
  startedAt: '2026-12-01T07:00:00Z',
  endedAt: '2026-12-01T07:45:00Z',
  notes: '',
  summary: { activityEntryId: 'e1' },
} as WorkoutView;

let server: FakeApi;
afterEach(() => server.restore());

function show(view: WorkoutView) {
  const Wrapper = withClient(testClient());
  render(
    <Wrapper>
      <SessionManage view={view} />
    </Wrapper>,
  );
}

describe('changing a session from its panel', () => {
  it('saves only what changed', async () => {
    server = await signedInApi({
      'GET /api/v1/session-categories': () => catalog,
      'PATCH /api/v1/workouts/:id': () => finished,
    });
    show(finished);
    await userEvent.click(screen.getByRole('button', { name: 'Edit' }));
    const name = screen.getByLabelText('Name');
    await userEvent.clear(name);
    await userEvent.type(name, 'Renamed');
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(server.to('PATCH /api/v1/workouts/w1')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/workouts/w1')[0]!.body).toEqual({ name: 'Renamed' });
  });

  it('deletes through the log entry after asking, with Undo', async () => {
    server = await signedInApi({
      'GET /api/v1/session-categories': () => catalog,
      'DELETE /api/v1/entries/:id': () => ({ changesetId: 'x' }),
      'POST /api/v1/entries/:id/restore': () => ({}),
    });
    show(finished);
    await userEvent.click(screen.getByRole('button', { name: 'Delete' }));
    expect(screen.getByText('Delete this session?')).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: 'Keep it', hidden: true }));
    expect(server.to('DELETE /api/v1/entries/e1')).toHaveLength(0);

    await userEvent.click(screen.getByRole('button', { name: 'Delete' }));
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete', hidden: true }).at(-1)!);
    await waitFor(() => expect(server.to('DELETE /api/v1/entries/e1')).toHaveLength(1));
    await userEvent.click(await screen.findByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(server.to('POST /api/v1/entries/e1/restore')).toHaveLength(1));
  });

  it('discards a session under way after asking', async () => {
    server = await signedInApi({
      'GET /api/v1/session-categories': () => catalog,
      'DELETE /api/v1/workouts/:id': () => new Response(null, { status: 204 }),
    });
    show({ ...finished, status: 'ACTIVE', endedAt: null, summary: undefined } as WorkoutView);
    expect(screen.queryByRole('button', { name: 'Edit' })).toBeNull();
    await userEvent.click(screen.getByRole('button', { name: 'Discard session' }));
    await userEvent.click(screen.getByRole('button', { name: 'Discard', hidden: true }));
    await waitFor(() => expect(server.to('DELETE /api/v1/workouts/w1')).toHaveLength(1));
    expect(await screen.findByText('Discarded. Nothing of it was kept.')).toBeTruthy();
  });

  it('takes an end before the start as the next day', () => {
    const start = instantOf('2026-12-01', '23:30');
    expect(instantOf('2026-12-01', '00:15', start).getDate()).toBe(2);
  });
});
