import { useRef, useState } from 'react';
import { CopyIcon, CheckCircleIcon } from './Icons';

export interface LogViewerProps {
  lines: string[];
  ariaLabel?: string;
}

function isErrorLine(line: string): boolean {
  return /status=FAILED|exit:|ERROR|FAILED|Exception/i.test(line);
}

/** Dark console panel with line numbers, error highlighting and copy-to-clipboard. */
export function LogViewer({ lines, ariaLabel = 'Run log' }: LogViewerProps) {
  const [copied, setCopied] = useState(false);
  const timerRef = useRef<number | null>(null);

  const copy = async () => {
    try {
      await navigator.clipboard?.writeText(lines.join('\n'));
      setCopied(true);
      if (timerRef.current) {
        window.clearTimeout(timerRef.current);
      }
      timerRef.current = window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
    }
  };

  return (
    <div className="log-viewer">
      <div className="log-toolbar">
        <span className="eyebrow eyebrow-dark">RUN LOG</span>
        <button type="button" className="btn btn-dark" onClick={() => void copy()} aria-label="Copy logs">
          {copied ? <CheckCircleIcon size={16} /> : <CopyIcon size={16} />}
          {copied ? 'Copied' : 'Copy logs'}
        </button>
      </div>
      <pre className="log-panel" tabIndex={0} aria-label={ariaLabel}>
        {lines.map((line, index) => (
          <span key={`${index}-${line.slice(0, 16)}`} className={`log-line${isErrorLine(line) ? ' log-line-error' : ''}`}>
            <span className="log-line-num" aria-hidden="true">
              {String(index + 1).padStart(2, '0')}
            </span>
            <span className="log-line-text">{line}</span>
          </span>
        ))}
      </pre>
    </div>
  );
}
