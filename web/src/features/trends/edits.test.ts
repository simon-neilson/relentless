import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Entry } from '../../api/types';
import { changedElsewhere } from '../../api/client';
import { json, signedInApi, testClient, withClient, type FakeApi } from '../../test/fakeApi';
import {
  isFoodMetric,
  isSynced,
  useAddReading,
  useChangeReading,
  useCorrect,
  useDayEntries,
  useDeleteEntry,
  useLeaveOut,
  useRemoveCorrection,
  useUndo,
  type OverrideView,
} from './edits';

// Editing a day from Trends (FR-HIST-01, FR-HIST-02, FR-HIST-04). Made-up figures throughout.
const DAY = '2026-11-20';
const CHANGED = { changesetId: 'cs-1' };

describe('editing a day from Trends', () => {
  let server: FakeApi;

  afterEach(() => server.restore());

  function hook<T>(use: () => T) {
    const client = testClient();
    const invalidated = vi.spyOn(client, 'invalidateQueries');
    const rendered = renderHook(use, { wrapper: withClient(client) });
    return { ...rendered, invalidated };
  }

  it('lists the day’s entries, leaving out deleted ones', async () => {
    server = await signedInApi({
      'GET /api/v1/entries': () => ({
        entries: [
          { id: 'e1', kind: 'MEASUREMENT', deleted: false },
          { id: 'e2', kind: 'MEASUREMENT', deleted: true },
        ],
      }),
    });

    const { result } = hook(() => useDayEntries(DAY));

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data!.map((e) => e.id)).toEqual(['e1']);
    const call = server.to('GET /api/v1/entries')[0]!;
    expect(call.query.get('from')).toBe(DAY);
    expect(call.query.get('to')).toBe(DAY);
  });

  it('adds a reading as a measurement entry, once, and refreshes every view of the day', async () => {
    server = await signedInApi({ 'POST /api/v1/entries': () => CHANGED });
    const { result, invalidated } = hook(() => useAddReading(DAY, 'weight'));

    let changeset: string | undefined;
    await act(async () => {
      changeset = await result.current.mutateAsync({ value: 80.4, time: '07:15' });
    });

    expect(changeset).toBe('cs-1');
    const call = server.to('POST /api/v1/entries')[0]!;
    expect(call.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    expect(call.headers.get('Authorization')).toBe('Bearer test-token');
    expect(call.body).toEqual({
      description: 'Added in Trends',
      entries: [
        {
          kind: 'MEASUREMENT',
          occurredOn: DAY,
          time: '07:15',
          measurement: { typeKey: 'weight', value: 80.4, value2: null, note: null },
        },
      ],
    });
    const keys = invalidated.mock.calls.map(([filter]) => filter?.queryKey?.[0]);
    expect(keys).toEqual(expect.arrayContaining(['trends-day', 'trend', 'explain', 'day', 'history']));
  });

  it('changes a reading, clearing its time when none is given', async () => {
    server = await signedInApi({ 'PATCH /api/v1/entries/:id': () => CHANGED });
    const { result } = hook(() => useChangeReading());

    await act(async () => {
      await result.current.mutateAsync({
        entry: { id: 'e1' },
        input: { value: 120, value2: 80, time: null },
      });
    });

    const call = server.to('PATCH /api/v1/entries/e1')[0]!;
    expect(call.body).toEqual({ clearTime: true, measurement: { value: 120, value2: 80, note: '' } });
  });

  it('names the version a change was made from, and a delete too (FR-SYNC-05)', async () => {
    server = await signedInApi({
      'PATCH /api/v1/entries/:id': () => CHANGED,
      'DELETE /api/v1/entries/:id': () =>
        json(409, { status: 409, detail: 'Changed on another device.', reason: 'CHANGED_ELSEWHERE' }),
    });
    const changing = hook(() => useChangeReading());
    const deleting = hook(() => useDeleteEntry());

    await act(async () => {
      await changing.result.current.mutateAsync({
        entry: { id: 'e1', version: 4 },
        input: { value: 81, time: '07:00' },
      });
    });
    let refused: unknown;
    await act(async () => {
      await deleting.result.current.mutateAsync({ id: 'e1', version: 4 }).catch((error: unknown) => {
        refused = error;
      });
    });

    expect(server.to('PATCH /api/v1/entries/e1')[0]!.body).toMatchObject({ expectedVersion: 4 });
    expect(server.to('DELETE /api/v1/entries/e1')[0]!.query.get('expectedVersion')).toBe('4');
    expect(changedElsewhere(refused)).toBe(true);
  });

  it('deletes an entry and puts a change back with Undo, asking before overwriting a later change', async () => {
    server = await signedInApi({
      'DELETE /api/v1/entries/:id': () => CHANGED,
      'POST /api/v1/changesets/:id/undo': () => ({ changesetId: 'cs-2' }),
    });
    const deleting = hook(() => useDeleteEntry());
    const undoing = hook(() => useUndo());

    await act(async () => {
      await deleting.result.current.mutateAsync({ id: 'e1' });
      await undoing.result.current.mutateAsync('cs-1');
    });

    expect(server.to('DELETE /api/v1/entries/e1')[0]!.headers.get('Idempotency-Key')).toBeTruthy();
    expect(server.to('POST /api/v1/changesets/cs-1/undo')[0]!.body).toEqual({ conflictMode: 'ASK' });
  });

  it('corrects a device’s figure with an override and a reason, never by editing it', async () => {
    server = await signedInApi({ 'POST /api/v1/overrides': () => CHANGED });
    const { result } = hook(() => useCorrect(DAY, 'STEPS'));

    await act(async () => {
      await result.current.mutateAsync({ value: 6000, reason: 'Watch left on the charger' });
    });

    expect(server.to('POST /api/v1/overrides')[0]!.body).toEqual({
      date: DAY,
      metric: 'STEPS',
      mode: 'REPLACE',
      value: 6000,
      reason: 'Watch left on the charger',
    });
    expect(server.to('PATCH /api/v1/entries/e1')).toHaveLength(0);
  });

  it('leaves a synced reading out with an exclusion, and can bring it back', async () => {
    server = await signedInApi({
      'POST /api/v1/overrides': () => CHANGED,
      'DELETE /api/v1/overrides/:id': () => ({ changesetId: 'cs-3' }),
    });
    const leaving = hook(() => useLeaveOut(DAY));
    const removing = hook(() => useRemoveCorrection());

    await act(async () => {
      await leaving.result.current.mutateAsync({ entryId: 'e9', reason: 'Scale misread' });
      await removing.result.current.mutateAsync({ id: 'o1' } as OverrideView);
    });

    expect(server.to('POST /api/v1/overrides')[0]!.body).toEqual({
      date: DAY,
      metric: 'MEASUREMENT',
      mode: 'EXCLUDE',
      targetEntryId: 'e9',
      reason: 'Scale misread',
    });
    expect(server.to('DELETE /api/v1/overrides/o1')).toHaveLength(1);
  });

  it('surfaces a refused change as an error, with nothing refreshed', async () => {
    server = await signedInApi({ 'POST /api/v1/entries': () => new Response(null, { status: 422 }) });
    const { result, invalidated } = hook(() => useAddReading(DAY, 'weight'));

    await act(async () => {
      await expect(result.current.mutateAsync({ value: -1, time: null })).rejects.toMatchObject({
        status: 422,
      });
    });

    expect(invalidated).not.toHaveBeenCalled();
  });

  it('knows food metrics and synced readings', async () => {
    server = await signedInApi({});
    expect(isFoodMetric('intake.kcal')).toBe(true);
    expect(isFoodMetric('meals.count')).toBe(true);
    expect(isFoodMetric('alcohol.stdDrinks')).toBe(true);
    expect(isFoodMetric('measurement.weight')).toBe(false);
    expect(isSynced({ source: 'HEALTH_CONNECT' } as Entry)).toBe(true);
    expect(isSynced({ source: 'SOURCE' } as Entry)).toBe(true);
    expect(isSynced({ source: 'FORM' } as Entry)).toBe(false);
  });
});
