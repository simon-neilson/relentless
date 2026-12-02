import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { readPref, writePref } from '../lib/prefs';

/** The side panel's tabs (WEB.md §3). Log joins when its slice lands. */
export type PanelTab = 'coach' | 'details';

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
  /** Bumped to ask the coach's input to take focus (⌘K). */
  askFocus: number;
  setTab: (tab: PanelTab) => void;
  show: (tab: PanelTab) => void;
  showDetails: (details: PanelDetails) => void;
  clearDetails: (key?: string) => void;
  toggle: () => void;
  close: () => void;
  ask: () => void;
}

const PanelContext = createContext<PanelValue | null>(null);

const OPEN_PREF = 'panel.open';

export function PanelProvider({ children }: { children: ReactNode }) {
  // Beside the work on a wide screen, as remembered; over it on a narrow one, so closed at first.
  const [open, setOpen] = useState(() => isWide() && readPref(OPEN_PREF, true));
  const [tab, setTab] = useState<PanelTab>('coach');
  const [details, setDetails] = useState<PanelDetails | null>(null);
  const [askFocus, setAskFocus] = useState(0);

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
      ask: () => {
        setTab('coach');
        remember(true);
        setAskFocus((n) => n + 1);
      },
    }),
    [open, tab, details, askFocus, remember],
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
