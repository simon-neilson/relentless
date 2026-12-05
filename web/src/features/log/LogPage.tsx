import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import { ChevronLeft, ChevronRight, ListOrdered } from 'lucide-react';
import { addDays, isoDate, parseIsoDate, today as todayOf } from '../../lib/dates';
import { isTyping } from '../../shell/useShortcuts';
import { Button } from '../../ui/Button';
import { IconButton } from '../../ui/IconButton';
import { Page } from '../../ui/Page';
import { useDayEntries } from '../today/data';
import { Timeline } from '../today/Timeline';
import { LogConversation } from './LogConversation';
import { useSharedLogChat } from './sharedChat';
import styles from './LogPage.module.css';

/**
 * Log as a page (WEB.md §4 "Log", FR-WEB-07, D77): the conversation at reading width with the
 * shown day's timeline beside it, so what's logged appears in the day as it's saved. `?day=` logs
 * to an earlier day. On narrow widths the timeline is behind a button above the conversation.
 */
export default function LogPage() {
  const [params, setParams] = useSearchParams();
  const current = todayOf();
  const asked = parseIsoDate(params.get('day'));
  const day = asked && asked < current ? asked : current;
  const isToday = day.getTime() === current.getTime();
  const date = isoDate(day);
  const chat = useSharedLogChat();
  const entries = useDayEntries(date);
  const [timelineShown, setTimelineShown] = useState(false);
  const count = (entries.data?.entries ?? []).filter((entry) => !entry.deleted).length;

  const go = (days: number) => {
    const next = addDays(day, days);
    if (next > current) return;
    setParams(next.getTime() === current.getTime() ? {} : { day: isoDate(next) });
  };

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.defaultPrevented || isTyping(event.target) || event.metaKey || event.ctrlKey || event.altKey)
        return;
      if (event.key === 'ArrowLeft') go(-1);
      if (event.key === 'ArrowRight') go(1);
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  const context = (
    <>
      <IconButton label="Previous day (←)" onClick={() => go(-1)}>
        <ChevronLeft aria-hidden />
      </IconButton>
      <IconButton label="Next day (→)" onClick={() => go(1)} disabled={isToday}>
        <ChevronRight aria-hidden />
      </IconButton>
      {isToday ? (
        <span className="muted">Today</span>
      ) : (
        <button type="button" className={styles.backToToday} onClick={() => setParams({})}>
          Back to today
        </button>
      )}
    </>
  );

  return (
    <Page title="Log" context={context}>
      <div className={styles.layout}>
        <div className={styles.toggle}>
          <Button
            icon={<ListOrdered aria-hidden />}
            aria-expanded={timelineShown}
            aria-controls="log-timeline"
            onClick={() => setTimelineShown((shown) => !shown)}
          >
            {`Timeline · ${count}`}
          </Button>
        </div>
        <div
          id="log-timeline"
          className={[styles.side, timelineShown && styles.sideShown].filter(Boolean).join(' ')}
        >
          <Timeline
            entries={entries.data?.entries ?? []}
            failed={entries.isError}
            loading={entries.isPending}
          />
        </div>
        <div className={styles.conversation}>
          {chat ? <LogConversation chat={chat} /> : <p className="muted">Opening today’s log…</p>}
        </div>
      </div>
    </Page>
  );
}
