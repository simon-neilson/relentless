import { oneDp, whole } from '../../lib/format';
import { BmrWorking } from './BmrWorking';
import type { Explanation } from './data';
import styles from './Trends.module.css';
import { WorkingCoach } from './WorkingCoach';
import { WorkingPicture } from './WorkingPicture';

/**
 * Show the working (FR-TRD-04, FR-TRD-06): the sum and the last four weeks as pictures where the
 * figure has them, the coach's suggestions and answers about it (FR-TRD-10, FR-TRD-11), then the
 * words, steps and what it used, folded.
 */
export function ExplanationView({ explanation }: { explanation: Explanation }) {
  const pictures = explanation.bmr ? (
    <BmrWorking explanation={explanation} />
  ) : explanation.picture ? (
    <WorkingPicture explanation={explanation} picture={explanation.picture} />
  ) : null;
  if (!pictures) {
    return (
      <details className={styles.explanation}>
        <summary>Show the working</summary>
        <Words explanation={explanation} />
      </details>
    );
  }
  return (
    <details className={styles.explanation}>
      <summary>Show the working</summary>
      {pictures}
      {explanation.figure && <WorkingCoach explanation={explanation} />}
      <details className={styles.explanation}>
        <summary>How it&rsquo;s worked out</summary>
        <Words explanation={explanation} />
      </details>
    </details>
  );
}

/** The working in words: the summary, the formula with the numbers in, every step and the notes. */
function Words({ explanation }: { explanation: Explanation }) {
  const unit = explanation.unit ? ` ${explanation.unit}` : '';
  return (
    <>
      {explanation.summary && <p>{explanation.summary}</p>}
      {explanation.formula && <pre className={styles.formula}>{explanation.formula}</pre>}
      {explanation.worked && <pre className={styles.formula}>{explanation.worked}</pre>}
      {(explanation.steps?.length ?? 0) > 0 && (
        <table className={styles.steps}>
          <tbody>
            {explanation.steps!.map((step, index) => (
              <tr key={index}>
                <th scope="row">{step.label}</th>
                <td>{step.symbol}</td>
                <td className={styles.num}>
                  {step.value == null
                    ? '–'
                    : Math.abs(step.value) >= 100
                      ? whole(step.value)
                      : oneDp(step.value)}
                  {step.unit ? ` ${step.unit}` : ''}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <p className="muted caption">
        {explanation.daysUsed != null && `${explanation.daysUsed} days used`}
        {explanation.coverage != null &&
          ` · ${Math.round(explanation.coverage * 100)}% of the period has data`}
        {explanation.value != null && ` · result ${oneDp(explanation.value)}${unit}`}
      </p>
      {(explanation.notes?.length ?? 0) > 0 && (
        <ul className={styles.notes}>
          {explanation.notes!.map((note, index) => (
            <li key={index}>{String(note)}</li>
          ))}
        </ul>
      )}
    </>
  );
}
