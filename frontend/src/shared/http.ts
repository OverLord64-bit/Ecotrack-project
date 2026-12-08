// Empty = same origin (Vite proxy in dev, nginx in Docker). Set VITE_API_URL to call a gateway elsewhere.
export const BASE = (import.meta.env.VITE_API_URL as string | undefined) ?? '';

/** What the user reads when a request fails: always in French, never the server's own wording. */
export function frenchMessage(status: number): string {
  if (status === 0) return 'Le service est momentanément injoignable. Vérifiez votre connexion et réessayez.';
  if (status === 400) return 'Certaines informations saisies ne sont pas valides. Vérifiez le formulaire.';
  if (status === 401) return 'Votre session a expiré. Veuillez vous reconnecter.';
  if (status === 403) return 'Vous n’avez pas accès à cette page.';
  if (status === 404) return 'Élément introuvable.';
  if (status === 409) return 'Cette action n’est pas possible dans l’état actuel du signalement.';
  if (status === 413) return 'Le fichier est trop volumineux.';
  if (status === 415) return 'Ce type de fichier n’est pas accepté. Choisissez une image.';
  if (status === 503) return 'Le service est momentanément indisponible. Réessayez dans quelques instants.';
  return 'Une erreur est survenue. Réessayez dans quelques instants.';
}

export class ApiError extends Error {
  constructor(public status: number) {
    super(frenchMessage(status));
  }
}

export const json = (method: string, body?: unknown): RequestInit => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: body === undefined ? undefined : JSON.stringify(body),
});

/**
 * HTTP client bound to one space's API prefix (/api/v1/citizen or /api/v1/agent). The session is an HttpOnly cookie
 * scoped to that prefix, so a client of one space can never send the other space's session.
 */
export function createHttpClient(prefix: string) {
  let onUnauthorized: () => void = () => undefined;

  async function request<T>(path: string, init?: RequestInit): Promise<T> {
    let response: Response;
    try {
      response = await fetch(`${BASE}${prefix}${path}`, { ...init, credentials: 'include' });
    } catch {
      throw new ApiError(0);
    }
    if (!response.ok) {
      if (response.status === 401 && !path.startsWith('/auth/')) onUnauthorized();
      throw new ApiError(response.status);
    }
    return response.status === 204 ? (undefined as T) : ((await response.json()) as T);
  }

  return {
    request,
    eventsUrl: `${BASE}${prefix}/events`,
    setUnauthorizedHandler(handler: () => void) { onUnauthorized = handler; },
  };
}