import { useCallback, useEffect, useRef, useState, type DependencyList } from 'react';
import { toApiError, type ApiErrorInfo } from '../api/apiError';

export interface ApiState<T> {
  data: T | null;
  loading: boolean;
  error: ApiErrorInfo | null;
  reload: () => void;
  setData: (data: T | null) => void;
}

/**
 * Petit hook de chargement de données (remplace une librairie de cache pour rester léger) :
 *  - relance le chargement quand `deps` change ou via `reload()` ;
 *  - ignore les réponses obsolètes (annulation logique) ;
 *  - normalise les erreurs en ApiErrorInfo.
 */
export function useApi<T>(loader: () => Promise<T>, deps: DependencyList): ApiState<T> {
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [tick, setTick] = useState(0);
  const requestId = useRef(0);
  const loaderRef = useRef(loader);
  loaderRef.current = loader;

  useEffect(() => {
    const id = ++requestId.current;
    setLoading(true);
    setError(null);
    loaderRef
      .current()
      .then((result) => {
        if (id === requestId.current) {
          setData(result);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (id === requestId.current) {
          setError(toApiError(err));
          setLoading(false);
        }
      });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, tick]);

  const reload = useCallback(() => setTick((t) => t + 1), []);

  return { data, loading, error, reload, setData };
}

/** Petit utilitaire pour gérer l'état d'une action (bouton en cours, erreur, succès). */
export function useAction() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);

  const run = useCallback(async <T,>(action: () => Promise<T>): Promise<T | undefined> => {
    setBusy(true);
    setError(null);
    try {
      return await action();
    } catch (err) {
      setError(toApiError(err));
      return undefined;
    } finally {
      setBusy(false);
    }
  }, []);

  return { busy, error, setError, run };
}
