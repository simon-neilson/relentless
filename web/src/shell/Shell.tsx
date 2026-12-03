import { useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { Ellipsis, LogOut, Menu, ShieldCheck, X } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { api, data } from '../api/client';
import { session } from '../auth/session';
import { forgetGoogleChoice } from '../auth/google';
import { Wordmark } from '../ui/Wordmark';
import { AREAS } from './areas';
import { usePanel } from './panel';
import { useAccess } from '../features/admin/data';
import { categoryPath, splitMenu, useSessionMenu } from '../features/train/sessionMenu';
import { sessionIcon } from '../ui/sessionIcons';
import { SidePanel } from './SidePanel';
import { SimulatedAiBanner } from './SimulatedAiBanner';
import { DemoBanner } from './DemoBanner';
import { useShortcuts } from './useShortcuts';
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
  const me = useMe();
  const panel = usePanel();
  const access = useAccess();
  useShortcuts();
  const name = me.data?.preferredName ?? me.data?.email ?? '';

  const main = AREAS.filter((a) => !a.personal);
  const personal = AREAS.filter((a) => a.personal);
  // Your session categories go after Log (FR-TRN-46). The sidebar has room for them all; the rail and
  // the compact menu follow the phone's rule, with More for the rest.
  const before = main.slice(
    0,
    main.findIndex((a) => a.path === '/trends'),
  );
  const after = main.slice(before.length);
  const categories = useSessionMenu().data?.categories ?? [];
  const { more } = splitMenu(categories);
  const [moreOpen, setMoreOpen] = useState(false);
  const location = useLocation();
  const onTrain = location.pathname === '/train';
  const shownKey = new URLSearchParams(location.search).get('category') ?? categories[0]?.key;

  const areaItem = (area: (typeof AREAS)[number]) => (
    <li key={area.path}>
      {area.panel ? (
        <button
          type="button"
          className={styles.item}
          aria-pressed={panel.open && panel.tab === area.panel}
          onClick={() => {
            panel.show(area.panel!);
            setNavOpen(false);
          }}
        >
          <area.icon aria-hidden />
          <span className={styles.text}>{area.label}</span>
        </button>
      ) : (
        <NavLink to={area.path} end={area.path === '/'} className={styles.item}>
          <area.icon aria-hidden />
          <span className={styles.text}>{area.label}</span>
        </NavLink>
      )}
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
        <ul className={styles.list}>
          {before.map(areaItem)}
          {categories.map((category, index) => {
            const Icon = sessionIcon(category.icon);
            const active = onTrain && shownKey === category.key;
            const extra = more.length > 0 && index > 0;
            return (
              <li
                key={category.categoryId}
                className={
                  extra ? [styles.extra, moreOpen && styles.extraShown].filter(Boolean).join(' ') : undefined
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
      <SidePanel />
    </div>
  );
}
