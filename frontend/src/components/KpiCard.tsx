import type { ReactNode } from 'react';

export interface KpiCardProps {
  label: string;
  value: string;
  hint?: ReactNode;
  icon?: ReactNode;
  tone?: 'default' | 'mineral' | 'yellow' | 'warning';
  footer?: ReactNode;
}

export function KpiCard({ label, value, hint, icon, tone = 'default', footer }: KpiCardProps) {
  return (
    <article className={`kpi-card kpi-${tone}`}>
      <div className="kpi-top">
        <p className="kpi-label">{label}</p>
        {icon ? <span className="kpi-icon">{icon}</span> : null}
      </div>
      <p className="kpi-value">{value}</p>
      {hint ? <p className="kpi-hint">{hint}</p> : null}
      {footer ? <div className="kpi-footer">{footer}</div> : null}
    </article>
  );
}
