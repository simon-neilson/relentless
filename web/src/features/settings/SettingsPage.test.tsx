import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import SettingsPage from './SettingsPage';

// Settings on the web (FR-SET-01, FR-SET-02, FR-WEB-04): what each control sends. Made-up figures.
const profile = {
  id: 'u1',
  email: 'someone@example.test',
  preferredName: 'Sam',
  timezone: 'Australia/Melbourne',
  units: 'METRIC',
  weekStart: 'MONDAY',
  heightCm: 175,
  createdAt: '2026-11-01T00:00:00Z',
};
const settings = [
  {
    key: 'feedback.postLog',
    title: 'A word from the coach after each log',
    category: 'COACH',
    level: 'EVERYDAY',
    type: 'BOOLEAN',
    value: false,
    defaultValue: true,
    overridden: true,
    description: 'A word after each log (FR-COA-07)',
  },
  {
    key: 'web.lockAfterMinutes',
    title: 'Lock the web after this many minutes away',
    category: 'PRIVACY',
    level: 'EVERYDAY',
    clients: ['WEB'],
    type: 'INTEGER',
    value: 30,
    defaultValue: 30,
    min: 5,
    max: 240,
    nullable: false,
    overridden: false,
    description: 'Minutes away before the web locks',
  },
];
const devices = [
  { id: 'd1', label: 'This browser', kind: 'WEB', current: true, lastUsedAt: '2026-12-02T20:00:00Z' },
  { id: 'd2', label: 'Phone', kind: 'APP', current: false, lastUsedAt: '2026-12-02T08:00:00Z' },
  { id: 'd3', label: 'Laptop', kind: 'WEB', current: false, lastUsedAt: '2026-11-30T08:00:00Z' },
];

let server: FakeApi;

afterEach(() => server.restore());

/** Opens Settings at [at], such as `/?c=privacy` for a category. */
async function open(routes: Record<string, Handler> = {}, at = '/') {
  server = await signedInApi({
    'GET /api/v1/me': () => profile,
    'PATCH /api/v1/me': (call) => ({ ...profile, ...(call.body as object) }),
    'GET /api/v1/settings': () => ({ settings }),
    'PATCH /api/v1/settings': () => ({ settings }),
    'GET /api/v1/me/sessions': () => devices,
    'DELETE /api/v1/me/sessions/:id': () => json(204),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      { path: '/', element: <SettingsPage /> },
      { path: '/you/settings', element: <SettingsPage /> },
    ],
    { initialEntries: [at] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
  return userEvent.setup();
}

describe('About you', () => {
  it('saves only what changed', async () => {
    const user = await open();

    const name = await screen.findByPlaceholderText('What the coach calls you');
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();
    await user.clear(name);
    await user.type(name, 'Sammy');
    await user.click(screen.getByRole('radio', { name: 'Imperial' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await expect.poll(() => server.to('PATCH /api/v1/me')).toHaveLength(1);
    expect(server.to('PATCH /api/v1/me')[0]!.body).toEqual({ preferredName: 'Sammy', units: 'IMPERIAL' });
    expect(await screen.findByRole('status')).toHaveTextContent('Saved');
  });

  it('won’t save a height out of range', async () => {
    const user = await open();

    const height = await screen.findByRole('textbox', { name: 'Height (cm)' });
    await user.clear(height);
    await user.type(height, '30');

    expect(height).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByText('Between 50 and 272 cm.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();
  });

  it('puts the form back on Cancel', async () => {
    const user = await open();

    const name = await screen.findByPlaceholderText('What the coach calls you');
    await user.type(name, 'x');
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(name).toHaveValue('Sam');
    expect(server.to('PATCH /api/v1/me')).toHaveLength(0);
  });
});

describe('More (FR-SET-09)', () => {
  it('saves a switch as soon as it changes, and Reset sends the default back', async () => {
    const user = await open({}, '/?c=coach');
    const card = (await screen.findByRole('heading', { name: 'More' })).closest('section')!;

    await user.click(
      await within(card).findByRole('switch', { name: 'A word from the coach after each log' }),
    );
    await expect.poll(() => server.to('PATCH /api/v1/settings')).toHaveLength(1);
    expect(server.to('PATCH /api/v1/settings')[0]!.body).toEqual({ 'feedback.postLog': true });

    await user.click(within(card).getByRole('button', { name: 'Reset to the default, On' }));
    await expect.poll(() => server.to('PATCH /api/v1/settings')).toHaveLength(2);
    expect(server.to('PATCH /api/v1/settings')[1]!.body).toEqual({ 'feedback.postLog': null });
  });

  it('saves a number on Enter, and not while it’s out of range', async () => {
    const user = await open({}, '/?c=privacy');
    const card = (await screen.findByRole('heading', { name: 'More' })).closest('section')!;
    const minutes = await within(card).findByRole('textbox', {
      name: 'Lock the web after this many minutes away',
    });

    await user.clear(minutes);
    await user.type(minutes, '2{Enter}');
    expect(within(card).getByText('At least 5.')).toBeInTheDocument();
    expect(server.to('PATCH /api/v1/settings')).toHaveLength(0);

    await user.clear(minutes);
    await user.type(minutes, '45{Enter}');
    await expect.poll(() => server.to('PATCH /api/v1/settings')).toHaveLength(1);
    expect(server.to('PATCH /api/v1/settings')[0]!.body).toEqual({ 'web.lockAfterMinutes': 45 });
  });
});

describe('Signed-in devices', () => {
  it('signs out one device', async () => {
    const user = await open({}, '/?c=privacy');

    await user.click(await screen.findByRole('button', { name: 'Sign out Phone' }));

    await expect
      .poll(() => server.calls.filter((c) => c.method === 'DELETE').map((c) => c.path))
      .toEqual(['/api/v1/me/sessions/d2']);
  });

  it('signs out everywhere else after asking, but never this browser', async () => {
    const user = await open({}, '/?c=privacy');

    await user.click(await screen.findByRole('button', { name: 'Sign out everywhere else' }));
    const confirm = screen.getByRole('group', { name: 'Sign out everywhere else' });
    expect(confirm).toHaveTextContent('Sign out the other 2 devices?');
    await user.click(within(confirm).getByRole('button', { name: 'Sign them out' }));

    await expect
      .poll(() => server.calls.filter((c) => c.method === 'DELETE').map((c) => c.path))
      .toEqual(['/api/v1/me/sessions/d2', '/api/v1/me/sessions/d3']);
  });
});

describe('A demo account (FR-ACC-12)', () => {
  it('shows neither your own AI nor signed-in devices', async () => {
    await open({ 'GET /api/v1/me': () => ({ ...profile, demo: true }) }, '/?c=privacy');
    await screen.findByRole('heading', { name: 'Your data' });
    // Once the account is known to be a demo, the devices card goes, and your own AI never shows.
    await expect.poll(() => screen.queryByRole('heading', { name: 'Signed-in devices' })).toBeNull();
    expect(screen.queryByRole('heading', { name: 'Your own AI' })).not.toBeInTheDocument();
  });
});

describe('Your own AI', () => {
  // Made-up providers, models and keys (SPEC §4.24).
  const provider = {
    id: 'made-up',
    label: 'Made-up AI',
    family: 'Made-up',
    needsAddress: false,
    keyRequired: true,
    keyUrl: 'https://keys.example.test',
    documents: true,
    suggested: { quick: 'made-up-small', everyday: 'made-up-medium', strongest: 'made-up-large' },
  };
  const abilities = (model: string, tools = true) => ({
    model,
    answers: true,
    tools,
    images: true,
    structured: true,
  });
  const connection = {
    provider: 'made-up',
    providerLabel: 'Made-up AI',
    baseUrl: null,
    keyLast4: 'wxyz',
    models: { quick: 'made-up-small', everyday: 'made-up-medium', strongest: 'made-up-large' },
    whenUnable: 'RELENTLESS',
    checks: {
      quick: abilities('made-up-small', false),
      everyday: abilities('made-up-medium'),
      strongest: abilities('made-up-large'),
    },
    checkedAt: '2026-11-30T01:00:00Z',
    lastOkAt: null,
    lastFailure: null,
    lastFailureAt: null,
  };

  it('isn’t offered while the server’s switch is off', async () => {
    await open(
      { 'GET /api/v1/ai/own': () => ({ enabled: false, consentVersion: 1, providers: [] }) },
      '/?c=coach',
    );
    await screen.findByRole('heading', { name: 'More' });
    expect(screen.queryByRole('heading', { name: 'Your own AI' })).not.toBeInTheDocument();
  });

  it('connects only with a key and the consent naming the provider', async () => {
    let saved: unknown = null;
    const user = await open(
      {
        'GET /api/v1/ai/own': () => ({
          enabled: true,
          consentVersion: 1,
          providers: [provider],
          connection: saved,
        }),
        'PUT /api/v1/ai/own': () => {
          saved = connection;
          return connection;
        },
      },
      '/?c=coach',
    );
    const card = (await screen.findByRole('heading', { name: 'Your own AI' })).closest('section')!;

    await user.click(within(card).getByRole('radio', { name: /Made-up AI/ }));
    expect(within(card).getByRole('combobox', { name: 'Quick' })).toHaveValue('made-up-small');
    const connect = within(card).getByRole('button', { name: 'Test and connect' });
    expect(connect).toBeDisabled();

    await user.type(within(card).getByLabelText('API key'), 'made-up-key-wxyz');
    expect(connect).toBeDisabled();
    await user.click(within(card).getByRole('checkbox', { name: 'I agree to send my data to Made-up AI' }));
    await user.click(connect);

    await expect.poll(() => server.to('PUT /api/v1/ai/own')).toHaveLength(1);
    expect(server.to('PUT /api/v1/ai/own')[0]!.body).toMatchObject({
      provider: 'made-up',
      apiKey: 'made-up-key-wxyz',
      whenUnable: 'RELENTLESS',
      consentVersion: 1,
      models: { quick: 'made-up-small', everyday: 'made-up-medium', strongest: 'made-up-large' },
    });
    expect(await within(card).findByText(/Key ending wxyz/)).toBeInTheDocument();
    // The quick model couldn't use your data, so those features run partly on it.
    expect(
      within(card).getByText('Partly on Made-up AI: a model that can’t, hands these on'),
    ).toBeInTheDocument();
  });

  it('cancels while the check runs, and nothing is saved', async () => {
    let finish: (answer: Response) => void = () => {};
    const user = await open(
      {
        'GET /api/v1/ai/own': () => ({
          enabled: true,
          consentVersion: 1,
          providers: [provider],
          connection: null,
        }),
        'PUT /api/v1/ai/own': () => new Promise<Response>((resolve) => (finish = resolve)),
        'POST /api/v1/ai/own/attempts/:id/cancel': () => json(204),
      },
      '/?c=coach',
    );
    const card = (await screen.findByRole('heading', { name: 'Your own AI' })).closest('section')!;

    await user.click(within(card).getByRole('radio', { name: /Made-up AI/ }));
    await user.type(within(card).getByLabelText('API key'), 'made-up-key-wxyz');
    await user.click(within(card).getByRole('checkbox', { name: 'I agree to send my data to Made-up AI' }));
    await user.click(within(card).getByRole('button', { name: 'Test and connect' }));
    expect(await within(card).findByRole('button', { name: 'Checking…' })).toBeDisabled();

    await user.click(within(card).getByRole('button', { name: 'Cancel' }));
    const cancels = () => server.calls.filter((c) => c.path.endsWith('/cancel'));
    await expect.poll(cancels).toHaveLength(1);
    const attemptId = (server.to('PUT /api/v1/ai/own')[0]!.body as { attemptId: string }).attemptId;
    expect(cancels()[0]!.params.id).toBe(attemptId);
    // The form starts again, empty, and the check's late answer changes nothing.
    await waitFor(() => expect(within(card).getByRole('radio', { name: /Made-up AI/ })).not.toBeChecked());
    finish(json(409, { detail: 'Cancelled. Nothing was saved.' }));
    expect(within(card).queryByRole('alert')).not.toBeInTheDocument();
  });

  it('disconnects after asking', async () => {
    const user = await open(
      {
        'GET /api/v1/ai/own': () => ({ enabled: true, consentVersion: 1, providers: [provider], connection }),
        'DELETE /api/v1/ai/own': () => json(204),
      },
      '/?c=coach',
    );
    const card = (await screen.findByRole('heading', { name: 'Your own AI' })).closest('section')!;

    await user.click(await within(card).findByRole('button', { name: 'Disconnect' }));
    // The confirm is a modal dialog, which the test DOM doesn't open, so its buttons count as hidden.
    expect(await screen.findByText('Disconnect Made-up AI?')).toBeInTheDocument();
    await user.click(screen.getAllByRole('button', { name: 'Disconnect', hidden: true }).at(-1)!);

    await expect.poll(() => server.to('DELETE /api/v1/ai/own')).toHaveLength(1);
  });
});

describe('Categories and Search settings (FR-SET-08, FR-SET-10)', () => {
  it('lists the web’s six categories beside the page and opens one', async () => {
    const user = await open();
    const nav = screen.getByRole('navigation', { name: 'Settings categories' });
    expect(
      within(nav)
        .getAllByRole('button')
        .map((b) => b.textContent),
    ).toEqual([
      'Your details',
      'Coach & AI',
      'Sessions & training',
      'Apps & devices',
      'Privacy & security',
      'Help & advanced',
    ]);
    await user.click(within(nav).getByRole('button', { name: 'Privacy & security' }));
    expect(await screen.findByRole('heading', { name: 'Signed-in devices' })).toBeInTheDocument();
  });

  it('finds a setting by a word it’s also called and lands on it, glowing', async () => {
    const user = await open();
    await screen.findByPlaceholderText('What the coach calls you');
    await user.keyboard('/');
    const box = screen.getByRole('combobox', { name: 'Search settings' });
    expect(box).toHaveFocus();
    await user.type(box, 'pounds');

    const found = screen.getByRole('listbox', { name: 'Settings found' });
    const gym = within(found).getByRole('option', { name: /Gym weights/ });
    expect(gym).toHaveTextContent('Also called “pounds”');
    await user.click(gym);

    const anchor = document.querySelector('[data-anchor="details.gymWeight"]')!;
    expect(anchor.className).toMatch(/glow/);
  });

  it('opens a server setting on its category’s More', async () => {
    const user = await open();
    await user.type(screen.getByRole('combobox', { name: 'Search settings' }), 'lock web');
    await user.click(await screen.findByRole('option', { name: /Lock the web after/ }));

    const card = (await screen.findByRole('heading', { name: 'More' })).closest('section')!;
    expect(within(card).getByText('Lock the web after this many minutes away')).toBeInTheDocument();
    expect(document.querySelector('[data-anchor="setting.web.lockAfterMinutes"]')!.className).toMatch(/glow/);
  });

  it('offers Tell us when nothing matches, with the words filled in', async () => {
    const user = await open();
    await user.type(screen.getByRole('combobox', { name: 'Search settings' }), 'zqxv');
    expect(screen.getByText('Nothing in settings matches “zqxv”.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Tell us what you looked for' }));
    expect(await screen.findByDisplayValue('Looked for in settings: zqxv')).toBeInTheDocument();
  });
});

describe('Daily macro targets (FR-TRD-17, D78)', () => {
  const macros = [
    {
      key: 'macros.defaultProteinShare',
      type: 'DECIMAL',
      value: 0.25,
      defaultValue: 0.25,
      min: 0.05,
      max: 0.6,
    },
    { key: 'macros.defaultFatShare', type: 'DECIMAL', value: 0.3, defaultValue: 0.3, min: 0.05, max: 0.7 },
    { key: 'macros.fibrePerThousandKcal', type: 'DECIMAL', value: 14, defaultValue: 14, min: 0, max: 40 },
  ].map((s) => ({ ...s, category: 'DETAILS', level: 'EVERYDAY', home: 'defaultMacros', overridden: false }));

  it('saves a share typed as a percentage, and carbs take the rest', async () => {
    const user = await open({ 'GET /api/v1/settings': () => ({ settings: [...settings, ...macros] }) });
    const card = (await screen.findByRole('heading', { name: 'Daily macro targets' })).closest('section')!;
    expect(within(card).getByTestId('carbs-share')).toHaveTextContent('45%');

    const protein = within(card).getByRole('textbox', { name: 'Protein' });
    await user.clear(protein);
    await user.type(protein, '30{Enter}');
    await expect.poll(() => server.to('PATCH /api/v1/settings')).toHaveLength(1);
    expect(server.to('PATCH /api/v1/settings')[0]!.body).toEqual({ 'macros.defaultProteinShare': 0.3 });
  });

  it('won’t save protein and fat over the whole budget', async () => {
    const high = macros.map((s) => (s.key === 'macros.defaultProteinShare' ? { ...s, value: 0.5 } : s));
    const user = await open({ 'GET /api/v1/settings': () => ({ settings: [...settings, ...high] }) });
    const card = (await screen.findByRole('heading', { name: 'Daily macro targets' })).closest('section')!;

    const fat = within(card).getByRole('textbox', { name: 'Fat' });
    await user.clear(fat);
    await user.type(fat, '70{Enter}');
    expect(within(card).getByText('Protein and fat come to more than the whole budget')).toBeInTheDocument();
    expect(server.to('PATCH /api/v1/settings')).toHaveLength(0);
  });

  it('shows the split and the grams at today’s budget, and a goal of your own in its row', async () => {
    await open({
      'GET /api/v1/settings': () => ({ settings: [...settings, ...macros] }),
      'GET /api/v1/stats/days/:date': () => ({
        date: '2026-12-05',
        budget: { budget: 2000 },
        targets: [
          { name: 'Protein', metric: 'intake.protein', comparator: 'atLeast', value: 160, unit: 'g' },
        ],
      }),
    });
    const card = (await screen.findByRole('heading', { name: 'Daily macro targets' })).closest('section')!;
    expect(await within(card).findByText('From your goal of 160 g')).toBeInTheDocument();
    expect(within(card).getByText('Your goal')).toBeInTheDocument();
    expect(within(card).queryByRole('textbox', { name: 'Protein' })).toBeNull();
    expect(within(card).getByTestId('macro-split')).toHaveAttribute(
      'aria-label',
      'Budget split: Protein 32%, Fat 30%, Carbs 38%',
    );
    expect(
      within(card).getByText('Grams at today’s budget of 2,000 kcal. They move with it.'),
    ).toBeInTheDocument();
  });
});
