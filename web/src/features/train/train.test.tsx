import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import type { BlockGrid, BlockItem, WorkoutItem } from '../../api/types';
import { PanelProvider } from '../../shell/panel';
import { BlockGridTable } from './BlockGridTable';
import {
  arrowPercent,
  clock,
  effort,
  isWeightAndReps,
  load,
  percent,
  set,
  setFigures,
  toRpe,
  volume,
  withEffort,
} from './format';
import { gridRows, gridToDelimited, initiallyOpen, shadeOf } from './grid';
import { changeOf, sortWorkouts } from './SessionsTable';
import { recordsWeight, type SessionCategoriesResponse } from './sessionMenu';
import { sortedBlocks } from './TrainPage';

// Made-up figures.
const grid = {
  blockId: 'b1',
  name: 'Strength block',
  status: 'ACTIVE',
  weeks: 3,
  sessionsDone: 3,
  sessionsPlanned: 6,
  blockVolume: 21000,
  sessions: [
    {
      sessionTemplateId: 's1',
      name: 'Push',
      cells: [
        { week: 1, status: 'DONE', volume: 5000, percentChange: null, workoutId: 'w1' },
        { week: 2, status: 'DONE', volume: 5500, percentChange: 10, workoutId: 'w2' },
        { week: 3, status: 'NOT_DONE' },
      ],
      exercises: [
        {
          exerciseId: 'e1',
          name: 'Bench press',
          cells: [
            { week: 1, volume: 2000, sets: [{ kind: 'WORKING', loadEntered: 80, reps: 8 }] },
            {
              week: 2,
              volume: 2200,
              percentChange: 10,
              sets: [{ kind: 'WORKING', loadEntered: 82.5, reps: 8 }],
            },
          ],
        },
        {
          exerciseId: 'e2',
          name: 'Dips, weighted',
          cells: [{ week: 2, volume: 2600 }],
        },
      ],
    },
    {
      sessionTemplateId: 's2',
      name: 'Pull',
      cells: [
        { week: 1, status: 'DONE', volume: 4800, workoutId: 'w3' },
        { week: 2, status: 'LIVE', progress: 0.4 },
      ],
      exercises: [],
    },
  ],
  weekTotals: [
    { week: 1, volume: 9800, sessionsDone: 2, sessionsPlanned: 2 },
    { week: 2, volume: 5500, percentChange: -43.9, sessionsDone: 1, sessionsPlanned: 2 },
    { week: 3, volume: 0, sessionsDone: 0, sessionsPlanned: 2 },
  ],
} as BlockGrid;

function wrap(children: ReactNode) {
  return (
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter>
        <PanelProvider>{children}</PanelProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe('training figures', () => {
  it('reads like the phone', () => {
    expect(load(42.5)).toBe('42.5');
    expect(load(40)).toBe('40');
    expect(volume(5202.4)).toBe('5,202');
    expect(volume(null)).toBe('–');
    expect(percent(15.3)).toBe('+15.3%');
    expect(percent(-0.6)).toBe('−0.6%');
    expect(arrowPercent(15.3)).toBe('▲ 15.3%');
    expect(arrowPercent(-4)).toBe('▼ 4.0%');
    expect(set(98.2, 7)).toBe('98.2 × 7');
  });
});

describe('block grid', () => {
  it('starts with every session closed, so the whole block is in view', () => {
    const rows = gridRows(grid, initiallyOpen());
    expect(rows.every((r) => r.kind === 'session')).toBe(true);
  });

  it('lists open sessions with their exercises under them', () => {
    const first = grid.sessions?.[0]?.sessionTemplateId ?? '';
    const rows = gridRows(grid, new Set([first]));
    expect(rows.map((r) => (r.kind === 'session' ? r.session.name : r.exercise.name))).toEqual([
      'Push',
      'Bench press',
      'Dips, weighted',
      'Pull',
    ]);
  });

  it('shades up in blue and down in amber, deeper for bigger changes', () => {
    expect(shadeOf(null)).toBeNull();
    expect(shadeOf(0)).toBeNull();
    expect(shadeOf(5)).toEqual({ tone: 'up', strength: 0.13 });
    expect(shadeOf(80)?.strength).toBe(0.35);
    expect(shadeOf(-12)).toEqual({ tone: 'down', strength: 0.16 });
  });

  it('copies as rows of text, quoting names with commas for CSV', () => {
    const csv = gridToDelimited(grid, ',').split('\n');
    expect(csv[0]).toBe('Session,Exercise,Week 1,Week 2,Week 3');
    expect(csv[1]).toBe('Push,,5000,5500,');
    expect(csv[3]).toBe('Push,"Dips, weighted",,2600,');
    expect(csv.at(-1)).toBe('Week total,,9800,5500,0');
    expect(gridToDelimited(grid, '\t').split('\n')[3]).toBe('Push\tDips, weighted\t\t2600\t');
  });

  it('shows each week, opens and closes a session, and sorts its exercises by a week', async () => {
    const user = userEvent.setup();
    render(wrap(<BlockGridTable grid={grid} />));
    const table = screen.getByRole('table');
    expect(within(table).getByRole('columnheader', { name: /week 3/i })).toBeInTheDocument();
    expect(within(table).getByText('live · 40%')).toBeInTheDocument();
    expect(within(table).getAllByText('not done').length).toBeGreaterThan(0);
    // Every session starts closed; opening one shows its exercises.
    expect(within(table).queryByText('80 × 8')).not.toBeInTheDocument();
    await user.click(within(table).getByRole('button', { name: 'Push' }));
    expect(within(table).getByText('80 × 8')).toBeInTheDocument();

    const names = () =>
      within(table)
        .getAllByRole('rowheader')
        .map((cell) => cell.textContent);
    await user.click(within(table).getByRole('button', { name: 'Week 2' }));
    expect(names().slice(1, 3)).toEqual(['Dips, weighted', 'Bench press']);

    await user.click(within(table).getByRole('button', { name: 'Push' }));
    expect(within(table).queryByText('Bench press')).not.toBeInTheDocument();
  });
});

describe('sessions and blocks', () => {
  const workouts = [
    {
      id: 'a',
      name: 'Push',
      occurredOn: '2026-11-20',
      startedAt: '2026-11-20T07:00:00Z',
      volume: 5000,
      previousVolume: 4000,
    },
    { id: 'b', name: 'Pull', occurredOn: '2026-11-22', startedAt: '2026-11-22T07:00:00Z', volume: 4500 },
    {
      id: 'c',
      name: 'Legs',
      occurredOn: '2026-11-24',
      startedAt: '2026-11-24T07:00:00Z',
      volume: 6000,
      previousVolume: 6400,
    },
  ] as WorkoutItem[];

  it('works out the change on last time', () => {
    expect(changeOf(workouts[0]!)).toBe(25);
    expect(changeOf(workouts[1]!)).toBeNull();
    expect(changeOf(workouts[2]!)).toBe(-6.3);
  });

  it('sorts with gaps last either way', () => {
    expect(sortWorkouts(workouts, 'date', true).map((w) => w.id)).toEqual(['c', 'b', 'a']);
    expect(sortWorkouts(workouts, 'change', true).map((w) => w.id)).toEqual(['a', 'c', 'b']);
    expect(sortWorkouts(workouts, 'change', false).map((w) => w.id)).toEqual(['c', 'a', 'b']);
  });

  // A made-up catalog: one type that records weight, one that records time.
  const catalog = {
    categories: [
      { id: 'c1', types: [{ id: 'lift', setRecords: ['weight', 'reps'] }] },
      { id: 'c2', types: [{ id: 'timed', setRecords: ['time'] }] },
    ],
  } as SessionCategoriesResponse;

  it('counts kg only for sessions whose type records weight', () => {
    expect(recordsWeight(catalog, 'lift')).toBe(true);
    expect(recordsWeight(catalog, 'timed')).toBe(false);
    // Unknown, or before types load: as every session was.
    expect(recordsWeight(catalog, 'other')).toBe(true);
    expect(recordsWeight(undefined, 'timed')).toBe(true);
    const timed = { ...workouts[0]!, sessionTypeId: 'timed', volume: 0, previousVolume: 0 } as WorkoutItem;
    expect(changeOf(timed, catalog)).toBeNull();
  });

  it('shows a set as its exercise records it', () => {
    expect(setFigures(['WEIGHT', 'REPS'], { loadEntered: 60, reps: 8 })).toBe('60 × 8');
    expect(setFigures([], { loadEntered: 60, reps: 8 })).toBe('60 × 8');
    expect(setFigures(['TIME'], { durationSeconds: 45 })).toBe('0:45');
    expect(setFigures(['DISTANCE', 'TIME'], { distanceMeters: 400, durationSeconds: 95 })).toBe(
      '400 m · 1:35',
    );
    expect(setFigures(['COUNT', 'TIME'], { count: 12, durationSeconds: 3725 })).toBe('1:02:05 · 12');
    expect(setFigures(['NUMBER'], { value: 7 }, 'points')).toBe('7 points');
    expect(setFigures(['DONE'], {})).toBe('Done');
    expect(clock(null)).toBe('–');
    expect(isWeightAndReps(['TIME'])).toBe(false);
    expect(isWeightAndReps(undefined)).toBe(true);
  });

  it('shows effort as RPE or reps left, one measure stored as RPE (FR-TRN-12)', () => {
    expect(toRpe(2, 'rir')).toBe(8);
    expect(toRpe(8.5, 'rpe')).toBe(8.5);
    expect(effort(8, 'rpe')).toBe('@ 8');
    expect(effort(7.5, 'rpe')).toBe('@ 7.5');
    expect(effort(8, 'rir')).toBe('2 RIR');
    expect(effort(null, 'rir')).toBe('');
    expect(withEffort('100 × 8', 9, 'rpe')).toBe('100 × 8 · @ 9');
    expect(withEffort('100 × 8', undefined, 'rpe')).toBe('100 × 8');
  });

  it('puts the running block first, then planned, then finished', () => {
    const blocks = [
      { id: 'old', status: 'COMPLETED', startDate: '2026-08-01' },
      { id: 'next', status: 'PLANNED', startDate: '2026-12-20' },
      { id: 'older', status: 'COMPLETED', startDate: '2026-05-01' },
      { id: 'now', status: 'ACTIVE', startDate: '2026-11-01' },
    ] as BlockItem[];
    expect(sortedBlocks(blocks).map((b) => b.id)).toEqual(['now', 'next', 'old', 'older']);
  });
});
