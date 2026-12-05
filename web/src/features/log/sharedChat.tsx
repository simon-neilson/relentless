import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from 'react';
import { useLocation } from 'react-router';
import { isoDate, today as todayOf } from '../../lib/dates';
import { screenOf } from './chat';
import { useLogChat, type LogChat } from './useLogChat';

/** Holds the Log chat for the page and Find or add alike, so both are one conversation (D77). */
class ChatStore {
  private chat: LogChat | null = null;
  private listeners = new Set<() => void>();
  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };
  get = () => this.chat;
  set(chat: LogChat | null) {
    if (chat === this.chat) return;
    this.chat = chat;
    this.listeners.forEach((listener) => listener());
  }
}

interface Shared {
  store: ChatStore;
  want: () => void;
}

const SharedContext = createContext<Shared | null>(null);

/**
 * The day's Log chat, opened the first time the Log page or Find or add needs it and kept for the
 * visit, so leaving the Log page doesn't stop a reply or lose the chat. Memory only (FR-WEB-11).
 */
export function LogChatProvider({ children }: { children: ReactNode }) {
  const [store] = useState(() => new ChatStore());
  const [wanted, setWanted] = useState(false);
  const want = useCallback(() => setWanted(true), []);
  const shared = useMemo<Shared>(() => ({ store, want }), [store, want]);
  return (
    <SharedContext.Provider value={shared}>
      {children}
      {wanted && <ChatHost store={store} />}
    </SharedContext.Provider>
  );
}

/** Runs the chat and hands it to the store; renders nothing. */
function ChatHost({ store }: { store: ChatStore }) {
  const location = useLocation();
  const where = useRef({ pathname: location.pathname, search: location.search });
  useEffect(() => {
    where.current = { pathname: location.pathname, search: location.search };
  }, [location.pathname, location.search]);
  // What's logged goes to the day being looked at (FR-NLI-04).
  const day = useCallback(() => {
    const today = isoDate(todayOf());
    const screen = screenOf(where.current.pathname, where.current.search, today);
    return { screen, date: screen.date ?? today };
  }, []);
  const chat = useLogChat(day);
  useLayoutEffect(() => store.set(chat));
  useEffect(() => () => store.set(null), [store]);
  return null;
}

/** The shared Log chat, opening it if it isn't yet; null until it's started. */
export function useSharedLogChat(): LogChat | null {
  const shared = useContext(SharedContext);
  if (!shared) throw new Error('useSharedLogChat outside LogChatProvider');
  const { store, want } = shared;
  useEffect(want, [want]);
  return useSyncExternalStore(store.subscribe, store.get);
}
