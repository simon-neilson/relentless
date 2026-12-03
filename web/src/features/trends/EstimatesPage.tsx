import { Link, useParams, useSearchParams } from 'react-router';
import { ArrowLeft, Info, TriangleAlert } from 'lucide-react';
import { parseIsoDate } from '../../lib/dates';
import { usePanel } from '../../shell/panel';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { useExplanation } from './data';
import { EstimateChart } from './EstimateChart';
import { ExplanationView } from './ExplanationView';
import {
  cautionText,
  fixed,
  grewInput,
  inputNames,
  mostly,
  profileText,
  rangeExtent,
  signed,
  unitText,
  useEstimate,
  useEstimates,
  type EstimateChange,
  type EstimateEquation,
  type EstimateNeeds,
  type EstimatePoint,
  type EstimateResponse,
  type EstimateSummary,
} from './estimates';
import { PERIODS, readRange, windowOf, writeRange, type Period } from './range';
import styles from './Estimates.module.css';

const day = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });
const dateText = (iso: string | undefined) => {
  const date = parseIsoDate(iso);
  return date ? day.format(date) : '';
};

/**
 * Estimates worked out from tape measurements and the profile (FR-MEAS-06 to FR-MEAS-08, D45), such
 * as visceral fat. With no key, every equation with its latest estimate or what it needs; with one,
 * the estimate over a period: its likely range, what moved it, its companion and where it comes
 * from, the chart and the sum side by side. Always labelled an estimate, never a measurement.
 */
export default function EstimatesPage() {
  const { key } = useParams();
  return key ? <EstimateDetail estimateKey={key} /> : <EstimateList />;
}

function BackToTrends() {
  return (
    <Link to="/trends" className={styles.back}>
      <ArrowLeft aria-hidden />
      Trends
    </Link>
  );
}

function EstimatedBadge() {
  return <span className={styles.badge}>Estimated</span>;
}

function EstimateList() {
  const estimates = useEstimates();
  return (
    <Page title="Estimates" actions={<BackToTrends />}>
      <p className={`muted ${styles.intro}`}>
        Figures that usually need a scan, estimated from tape measurements and your profile by published
        equations. They&rsquo;re never saved as measurements.
      </p>
      {estimates.isPending && <p className="muted">Loading…</p>}
      {estimates.isError && <p className="muted">The estimates couldn&rsquo;t be loaded.</p>}
      <div className={styles.cards}>
        {(estimates.data?.estimates ?? []).map((summary) => (
          <SummaryCard key={summary.equation?.key} summary={summary} />
        ))}
      </div>
    </Page>
  );
}

function SummaryCard({ summary }: { summary: EstimateSummary }) {
  const equation = summary.equation!;
  const latest = summary.latest;
  const decimals = equation.decimals ?? 0;
  return (
    <Link to={`/trends/estimates/${equation.key}`} className={styles.cardLink}>
      <GlassCard className={styles.summary}>
        <div className={styles.summaryHead}>
          <h2>{equation.label}</h2>
          <EstimatedBadge />
        </div>
        {latest?.value != null ? (
          <>
            <p className={styles.summaryValue}>
              {fixed(latest.value, decimals)} <span className="muted">{unitText(equation.unit)}</span>
            </p>
            <p className="muted caption">
              {latest.low != null && latest.high != null
                ? `Likely ${fixed(latest.low, decimals)} to ${fixed(latest.high, decimals)} · `
                : ''}
              {dateText(latest.date)}
            </p>
          </>
        ) : (
          <>
            <p className={styles.summaryValue}>Not yet</p>
            <p className="muted caption">
              Needs {(equation.inputs ?? []).map((i) => i.label?.toLowerCase()).join(', ')}
            </p>
          </>
        )}
      </GlassCard>
    </Link>
  );
}

function EstimateDetail({ estimateKey }: { estimateKey: string }) {
  const [params, setParams] = useSearchParams();
  const range = readRange(params);
  const estimate = useEstimate(estimateKey, windowOf(range));
  const e = estimate.data;
  const title = e?.equation?.label ?? 'Estimate';
  const setPeriod = (period: Period) => {
    const next = new URLSearchParams(params);
    writeRange(next, { period });
    setParams(next, { replace: true });
  };
  return (
    <Page
      title={title}
      actions={
        <Link to="/trends/estimates" className={styles.back}>
          <ArrowLeft aria-hidden />
          Estimates
        </Link>
      }
    >
      {estimate.isPending && <p className="muted">Loading…</p>}
      {estimate.isError && (
        <p className="muted">
          This estimate couldn&rsquo;t be loaded. <Link to="/trends/estimates">Back to estimates</Link>
        </p>
      )}
      {e?.equation && (
        <div className={styles.detail}>
          <div className={styles.main}>
            <GlassCard hero className={styles.headline}>
              <EstimatedBadge />
              {e.latest?.value != null ? (
                <Latest equation={e.equation} latest={e.latest} />
              ) : (
                <Needs equation={e.equation} needs={e.needs} />
              )}
            </GlassCard>
            <GlassCard className={styles.chartCard} aria-label="Chart">
              <div className={styles.controls}>
                <Segmented
                  label="Period"
                  segments={[...PERIODS]}
                  value={range.period === 'custom' ? '90' : range.period}
                  onChange={setPeriod}
                />
                {e.window?.from && e.window.to && (
                  <span className="muted">
                    {dateText(e.window.from)} to {dateText(e.window.to)}
                  </span>
                )}
              </div>
              {(e.points?.length ?? 0) > 0 ? (
                <EstimateChart
                  label={e.equation.label ?? ''}
                  unit={e.equation.unit}
                  decimals={e.equation.decimals ?? 0}
                  points={e.points ?? []}
                  scans={e.scans ?? []}
                  lines={e.equation.lines ?? []}
                />
              ) : (
                <p className="muted">
                  No estimate in this period. There&rsquo;s one only on a day with every measurement it needs.
                </p>
              )}
            </GlassCard>
            {e.latest && (e.latest.terms?.length ?? 0) > 0 && <Sum equation={e.equation} latest={e.latest} />}
          </div>
          <aside className={styles.side}>
            <Tiles response={e} />
            {e.mayBeMuscle && <MayBeMuscle equation={e.equation} change={e.change} />}
            {e.change && (e.change.drivers?.length ?? 0) > 0 && (
              <Drivers change={e.change} decimals={e.equation.decimals ?? 0} />
            )}
            {e.latest?.low != null && e.latest.high != null && (
              <HowSure equation={e.equation} latest={e.latest} />
            )}
            <Source equation={e.equation} />
          </aside>
        </div>
      )}
    </Page>
  );
}

function Latest({ equation, latest }: { equation: EstimateEquation; latest: EstimatePoint }) {
  const panel = usePanel();
  const decimals = equation.decimals ?? 0;
  const showWorking = () =>
    panel.showDetails({
      key: `estimate:${equation.key}:${latest.date}`,
      label: `How the ${equation.label?.toLowerCase()} estimate is worked out`,
      content: <Working figure={equation.metric ?? null} date={latest.date ?? ''} />,
    });
  return (
    <>
      <p className={styles.value}>
        {fixed(latest.value, decimals)}
        <span className={styles.unit}> {unitText(equation.unit)}</span>
        {latest.low != null && latest.high != null && (
          <span className={styles.likely}>
            likely {fixed(latest.low, decimals)} to {fixed(latest.high, decimals)}
          </span>
        )}
      </p>
      <p className="muted caption">
        From your {inputNames(latest)} on {dateText(latest.date)}
      </p>
      {(latest.cautions ?? []).map((caution) => (
        <p key={caution} className={styles.caution}>
          <TriangleAlert aria-hidden />
          {cautionText(caution)}
        </p>
      ))}
      {equation.metric && (
        <button type="button" className={styles.linkButton} onClick={showWorking}>
          <Info aria-hidden />
          Show the working
        </button>
      )}
    </>
  );
}

function Working({ figure, date }: { figure: string | null; date: string }) {
  const explanation = useExplanation(figure, date);
  if (explanation.isPending) return <p className="muted">Working it out…</p>;
  if (explanation.isError) return <p className="muted">The working couldn’t be loaded.</p>;
  return <ExplanationView explanation={explanation.data} />;
}

/** What stops there being an estimate yet. */
function Needs({ equation, needs }: { equation: EstimateEquation; needs: EstimateNeeds | undefined }) {
  if (needs?.underAge) {
    return <p>This estimate is made for adults, so there isn&rsquo;t one for you.</p>;
  }
  const measurements = needs?.measurements ?? [];
  return (
    <div className={styles.needs}>
      <h2>To get an estimate</h2>
      {(needs?.profile?.length ?? 0) > 0 && <p>Add {profileText(needs!.profile!)} to your profile.</p>}
      {needs?.noDayWithAll && (
        <p>You&rsquo;ve measured each of them, but never on the same day. Take them together next time.</p>
      )}
      {measurements.length > 0 && (
        <>
          <p>Measure these on the same day:</p>
          <ul>
            {measurements.map((m) => (
              <li key={m.key}>
                <Link to={`/trends?metrics=measurement.${m.key}`}>{m.label}</Link>
                {m.site && <span className="muted"> · {m.site}</span>}
              </li>
            ))}
          </ul>
        </>
      )}
      <p className="muted caption">
        It uses {(equation.inputs ?? []).map((i) => i.label?.toLowerCase()).join(', ')}.
      </p>
    </div>
  );
}

/** The day's sum: each input, what it's multiplied by and what it adds (FR-MEAS-07). */
function Sum({ equation, latest }: { equation: EstimateEquation; latest: EstimatePoint }) {
  const decimals = equation.decimals ?? 0;
  const terms = latest.terms ?? [];
  const linear = terms.some((t) => t.coefficient != null);
  return (
    <GlassCard>
      <p className="label">The sum on {dateText(latest.date)}</p>
      <table className={styles.sum}>
        <thead>
          <tr>
            <th scope="col">Input</th>
            <th scope="col" className={styles.num}>
              Value
            </th>
            {linear && (
              <>
                <th scope="col" className={styles.num}>
                  × by
                </th>
                <th scope="col" className={styles.num}>
                  Adds
                </th>
              </>
            )}
            <th scope="col">Measured</th>
          </tr>
        </thead>
        <tbody>
          {terms.map((t) => (
            <tr key={t.input}>
              <th scope="row">{t.label}</th>
              <td className={styles.num}>
                {fixed(t.value, 1)} {unitText(t.unit)}
              </td>
              {linear && (
                <>
                  <td className={styles.num}>{t.coefficient == null ? '–' : fixed(t.coefficient, 2)}</td>
                  <td className={styles.num}>{t.contribution == null ? '–' : signed(t.contribution, 1)}</td>
                </>
              )}
              <td className="muted">{t.measuredOn ? dateText(t.measuredOn) : ''}</td>
            </tr>
          ))}
        </tbody>
        <tfoot>
          <tr>
            <th scope="row">{linear ? 'Estimate, with the constant' : 'Estimate'}</th>
            <td className={styles.num} colSpan={linear ? 3 : 1}>
              {fixed(latest.value, decimals)} {unitText(equation.unit)}
            </td>
            <td />
          </tr>
        </tfoot>
      </table>
    </GlassCard>
  );
}

/** The change over the period, and the companion figure beside it. */
function Tiles({ response }: { response: EstimateResponse }) {
  const { change, companion, equation } = response;
  const decimals = equation?.decimals ?? 0;
  if (!change && companion?.latest?.value == null) return null;
  return (
    <div className={styles.tiles}>
      {change && (
        <GlassCard className={styles.tile}>
          <p className="label">Since {dateText(change.from)}</p>
          <p className={styles.tileValue}>
            {signed(change.change ?? 0, decimals)} <span className="muted">{unitText(equation?.unit)}</span>
          </p>
          {mostly(change) && <p className="muted caption">{mostly(change)}</p>}
        </GlassCard>
      )}
      {companion?.latest?.value != null && (
        <GlassCard className={styles.tile}>
          <p className="label">{companion.label}</p>
          <p className={styles.tileValue}>
            {fixed(companion.latest.value, companion.decimals ?? 2)}{' '}
            <span className="muted">{unitText(companion.unit)}</span>
          </p>
          {(companion.lines ?? [])[0] && (
            <p className="muted caption">
              {companion.lines![0]!.label} at {fixed(companion.lines![0]!.value, companion.decimals ?? 2)}
            </p>
          )}
        </GlassCard>
      )}
    </div>
  );
}

function MayBeMuscle({ equation, change }: { equation: EstimateEquation; change?: EstimateChange }) {
  const input = grewInput(change);
  return (
    <div className={styles.warning} role="note">
      <TriangleAlert aria-hidden />
      <div>
        <strong>Part of the fall may be muscle.</strong>
        <p className="muted caption">
          Your {input} grew while your weight trend held or fell. A bigger {input} lowers the estimate even if
          your {equation.label?.toLowerCase()} hasn&rsquo;t changed.
        </p>
      </div>
    </div>
  );
}

/** What moved the estimate, one bar per input from the middle: left for a fall, right for a rise. */
function Drivers({ change, decimals }: { change: EstimateChange; decimals: number }) {
  const drivers = change.drivers ?? [];
  const biggest = Math.max(0, ...drivers.map((d) => Math.abs(d.contribution ?? 0)));
  return (
    <GlassCard>
      <p className="label">What moved it since {dateText(change.from)}</p>
      <ul className={styles.drivers}>
        {drivers.map((d) => {
          const share = biggest === 0 ? 0 : (d.contribution ?? 0) / biggest;
          return (
            <li key={d.input}>
              <span>
                {d.label} {signed(d.inputChange ?? 0, 1)}
                {d.unit ? ` ${d.unit}` : ''}
              </span>
              <span className={styles.driverTrack} aria-hidden>
                <span
                  className={styles.driverBar}
                  style={{
                    left: share < 0 ? `${50 + share * 50}%` : '50%',
                    width: `${Math.abs(share) * 50}%`,
                  }}
                />
              </span>
              <span className={styles.num}>{signed(d.contribution ?? 0, Math.max(1, decimals))}</span>
            </li>
          );
        })}
      </ul>
    </GlassCard>
  );
}

/** The likely range on a line, with the reference lines and the estimate on it. */
function HowSure({ equation, latest }: { equation: EstimateEquation; latest: EstimatePoint }) {
  const decimals = equation.decimals ?? 0;
  const low = latest.low!;
  const high = latest.high!;
  const value = latest.value ?? 0;
  const lines = (equation.lines ?? []).filter((l) => l.value != null);
  const [min, max] = rangeExtent(
    low,
    high,
    value,
    lines.map((l) => l.value!),
  );
  const at = (v: number) => `${((v - min) / (max - min)) * 100}%`;
  return (
    <GlassCard>
      <p className="label">How sure is this</p>
      <div
        className={styles.range}
        role="img"
        aria-label={`Likely ${fixed(low, decimals)} to ${fixed(high, decimals)}`}
      >
        <span
          className={styles.rangeBand}
          style={{ left: at(low), width: `calc(${at(high)} - ${at(low)})` }}
        />
        {lines.map((l) => (
          <span key={l.value} className={styles.rangeLine} style={{ left: at(l.value!) }} title={l.label} />
        ))}
        <span className={styles.rangeDot} style={{ left: at(value) }} />
        <span className={styles.rangeEnd} style={{ left: at(low) }}>
          {fixed(low, decimals)}
        </span>
        <span className={styles.rangeEnd} style={{ left: at(high) }}>
          {fixed(high, decimals)}
        </span>
      </div>
      {equation.errorNote && <p className="muted caption">{equation.errorNote}</p>}
    </GlassCard>
  );
}

function Source({ equation }: { equation: EstimateEquation }) {
  return (
    <GlassCard className={styles.prose}>
      <p className="label">Where it comes from</p>
      <p>{equation.about}</p>
      <p>{[equation.source, equation.sourceNote].filter(Boolean).join('. ')}</p>
      {equation.population && <p className="muted caption">{equation.population}</p>}
      <p className="muted caption">
        An estimate from tape measurements, not a scan. It&rsquo;s never saved as a measurement.
      </p>
    </GlassCard>
  );
}
