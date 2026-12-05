import { createContext, useCallback, useContext, useMemo, useRef, useState, type ReactNode } from 'react';

/** Something shown in the details panel: an entry, a session, a figure's working (WEB.md §3). */
export interface PanelDetails {
  /** Identifies what's shown, so a list can mark it as selected. */
  key: string;
  label: string;
  content: ReactNode;
}

interface Shown extends PanelDetails {
  /** The page it was picked on: leaving that page closes it (FR-WEB-07). */
  path: string;
}

interface PanelValue {
  /** Whether the details panel is showing something picked on this page. */
  open: boolean;
  details: Shown | null;
  /** Whether Find or add is open (FR-WEB-15, ⌘K), and the text it opened with. */
  finding: boolean;
  findText: string;
  /** Opens Find or add, with [text] typed in when given. Closes it with false. */
  setFinding: (open: boolean, text?: string) => void;
  /** Opens [details] in the panel, for the page it's on. */
  showDetails: (details: PanelDetails) => void;
  /** Closes the panel; with [key], only if that's what it shows. */
  clearDetails: (key?: string) => void;
  close: () => void;
  /** The page now shown: closes what was picked on one that's been left (the shell calls it). */
  leftFor: (path: string) => void;
}

const PanelContext = createContext<PanelValue | null>(null);

function here(): string {
  return typeof window === 'undefined' ? '/' : window.location.pathname;
}

/**
 * The details panel (FR-WEB-07, D77): only what's picked on the page, with no tabs. Picking opens
 * it; its close button, Esc or leaving the page closes it. Log and Coach are pages, never here.
 */
export function PanelProvider({ children }: { children: ReactNode }) {
  const [details, setDetails] = useState<Shown | null>(null);
  const [finding, setFindingState] = useState(false);
  const [findText, setFindText] = useState('');
  // The page shown, as the shell last said; what's picked belongs to it.
  const page = useRef(here());

  const setFinding = useCallback((open: boolean, text?: string) => {
    setFindText(open ? (text ?? '') : '');
    setFindingState(open);
  }, []);

  const showDetails = useCallback((next: PanelDetails) => setDetails({ ...next, path: page.current }), []);
  const clearDetails = useCallback(
    (key?: string) => setDetails((current) => (key && current?.key !== key ? current : null)),
    [],
  );
  const close = useCallback(() => setDetails(null), []);
  const leftFor = useCallback((path: string) => {
    page.current = path;
    setDetails((current) => (current && current.path !== path ? null : current));
  }, []);

  const value = useMemo<PanelValue>(
    () => ({
      open: details !== null,
      details,
      finding,
      findText,
      setFinding,
      showDetails,
      clearDetails,
      close,
      leftFor,
    }),
    [details, finding, findText, setFinding, showDetails, clearDetails, close, leftFor],
  );

  return <PanelContext.Provider value={value}>{children}</PanelContext.Provider>;
}

export function usePanel(): PanelValue {
  const value = useContext(PanelContext);
  if (!value) throw new Error('usePanel outside PanelProvider');
  return value;
}
