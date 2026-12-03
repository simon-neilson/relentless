import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import { categoryBar, money, recordsText } from './data';
import MoneyPage from './MoneyPage';

// Money on the desk (FR-MON-12, FR-WEB-09): off until turned on, then the month and every record as
// a table that's filtered, multi-selected and placed, confirmed or deleted as one change. Made-up
// figures and payees.
const wallet = { id: 'a1', name: 'Wallet', kind: 'cash', keptByHand: true, balanceCents: 12_000 };
const food = { id: 'c1', name: 'Food', kind: 'SPENDING' };
const fun = { id: 'c2', name: 'Fun', kind: 'SPENDING' };
const records = [
  {
    id: 't1',
    accountId: 'a1',
    occurredOn: '2026-12-02',
    amountCents: -1_250,
    description: 'Corner grocer',
    categoryId: 'c1',
    categoryConfirmed: false,
  },
  {
    id: 't2',
    accountId: 'a1',
    occurredOn: '2026-12-01',
    amountCents: -900,
    description: 'Pier arcade',
    categoryId: null,
    categoryConfirmed: false,
  },
  {
    id: 't3',
    accountId: 'a1',
    occurredOn: '2026-11-30',
    amountCents: -3_000,
    description: 'Cinema tickets',
    categoryId: 'c2',
    categoryConfirmed: true,
  },
];

let server: FakeApi;

afterEach(() => server.restore());

async function open(routes: Record<string, Handler> = {}, path = '/you/money') {
  server = await signedInApi({
    'GET /api/v1/money/settings': () => ({ enabled: true, homeCurrency: 'AUD' }),
    'GET /api/v1/money/summary': () => ({
      from: '2026-11-15',
      to: '2026-12-14',
      spentCents: 5_150,
      inCents: 0,
      judgedTo: '2026-12-02',
      missing: [],
      accounts: [wallet],
      byCategory: [
        { categoryId: 'c2', name: 'Fun', spentCents: 3_000, usualCents: 2_000 },
        { categoryId: 'c1', name: 'Food', spentCents: 1_250, usualCents: null },
      ],
    }),
    'GET /api/v1/money/categories': () => ({ categories: [food, fun] }),
    'GET /api/v1/money/transactions': () => ({ transactions: records }),
    'GET /api/v1/goals': () => ({ goals: [] }),
    'POST /api/v1/money/transactions/batch': () => ({ changed: 2, changesetId: 'cs1' }),
    'POST /api/v1/changesets/:id/undo': () => ({}),
    ...routes,
  });
  const router = createMemoryRouter([{ path: '/you/money', element: <MoneyPage /> }], {
    initialEntries: [path],
  });
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
  return router;
}

const table = async () => screen.findByRole('table');

describe('Money', () => {
  it('offers to turn Money on while it is off', async () => {
    let enabled = false;
    await open({
      'GET /api/v1/money/settings': () => ({ enabled }),
      'PUT /api/v1/money/settings': () => {
        enabled = true;
        return { enabled };
      },
    });

    await userEvent.click(await screen.findByRole('button', { name: 'Turn on Money' }));

    expect(server.to('PUT /api/v1/money/settings')[0]!.body).toEqual({ enabled: true });
    expect(await screen.findByRole('heading', { name: 'Records' })).toBeInTheDocument();
  });

  it('shows the month, spending against the usual and accounts', async () => {
    await open();

    expect(await screen.findByText(/Money month · 15 Nov to 14 Dec/)).toBeInTheDocument();
    expect(screen.getByText('$52')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Fun: $30 of a usual $20' })).toBeInTheDocument();
    const accounts = screen.getByRole('region', { name: 'Accounts' });
    expect(within(accounts).getByText('Wallet')).toBeInTheDocument();
    expect(within(accounts).getByText('$120.00')).toBeInTheDocument();
  });

  it('lists records newest first and filters to those to review', async () => {
    await open();

    const rows = within(await table())
      .getAllByRole('row')
      .slice(1);
    expect(rows.map((r) => within(r).getAllByRole('cell')[2]!.textContent)).toEqual([
      'Corner grocer',
      'Pier arcade',
      'Cinema tickets',
    ]);

    await userEvent.click(screen.getByRole('button', { name: '2 to review' }));
    expect(within(await table()).getAllByRole('row')).toHaveLength(3);
    expect(within(await table()).queryByText('Cinema tickets')).not.toBeInTheDocument();

    await userEvent.type(screen.getByRole('searchbox'), 'arcade');
    expect(within(await table()).getAllByRole('row')).toHaveLength(2);
  });

  it('places selected records in one category as one change, with Undo', async () => {
    await open();
    await table();

    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Corner grocer' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Pier arcade' }));
    const bulk = screen.getByRole('toolbar', { name: 'Selected records' });
    expect(within(bulk).getByText('2 selected')).toBeInTheDocument();
    await userEvent.selectOptions(within(bulk).getByRole('combobox'), 'c2');
    await userEvent.click(within(bulk).getByRole('button', { name: 'Place' }));

    await expect.poll(() => server.to('POST /api/v1/money/transactions/batch')).toHaveLength(1);
    expect(server.to('POST /api/v1/money/transactions/batch')[0]!.body).toEqual({
      ids: ['t1', 't2'],
      categoryId: 'c2',
    });
    expect(await screen.findByText(/Placed 2 records in Fun\./)).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));
    await expect.poll(() => server.to('POST /api/v1/changesets/cs1/undo')).toHaveLength(1);
  });

  it('confirms a suggested category in its row', async () => {
    await open();
    await table();

    await userEvent.click(screen.getByRole('button', { name: 'Confirm Corner grocer' }));

    await expect.poll(() => server.to('POST /api/v1/money/transactions/batch')).toHaveLength(1);
    expect(server.to('POST /api/v1/money/transactions/batch')[0]!.body).toEqual({
      ids: ['t1'],
      confirm: true,
    });
  });

  it('asks before deleting the selection', async () => {
    await open();
    await table();

    await userEvent.click(screen.getByRole('checkbox', { name: 'Select every record shown' }));
    await userEvent.click(screen.getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('Delete 3 records?')).toBeInTheDocument();
    // The dialog's own Delete, the last one on the page.
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete', hidden: true }).at(-1)!);

    await expect.poll(() => server.to('POST /api/v1/money/transactions/batch')).toHaveLength(1);
    expect(server.to('POST /api/v1/money/transactions/batch')[0]!.body).toEqual({
      ids: ['t1', 't2', 't3'],
      delete: true,
    });
  });
});

describe('Money figures', () => {
  it('formats cents with a true minus sign', () => {
    expect(money(-1_250)).toBe('−$12.50');
    expect(money(12_000, 'AUD', true)).toBe('$120');
    expect(money(null)).toBe('–');
  });

  it('turns a category orange once it is ahead of the month’s pace', () => {
    expect(categoryBar({ spentCents: 600, usualCents: 1_000 }, 600, 0.5)).toEqual({
      value: 0.6,
      ahead: true,
    });
    expect(categoryBar({ spentCents: 400, usualCents: 1_000 }, 400, 0.5)).toEqual({
      value: 0.4,
      ahead: false,
    });
  });

  it('writes the records as CSV with quoted cells', () => {
    const text = recordsText(
      [
        {
          occurredOn: '2026-12-01',
          accountId: 'a1',
          description: 'Pies, "hot"',
          categoryId: 'c1',
          amountCents: -450,
        },
      ],
      new Map([['a1', 'Wallet']]),
      new Map([['c1', 'Food']]),
      ',',
    );
    expect(text.split('\n')[1]).toBe('2026-12-01,Wallet,"Pies, ""hot""",Food,no,-4.50');
  });
});
