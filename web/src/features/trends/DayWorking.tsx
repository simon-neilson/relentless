import { figureText } from '../../lib/figures';
import { oneDp, whole } from '../../lib/format';
import { GlassCard } from '../../ui/GlassCard';
import { workingFigure } from './catalog';
import { useExplanation, type Explanation } from './data';
import type { Series } from './series';
import styles from './Trends.module.css';

const longFormat = new Intl.DateTimeFormat('en-AU', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
});

/** A pinned day in the panel: each metric's figure, and Show the working where it has one. */
export function DayWorking({ iso, date, series }: { iso: string; date: Date; series: Series[] }) {
  return (
    <div className={styles.working}>
      <p className="label">{longFormat.format(date)}</p>
      {series.map((s) => {
        const point = s.points.find((p) => p.iso === iso);
        return (
          <GlassCard key={s.metric} className={styles.workingCard}>
            <p className="muted">{s.label}</p>
            {point?.value != null ? (
              <p className={styles.workingFigure}>{figureText(s.metric, point.value, s.unit)}</p>
            ) : (
              <p>No {s.metric.startsWith('measurement.') ? 'reading' : 'data'} that day</p>
            )}
            {point?.trend != null && (
              <p className="muted">Trend {figureText(s.metric, point.trend, s.unit)}</p>
            )}
            <Working figure={workingFigure(s.metric)} date={iso} />
          </GlassCard>
        );
      })}
    </div>
  );
}

function Working({ figure, date }: { figure: string | null; date: string }) {
  const explanation = useExplanation(figure, date);
  if (!figure) return null;
  if (explanation.isPending) return <p className="muted">Working it out…</p>;
  if (explanation.isError) return <p className="muted">The working couldn’t be loaded.</p>;
  return <ExplanationView explanation={explanation.data} />;
}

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
