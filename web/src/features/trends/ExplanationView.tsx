import type { ReactNode } from 'react';
import { oneDp, tidy, whole } from '../../lib/format';
import { BmrAnswer, BmrPictures, WorkingNote } from './BmrWorking';
import type { Explanation } from './data';
import styles from './Trends.module.css';
import { WorkingCoach } from './WorkingCoach';
import { WorkingPicture } from './WorkingPicture';

/**
 * Show the working (FR-TRD-04, FR-TRD-06): the sum and the last four weeks as pictures where the
 * figure has them, the coach's suggestions and answers about it (FR-TRD-10, FR-TRD-11), then the
 * words, steps and what it used, folded. Resting burn leads with the answer, as on the phone.
 *
 * @param caption a line about the figure that sits just above the working; resting burn's answer
 *     says where it comes from itself, so it has none
 */
export function ExplanationView({ explanation, caption }: { explanation: Explanation; caption?: ReactNode }) {
  if (explanation.bmr) return <RestingBurn explanation={explanation} />;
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
 * Resting burn (FR-TRD-06): the answer under the figure itself (what it is, how sure it is, why in
 * two lines and the one thing to do); then, a click away, its pictures; a click further, the lines
 * of arithmetic and every number in them; and under those the coach, which is about changing how
 * it's worked out.
 */
function RestingBurn({ explanation }: { explanation: Explanation }) {
  const b = explanation.bmr!;
  // What's already said, under the figure or with the picture of the days, isn't said again.
  const said = new Set([...(b.notes ?? []), ...(b.dayNotes ?? [])]);
  const notes = (explanation.notes ?? []).map(String).filter((note) => !said.has(note));
  return (
    <>
      <BmrAnswer explanation={explanation} />
      <details className={styles.explanation}>
        <summary>Show the working</summary>
        <BmrPictures explanation={explanation} />
        {(notes.length > 0 || explanation.formula || (explanation.steps?.length ?? 0) > 0) && (
          <details className={styles.explanation}>
            <summary>See the full working</summary>
            {notes.map((note) => (
              <WorkingNote key={note}>{note}</WorkingNote>
            ))}
            <Words explanation={explanation} said />
          </details>
        )}
        {/* Suggestions and questions are about a figure, so only once there's one. */}
        {explanation.figure && explanation.value != null && <WorkingCoach explanation={explanation} />}
      </details>
    </>
  );
}

/**
 * A number in the working, as the lines above it show it: whole kcal, a share as 3.5%, and anything
 * else without places it doesn't need.
 */
function stepValue(value: number | null | undefined, unit: string | null | undefined): string {
  if (value == null) return '–';
  if (unit === '%') return `${shareFormat.format(value)}%`;
  const text = unit === 'kcal' ? whole(value) : tidy(value);
  return unit ? `${text} ${unit}` : text;
}

const shareFormat = new Intl.NumberFormat('en-AU', { maximumFractionDigits: 3 });

/**
 * Lines of working, one paragraph each, so a line that wraps in a narrow panel still reads as one
 * line: what runs over is indented under its start.
 */
function Lines({ text }: { text: string }) {
  return (
    <div className={styles.formula}>
      {text.split('\n').map((line, index) => (
        <p key={index}>{line}</p>
      ))}
    </div>
  );
}

/**
 * The working in words: the summary, the formula with the numbers in, every step and the notes.
 *
 * @param said the summary and notes are already on the page, so only the formula and its numbers
 *     are shown
 */
function Words({ explanation, said = false }: { explanation: Explanation; said?: boolean }) {
  const unit = explanation.unit ? ` ${explanation.unit}` : '';
  const steps = explanation.steps ?? [];
  // A column for the symbols, where the formula uses any.
  const symbols = steps.some((step) => step.symbol);
  return (
    <>
      {!said && explanation.summary && <p>{explanation.summary}</p>}
      {said && explanation.formula && <p className="label">Formula</p>}
      {explanation.formula && <Lines text={explanation.formula} />}
      {said && explanation.worked && <p className="label">With your numbers</p>}
      {explanation.worked && <Lines text={explanation.worked} />}
      {said && explanation.worked && (
        <p className="muted caption">
          Each number is rounded as it&rsquo;s shown, so a line checked by hand can come out a little either
          side.
        </p>
      )}
      {said && steps.length > 0 && <p className="label">Every number in the formula</p>}
      {steps.length > 0 && (
        <table className={said ? `${styles.steps} ${styles.stepsQuiet}` : styles.steps}>
          <tbody>
            {steps.map((step, index) => (
              <tr key={index}>
                <th scope="row">{step.label}</th>
                {symbols && <td>{step.symbol}</td>}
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
