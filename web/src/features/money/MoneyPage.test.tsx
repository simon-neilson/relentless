import { fixture } from '../../test/fixture';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import { canSave, categoryBar, columnNames, money, recordsText, typedAmount, typedCents } from './data';
import MoneyPage from './MoneyPage';

// Money on the desk (FR-MON-12, FR-WEB-09): off until turned on, then the month and every record as
// a table that's filtered, multi-selected and placed, confirmed or deleted as one change. Made-up
// figures and payees.
const wallet = { id: 'a1', name: 'Wallet', kind: 'cash', keptByHand: true, balanceCents: 12_000 };
const everyday = { id: 'a2', name: 'Everyday', kind: 'everyday', last4: '0101', coveredTo: '2026-11-30' };
const draft = {
  id: 'f1',
  status: 'DRAFT',
  format: 'CSV',
  fileName: 'statement.csv',
  accountId: null,
  headers: ['Date', 'Narrative', 'Debit', 'Credit'],
  sample: [['01/12/2026', 'Corner grocer', '12.50', '']],
  dateFormats: ['dd/MM/yyyy', 'MM/dd/yyyy'],
  mapping: null,
  newRecords: 3,
  duplicates: 1,
  outCents: 4_200,
  inCents: 0,
  notes: ['Choose which columns hold the date and the amount.'],
  rows: [
    {
      occurredOn: '2026-12-01',
      amountCents: -1_250,
      description: 'Corner grocer',
      duplicate: false,
      categoryConfirmed: false,
    },
  ],
};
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
    'GET /api/v1/money/settings': () => ({
      enabled: true,
      homeCurrency: 'AUD',
      accountKinds: [
        { key: 'everyday', name: 'Everyday' },
        { key: 'savings', name: 'Savings' },
      ],
    }),
    'GET /api/v1/money/summary': () => ({
      from: '2026-11-15',
      to: '2026-12-14',
      spentCents: 5_150,
      inCents: 0,
      judgedTo: '2026-12-02',
      missing: [],
      accounts: [wallet, everyday],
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

describe('Money files and accounts', () => {
  it('reads a bank file into a draft, takes its account and columns, and saves it with Undo', async () => {
    let current: Record<string, unknown> = draft;
    await open({
      'POST /api/v1/money/imports': () => current,
      'PATCH /api/v1/money/imports/:id': (call) => {
        current = { ...current, ...(call.body as object) };
        return current;
      },
      'POST /api/v1/money/imports/:id/commit': () => ({ ...current, status: 'SAVED', changesetId: 'cs9' }),
    });
    await table();

    const file = new File(['Date,Narrative,Debit,Credit'], 'statement.csv', { type: 'text/csv' });
    await userEvent.upload(screen.getByLabelText('Choose a bank file'), file);

    expect(await screen.findByText('Choose which columns hold the date and the amount.')).toBeInTheDocument();
    const save = screen.getByRole('button', { name: 'Save 3 new records' });
    expect(save).toBeDisabled();

    const card = screen.getByRole('region', { name: 'Load a bank file' });
    await userEvent.selectOptions(within(card).getByRole('combobox', { name: /^Account/ }), 'a2');
    await expect.poll(() => server.to('PATCH /api/v1/money/imports/f1')).toHaveLength(1);
    expect(server.to('PATCH /api/v1/money/imports/f1')[0]!.body).toEqual({ accountId: 'a2' });

    await userEvent.selectOptions(within(card).getByRole('combobox', { name: 'Amounts' }), 'two');
    await expect.poll(() => server.to('PATCH /api/v1/money/imports/f1')).toHaveLength(2);
    expect(server.to('PATCH /api/v1/money/imports/f1')[1]!.body).toMatchObject({
      mapping: { header: true, dateFormat: 'dd/MM/yyyy', amountColumn: null },
    });

    await userEvent.click(await screen.findByRole('button', { name: 'Save 3 new records' }));
    expect(await screen.findByText(/Saved 3 records from statement\.csv\./)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));
    await expect.poll(() => server.to('POST /api/v1/changesets/cs9/undo')).toHaveLength(1);
  });

  it('refuses a file over 5 MB without sending it', async () => {
    await open();
    await table();

    const big = new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'big.csv', { type: 'text/csv' });
    await userEvent.upload(screen.getByLabelText('Choose a bank file'), big);

    expect(await screen.findByText(/over 5 MB/)).toBeInTheDocument();
    expect(server.to('POST /api/v1/money/imports')).toHaveLength(0);
  });

  it('adds an account with only the last four digits', async () => {
    await open({ 'POST /api/v1/money/accounts': () => ({ id: 'a3', name: 'Rainy day' }) });
    await table();

    await userEvent.click(screen.getByRole('button', { name: 'Add an account' }));
    const form = screen.getByRole('form', { name: 'Add an account' });
    await userEvent.type(within(form).getByRole('textbox', { name: 'Name' }), 'Rainy day');
    await userEvent.selectOptions(within(form).getByRole('combobox', { name: 'Kind' }), 'savings');
    await userEvent.type(within(form).getByRole('textbox', { name: 'Last 4 digits' }), '12a34');
    await userEvent.click(within(form).getByRole('button', { name: 'Add' }));

    await expect.poll(() => server.to('POST /api/v1/money/accounts')).toHaveLength(1);
    expect(server.to('POST /api/v1/money/accounts')[0]!.body).toEqual({
      name: 'Rainy day',
      kind: 'savings',
      last4: '1234',
    });
  });

  it('saves a draft only with an account, a way to read it and something new', () => {
    const ready: Parameters<typeof canSave>[0] = fixture({
      status: 'DRAFT',
      format: 'OFX',
      accountId: 'a2',
      newRecords: 2,
    });
    expect(canSave(ready)).toBe(true);
    expect(canSave(fixture({ ...ready, accountId: null }))).toBe(false);
    expect(canSave(fixture({ ...ready, newRecords: 0 }))).toBe(false);
    expect(canSave(fixture({ ...ready, format: 'CSV' }))).toBe(false);
    expect(columnNames(fixture({ headers: [], sample: [['a', 'b']] }))).toEqual(['Column 1', 'Column 2']);
  });
});

describe('Money budgets', () => {
  it('sets a monthly budget in the goals section, with a limit per category and everything else', async () => {
    await open({
      'GET /api/v1/money/budgets': () => ({ budgets: [] }),
      'GET /api/v1/context/sections': () => ({
        sections: [
          { id: 's1', type: 'profile', status: 'ACTIVE' },
          { id: 's2', type: 'goals_phases', status: 'ACTIVE' },
        ],
      }),
      'POST /api/v1/money/budgets': () => ({ id: 'b1' }),
    });
    await table();

    await userEvent.click(screen.getByRole('button', { name: 'Set a budget' }));
    const form = screen.getByRole('form', { name: 'Set a budget' });
    await userEvent.selectOptions(within(form).getByRole('combobox', { name: 'Limit 1 category' }), 'c1');
    await userEvent.type(within(form).getByRole('textbox', { name: 'Limit 1 amount' }), '400');
    await userEvent.click(within(form).getByRole('button', { name: 'Add a limit' }));
    await userEvent.selectOptions(within(form).getByRole('combobox', { name: 'Limit 2 category' }), '*');
    await userEvent.type(within(form).getByRole('textbox', { name: 'Limit 2 amount' }), '250.50');
    expect(within(form).getByText('Total $651 a month')).toBeInTheDocument();
    await userEvent.click(within(form).getByRole('button', { name: 'Save budget' }));

    await expect.poll(() => server.to('POST /api/v1/money/budgets')).toHaveLength(1);
    expect(server.to('POST /api/v1/money/budgets')[0]!.body).toEqual({
      sectionId: 's2',
      name: 'Monthly budget',
      cadence: 'MONTHLY',
      limits: [
        { categoryId: 'c1', limitCents: 40_000 },
        { categoryId: null, limitCents: 25_050 },
      ],
    });
    expect(await screen.findByText('Budget saved.')).toBeInTheDocument();
  });

  it('asks for a category and an amount on every limit', async () => {
    await open({ 'GET /api/v1/money/budgets': () => ({ budgets: [] }) });
    await table();

    await userEvent.click(screen.getByRole('button', { name: 'Set a budget' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save budget' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Give each limit a category and an amount.');
    expect(server.to('POST /api/v1/money/budgets')).toHaveLength(0);
  });

  it('changes the limits of the budget the month is judged by, or removes it', async () => {
    await open({
      'GET /api/v1/goals': () => ({
        goals: [
          {
            id: 'g1',
            name: 'Monthly budget',
            metric: 'money.budget.ab12',
            cadence: 'MONTHLY',
            status: 'ON_TRACK',
            target: 500,
            value: 120,
          },
        ],
      }),
      'GET /api/v1/money/budgets': () => ({
        budgets: [
          { id: 'b1', metric: 'money.budget.ab12', limits: [{ categoryId: 'c1', limitCents: 50_000 }] },
        ],
      }),
      'PUT /api/v1/money/budgets/:id/limits': () => ({ id: 'b1' }),
      'DELETE /api/v1/money/budgets/:id': () => json(204),
    });
    await table();

    await userEvent.click(await screen.findByRole('button', { name: 'Change budget' }));
    const amount = screen.getByRole('textbox', { name: 'Limit 1 amount' });
    expect(amount).toHaveValue('500');
    await userEvent.clear(amount);
    await userEvent.type(amount, '450');
    await userEvent.click(screen.getByRole('button', { name: 'Save budget' }));
    await expect.poll(() => server.to('PUT /api/v1/money/budgets/b1/limits')).toHaveLength(1);
    expect(server.to('PUT /api/v1/money/budgets/b1/limits')[0]!.body).toEqual({
      limits: [{ categoryId: 'c1', limitCents: 45_000 }],
    });

    await userEvent.click(await screen.findByRole('button', { name: 'Change budget' }));
    await userEvent.click(screen.getByRole('button', { name: 'Remove budget' }));
    expect(await screen.findByText('Remove this budget?')).toBeInTheDocument();
    await userEvent.click(screen.getAllByRole('button', { name: 'Remove budget', hidden: true }).at(-1)!);
    await expect.poll(() => server.to('DELETE /api/v1/money/budgets/b1')).toHaveLength(1);
  });

  it('reads typed amounts as cents', () => {
    expect(typedCents('45')).toBe(4_500);
    expect(typedCents('$1,250.5')).toBe(125_050);
    expect(typedCents('0')).toBeNull();
    expect(typedCents('12.345')).toBeNull();
    expect(typedAmount(4_550)).toBe('45.50');
    expect(typedAmount(4_500)).toBe('45');
  });
});

describe('Money figures', () => {
  it('formats cents with a true minus sign', () => {
    expect(money(-1_250)).toBe('−$12.50');
    expect(money(12_000, 'AUD', true)).toBe('$120');
    expect(money(null)).toBe('–');
  });

  it('turns a category orange once it is ahead of the month’s pace', () => {
    expect(categoryBar(fixture({ spentCents: 600, usualCents: 1_000 }), 600, 0.5)).toEqual({
      value: 0.6,
      ahead: true,
    });
    expect(categoryBar(fixture({ spentCents: 400, usualCents: 1_000 }), 400, 0.5)).toEqual({
      value: 0.4,
      ahead: false,
    });
  });

  it('writes the records as CSV with quoted cells', () => {
    const text = recordsText(
      [
        fixture({
          occurredOn: '2026-12-01',
          accountId: 'a1',
          description: 'Pies, "hot"',
          categoryId: 'c1',
          amountCents: -450,
        }),
      ],
      new Map([['a1', 'Wallet']]),
      new Map([['c1', 'Food']]),
      ',',
    );
    expect(text.split('\n')[1]).toBe('2026-12-01,Wallet,"Pies, ""hot""",Food,no,-4.50');
  });
});
