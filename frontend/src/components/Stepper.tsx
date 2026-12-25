import { CheckCircleIcon, SpinnerIcon, AlertTriangleIcon, AlertCircleIcon } from './Icons';

export interface StepItem {
  key: string;
  name: string;
  status: string;
  meta?: string;
  description?: string;
}

type StepState = 'done' | 'warn' | 'error' | 'active' | 'pending';

function stepState(status: string): StepState {
  switch (status) {
    case 'COMPLETED':
    case 'SUCCESS':
    case 'PASS':
      return 'done';
    case 'WARN':
    case 'WARNING':
      return 'warn';
    case 'FAILED':
    case 'FAIL':
      return 'error';
    case 'RUNNING':
      return 'active';
    default:
      return 'pending';
  }
}

function stateLabel(state: StepState, status: string): string {
  switch (state) {
    case 'done':
      return 'Completed';
    case 'warn':
      return 'Completed with warnings';
    case 'error':
      return 'Failed';
    case 'active':
      return 'Running';
    default:
      return status === 'PENDING' ? 'Pending' : status;
  }
}

/** Horizontal pipeline stepper (becomes a vertical timeline on small screens). */
export function Stepper({ steps, ariaLabel = 'Pipeline steps' }: { steps: StepItem[]; ariaLabel?: string }) {
  return (
    <ol className="stepper" aria-label={ariaLabel}>
      {steps.map((step, index) => {
        const state = stepState(step.status);
        const isLast = index === steps.length - 1;
        return (
          <li key={step.key} className={`stepper-item stepper-${state}${isLast ? ' stepper-last' : ''}`}>
            <div className="stepper-node">
              <span className={`step-circle step-circle-${state}`} aria-hidden="true">
                {state === 'done' ? (
                  <CheckCircleIcon size={18} />
                ) : state === 'warn' ? (
                  <AlertTriangleIcon size={16} />
                ) : state === 'error' ? (
                  <AlertCircleIcon size={17} />
                ) : state === 'active' ? (
                  <SpinnerIcon size={16} />
                ) : (
                  index + 1
                )}
              </span>
              {!isLast ? <span className="stepper-connector" aria-hidden="true" /> : null}
            </div>
            <div className="stepper-content">
              <p className="stepper-name">
                {step.name}
                <span className="sr-only"> — {stateLabel(state, step.status)}</span>
              </p>
              {step.meta ? <p className="stepper-meta">{step.meta}</p> : null}
              {step.description ? <p className="stepper-description">{step.description}</p> : null}
            </div>
          </li>
        );
      })}
    </ol>
  );
}
