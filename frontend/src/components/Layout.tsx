import { useEffect, useRef, useState } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { PrismMark } from './Prism';
import {
  ExternalLinkIcon,
  MenuIcon,
  OverviewIcon,
  PipelineIcon,
  ProvinceIcon,
  QualityIcon,
  TerritoryIcon,
  XIcon,
} from './Icons';
import { api } from '../lib/api';
import { formatDateTime, formatTimeAgo } from '../lib/format';
import { useApiResource, usePolling } from '../lib/useApiResource';

interface NavEntry {
  to: string;
  label: string;
  icon: typeof OverviewIcon;
  group: 'Workspace' | 'Operations';
}

const NAV_ITEMS: NavEntry[] = [
  { to: '/', label: 'Overview', icon: OverviewIcon, group: 'Workspace' },
  { to: '/territories', label: 'Territories', icon: TerritoryIcon, group: 'Workspace' },
  { to: '/provinces', label: 'Provinces', icon: ProvinceIcon, group: 'Workspace' },
  { to: '/pipeline', label: 'Pipeline', icon: PipelineIcon, group: 'Operations' },
  { to: '/data-quality', label: 'Data Quality', icon: QualityIcon, group: 'Operations' },
];

function focusableElements(container: HTMLElement | null): HTMLElement[] {
  if (!container) {
    return [];
  }
  return Array.from(
    container.querySelectorAll<HTMLElement>('a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])'),
  );
}

export function Layout() {
  const location = useLocation();
  const [navOpen, setNavOpen] = useState(false);
  const sidebarRef = useRef<HTMLElement>(null);
  const overview = useApiResource(() => api.overview(), []);

  const active = NAV_ITEMS.find((item) => item.to === location.pathname) ?? NAV_ITEMS[0];

  usePolling(
    () => {
      void api
        .overview()
        .then((next) => overview.setData(next))
        .catch(() => undefined);
    },
    1500,
    Boolean(overview.data?.refreshInProgress),
  );

  // Close the mobile drawer on route change.
  useEffect(() => {
    setNavOpen(false);
  }, [location.pathname]);

  // Mobile drawer: focus trap, Esc close, scroll lock and focus return.
  useEffect(() => {
    if (!navOpen) {
      return;
    }
    const previousFocus = document.activeElement as HTMLElement | null;
    const sidebar = sidebarRef.current;
    sidebar?.querySelector<HTMLElement>('.nav-item')?.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        setNavOpen(false);
        return;
      }
      if (event.key === 'Tab') {
        const items = focusableElements(sidebar);
        if (items.length === 0) {
          return;
        }
        const first = items[0];
        const last = items[items.length - 1];
        if (event.shiftKey && document.activeElement === first) {
          event.preventDefault();
          last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault();
          first.focus();
        }
      }
    };
    document.addEventListener('keydown', onKeyDown);
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      document.body.style.overflow = previousOverflow;
      previousFocus?.focus?.();
    };
  }, [navOpen]);

  const lastRefresh = overview.data?.lastRefresh;
  const refreshRunning = overview.data?.refreshInProgress ?? false;
  const syncText = refreshRunning
    ? 'Pipeline running…'
    : lastRefresh
      ? `Last refresh · ${formatDateTime(lastRefresh.finishedAt ?? lastRefresh.startedAt)}`
      : overview.loading
        ? 'Checking pipeline…'
        : 'No refresh yet';

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main-content">
        Skip to main content
      </a>

      <aside
        id="app-sidebar"
        className={`sidebar${navOpen ? ' open' : ''}`}
        aria-label="Primary navigation"
        ref={sidebarRef}
      >
        <div className="sidebar-brand">
          <PrismMark size={36} className="brand-mark" />
          <div className="brand-text">
            <span className="brand-name">Territory Data Platform</span>
            <span className="brand-sub">Open-data pipeline · Lucas Arvelo</span>
          </div>
          <button
            type="button"
            className="icon-btn sidebar-close"
            onClick={() => setNavOpen(false)}
            aria-label="Close navigation"
          >
            <XIcon size={20} />
          </button>
        </div>

        <nav className="sidebar-nav" aria-label="Main">
          {(['Workspace', 'Operations'] as const).map((group) => (
            <div className="nav-group" key={group}>
              <p className="nav-group-label">{group}</p>
              {NAV_ITEMS.filter((item) => item.group === group).map((item) => {
                const Icon = item.icon;
                return (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    end={item.to === '/'}
                    title={item.label}
                    className={({ isActive }) => `nav-item${isActive ? ' active' : ''}`}
                  >
                    <span className="nav-icon">
                      <Icon size={18} />
                    </span>
                    <span className="nav-label">{item.label}</span>
                  </NavLink>
                );
              })}
            </div>
          ))}
        </nav>

        <div className="sidebar-bottom">
          <div
            className="shell-status"
            title="Standalone in-process runner. Spring Cloud Data Flow task assets are included in scdf/ but are not connected in this demo."
          >
            <span className="status-dot status-dot-warning" aria-hidden="true" />
            <span className="shell-status-text">
              <span className="shell-status-title">Standalone mode</span>
              <span className="shell-status-sub">SCDF assets included, not connected</span>
            </span>
          </div>
          <div className="sidebar-footer">
            <p className="attribution-text">
              Built by{' '}
              <a href="https://lucasarvelo.com" target="_blank" rel="noreferrer">
                Lucas Arvelo <ExternalLinkIcon size={11} />
              </a>{' '}
              · Solution Architect
            </p>
            <p className="demo-tag">DEMO · INE CC BY 4.0 · MITECO</p>
          </div>
        </div>
      </aside>

      {navOpen ? <div className="nav-scrim" onClick={() => setNavOpen(false)} aria-hidden="true" /> : null}

      <div className="workspace">
        <header className="topbar">
          <button
            type="button"
            className="icon-btn menu-btn"
            onClick={() => setNavOpen(true)}
            aria-label="Open navigation"
            aria-expanded={navOpen}
            aria-controls="app-sidebar"
          >
            <MenuIcon size={22} />
          </button>

          <nav className="breadcrumb" aria-label="Breadcrumb">
            <span>{active.group}</span>
            <span className="breadcrumb-sep" aria-hidden="true">
              /
            </span>
            <span className="breadcrumb-current">{active.label}</span>
          </nav>

          <div className="topbar-context">
            <span className="pill pill-neutral">
              <span className="pill-dot" aria-hidden="true" />
              Demo data
            </span>
            <span className="sync-meta" title={lastRefresh ? formatTimeAgo(lastRefresh.finishedAt ?? lastRefresh.startedAt) : undefined}>
              {syncText}
            </span>
            <span className="operator-chip" title="Demo operator (no authentication in this demo)">
              <span className="operator-avatar" aria-hidden="true">
                OP
              </span>
              <span className="operator-label">Ops</span>
            </span>
          </div>
        </header>

        <main id="main-content" className="workspace-main" tabIndex={-1}>
          <Outlet />
        </main>

        <footer className="workspace-footer">
          <span>Territory Data Platform — demo dataset from INE (CC BY 4.0) and MITECO (reuse policy).</span>
          <span>
            Built by{' '}
            <a href="https://lucasarvelo.com" target="_blank" rel="noreferrer">
              Lucas Arvelo · Solution Architect
            </a>
          </span>
        </footer>
      </div>
    </div>
  );
}
