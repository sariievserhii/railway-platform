import { useCallback, useEffect, useState } from 'react';
import { errorText } from './api';

export interface Loaded<T> {
  data: T | undefined;
  error: string | undefined;
  loading: boolean;
  reload: () => void;
}

/**
 * Loads data when the component mounts and whenever {@code deps} change; {@code reload()} loads again on demand,
 * {@code refreshMs} periodically. A response that arrives after the inputs changed is ignored.
 */
export function useLoad<T>(load: () => Promise<T>, deps: readonly unknown[], refreshMs?: number): Loaded<T> {
  const [data, setData] = useState<T>();
  const [error, setError] = useState<string>();
  const [loading, setLoading] = useState(true);
  const [generation, setGeneration] = useState(0);
  const reload = useCallback(() => setGeneration((g) => g + 1), []);

  useEffect(() => {
    let current = true;
    setLoading(true);
    load()
      .then((result) => {
        if (current) {
          setData(result);
          setError(undefined);
        }
      })
      .catch((e: unknown) => {
        if (current) {
          setError(errorText(e));
        }
      })
      .finally(() => {
        if (current) {
          setLoading(false);
        }
      });
    return () => {
      current = false;
    };
    // `load` is a new function on every render: the explicit deps decide when to load again
  }, [...deps, generation]);

  useEffect(() => {
    if (!refreshMs) {
      return undefined;
    }
    const timer = window.setInterval(reload, refreshMs);
    return () => window.clearInterval(timer);
  }, [refreshMs, reload]);

  return { data, error, loading, reload };
}
