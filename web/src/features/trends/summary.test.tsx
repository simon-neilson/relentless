import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { TrendResponse } from './data';
import type { Series } from './series';
import { Summary } from './TrendsPage';

const points = [1, 2, 3].map((d) => ({
  date: new Date(2026, 2, d),
  iso: `2026-03-0${d}`,
  value: 100 + d,
  trend: 100 + d,
}));

const series = (metric: string, label: string): Series => ({ metric, label, unit: null, slot: 0, points });

const trend = { window: { from: '2026-03-01', to: '2026-03-03' }, change: 2 } as TrendResponse;

describe('the Trends summary (FR-TRD-06)', () => {
  it('offers how a trend is worked out only where there is working to show', () => {
    render(
      <Summary
        series={[series('measurement.waist', 'Waist'), series('activity.steps', 'Steps')]}
        trends={[trend, trend]}
        onExplain={vi.fn()}
        source={() => null}
      />,
    );
    expect(screen.getAllByRole('button', { name: 'How the trend is worked out' })).toHaveLength(1);
    expect(screen.getByText('Steps')).toBeInTheDocument();
  });
});
