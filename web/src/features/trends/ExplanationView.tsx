import { oneDp, whole } from '../../lib/format';
import type { Explanation } from './data';
import styles from './Trends.module.css';

/** Show the working (FR-TRD-04): the sum, its steps and what it used. */
export function ExplanationView({ explanation }: { explanation: Explanation }) {
  const unit = explanation.unit ? ` ${explanation.unit}` : '';
  return (
    <details className={styles.explanation}>
      <summary>Show the working</summary>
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
    </details>
  );
}
