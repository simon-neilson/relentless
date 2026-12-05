import { useCallback, useEffect, useLayoutEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router';
import {
  Ellipsis,
  Goal,
  LayoutList,
  LogOut,
  Menu,
  MessageSquareWarning,
  Plus,
  ShieldCheck,
  Users,
  X,
} from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { api, data } from '../api/client';
import { session } from '../auth/session';
import { forgetGoogleChoice } from '../auth/google';
import { Wordmark } from '../ui/Wordmark';
import { AREAS } from './areas';
import { useMenuChoice } from './menuChoices';
import { useMoneySettings } from '../features/money/data';
import { usePanel } from './panel';
import { useAccess } from '../features/admin/data';
import { useManager } from '../features/sharing/data';
import { categoryPath, splitMenu, useSessionMenu } from '../features/train/sessionMenu';
import { sessionIcon } from '../ui/sessionIcons';
import { SidePanel } from './SidePanel';
import { SimulatedAiBanner } from './SimulatedAiBanner';
import { useIsDemo } from '../auth/demo';
import { DemoBanner } from './DemoBanner';
import { useShortcuts } from './useShortcuts';
import { FindOrAdd } from './FindOrAdd';
import { COMMAND_KEY } from './CommandInput';
import { useGoalsLayout } from '../features/goals/data';
import { useGoals } from '../features/today/data';
import { isoDate, today } from '../lib/dates';
import { setProblemSender } from '../problems/reporter';
import { captureScreen } from '../problems/screenshot';
import { SomethingOffDialog, useSentThanks } from './SomethingOff';
import styles from './Shell.module.css';

function useMe() {
  return useQuery({
    queryKey: ['me'],
    queryFn: async () => data(await api.GET('/api/v1/me')),
    staleTime: 5 * 60_000,
  });
}

/** The frame around every screen: the side navigation and the content (WEB.md §2, §3). */
export function Shell() {
  const [navOpen, setNavOpen] = useState(false);
  // Open with the picture being taken of the screen as it was (FR-ADM-16).
  const [somethingOff, setSomethingOff] = useState<{ screenshot: Promise<Blob | null> } | null>(null);
  const [thanks, setThanks] = useSentThanks();
  const openSomethingOff = useCallback(() => {
    setThanks(false);
    setSomethingOff({ screenshot: captureScreen() });
  }, [setThanks]);

  // While someone is signed in, problems the page meets go to the server (FR-ADM-15).
  useEffect(() => {
    setProblemSender(async (problems) => {
      const result = await api.POST('/api/v1/me/problems', { body: { build: __APP_VERSION__, problems } });
      if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
    });
    return () => setProblemSender(null);
  }, []);
  const me = useMe();
  const panel = usePanel();
  const access = useAccess();
  const manager = useManager();
  useShortcuts({ somethingOff: openSomethingOff });
  const name = me.data?.preferredName ?? me.data?.email ?? '';

  const goalsLayout = useGoalsLayout();
  const goals = useGoals(isoDate(today())).data?.goals ?? [];
  // In the Goals layout (FR-WEB-14), Add sits at the top, and Goals takes Trends' place.
  const main = AREAS.filter((a) => !a.personal && !(goalsLayout && a.path === '/trends'));
  const demo = useIsDemo();
  // A manager here only for the people they look after has People and Settings (FR-SHR-01).
  const managerOnly = manager.data?.managerOnly === true;
  const importsShown = useMenuChoice('imports');
  const moneyOn = useMoneySettings().data?.enabled === true;
  const wanted = (a: (typeof AREAS)[number]) =>
    a.optional == null || (a.optional === 'imports' ? importsShown : moneyOn);
  const personal = AREAS.filter(
    (a) => a.personal && wanted(a) && !(demo && a.notInDemo) && (!managerOnly || a.path === '/you/settings'),
  );
  // Your session categories go after Log (FR-TRN-46), or after Goals in the Goals layout. The sidebar
  // has room for them all; the rail and the compact menu follow the phone's rule, with More for the rest.
  const before = main.slice(
    0,
    main.findIndex((a) => a.path === (goalsLayout ? '/coach' : '/trends')),
  );
  const after = main.slice(before.length);
  const categories = useSessionMenu().data?.categories ?? [];
  const { more } = splitMenu(categories);
  const [moreOpen, setMoreOpen] = useState(false);
  const location = useLocation();
  // Leaving a page closes what was picked on it (FR-WEB-07).
  const { leftFor } = panel;
  useLayoutEffect(() => leftFor(location.pathname), [leftFor, location.pathname]);
  const onTrain = location.pathname === '/train';
  const shownKey = new URLSearchParams(location.search).get('category') ?? categories[0]?.key;

  const areaItem = (area: (typeof AREAS)[number]) => (
    <li key={area.path}>
      <NavLink to={area.path} end={area.path === '/'} className={styles.item}>
        <area.icon aria-hidden />
        <span className={styles.text}>{area.label}</span>
      </NavLink>
    </li>
  );

  return (
    <div className={styles.shell}>
      <a className={styles.skip} href="#content">
        Skip to content
      </a>
      <header className={styles.compactBar}>
        <button
          type="button"
          className={styles.menuButton}
          aria-label={navOpen ? 'Close the menu' : 'Open the menu'}
          aria-expanded={navOpen}
          aria-controls="side-nav"
          onClick={() => setNavOpen((open) => !open)}
        >
          {navOpen ? <X /> : <Menu />}
        </button>
        <Wordmark size={15} />
      </header>
      <nav
        id="side-nav"
        className={[styles.nav, navOpen && styles.navOpen].filter(Boolean).join(' ')}
        aria-label="Main"
        onClick={(event) => {
          if ((event.target as HTMLElement).closest('a')) setNavOpen(false);
        }}
      >
        <div className={styles.navTop}>
          <span className={styles.text}>
            <Wordmark />
          </span>
        </div>
        {!managerOnly && goalsLayout && (
          <button
            type="button"
            className={`${styles.item} ${styles.add}`}
            onClick={() => {
              panel.setFinding(true);
              setNavOpen(false);
            }}
            title={`Add (${COMMAND_KEY} to find or add)`}
          >
            <Plus aria-hidden />
            <span className={styles.text}>Add</span>
          </button>
        )}
        {!managerOnly && (
          <ul className={styles.list}>
            {before.map(areaItem)}
            {goalsLayout && (
              <li>
                <NavLink to="/goals" end className={styles.item}>
                  <Goal aria-hidden />
                  <span className={styles.text}>Goals</span>
                </NavLink>
                <ul className={`${styles.list} ${styles.nested}`} aria-label="Goals">
                  {goals.map((goal) => (
                    <li key={goal.id}>
                      <NavLink to={`/goals/${goal.id}`} className={styles.item}>
                        <span className={styles.dot} aria-hidden />
                        <span className={styles.text}>{goal.name}</span>
                      </NavLink>
                    </li>
                  ))}
                  <li>
                    <NavLink to="/trends" className={styles.item}>
                      <LayoutList aria-hidden />
                      <span className={styles.text}>Everything else</span>
                    </NavLink>
                  </li>
                </ul>
              </li>
            )}
            {categories.map((category, index) => {
              const Icon = sessionIcon(category.icon);
              const active = onTrain && shownKey === category.key;
              const extra = more.length > 0 && index > 0;
              return (
                <li
                  key={category.categoryId}
                  className={
                    extra
                      ? [styles.extra, moreOpen && styles.extraShown].filter(Boolean).join(' ')
                      : undefined
                  }
                >
                  {/* A Link, not a NavLink: every category is /train, told apart by its query. */}
                  <Link
                    to={categoryPath(category.key)}
                    className={[styles.item, active && 'active'].filter(Boolean).join(' ')}
                    aria-current={active ? 'page' : undefined}
                  >
                    <Icon aria-hidden />
                    <span className={styles.text}>{category.name}</span>
                  </Link>
                </li>
              );
            })}
            {more.length > 0 && (
              <li className={styles.more}>
                <button
                  type="button"
                  className={styles.item}
                  aria-expanded={moreOpen}
                  onClick={() => setMoreOpen((open) => !open)}
                >
                  <Ellipsis aria-hidden />
                  <span className={styles.text}>More</span>
                </button>
              </li>
            )}
            {after.map(areaItem)}
          </ul>
        )}
        {personal.length > 0 && (
          <>
            <p className={`label ${styles.section}`}>You</p>
            <ul className={styles.list}>
              {personal.map((area) => (
                <li key={area.path}>
                  <NavLink to={area.path} className={styles.item}>
                    <area.icon aria-hidden />
                    <span className={styles.text}>{area.label}</span>
                  </NavLink>
                </li>
              ))}
            </ul>
          </>
        )}
        {manager.data && (
          <>
            <p className={`label ${styles.section}`}>People</p>
            <ul className={styles.list}>
              <li>
                <NavLink to="/people" className={styles.item}>
                  <Users aria-hidden />
                  <span className={styles.text}>People</span>
                </NavLink>
              </li>
            </ul>
          </>
        )}
        {access.data?.admin && (
          <>
            <p className={`label ${styles.section}`}>Admin</p>
            <ul className={styles.list}>
              <li>
                <NavLink to="/admin" className={styles.item}>
                  <ShieldCheck aria-hidden />
                  <span className={styles.text}>Admin console</span>
                </NavLink>
              </li>
            </ul>
          </>
        )}
        <ul className={styles.list}>
          <li>
            <button
              type="button"
              className={styles.item}
              onClick={() => {
                setNavOpen(false);
                openSomethingOff();
              }}
              title="Something’s off? (!)"
            >
              <MessageSquareWarning aria-hidden />
              <span className={styles.text}>
                {thanks ? 'Sent. Thanks for telling us.' : 'Something’s off?'}
              </span>
            </button>
          </li>
        </ul>
        {somethingOff && (
          <SomethingOffDialog
            screenshot={somethingOff.screenshot}
            onClose={(sent) => {
              setSomethingOff(null);
              setThanks(sent);
            }}
          />
        )}
        <div className={styles.account}>
          <span className={styles.avatar} aria-hidden>
            {name.slice(0, 1).toUpperCase()}
          </span>
          <span className={`${styles.name} ${styles.text}`}>{name}</span>
          <button
            type="button"
            className={styles.signOut}
            onClick={() => {
              forgetGoogleChoice();
              void session.signOut();
            }}
            title="Sign out"
            aria-label="Sign out"
          >
            <LogOut aria-hidden />
          </button>
        </div>
      </nav>
      {navOpen && <div className={styles.scrim} onClick={() => setNavOpen(false)} aria-hidden />}
      <main id="content" className={styles.main} tabIndex={-1}>
        <DemoBanner />
        <SimulatedAiBanner />
        <Outlet />
      </main>
      {panel.finding && <FindOrAdd />}
      <SidePanel />
    </div>
  );
}
