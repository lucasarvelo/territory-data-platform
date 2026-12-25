export interface TooltipEntry {
  name?: string | number;
  value?: number | string | Array<number | string>;
  color?: string;
}

export interface ChartTooltipProps {
  active?: boolean;
  payload?: TooltipEntry[];
  label?: string | number;
  valueFormatter?: (value: number, name: string) => string;
  labelFormatter?: (label: string) => string;
}

/** White tooltip card with tabular values, matching the shared design system. */
export function ChartTooltip({ active, payload, label, valueFormatter, labelFormatter }: ChartTooltipProps) {
  if (!active || !payload || payload.length === 0) {
    return null;
  }
  return (
    <div className="chart-tooltip">
      {label !== undefined && label !== null ? (
        <p className="chart-tooltip-label">{labelFormatter ? labelFormatter(String(label)) : String(label)}</p>
      ) : null}
      {payload.map((entry, index) => {
        const numeric = typeof entry.value === 'number' ? entry.value : Number(entry.value);
        const name = String(entry.name ?? '');
        return (
          <div className="chart-tooltip-row" key={`${name}-${index}`}>
            <span className="chart-tooltip-swatch" style={{ background: entry.color ?? '#6A1B9A' }} aria-hidden="true" />
            <span className="chart-tooltip-name">{name}</span>
            <span className="chart-tooltip-value">
              {valueFormatter && !Number.isNaN(numeric) ? valueFormatter(numeric, name) : String(entry.value ?? '')}
            </span>
          </div>
        );
      })}
    </div>
  );
}
