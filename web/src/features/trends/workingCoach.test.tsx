import { fixture } from '../../test/fixture';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import { CoachMarkdown } from '../coach/CoachMarkdown';
import { previewOf } from '../coach/markdown';
import { signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import type { Explanation } from './data';
import { WorkingCoach } from './WorkingCoach';
import { settingValueText } from './WorkingPreview';

// The coach on a figure's working against a fake API. Made-up figures and answers.
const explanation: Explanation = fixture({
  figure: 'bmr.estimate',
  date: '2026-11-28',
  value: 1700,
  unit: 'kcal',
  settings: [fixture({ key: 'bmr.windowDays', value: 7, description: 'Days it looks back' })],
});

const preview = {
  figure: {
    figure: 'bmr.estimate',
    unit: 'kcal',
    now: 1600,
    proposed: 1720,
    days: [
      { date: '2026-11-26', now: 1590, proposed: 1700 },
      { date: '2026-11-27', now: 1600, proposed: 1710 },
      { date: '2026-11-28', now: 1600, proposed: 1720 },
    ],
    moves: [{ key: 'flagged', now: 6, proposed: 1, unit: 'days' }],
  },
};

function stream(events: [string, unknown][]): Response {
  const body = events.map(([name, value]) => `event: ${name}\ndata: ${JSON.stringify(value)}\n\n`).join('');
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
}

let server: FakeApi;
afterEach(() => server.restore());

// jsdom has dialogs but can't open them as modals.
beforeAll(() => {
  HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
    this.open = true;
  };
  HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
    this.open = false;
  };
});

async function open(routes: Record<string, Handler>) {
  server = await signedInApi(routes);
  render(
    <QueryClientProvider client={testClient()}>
      <WorkingCoach explanation={explanation} />
    </QueryClientProvider>,
  );
}

describe('the coach on the working', () => {
  it('asks for suggestions only when opened, previews one and applies it', async () => {
    await open({
      'GET /api/v1/stats/working/suggestions': () => ({
        status: 'READY',
        suggestions: [
          {
            key: 'bmr.windowDays',
            name: 'Days it looks back',
            current: 7,
            value: 21,
            reason: 'A week is too short to tell water from fat.',
            figureNow: 1600,
            figureWith: 1720,
          },
        ],
      }),
      'POST /api/v1/calc-profiles/preview': () => preview,
      'POST /api/v1/calc-profiles': () => ({ active: true }),
    });
    const user = userEvent.setup();
    expect(server.to('GET /api/v1/stats/working/suggestions')).toHaveLength(0);

    await user.click(screen.getByRole('button', { name: 'See what your coach suggests' }));
    expect(await screen.findByText('A week is too short to tell water from fat.')).toBeInTheDocument();
    expect(screen.getByText('Today’s figure: 1,600 → 1,720')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Preview' }));
    const dialog = await screen.findByRole('dialog', { name: 'Days it looks back' });
    expect(within(dialog).getByText('7 days → 21 days · suggested by your coach')).toBeInTheDocument();
    expect(await within(dialog).findByText('Calories left today: 120 kcal more')).toBeInTheDocument();
    expect(
      within(dialog).getByRole('row', { name: 'Days that can’t be trusted 6 days 1 day' }),
    ).toBeInTheDocument();
    expect(server.to('POST /api/v1/calc-profiles/preview')[0]!.body).toMatchObject({
      changes: { 'bmr.windowDays': 21 },
      figure: 'bmr.estimate',
      date: '2026-11-28',
      window: 'last:28',
    });

    await user.click(within(dialog).getByRole('button', { name: 'Apply' }));
    await waitFor(() => expect(server.to('POST /api/v1/calc-profiles')).toHaveLength(1));
    expect(server.to('POST /api/v1/calc-profiles')[0]!.body).toEqual({ changes: { 'bmr.windowDays': 21 } });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('answers a question with a preview button, and follows up on the answer', async () => {
    let n = 0;
    await open({
      'POST /api/v1/stats/working/questions': () => {
        n += 1;
        return stream([
          ['text', { delta: 'It looks back only a week.' }],
          [
            'done',
            {
              id: `a${n}`,
              task: 'working_ask',
              status: 'READY',
              bodyMd:
                n === 1
                  ? 'It looks back only a week.\n\n{{preview:bmr.windowDays=21|Days it looks back|7}}'
                  : 'Three weeks would be steadier.',
            },
          ],
        ]);
      },
      'POST /api/v1/calc-profiles/preview': () => preview,
    });
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Why is it this number today?' }));
    const button = await screen.findByRole('button', { name: 'Preview: Days it looks back 21 days' });
    expect(server.to('POST /api/v1/stats/working/questions')[0]!.body).toEqual({
      figure: 'bmr.estimate',
      date: '2026-11-28',
      question: 'Why is it this number today?',
    });

    await user.type(screen.getByRole('textbox', { name: 'Ask about this figure' }), 'And three weeks?');
    await user.click(screen.getByRole('button', { name: 'Ask' }));
    expect(await screen.findByText('Three weeks would be steadier.')).toBeInTheDocument();
    expect(server.to('POST /api/v1/stats/working/questions')[1]!.body).toMatchObject({
      question: 'And three weeks?',
      followUpOf: 'a1',
    });

    await user.click(button);
    expect(await screen.findByRole('dialog', { name: 'Days it looks back' })).toBeInTheDocument();
  });
});

describe('preview markers', () => {
  it('reads a preview line, and drops it where nothing can preview it', () => {
    expect(previewOf('{{preview:bmr.holdToBand=false|Hold to the range|true}}')).toEqual({
      key: 'bmr.holdToBand',
      value: false,
      name: 'Hold to the range',
      current: true,
    });
    expect(previewOf('{{preview:trend.weightAlpha=0.1|Weight smoothing|null}}')?.current).toBeNull();
    expect(previewOf('See {{preview:a=1|b|2}} inline')).toBeNull();
    render(<CoachMarkdown source={'Steadier with more days.\n{{preview:bmr.windowDays=21|Days|7}}'} />);
    expect(screen.getByText('Steadier with more days.')).toBeInTheDocument();
    expect(screen.queryByText(/preview:/)).not.toBeInTheDocument();
    expect(settingValueText('trend.weightAlpha', 0.1)).toBe('10%');
    expect(settingValueText('bmr.holdToBand', true)).toBe('On');
    expect(settingValueText('bmr.weighInSwingPct', 0.5)).toBe('0.5%');
    expect(settingValueText('bmr.fastestChangePct', 1)).toBe('1%');
    // One held in kcal says so: a bare 40 beside its name is a number of nothing.
    expect(settingValueText('bmr.driftPerWeek', 40)).toBe('40 kcal');
    expect(settingValueText('bmr.kcalPerKg', 7700)).toBe('7,700 kcal');
  });
});
