export function ErrorBox({ error }: { error: unknown }) {
  if (!error) return null;
  const message = error instanceof Error ? error.message : 'Une erreur est survenue.';
  return <div className="error" role="alert">{message}</div>;
}

export const Loading = () => <p className="muted">Chargement…</p>;
export const Empty = ({ children }: { children: React.ReactNode }) => <p className="muted">{children}</p>;