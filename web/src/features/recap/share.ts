import type { RecapGoal, WeekRecap } from '../../api/types';
import { change, whole } from '../../lib/format';
import {
  againstUsual,
  amount,
  duration,
  goalFigure,
  momentText,
  nextText,
  statusWord,
  streakText,
  tone,
  verdict,
  weekDates,
} from './data';

// Sharing a card of Your week as an image (FR-COACH-12). The image is drawn in the browser and
// saved as a download; nothing goes to the server. It carries the card's figures, the week's
// dates and the app's name, and nothing else. Names are hidden by default, so a goal or session
// kind shows as what it is ("Weekly goal"). The same rules as the phone's recap_share.dart.

/** A goal's kind in words, in place of its name. */
export function goalKind(goal: Pick<RecapGoal, 'kind' | 'cadence'>): string {
  if (goal.kind === 'HABIT') return 'Habit';
  switch (goal.cadence) {
    case 'WEEKLY':
      return 'Weekly goal';
    case 'MONTHLY':
      return 'Monthly goal';
    case 'BY_DATE':
      return 'Goal by a date';
    case 'ONGOING':
      return 'Ongoing goal';
    default:
      return 'Daily goal';
  }
}

/** The week with every goal's name swapped for its kind, and session kinds for plain numbers. */
export function withoutNames(recap: WeekRecap): WeekRecap {
  const labels = new Map<string, string>();
  const used = new Map<string, number>();
  const goals = (recap.goals ?? []).map((goal) => {
    const kind = goalKind(goal);
    const n = (used.get(kind) ?? 0) + 1;
    used.set(kind, n);
    const name = n === 1 ? kind : `${kind} ${n}`;
    if (goal.id) labels.set(goal.id, name);
    return { ...goal, name };
  });
  const label = (id?: string | null) => (id && labels.get(id)) || 'Daily goal';
  return {
    ...recap,
    goals,
    moments: (recap.moments ?? []).map((m) => ({ ...m, name: label(m.goalId) })),
    next: recap.next && {
      ...recap.next,
      name: recap.next.name == null ? recap.next.name : label(recap.next.goalId),
    },
    sessions: recap.sessions && {
      ...recap.sessions,
      categories: (recap.sessions.categories ?? []).map((c, i) => ({
        ...c,
        key: `kind-${i + 1}`,
        name: `Session kind ${i + 1}`,
        types: (c.types ?? []).map((t, j) => ({ ...t, key: `type-${j + 1}`, name: `Type ${j + 1}` })),
      })),
    },
  };
}

/** Which card to share: the week, a goal by its id, or one of the week's other cards. */
export type ShareWhich = 'week' | 'moments' | 'sessions' | 'figures' | 'food' | { goal: string };

/** What a shared image says: a label, one hero, the line under it and a few lines more. */
export interface ShareContent {
  label: string;
  hero: string;
  sub: string;
  lines: string[];
  mood: 'good' | 'soft' | 'level' | 'moments' | 'sessions' | 'figures' | 'plain';
  dates: string;
}

/** The words and figures on a card's image, names hidden unless `hideNames` is false. */
export function shareContent(source: WeekRecap, which: ShareWhich, hideNames = true): ShareContent {
  const recap = hideNames ? withoutNames(source) : source;
  const dates = weekDates(recap.weekStart, recap.weekEnd);
  if (typeof which === 'object') {
    const goal = (recap.goals ?? []).find((g) => g.id === which.goal);
    if (goal) {
      const { hero, sub, line } = goalFigure(goal);
      const t = tone(goal.status);
      const level = goal.figure === 'CHANGE_BY_DATE' || goal.figure === 'CHANGE_ONGOING';
      return {
        label: goal.name ?? '',
        hero,
        sub,
        lines: [line, statusWord(goal.status), streakText(goal)].filter((l): l is string => Boolean(l)),
        mood: t === 'soft' ? 'soft' : level ? 'level' : t === 'good' ? 'good' : 'plain',
        dates,
      };
    }
  }
  switch (which) {
    case 'moments': {
      const [first, ...rest] = recap.moments ?? [];
      return {
        label: 'Moments',
        hero: '',
        sub: first ? momentText(first) : '',
        lines: rest.map(momentText),
        mood: 'moments',
        dates,
      };
    }
    case 'sessions': {
      const s = recap.sessions;
      return {
        label: 'Sessions',
        hero: String(s?.count ?? 0),
        sub: `${s?.count === 1 ? 'session' : 'sessions'}, ${duration(s?.minutes)} in all`,
        lines: (s?.categories ?? []).map((c) => `${c.name}: ${c.count} · ${duration(c.minutes)}`),
        mood: 'sessions',
        dates,
      };
    }
    case 'figures':
      return {
        label: 'Your figures',
        hero: '',
        sub: '',
        lines: (recap.figures ?? []).map(
          (f) =>
            `${f.name}: ${amount(f.average, f.unit)} ${f.unit ?? ''} a day, ${againstUsual(f.against, f.change, f.unit)}`,
        ),
        mood: 'figures',
        dates,
      };
    case 'food': {
      const f = recap.food;
      return {
        label: 'Food',
        hero: whole(f?.averageKcal),
        sub: `kcal a day, over the ${f?.daysLogged === 1 ? '1 day' : `${f?.daysLogged ?? 0} days`} you logged`,
        lines: [
          f?.averageProtein != null ? `${whole(f.averageProtein)} g protein a day` : null,
          f?.averageBalance != null ? `${change(f.averageBalance, 0)} kcal balance a day` : null,
        ].filter((l): l is string => Boolean(l)),
        mood: 'plain',
        dates,
      };
    }
    default: {
      const total = recap.goalsTotal ?? 0;
      return {
        label: 'Your week',
        hero: total === 0 ? String(recap.daysWithData ?? 0) : `${recap.goalsOnTrack ?? 0} of ${total}`,
        sub: total === 0 ? verdict(recap).replace(/^\d+ /, '') : 'goals on track or done',
        lines: [nextText(recap.next)],
        mood: 'good',
        dates,
      };
    }
  }
}

const MOOD_COLOUR: Record<ShareContent['mood'], string> = {
  good: '--color-status-good',
  soft: '--color-status-behind',
  level: '--color-accent-blue',
  moments: '--color-accent-light',
  sessions: '--color-entry-out',
  figures: '--color-text-target',
  plain: '--color-accent-blue',
};

/** The image's size in pixels: 4 by 5, as phones show it. */
export const SHARE_SIZE = { width: 1080, height: 1350 };

function cssVar(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim() || '#ffffff';
}

function wrap(ctx: CanvasRenderingContext2D, text: string, width: number): string[] {
  const out: string[] = [];
  let line = '';
  for (const word of text.split(' ')) {
    const next = line ? `${line} ${word}` : word;
    if (ctx.measureText(next).width > width && line) {
      out.push(line);
      line = word;
    } else {
      line = next;
    }
  }
  if (line) out.push(line);
  return out;
}

/** Draws the image onto `canvas`. False when the browser can't draw. */
export function drawShareImage(canvas: HTMLCanvasElement, content: ShareContent): boolean {
  const ctx = canvas.getContext('2d');
  if (!ctx) return false;
  const { width, height } = SHARE_SIZE;
  canvas.width = width;
  canvas.height = height;
  const pad = 88;
  const display = cssVar('--font-display') || 'sans-serif';
  const body = cssVar('--font-body') || 'sans-serif';

  ctx.fillStyle = cssVar('--color-bg-deep');
  ctx.fillRect(0, 0, width, height);
  const base = ctx.createLinearGradient(0, 0, 0, height);
  base.addColorStop(0, cssVar('--color-bg-glow'));
  base.addColorStop(0.6, cssVar('--color-bg-base'));
  base.addColorStop(1, cssVar('--color-bg-deep'));
  ctx.fillStyle = base;
  ctx.fillRect(0, 0, width, height);
  const glow = ctx.createRadialGradient(
    width * 0.35,
    height * 0.3,
    0,
    width * 0.35,
    height * 0.3,
    width * 0.8,
  );
  ctx.globalAlpha = content.mood === 'soft' ? 0.14 : 0.3;
  glow.addColorStop(0, cssVar(MOOD_COLOUR[content.mood]));
  glow.addColorStop(1, 'transparent');
  ctx.fillStyle = glow;
  ctx.fillRect(0, 0, width, height);
  ctx.globalAlpha = 1;

  let y = pad + 40;
  ctx.fillStyle = cssVar('--color-text-muted');
  ctx.font = `600 34px ${body}`;
  ctx.fillText(content.label.toUpperCase(), pad, y);
  y += 60;

  ctx.fillStyle = cssVar('--color-text-primary');
  if (content.hero) {
    ctx.font = `700 180px ${display}`;
    y += 160;
    ctx.fillText(content.hero, pad, y);
    y += 40;
  }
  if (content.sub) {
    ctx.font = `600 52px ${display}`;
    for (const line of wrap(ctx, content.sub, width - pad * 2)) {
      y += 66;
      ctx.fillText(line, pad, y);
    }
  }
  ctx.font = `400 40px ${body}`;
  y += 30;
  for (const text of content.lines) {
    for (const line of wrap(ctx, text, width - pad * 2)) {
      if (y > height - pad - 120) break;
      y += 56;
      ctx.fillText(line, pad, y);
    }
    y += 12;
  }

  ctx.fillStyle = cssVar('--color-text-muted');
  ctx.font = `400 32px ${body}`;
  ctx.fillText(content.dates, pad, height - pad);
  ctx.fillStyle = cssVar('--color-text-primary');
  ctx.font = `700 32px ${display}`;
  // The wordmark, closed by its full stop: a drawn dot in accent blue (DESIGN.md §2).
  const mark = 'RELENTLESS';
  const dot = 6;
  const x = width - pad - dot * 2 - 4 - ctx.measureText(mark).width;
  ctx.fillText(mark, x, height - pad);
  ctx.fillStyle = cssVar('--color-accent-blue');
  ctx.beginPath();
  ctx.arc(width - pad - dot, height - pad - dot, dot, 0, Math.PI * 2);
  ctx.fill();
  return true;
}
