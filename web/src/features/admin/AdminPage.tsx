import { useMemo } from 'react';
import { useSearchParams } from 'react-router';
import { Lock } from 'lucide-react';
import { Button } from '../../ui/Button';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { NotFound } from '../../shell/NotFound';
import { AppVersionsView } from './AppVersionsView';
import { AiView, EngagementView, OverviewView, PeopleTable } from './AdminViews';
import { DemoProfilesView } from './DemoProfilesView';
import { FirstRunView, ProblemsView } from './ProblemsView';
import { periodOf, useAccess, type Dimension, type PeriodKey } from './data';
import styles from './Admin.module.css';

type View = 'overview' | 'people' | 'engagement' | 'ai' | 'problems' | 'firstrun' | 'demo' | 'versions';

const VIEWS: { value: View; label: string }[] = [
  { value: 'overview', label: 'Overview' },
  { value: 'people', label: 'People' },
  { value: 'engagement', label: 'Engagement' },
  { value: 'ai', label: 'AI usage' },
  { value: 'problems', label: 'Problems' },
  { value: 'firstrun', label: 'First run' },
  { value: 'demo', label: 'Demo accounts' },
  { value: 'versions', label: 'App versions' },
];

const PERIODS: { value: PeriodKey; label: string }[] = [
  { value: 'week', label: 'This week' },
  { value: '4weeks', label: 'Last 4 weeks' },
  { value: 'month', label: 'This month' },
  { value: 'lastmonth', label: 'Last month' },
];

const DIMENSIONS: Dimension[] = ['function', 'agent', 'model', 'person', 'day'];

function oneOf<T extends string>(value: string | null, options: readonly T[], fallback: T): T {
  return options.includes(value as T) ? (value as T) : fallback;
}

/**
 * The admin console (SPEC §4.22): use and AI cost across every account, by label, counts and costs
 * only. Its state lives in the address, so a view can be bookmarked; nothing is kept in the browser.
 */
export default function AdminPage() {
  const access = useAccess();
  const [params, setParams] = useSearchParams();
  const view = oneOf(
    params.get('view'),
    VIEWS.map((v) => v.value),
    'overview',
  );
  const periodKey = oneOf(
    params.get('period'),
    PERIODS.map((p) => p.value),
    '4weeks',
  );
  const by = oneOf(params.get('by'), DIMENSIONS, 'function');
  const thenParam = params.get('then');
  const then = thenParam && thenParam !== by ? oneOf(thenParam, DIMENSIONS, 'agent') : null;
  const period = useMemo(() => periodOf(periodKey), [periodKey]);

  function set(changes: Record<string, string | null>) {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (value == null) next.delete(key);
      else next.set(key, value);
    }
    setParams(next, { replace: true });
  }

  if (access.isPending) return null;
  // A check that failed, say while the server was starting, isn't an answer: offer to ask again.
  if (access.isError) {
    return (
      <Page title="Admin console">
        <p className="muted">The admin console couldn’t be opened. Check your connection and try again.</p>
        <p>
          <Button onClick={() => void access.refetch()}>Try again</Button>
        </p>
      </Page>
    );
  }
  // Everyone else sees what the server gives them: nothing here.
  if (!access.data.admin) return <NotFound />;

  return (
    <Page
      title="Admin console"
      context={
        <span className={styles.lock}>
          <Lock aria-hidden />
          Counts and costs only · people by label · every view audited
        </span>
      }
    >
      <div className={styles.stack}>
        <div className={styles.bar}>
          <Segmented label="View" segments={VIEWS} value={view} onChange={(v) => set({ view: v })} />
          {view !== 'people' && view !== 'demo' && view !== 'firstrun' && view !== 'versions' && (
            <Segmented
              label="Period"
              size="small"
              segments={PERIODS}
              value={periodKey}
              onChange={(p) => set({ period: p })}
            />
          )}
        </div>
        {view === 'overview' && <OverviewView period={period} />}
        {view === 'people' && <PeopleTable />}
        {view === 'demo' && <DemoProfilesView />}
        {view === 'versions' && <AppVersionsView />}
        {view === 'problems' && <ProblemsView period={period} />}
        {view === 'firstrun' && <FirstRunView />}
        {view === 'engagement' && <EngagementView period={period} />}
        {view === 'ai' && (
          <AiView
            period={period}
            by={by}
            then={then}
            onChange={(nextBy, nextThen) => set({ by: nextBy, then: nextThen })}
          />
        )}
      </div>
    </Page>
  );
}
