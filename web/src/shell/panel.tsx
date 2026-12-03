import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { readPref, writePref } from '../lib/prefs';

/** The side panel's tabs (WEB.md §3). */
export type PanelTab = 'log' | 'coach' | 'details';

/** Something shown in the Details tab: an entry, a figure's working. */
export interface PanelDetails {
  /** Identifies what's shown, so a list can mark it as selected. */
  key: string;
  label: string;
  content: ReactNode;
}

interface PanelValue {
  open: boolean;
  tab: PanelTab;
  details: PanelDetails | null;
  /** Bumped to ask the Log's input to take focus (⌘K). */
  askFocus: number;
  /** A question handed to the coach from the Log, to ask in the Coach tab. */
  coachQuestion: { id: number; text: string } | null;
  /** Something to log handed to the Log's input, from Find or add (FR-WEB-15). */
  logDraft: { id: number; text: string } | null;
  /** Whether Find or add is open (FR-WEB-15, the Goals layout's ⌘K). */
  finding: boolean;
  setFinding: (open: boolean) => void;
  setTab: (tab: PanelTab) => void;
  show: (tab: PanelTab) => void;
  showDetails: (details: PanelDetails) => void;
  clearDetails: (key?: string) => void;
  toggle: () => void;
  close: () => void;
  /** Opens the Log with its input focused: type to log or ask (⌘K, FR-NLI-01). With text, the input starts with it. */
  ask: (text?: string) => void;
  /** Opens the Coach tab and asks it a question. */
  askCoach: (question: string) => void;
}

const PanelContext = createContext<PanelValue | null>(null);

const OPEN_PREF = 'panel.open';

export function PanelProvider({ children }: { children: ReactNode }) {
  // Beside the work on a wide screen, as remembered; over it on a narrow one, so closed at first.
  const [open, setOpen] = useState(() => isWide() && readPref(OPEN_PREF, true));
  const [tab, setTab] = useState<PanelTab>('log');
  const [details, setDetails] = useState<PanelDetails | null>(null);
  const [askFocus, setAskFocus] = useState(0);
  const [coachQuestion, setCoachQuestion] = useState<{ id: number; text: string } | null>(null);
  const [logDraft, setLogDraft] = useState<{ id: number; text: string } | null>(null);
  const [finding, setFinding] = useState(false);

  const remember = useCallback((next: boolean) => {
    setOpen(next);
    if (isWide()) writePref(OPEN_PREF, next);
  }, []);

  const value = useMemo<PanelValue>(
    () => ({
      open,
      tab,
      details,
      askFocus,
      coachQuestion,
      logDraft,
      finding,
      setFinding,
      setTab,
      show: (next) => {
        setTab(next);
        remember(true);
      },
      showDetails: (next) => {
        setDetails(next);
        setTab('details');
        remember(true);
      },
      clearDetails: (key) => setDetails((current) => (key && current?.key !== key ? current : null)),
      toggle: () => remember(!open),
      close: () => remember(false),
      ask: (text) => {
        setTab('log');
        remember(true);
        setAskFocus((n) => n + 1);
        if (text) setLogDraft((current) => ({ id: (current?.id ?? 0) + 1, text }));
      },
      askCoach: (text) => {
        setTab('coach');
        remember(true);
        setCoachQuestion((current) => ({ id: (current?.id ?? 0) + 1, text }));
      },
    }),
    [open, tab, details, askFocus, coachQuestion, logDraft, finding, remember],
  );

  return <PanelContext.Provider value={value}>{children}</PanelContext.Provider>;
}

function isWide(): boolean {
  return typeof window.matchMedia !== 'function' || window.matchMedia('(min-width: 1024px)').matches;
}

export function usePanel(): PanelValue {
  const value = useContext(PanelContext);
  if (!value) throw new Error('usePanel outside PanelProvider');
  return value;
}
