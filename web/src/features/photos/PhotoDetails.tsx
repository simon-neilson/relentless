import { Check, Info } from 'lucide-react';
import { useQueryClient } from '@tanstack/react-query';
import { Button } from '../../ui/Button';
import { StatusChip } from '../../ui/StatusChip';
import {
  amountLabel,
  confidenceLabel,
  definitionLabel,
  excludedLabel,
  levelLabel,
  limitLabel,
  photoKeys,
  problemText,
  range,
  regionLabel,
  share,
  signed,
  UNAVAILABLE,
  useAnalysis,
  useComparison,
  verdictLabel,
  type Analysis,
  type BodyPhoto,
} from './data';
import { bodyValue, useBodyUnit } from '../settings/bodyUnits';
import { symbol } from '../train/units';
import styles from './BodyPhotos.module.css';

const shortDay = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const day = (iso: string | undefined) =>
  iso ? shortDay.format(new Date(`${iso.slice(0, 10)}T00:00:00`)) : '';

/**
 * What the chosen pair shows, in the panel (WEB.md §4): fat and muscle first, then each figure in
 * both photos with the change and its ±, then the circumferences. Every figure is the engine's.
 */
export function PhotoDetails({ earlier, later }: { earlier: BodyPhoto; later: BodyPhoto }) {
  return (
    <div className={styles.details}>
      <FatAndMuscle photoId={later.id!} comparedWith={earlier.id!} />
      <Figures earlier={earlier} later={later} />
    </div>
  );
}

function FatAndMuscle({ photoId, comparedWith }: { photoId: string; comparedWith: string }) {
  const analysis = useAnalysis(photoId, comparedWith);
  const client = useQueryClient();
  const retry = () => void client.resetQueries({ queryKey: photoKeys.analysis(photoId, comparedWith) });
  return (
    <section className={styles.detailCard} aria-labelledby="fat-muscle">
      <h3 id="fat-muscle" className="label">
        Fat and muscle
      </h3>
      {analysis.isPending && (
        <div role="status" className={styles.reading}>
          <span className={styles.progress} />
          <p className="muted">Reading fat and muscle from both photos. This takes about half a minute.</p>
        </div>
      )}
      {analysis.isError && (
        <Unavailable
          message={problemText(analysis.error, 'Fat and muscle couldn’t be read this time.')}
          onRetry={retry}
        />
      )}
      {analysis.data &&
        (analysis.data.analysis ? (
          <Reading analysis={analysis.data.analysis} />
        ) : (
          <Unavailable
            message={UNAVAILABLE[analysis.data.status ?? ''] ?? 'Fat and muscle couldn’t be read this time.'}
            onRetry={analysis.data.status === 'FAILED' ? retry : undefined}
          />
        ))}
    </section>
  );
}

function Unavailable({ message, onRetry }: { message: string; onRetry?: () => void }) {
  return (
    <div className={styles.unavailable}>
      <p className="muted">{message}</p>
      {onRetry && (
        <Button variant="ghost" onClick={onRetry}>
          Try again
        </Button>
      )}
    </div>
  );
}

function Reading({ analysis }: { analysis: Analysis }) {
  const confidence = confidenceLabel(analysis.confidence ?? 0);
  const regions = analysis.regions ?? [];
  const visible = regions.filter((r) => r.visible);
  const hidden = regions.filter((r) => !r.visible).map((r) => regionLabel(r.region));
  const limits = analysis.limits ?? [];
  const c = analysis.composition;
  // Kilos in the body-weight unit (FR-MEAS-02).
  const body = useBodyUnit();
  const unit = symbol(body);
  const inBody = (kg: number | undefined) => bodyValue(kg, 'kg', body);
  return (
    <>
      <p className={styles.verdict}>{verdictLabel(analysis.verdict)}</p>
      <div className={styles.pills}>
        <StatusChip tone={confidence.tone}>{confidence.text}</StatusChip>
        {analysis.daysApart != null && (
          <StatusChip tone="muted">
            {analysis.daysApart === 1 ? '1 day apart' : `${analysis.daysApart} days apart`}
          </StatusChip>
        )}
      </div>
      {analysis.summary && <p className={styles.summary}>{analysis.summary}</p>}
      <dl className={styles.figures}>
        {analysis.laterBodyFat && (
          <>
            <dt>Body fat</dt>
            <dd>
              {analysis.earlierBodyFat
                ? `${range(analysis.earlierBodyFat.low, analysis.earlierBodyFat.high)} → ${range(analysis.laterBodyFat.low, analysis.laterBodyFat.high)}`
                : range(analysis.laterBodyFat.low, analysis.laterBodyFat.high)}
            </dd>
          </>
        )}
        {c && (
          <>
            <dt>Fat</dt>
            <dd>
              {signed(inBody(c.fatChangeKg))} {unit}
            </dd>
            <dt>Lean</dt>
            <dd>
              {signed(inBody(c.leanChangeKg))} {unit}
            </dd>
            <dt className="muted">Weight</dt>
            <dd className="muted">
              {signed(inBody(c.weightChangeKg))} {unit}
            </dd>
          </>
        )}
      </dl>
      {c && (
        <p className="caption muted">
          ± {(inBody(c.plusMinusKg) ?? 0).toFixed(1)} {unit}, from the body-fat ranges and your weight near
          each photo
        </p>
      )}
      {visible.length > 0 && (
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">Region</th>
              <th scope="col">Fat</th>
              <th scope="col">Muscle</th>
            </tr>
          </thead>
          <tbody>
            {visible.map((r) => (
              <tr key={r.region}>
                <th scope="row">
                  {regionLabel(r.region)}
                  {r.definition && <span className="caption muted"> · {definitionLabel(r.definition)}</span>}
                  {r.note && <span className={`caption muted ${styles.note}`}>{r.note}</span>}
                </th>
                <td>{amountLabel(r.fat)}</td>
                <td>{amountLabel(r.muscle)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {hidden.length > 0 && <p className="caption muted">Not in view in this pose: {hidden.join(', ')}</p>}
      {limits.length > 0 && (
        <p className={`caption ${styles.limits}`}>
          <Info aria-hidden /> Less certain because of {limits.map(limitLabel).join(', ')}.
        </p>
      )}
      <p className="caption muted">
        Read by Claude from the processed images on {day(analysis.analysedAt)}. A best estimate, not a scan.
      </p>
    </>
  );
}

function Figures({ earlier, later }: { earlier: BodyPhoto; later: BodyPhoto }) {
  const comparison = useComparison(earlier.id, later.id);
  const changes = comparison.data?.changes ?? [];
  const before = new Map((comparison.data?.earlier?.levels ?? earlier.levels ?? []).map((l) => [l.level, l]));
  const after = new Map((comparison.data?.later?.levels ?? later.levels ?? []).map((l) => [l.level, l]));
  const circumferences = comparison.data?.later?.circumferences ?? later.circumferences ?? [];
  return (
    <>
      <section className={styles.detailCard} aria-labelledby="photo-figures">
        <h3 id="photo-figures" className="label">
          Figures, as a share of your height
        </h3>
        {comparison.isPending && <p className="muted">Loading…</p>}
        {comparison.isError && <p className="muted">The figures couldn’t load.</p>}
        {comparison.isSuccess && changes.length === 0 && (
          <p className="muted">No figures measured in both.</p>
        )}
        {changes.length > 0 && (
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Figure</th>
                <th scope="col">{day(comparison.data?.earlier?.occurredOn ?? earlier.occurredOn)}</th>
                <th scope="col">{day(comparison.data?.later?.occurredOn ?? later.occurredOn)}</th>
                <th scope="col">Change</th>
              </tr>
            </thead>
            <tbody>
              {changes.map((change) => {
                const a = before.get(change.level);
                const b = after.get(change.level);
                return (
                  <tr key={change.level}>
                    <th scope="row">{levelLabel(change.level)}</th>
                    <td title={a?.excluded ? excludedLabel(a.excluded) : undefined}>{share(a?.ratio)}</td>
                    <td title={b?.excluded ? excludedLabel(b.excluded) : undefined}>{share(b?.ratio)}</td>
                    <td className={styles.change}>
                      {signed(change.percent)} ± {(change.plusMinus ?? 0).toFixed(1)} %
                      {change.real && (
                        <Check
                          className={styles.real}
                          aria-label="A real change: bigger than the uncertainty"
                        />
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
        {changes.some((c) => c.real) && (
          <p className="caption muted">
            <Check className={styles.realInline} aria-hidden /> a real change: bigger than the uncertainty
          </p>
        )}
      </section>
      {circumferences.length > 0 && (
        <section className={styles.detailCard} aria-labelledby="photo-circumferences">
          <h3 id="photo-circumferences" className="label">
            Circumferences, {day(later.occurredOn)}
          </h3>
          <dl className={styles.figures}>
            {circumferences.map((c) => (
              <div key={c.site} className={styles.figureRow}>
                <dt>{levelLabel(c.site)}</dt>
                <dd>
                  {(c.cm ?? 0).toFixed(1)} ± {(c.plusMinus ?? 0).toFixed(1)} cm
                  <span className="caption muted">
                    {' '}
                    {c.calibrated
                      ? c.calibrationPairs === 1
                        ? 'from 1 tape'
                        : `from ${c.calibrationPairs} tapes`
                      : 'from height'}
                  </span>
                </dd>
              </div>
            ))}
          </dl>
        </section>
      )}
    </>
  );
}
