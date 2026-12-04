import { afterEach, describe, expect, it, vi } from 'vitest';
import { detailText, routeText, stackText } from './problemText';
import {
  flushProblems,
  reportProblem,
  resetProblemsForTests,
  setProblemSender,
  waitingProblems,
} from './reporter';

afterEach(() => resetProblemsForTests());

describe('problem text', () => {
  it('takes out numbers, quoted text, emails and ids', () => {
    expect(detailText('Weight 82.5 kg for a@b.com "my note"')).toBe('Weight # kg for @ "…"');
    expect(routeText('/api/v1/me/goals/123e4567-e89b-12d3-a456-426614174000/days/2026-12-01?x=1')).toBe(
      '/api/v1/me/goals/{id}/days/{date}',
    );
    expect(stackText('at log (app.js:12:3) value 75')).toBe('at log (app.js:12:3) value #');
  });
});

describe('problem reporter', () => {
  it('counts the same problem once and sends it in a batch', async () => {
    const sent = vi.fn(() => Promise.resolve());
    reportProblem('request', { method: 'POST', route: '/api/v1/me/log/42', status: 503 });
    reportProblem('request', { method: 'POST', route: '/api/v1/me/log/43', status: 503 });
    reportProblem('crash', { error: 'Lost 3 sets' });
    expect(waitingProblems()).toHaveLength(2);
    expect(waitingProblems()[0]).toMatchObject({ route: '/api/v1/me/log/{id}', count: 2 });
    expect(waitingProblems()[1]).toMatchObject({ kind: 'crash', message: 'Lost # sets' });

    setProblemSender(sent);
    await flushProblems();
    expect(sent).toHaveBeenCalledTimes(1);
    expect(waitingProblems()).toHaveLength(0);
  });

  it('keeps a batch that failed for next time', async () => {
    setProblemSender(() => Promise.reject(new Error('offline')));
    reportProblem('shown', { message: 'Couldn’t save' });
    await flushProblems();
    expect(waitingProblems()).toHaveLength(1);
  });
});
