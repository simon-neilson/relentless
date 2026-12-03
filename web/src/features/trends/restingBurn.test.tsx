import { render as renderPlain, screen, within } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import type { ReactElement } from 'react';
import { describe, expect, it } from 'vitest';
import { whole } from '../../lib/format';
import { testClient } from '../../test/fakeApi';
import peopleJson from '../../test/restingBurnPeople.json?raw';
import { BmrAnswer, scaleRows } from './BmrWorking';
import type { Explanation } from './data';
import { ExplanationView } from './ExplanationView';

// Resting burn's working (FR-TRD-06) drawn for each of the server's made-up people, as the phone's
// test draws them: someone new, steady, back after a gap, an old weigh-in then this week's, a
// weigh-in typed wrong, and the rest. Each is the server's own answer for that person (the backend's
// RestingBurnExplainerTest writes the file), so the working is read here as they would read it.
const people = JSON.parse(peopleJson) as { id: string; who: string; explanation: Explanation }[];

const of = (id: string): Explanation => {
  const person = people.find((p) => p.id === id);
  if (!person) throw new Error(`No made-up person called ${id}`);
  return person.explanation;
};

const render = (ui: ReactElement) =>
  renderPlain(<QueryClientProvider client={testClient()}>{ui}</QueryClientProvider>);

describe('resting burn, for every made-up person', () => {
  it.each(people.map((p) => [p.id, p.explanation] as const))('%s', (_, e) => {
    const { container } = render(<ExplanationView explanation={e} />);
    const b = e.bmr;
    if (!b) {
      // Nothing to work from yet: the server's one sentence says why.
      expect(screen.getByText(e.summary!)).toBeInTheDocument();
      return;
    }

    // The answer: how sure it is, why, and what to do.
    if (b.flag) {
      expect(screen.getByText(b.flag)).toBeInTheDocument();
    } else if (b.confidenceLabel) {
      expect(screen.getByText(b.confidenceLabel)).toBeInTheDocument();
      expect(screen.getByText(`give or take ${whole(b.plusMinus)}`)).toBeInTheDocument();
    }
    for (const line of b.why!) expect(screen.getByText(line)).toBeInTheDocument();
    for (const note of b.weighInNotes!) expect(screen.getByText(note)).toBeInTheDocument();
    expect(screen.getByText('Next')).toBeInTheDocument();
    expect(screen.getByText(b.next!)).toBeInTheDocument();

    // The one equation, with a ? where there's nothing to put in. What's shown adds up: eaten less
    // what was burned is the weight change.
    const equation = screen.getByRole('img', { name: /^Eaten .* is a weight change of / });
    if (b.observed != null) {
      expect(within(equation).getByText(`burned ${whole(b.observed + b.meanActive!)}`)).toBeInTheDocument();
      expect(b.meanIntake! - (b.observed + b.meanActive!)).toBe(b.impliedBalance);
    }
    for (const term of ['eaten', 'resting', 'active', 'weight change']) {
      expect(within(equation).getByText(term)).toBeInTheDocument();
    }
    const unknown = [b.meanIntake, b.observed, b.meanActive, b.impliedBalance].filter((v) => v == null);
    expect(within(equation).queryAllByText('?')).toHaveLength(unknown.length);

    // The full working: every note once, what the give or take means, and the sum with their numbers.
    for (const note of (e.notes ?? []).map(String)) expect(screen.getAllByText(note)).toHaveLength(1);
    if (b.marginNote) expect(screen.getByText(b.marginNote)).toBeInTheDocument();
    expect(container.textContent).toContain(e.worked!.split('\n')[0]);
  });

  it.each(people.filter((p) => p.explanation.bmr).map((p) => [p.id, p.explanation] as const))(
    'nothing of the engine’s own words up front, for %s',
    (id, e) => {
      const { container } = render(<BmrAnswer explanation={e} />);
      const upFront = container.textContent!.toLowerCase();
      for (const word of [
        'window',
        'coverage',
        'trend',
        'prior',
        'stored',
        'sum',
        'lambda',
        'blend',
        'reconstruct',
        'null',
        'undefined',
        'nan',
      ]) {
        expect(new RegExp(`\\b${word}`).test(upFront), `"${word}" shows for ${id}`).toBe(false);
      }
    },
  );
});

describe('resting burn, case by case', () => {
  it('trusts the weigh-ins over an old one, and shows the smoothed weight to be the one behind', () => {
    const e = of("an old weigh-in, then this week's");
    render(<ExplanationView explanation={e} />);
    expect(screen.getByText('Early read')).toBeInTheDocument();
    expect(screen.getByText('give or take 250')).toBeInTheDocument();
    expect(screen.getByText(/which puts it at 1,357/)).toBeInTheDocument();
    expect(screen.getByText(/It's a slow average still catching up/)).toBeInTheDocument();
    // The picture that shows it comes up beside the note, before the full working.
    const { container } = renderPlain(<BmrAnswer explanation={e} />);
    const upFront = within(container);
    expect(upFront.getByText('Weight change · +1.93 kg in 20 days')).toBeInTheDocument();
    expect(
      upFront.getByRole('img', { name: 'Chart: Weight change · +1.93 kg in 20 days' }),
    ).toBeInTheDocument();
    expect(upFront.getByText('your smoothed weight')).toBeInTheDocument();
    expect(upFront.getByText('the change read from them')).toBeInTheDocument();
    expect(
      upFront.getByText(
        'A kilo of body weight is about 7,700 kcal, so +1.93 kg in 20 days is +743 kcal a day.',
      ),
    ).toBeInTheDocument();
  });

  it('gives someone new a starting figure and what would check it', () => {
    render(<ExplanationView explanation={of('first weigh-in')} />);
    expect(screen.getByText('Starting figure')).toBeInTheDocument();
    expect(screen.getAllByText('?')).toHaveLength(4);
    expect(
      screen.getByText('Your own numbers go here once there’s a weight change to measure.'),
    ).toBeInTheDocument();
    expect(screen.getByText(/weigh in again in a few days/)).toBeInTheDocument();
  });

  it('flags a figure outside the expected range, with no give or take', () => {
    render(<ExplanationView explanation={of('logs only part of each day')} />);
    expect(screen.getByText('Below the expected range')).toBeInTheDocument();
    // The flag stands where the label and its give or take would.
    expect(screen.queryByText(/^give or take \d/)).not.toBeInTheDocument();
  });

  it('marks a weigh-in left out, and rings one worth checking, up front', () => {
    const typed = renderPlain(<BmrAnswer explanation={of('a weigh-in typed wrong')} />);
    expect(within(typed.container).getByText('left out')).toBeInTheDocument();
    // Off the scale, so the chart says what it was beside the mark.
    expect(within(typed.container).getByText('8.95 kg ↓')).toBeInTheDocument();
    typed.unmount();

    const up = renderPlain(<BmrAnswer explanation={of("today's weigh-in is 6 kg up")} />);
    expect(within(up.container).getByText(/Check the weigh-in of 95.6 kg/)).toBeInTheDocument();
    expect(within(up.container).getByText('worth checking')).toBeInTheDocument();
  });

  it('says how many days counted, and why the rest did not', () => {
    render(<ExplanationView explanation={of("an old weigh-in, then this week's")} />);
    expect(screen.getByText('Eaten and active · 6 of 20 days logged')).toBeInTheDocument();
    expect(screen.getByText('6 logged on the day')).toBeInTheDocument();
    expect(screen.getByText('14 filled in later, not counted')).toBeInTheDocument();
    expect(screen.getByText(/Days filled in later aren't counted/)).toBeInTheDocument();
    expect(
      screen.getByText('Eaten 2,600 and active 500 are the average of the days that count.'),
    ).toBeInTheDocument();
    // Whole numbers in the list of what went in, as the lines above show them.
    expect(screen.getByText('1,357 kcal')).toBeInTheDocument();
    expect(screen.getByText('20 days')).toBeInTheDocument();
  });

  it('sets what these days say against the figure, each with its give or take', () => {
    const e = of("an old weigh-in, then this week's");
    expect(scaleRows(e.bmr!).map((r) => [r.label, whole(r.value), whole(r.margin)])).toEqual([
      ['The day before', '1,755', '260'],
      ['What these days say', '1,357', '290'],
      ['Your figure', '1,740', '250'],
    ]);
    render(<ExplanationView explanation={e} />);
    expect(screen.getByText('Resting · these days and your figure')).toBeInTheDocument();
    expect(screen.getByText('1,357, give or take 290')).toBeInTheDocument();
    expect(screen.getByText('expected range, 1,362 to 2,452')).toBeInTheDocument();
    expect(screen.getByText('your starting figure, 1,816')).toBeInTheDocument();
    expect(
      screen.getByText('Your figure moved 4% of the way from the day before towards what these days say.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Chart: Resting · last 4 weeks' })).toBeInTheDocument();
    expect(screen.getByText('its give or take')).toBeInTheDocument();
  });

  it('draws the earlier method’s extra steps, and its days as it counts them', () => {
    const e = of('the earlier method');
    const labels = scaleRows(e.bmr!).map((r) => r.label);
    expect(labels[labels.length - 1]).toBe('Your figure');
    render(<ExplanationView explanation={e} />);
    expect(screen.getByText('the change, read from your smoothed weight')).toBeInTheDocument();
  });
});
