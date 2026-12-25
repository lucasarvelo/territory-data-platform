import type { ReactNode } from 'react';
import { AlertCircleIcon, AlertTriangleIcon, InfoIcon, RefreshIcon } from './Icons';

export function KpiSkeleton({ count = 6 }: { count?: number }) {
  return (
    <div className="kpi-grid" aria-busy="true" aria-label="Loading key metrics">
      {Array.from({ length: count }, (_, index) => (
        <div className="kpi-card" key={index}>
          <div className="skeleton skeleton-label" />
          <div className="skeleton skeleton-value" />
          <div className="skeleton skeleton-hint" />
        </div>
      ))}
    </div>
  );
}

export function TableSkeleton({ rows = 6, label = 'Loading table data' }: { rows?: number; label?: string }) {
  return (
    <div className="table-skeleton" aria-busy="true" aria-label={label}>
      <div className="table-skeleton-toolbar">
        <div className="skeleton skeleton-search" />
        <div className="skeleton skeleton-chip" />
      </div>
      <div className="skeleton-table">
        {Array.from({ length: rows }, (_, index) => (
          <div className="skeleton-row" key={index}>
            <div className="skeleton skeleton-cell thin" />
            <div className="skeleton skeleton-cell wide" />
            <div className="skeleton skeleton-cell" />
            <div className="skeleton skeleton-cell" />
            <div className="skeleton skeleton-cell" />
            <div className="skeleton skeleton-cell short" />
          </div>
        ))}
      </div>
    </div>
  );
}

export function ChartSkeleton({ label = 'Loading chart' }: { label?: string }) {
  return (
    <div className="chart-skeleton" aria-busy="true" aria-label={label}>
      {Array.from({ length: 6 }, (_, index) => (
        <div className="chart-skeleton-bar" key={index} style={{ width: `${88 - index * 11}%` }} />
      ))}
    </div>
  );
}

export interface ErrorBannerProps {
  message: string;
  onRetry?: () => void;
  title?: string;
}

export function ErrorBanner({ message, onRetry, title = 'Could not load data' }: ErrorBannerProps) {
  return (
    <div className="banner banner-error" role="alert">
      <AlertCircleIcon size={18} />
      <div className="banner-body">
        <p className="banner-title">{title}</p>
        <p className="banner-text">{message}</p>
      </div>
      {onRetry ? (
        <button type="button" className="btn btn-secondary" onClick={onRetry}>
          <RefreshIcon size={16} />
          Retry
        </button>
      ) : null}
    </div>
  );
}

export interface InfoBannerProps {
  tone?: 'info' | 'warning' | 'success' | 'error';
  title?: string;
  children: ReactNode;
  action?: ReactNode;
}

export function InfoBanner({ tone = 'info', title, children, action }: InfoBannerProps) {
  const Icon = tone === 'warning' ? AlertTriangleIcon : tone === 'error' ? AlertCircleIcon : tone === 'success' ? InfoIcon : InfoIcon;
  return (
    <div className={`banner banner-${tone}`} role={tone === 'error' ? 'alert' : 'status'}>
      <Icon size={18} />
      <div className="banner-body">
        {title ? <p className="banner-title">{title}</p> : null}
        <p className="banner-text">{children}</p>
      </div>
      {action}
    </div>
  );
}

export interface EmptyStateProps {
  icon: ReactNode;
  title: string;
  description: string;
  action?: ReactNode;
  compact?: boolean;
}

export function EmptyState({ icon, title, description, action, compact }: EmptyStateProps) {
  return (
    <div className={`empty-state${compact ? ' empty-state-compact' : ''}`}>
      <span className="empty-icon">{icon}</span>
      <p className="empty-title">{title}</p>
      <p className="empty-description">{description}</p>
      {action ? <div className="empty-action">{action}</div> : null}
    </div>
  );
}
