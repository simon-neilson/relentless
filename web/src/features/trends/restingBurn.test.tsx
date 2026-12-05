import { render as renderPlain, screen, within } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import type { ReactElement } from 'react';
import { afterEach, describe, expect, it } from 'vitest';
import { isoDate, parseIsoDate, today } from '../../lib/dates';
import { change, whole } from '../../lib/format';
import { signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import peopleJson from '../../test/restingBurnPeople.json?raw';
import type { Explanation } from './data';
import { DayWorking } from './DayWorking';
import { ExplanationView } from './ExplanationView';

// Resting burn's working (FR-TRD-06) drawn for each of the server's made-up people, as the phone's
// test draws them: someone new, steady, back after a gap, an old weigh-in then this week's, a
// weigh-in typed wrong, and the rest. Each is the server's own answer for that person (the backend's
// RestingBurnExplainerTest writes the file), so the working is read here as they would read it.
const people = JSON.parse(peopleJson) as { id: string; who: string; explanation: Explanation }[];

/** A made-up person's working: a copy, so a test that changes one leaves the next test's alone. */
const of = (id: string): Explanation => {
  const person = people.find((p) => p.id === id);
  if (!person) throw new Error(`No made-up person called ${id}`);
  return JSON.parse(JSON.stringify(person.explanation)) as Explanation;
};

const render = (ui: ReactElement) =>
  renderPlain(<QueryClientProvider client={testClient()}>{ui}</QueryClientProvider>);

/** A sentence as the page holds it: one space between words. */
const said = (text: string) => text.replace(/\s+/g, ' ').trim();

/** "See the full working", folded inside "Show the working". */
const FULL_WORKING = 'details details';

type Matcher = string | RegExp;

/**
 * What's on the page before the full working is opened: the answer, the pictures and the coach. A
 * folded part is in the page whether it's open or not, so what's inside the full working is left out
 * here by where it sits.
 */
const upFront = {
  all: (text: Matcher) => screen.queryAllByText(text).filter((el) => !el.closest(FULL_WORKING)),
  /** The one piece of text that says this. */
  get(text: Matcher) {
    const found = upFront.all(text);
    expect(found, `"${String(text)}" up front`).toHaveLength(1);
    return found[0]!;
  },
  none(text: Matcher) {
    expect(upFront.all(text), `"${String(text)}" up front`).toHaveLength(0);
  },
  /** Every word up front, a line for each piece of text. */
  text(container: HTMLElement) {
    const copy = container.cloneNode(true) as HTMLElement;
    copy.querySelectorAll(FULL_WORKING).forEach((full) => full.remove());
    const lines: string[] = [];
    const walker = document.createTreeWalker(copy, NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) lines.push(walker.currentNode.textContent ?? '');
    // What a screen reader is told of each picture counts as shown too.
    copy.querySelectorAll('[aria-label]').forEach((el) => lines.push(el.getAttribute('aria-label') ?? ''));
    return lines.join('\n');
  },
};

const chart = (name: string) => screen.queryByRole('img', { name, hidden: true });

/** Whether one piece of the page comes before another, reading down it. */
const before = (first: Element, second: Element) =>
  (first.compareDocumentPosition(second) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;

describe('resting burn, for every made-up person', () => {
  it.each(people.map((p) => [p.id, p.explanation] as const))('%s', (id, e) => {
    const { container } = render(<ExplanationView explanation={e} />);
    const b = e.bmr!;

    // The answer: what it is, how sure it is, why in two lines, the one thing to do, and then
    // anything else to know. It sits under the figure, with nothing to open.
    const about = upFront.get(said(b.about!));
    expect(about.closest('details')).toBeNull();
    if (b.flag) {
      upFront.get(b.flag);
      // A flagged figure has no give or take: not beside the flag, and not on the chart of the weeks
      // behind it.
      expect(b.plusMinus).toBeNull();
      upFront.none(/^give or take \d/);
      upFront.none('its give or take');
    } else if (b.confidenceLabel) {
      upFront.get(b.confidenceLabel);
      upFront.get(`give or take ${whole(b.plusMinus)}`);
    }
    // A figure last checked on a date carries a clock, not bars that would say how sure it is now.
    expect(container.querySelectorAll('svg.lucide-clock')).toHaveLength(b.lastChecked ? 1 : 0);
    const why = b.why ?? [];
    expect(why).toHaveLength(2);
    for (const line of why) expect(upFront.get(said(line)).closest('details')).toBeNull();
    const notesUpFront = b.notes ?? [];
    expect(notesUpFront.length).toBeLessThanOrEqual(2);
    for (const note of notesUpFront) expect(upFront.get(said(note)).closest('details')).toBeNull();
    upFront.get('Next');
    const next = upFront.get(said(b.next!));
    expect(next.closest('details')).toBeNull();
    // What to do comes straight after the why, before anything else there is to know.
    expect(before(upFront.get(said(why[1]!)), next)).toBe(true);
    for (const note of notesUpFront) expect(before(next, upFront.get(said(note)))).toBe(true);

    // The one equation. With numbers to put in it, it's drawn as tiles, with a ? where one is
    // missing, and what's shown adds up: eaten less what was burned is the weight change.
    const equation = b.equation!;
    upFront.get(said(equation.heading!));
    upFront.get(said(equation.caption!));
    if (equation.weightLine) upFront.get(said(equation.weightLine));
    const tiles = screen.queryByRole('img', { name: /^Eaten .* is a weight change of /, hidden: true });
    if (!equation.known) {
      expect(tiles).toBeNull();
      upFront.none('kcal a day');
      upFront.none('?');
    } else {
      expect(tiles).not.toBeNull();
      // Every tile is in kcal a day, said once beside the heading.
      upFront.get('kcal a day');
      const row = within(tiles!);
      const { eaten, resting, active, weightChange } = equation;
      // The bracket is named and given no total: what these days put resting at isn't the figure the
      // app goes by, so their sum would be a number of nothing.
      expect(row.getByText('burned')).toBeInTheDocument();
      expect(row.queryByText(/^burned \S/)).toBeNull();
      if (resting != null) {
        expect(eaten! - (resting + active!)).toBe(weightChange);
        // Named for the days it's worked out over, so it isn't taken for the figure above it.
        expect(row.getByText(equation.restingLabel!)).toBeInTheDocument();
      } else {
        expect(row.getByText('resting')).toBeInTheDocument();
      }
      for (const term of ['eaten', 'active', 'weight change']) {
        expect(row.getByText(term)).toBeInTheDocument();
      }
      const unknown = [eaten, resting, active, weightChange].filter((term) => term == null);
      expect(row.queryAllByText('?')).toHaveLength(unknown.length);
      // The tiles are in kcal a day; the kilos the weight change stands for sit under its tile.
      expect(row.queryAllByText(/ kg$/)).toHaveLength(b.weightChange == null ? 0 : 1);
      if (b.weightChange != null)
        expect(row.getByText(`${change(b.weightChange, 2)} kg`)).toBeInTheDocument();
    }

    // The pictures, each with the server's words, and none drawn with nothing to show.
    if (b.daysTitle) upFront.get(said(b.daysTitle));
    for (const note of b.dayNotes ?? []) upFront.get(said(note));
    const apart = b.weighInsApart?.length ?? 0;
    const leftOut = b.weighInsLeftOut?.length ?? 0;
    const weighIns = (b.weighIns?.length ?? 0) + apart + leftOut;
    if (weighIns > 1) {
      expect(chart('Chart: Your weigh-ins')).not.toBeNull();
      upFront.get('Your weigh-ins');
      if (b.weighInsNote) upFront.get(said(b.weighInsNote));
      expect(upFront.all('not used')).toHaveLength(apart > 0 ? 1 : 0);
      expect(upFront.all('left out')).toHaveLength(leftOut > 0 ? 1 : 0);
      // The weight trend is drawn only where the sheet says it's behind the weigh-ins. Anywhere
      // else it would be a line with no words to go with it.
      expect(upFront.all('your weight trend')).toHaveLength(b.trendOff ? 1 : 0);
    } else {
      // One weigh-in is a dot with nothing to compare it with.
      expect(chart('Chart: Your weigh-ins')).toBeNull();
      upFront.none('Your weigh-ins');
    }
    const scale = b.scale ?? [];
    expect(upFront.all('How it moved')).toHaveLength(scale.length > 1 ? 1 : 0);
    expect(upFront.all('How sure it is')).toHaveLength(scale.length === 1 ? 1 : 0);
    if (b.movedNote) upFront.get(said(b.movedNote));
    if (b.giveOrTakeNote) upFront.get(said(b.giveOrTakeNote));
    // The range expected is drawn only for a figure flagged as outside it, where the words name it.
    expect(upFront.all(/^the range expected, /)).toHaveLength(b.flag && scale.length > 0 ? 1 : 0);
    if (b.historyTitle && (b.history?.length ?? 0) > 1) {
      upFront.get(said(b.historyTitle));
      expect(chart(`Chart: ${b.historyTitle}`)).not.toBeNull();
      // What the line is, where it shows the figure leaving what it started from.
      if (b.historyNote) upFront.get(said(b.historyNote));
    } else {
      upFront.none(/^Your resting burn, /);
    }
    // Suggestions and questions are about a figure: none without one. They come after the full
    // working, which is about this figure as it stands.
    expect(upFront.all('Coach suggests')).toHaveLength(e.value == null ? 0 : 1);
    expect(upFront.all('Ask about this figure')).toHaveLength(e.value == null ? 0 : 1);
    const full = screen.queryByText('See the full working');
    if (full && e.value != null) expect(before(full, upFront.get('Coach suggests'))).toBe(true);

    // None of the engine's own words before the full working is opened, and nothing left unfilled.
    const shown = upFront.text(container).toLowerCase();
    for (const word of [
      'window',
      'coverage',
      'smoothed',
      'prior',
      'stored',
      'sum',
      'margin',
      'observed',
      'lambda',
      'blend',
      'reconstruct',
      'backfill',
      'outlier',
      'confidence',
      'null',
      'undefined',
      'nan',
    ]) {
      expect(new RegExp(`\\b${word}`).test(shown), `"${word}" shows up front for ${id}`).toBe(false);
    }

    // Everything the server has to say is somewhere on the page, once: a note that isn't up front
    // is in the full working, with each line of the formula and of the arithmetic.
    for (const note of (e.notes ?? []).map(String)) {
      expect(screen.getAllByText(said(note)), note).toHaveLength(1);
    }
    for (const line of `${e.formula ?? ''}\n${e.worked ?? ''}`.split('\n').map(said)) {
      if (!line) continue;
      // One paragraph for each line, so a line that wraps still reads as one.
      const found = screen.getAllByText(line);
      expect(found, line).toHaveLength(1);
      expect(found[0]!.closest(FULL_WORKING), line).not.toBeNull();
    }
  });
});

describe('resting burn, case by case', () => {
  it('trusts this week’s weigh-ins over an old one, and says the weight trend is the one behind', () => {
    render(<ExplanationView explanation={of("an old weigh-in, then this week's")} />);

    upFront.get('Rough estimate');
    upFront.get('give or take 270');
    upFront.get(/put it at 1,946 on their own/);
    upFront.get(/It's the trend that's behind, not the weigh-ins/);
    upFront.get(/Your weigh-in of 88\.0 kg on 10 June isn't used/);
    // The picture shows it: the weigh-ins the change is read from, the one that isn't used, and the
    // trend running below them.
    upFront.get('weigh-ins used');
    upFront.get('the change read from them');
    upFront.get('not used');
    upFront.get('your weight trend');
  });

  it('draws no weight trend where the sheet doesn’t say it’s behind', () => {
    render(<ExplanationView explanation={of('steady')} />);

    upFront.get('your weigh-ins');
    upFront.get('the change read from them');
    upFront.none('your weight trend');
    expect(chart('Chart: Your weigh-ins')!.querySelectorAll('path')).toHaveLength(0);
  });

  it('gives someone new a rough estimate and what makes it theirs', () => {
    render(<ExplanationView explanation={of('first weigh-in')} />);

    upFront.get('Rough estimate');
    upFront.get('give or take 260');
    upFront.get("For now it's the usual figure for your height, weight, age and sex.");
    upFront.get(/Weigh in again over the next few days/);
    // Nothing to put in the equation yet, so it's said in words, with no tiles of question marks;
    // and one weigh-in isn't a chart.
    upFront.get('How it will be worked out');
    expect(screen.queryByRole('img', { name: /^Eaten /, hidden: true })).toBeNull();
    upFront.none('?');
    expect(chart('Chart: Your weigh-ins')).toBeNull();
    // The figure is the usual figure, so that isn't marked a second time, and there are no weeks
    // behind it to chart.
    upFront.get('How sure it is');
    upFront.none(/^the usual figure for your height, weight, age and sex, /);
  });

  it('says when a figure was last checked, for someone back after a long gap', () => {
    render(<ExplanationView explanation={of('back after two months, first weigh-in')} />);

    upFront.get('Last checked 21 April');
    upFront.get('give or take 180');
    upFront.get(/So it stays at 2,124/);
    upFront.get(/There's no need to fill in/);
    // The days missed are counted, not listed, with the dates they run between.
    upFront.get('1 of the 70 days is logged');
    upFront.get('21 April to 29 June');
    upFront.get('1 logged');
    upFront.get('69 not logged');
    // The dashed line on the chart of the weeks behind it is named as the sheet names it.
    upFront.get('the usual figure for your height, weight, age and sex, 1,846');
  });

  it('flags a figure outside the range expected, with no give or take', () => {
    render(<ExplanationView explanation={of('logs only part of each day')} />);

    upFront.get('Looks too low');
    upFront.none(/give or take/);
    upFront.get(/It's the number that makes/);
    upFront.get('the range expected, 1,370 to 2,470');
  });

  it('marks a weigh-in left out on the chart, and says what it was when it’s off the scale', () => {
    render(<ExplanationView explanation={of('a weigh-in typed wrong')} />);

    upFront.get('Correct or delete the weigh-in of 8.95 kg on 26 June.');
    upFront.get('left out');
    expect(within(chart('Chart: Your weigh-ins')!).getByText('8.95 kg ↓')).toBeInTheDocument();
  });

  it('draws a weigh-in set aside as not used', () => {
    render(<ExplanationView explanation={of("today's weigh-in is 6 kg up")} />);

    upFront.get(/It's set aside until your next weigh-in/);
    upFront.get(/Weigh in again tomorrow/);
    upFront.get('weigh-ins used');
    upFront.get('not used');
  });

  it('rings a weigh-in worth checking', () => {
    const e = of('steady');
    e.bmr!.weighInToCheck = e.bmr!.weighIns![12];
    render(<ExplanationView explanation={e} />);

    upFront.get('worth checking');
  });

  it('says how many days are logged, and what the rest do', () => {
    render(<ExplanationView explanation={of('one day in three logged')} />);

    upFront.get('9 of the 25 days count');
    upFront.get('3 June to 27 June');
    upFront.get('9 counted');
    upFront.get('16 not logged');
    upFront.get(/are taken to be like the ones that are/);
  });

  it('shows days filled in later as not counted', () => {
    render(<ExplanationView explanation={of('days filled in later')} />);

    upFront.get('0 of the 12 days are logged');
    upFront.get('12 filled in later, not counted');
    upFront.get(/Days filled in later aren't counted/);
  });

  it('leaves out the day across a step in the weigh-ins', () => {
    render(<ExplanationView explanation={of('a new scale')} />);

    upFront.get('26 of the 27 days count');
    upFront.get('26 counted');
    upFront.get('1 left out');
  });

  it('sets what these days say against the figure, each with its give or take', () => {
    render(<ExplanationView explanation={of('ten days in')} />);

    upFront.get('How it moved');
    upFront.get('1,799, give or take 250');
    upFront.get('2,285, give or take 450');
    upFront.get('1,814, give or take 250');
    // Nothing else is drawn on it: the range expected is for a figure flagged as outside it.
    upFront.none(/the range expected/);
    upFront.none(/starting figure/);
    upFront.get('its give or take');
  });

  it('names a starting figure set by hand as that, on the chart of the weeks behind it', () => {
    const e = of('ten days in');
    e.bmr!.priorFromProfile = false;
    render(<ExplanationView explanation={e} />);

    upFront.get(`the starting figure you set, ${whole(e.bmr!.prior)}`);
    upFront.none(/^the usual figure for your height, weight, age and sex, /);
  });

  it('draws the earlier method’s change as read from the weight trend', () => {
    render(<ExplanationView explanation={of('the earlier method')} />);

    upFront.get('the change, read from your weight trend');
    upFront.get('27 of the 28 days count');
    upFront.get('27 counted');
    // The line it reads is drawn, so the trend isn't dashed under it a second time.
    upFront.none('your weight trend');
  });

  it('says a line that leaves the usual figure is the estimate settling, not the body changing', () => {
    const diet = render(<ExplanationView explanation={of('two weeks into a diet')} />);

    upFront.get(
      'It began at the usual figure for your height, weight, age and sex and moves towards what your own days say. The line is the estimate settling, not your body changing.',
    );
    // Someone two months in sees a settled line, and nothing to explain.
    diet.unmount();
    render(<ExplanationView explanation={of('steady')} />);
    upFront.none(/^It began at /);
  });

  it('keeps the arithmetic to the full working, a line at a time, with a share as the lines give it', () => {
    render(<ExplanationView explanation={of("an old weigh-in, then this week's")} />);

    const line = screen.getByText('these 6 days on their own = 2,600 − 500 − 154 = 1,946');
    expect(line.closest(FULL_WORKING)).not.toBeNull();
    // The pictures are a click away, and the arithmetic a click further.
    const pictures = upFront.get('Your weigh-ins').closest('details');
    expect(pictures).not.toBeNull();
    expect(line.closest(FULL_WORKING)!.parentElement!.closest('details')).toBe(pictures);
    // Whole numbers in the list of what went in, as the lines above show them.
    expect(within(line.closest<HTMLElement>(FULL_WORKING)!).getByText('1,946 kcal')).toBeInTheDocument();
    expect(within(line.closest<HTMLElement>(FULL_WORKING)!).getByText('3.6%')).toBeInTheDocument();
    // The coach is about changing how it's worked out, so it follows the working, and says what it
    // can do in words that need nothing explained first.
    expect(before(line, upFront.get('Coach suggests'))).toBe(true);
    upFront.get(/^Your coach can check whether this figure’s settings suit your data/);
  });
});

describe('resting burn on a day in Trends', () => {
  let server: FakeApi;
  afterEach(() => server.restore());

  const openDay = async (e: Explanation) => {
    server = await signedInApi({
      'GET /api/v1/trends': () => ({
        metric: 'bmr.estimate',
        unit: 'kcal',
        series: e.value == null ? [] : [{ date: e.date, value: e.value }],
      }),
      'GET /api/v1/stats/explain': () => e,
    });
    render(
      <DayWorking
        iso={e.date!}
        date={parseIsoDate(e.date)!}
        metrics={[{ metric: 'bmr.estimate', label: 'Resting burn' }]}
      />,
    );
    return screen.findByText(said(e.bmr!.about!));
  };

  it('gives the figure as a rate, with its answer under it and nothing to open', async () => {
    const about = await openDay(of('steady'));

    expect(screen.getByText('2,104 kcal a day')).toBeInTheDocument();
    expect(about.closest('details')).toBeNull();
    // Its answer says where the figure comes from, so the line other worked-out figures carry isn't
    // said over it.
    expect(screen.queryByText(/Worked out from your other data/)).not.toBeInTheDocument();
  });

  it('says there’s no figure, not no data, for someone with nothing to work from yet', async () => {
    await openDay(of('nothing yet'));

    expect(screen.getByText('No figure that day')).toBeInTheDocument();
    expect(screen.queryByText('Coach suggests')).not.toBeInTheDocument();
  });

  it('says there’s no figure yet when the day is today', async () => {
    const e = of('nothing yet');
    e.date = isoDate(today());
    await openDay(e);

    expect(screen.getByText('No figure yet')).toBeInTheDocument();
    expect(screen.queryByText('No figure that day')).not.toBeInTheDocument();
  });
});
