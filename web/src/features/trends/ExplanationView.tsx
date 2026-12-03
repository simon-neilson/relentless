import type { ReactNode } from 'react';
import { oneDp, tidy, whole } from '../../lib/format';
import { BmrAnswer, BmrConfidenceLine, BmrFullWorking, WorkingNote } from './BmrWorking';
import type { Explanation } from './data';
import styles from './Trends.module.css';
import { WorkingCoach } from './WorkingCoach';
import { WorkingPicture } from './WorkingPicture';

/**
 * Show the working (FR-TRD-04, FR-TRD-06): the sum and the last four weeks as pictures where the
 * figure has them, the coach's suggestions and answers about it (FR-TRD-10, FR-TRD-11), then the
 * words, steps and what it used, folded. Resting burn leads with the answer, as on the phone.
 *
 * @param caption a line about the figure that sits just above the working
 */
export function ExplanationView({ explanation, caption }: { explanation: Explanation; caption?: ReactNode }) {
  if (explanation.bmr) return <RestingBurn explanation={explanation} caption={caption} />;
  if (!explanation.picture) {
    return (
      <>
        {caption}
        <details className={styles.explanation}>
          <summary>Show the working</summary>
          <Words explanation={explanation} />
        </details>
      </>
    );
  }
  return (
    <>
      {caption}
      <details className={styles.explanation}>
        <summary>Show the working</summary>
        <WorkingPicture explanation={explanation} picture={explanation.picture} />
        {explanation.figure && <WorkingCoach explanation={explanation} />}
        <details className={styles.explanation}>
          <summary>How it&rsquo;s worked out</summary>
          <Words explanation={explanation} />
        </details>
      </details>
    </>
  );
}

/**
 * Resting burn (FR-TRD-06): how sure the figure is, under the figure itself; then, a click away,
 * why it's that in two lines, the one thing to do and the equation it's solved from; and a click
 * further, a picture for each term, the formula and every number in it.
 */
function RestingBurn({ explanation, caption }: { explanation: Explanation; caption?: ReactNode }) {
  const b = explanation.bmr!;
  // What's already said, above the fold or with the picture of the days, isn't said again.
  const said = new Set([...(b.weighInNotes ?? []), ...(b.dayNotes ?? [])]);
  const notes = (explanation.notes ?? []).map(String).filter((note) => !said.has(note));
  return (
    <>
      <BmrConfidenceLine b={b} />
      {caption}
      <details className={styles.explanation}>
        <summary>Show the working</summary>
        <BmrAnswer explanation={explanation} />
        {explanation.figure && <WorkingCoach explanation={explanation} />}
        <details className={styles.explanation}>
          <summary>See the full working</summary>
          <BmrFullWorking explanation={explanation} />
          {notes.map((note) => (
            <WorkingNote key={note}>{note}</WorkingNote>
          ))}
          <Words explanation={explanation} said />
        </details>
      </details>
    </>
  );
}

/** A number in the working, as the lines above it show it: whole kcal, and anything else without places it doesn't need. */
function stepValue(value: number | null | undefined, unit: string | null | undefined): string {
  if (value == null) return '–';
  const text = unit === 'kcal' ? whole(value) : tidy(value);
  return unit ? `${text} ${unit}` : text;
}

/**
 * The working in words: the summary, the formula with the numbers in, every step and the notes.
 *
 * @param said the summary and notes are already on the page, so only the formula and its numbers
 *     are shown
 */
function Words({ explanation, said = false }: { explanation: Explanation; said?: boolean }) {
  const unit = explanation.unit ? ` ${explanation.unit}` : '';
  return (
    <>
      {!said && explanation.summary && <p>{explanation.summary}</p>}
      {said && explanation.formula && <p className="label">Formula</p>}
      {explanation.formula && <pre className={styles.formula}>{explanation.formula}</pre>}
      {said && explanation.worked && <p className="label">With your numbers</p>}
      {explanation.worked && <pre className={styles.formula}>{explanation.worked}</pre>}
      {said && explanation.worked && (
        <p className="muted caption">
          Each number is rounded as it&rsquo;s shown, so a line checked by hand can come out a little either
          side.
        </p>
      )}
      {said && (explanation.steps?.length ?? 0) > 0 && <p className="label">Every number in the formula</p>}
      {(explanation.steps?.length ?? 0) > 0 && (
        <table className={styles.steps}>
          <tbody>
            {explanation.steps!.map((step, index) => (
              <tr key={index}>
                <th scope="row">{step.label}</th>
                <td>{step.symbol}</td>
                <td className={styles.num}>{stepValue(step.value, step.unit)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {!said && (
        <p className="muted caption">
          {explanation.daysUsed != null && `${explanation.daysUsed} days used`}
          {explanation.coverage != null &&
            ` · ${Math.round(explanation.coverage * 100)}% of the period has data`}
          {explanation.value != null && ` · result ${oneDp(explanation.value)}${unit}`}
        </p>
      )}
      {!said && (explanation.notes?.length ?? 0) > 0 && (
        <ul className={styles.notes}>
          {explanation.notes!.map((note, index) => (
            <li key={index}>{String(note)}</li>
          ))}
        </ul>
      )}
    </>
  );
}
