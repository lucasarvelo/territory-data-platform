import { statusLabel, statusTone } from '../lib/format';

export interface StatusPillProps {
  status: string;
  label?: string;
  pulse?: boolean;
  className?: string;
}

/** Status pill with colored dot + readable label (never color alone). */
export function StatusPill({ status, label, pulse, className }: StatusPillProps) {
  const tone = statusTone(status);
  const shouldPulse = pulse ?? status === 'RUNNING';
  return (
    <span className={`pill pill-${tone}${shouldPulse ? ' pill-pulse' : ''}${className ? ` ${className}` : ''}`}>
      <span className="pill-dot" aria-hidden="true" />
      {label ?? statusLabel(status)}
    </span>
  );
}
