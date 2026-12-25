import { useCallback, useEffect, useRef, useState, type DependencyList } from 'react';
import { errorToMessage } from './format';

export interface ApiResource<T> {
  data: T | null;
  loading: boolean;
  error: string | null;
  reload: () => void;
  setData: (data: T) => void;
}

/**
 * Small async data hook: keeps previous data while reloading (no empty-state flash),
 * exposes `error` for inline banners and `reload` for Retry buttons.
 */
export function useApiResource<T>(loader: () => Promise<T>, deps: DependencyList): ApiResource<T> {
  const [data, setDataState] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [nonce, setNonce] = useState(0);
  const loaderRef = useRef(loader);
  loaderRef.current = loader;

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    loaderRef
      .current()
      .then((result) => {
        if (!cancelled) {
          setDataState(result);
          setLoading(false);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(errorToMessage(err));
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, nonce]);

  const reload = useCallback(() => setNonce((value) => value + 1), []);
  const setData = useCallback((next: T) => {
    setDataState(next);
    setError(null);
  }, []);

  return { data, loading, error, reload, setData };
}

/** Calls `callback` every `intervalMs` while `active` is true. */
export function usePolling(callback: () => void | Promise<void>, intervalMs: number, active: boolean): void {
  const callbackRef = useRef(callback);
  callbackRef.current = callback;
  useEffect(() => {
    if (!active) {
      return;
    }
    const id = window.setInterval(() => {
      void callbackRef.current();
    }, intervalMs);
    return () => window.clearInterval(id);
  }, [active, intervalMs]);
}
