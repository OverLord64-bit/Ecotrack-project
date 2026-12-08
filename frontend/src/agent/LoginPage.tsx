import { useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../shared/http';
import { useSession } from '../shared/session';
import { agentApi } from './api';

/** Agent login. There is no sign-up here: agent accounts are provisioned by the municipality. */
export function LoginPage() {
  const { user, signedIn } = useSession();
  const navigate = useNavigate();
  const from = (useLocation().state as { from?: string } | null)?.from ?? '/';
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to="/" replace />;

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError('');
    setBusy(true);
    try {
      signedIn(await agentApi.login(username, password));
      navigate(from, { replace: true });
    } catch (e) {
      setError(e instanceof ApiError && e.status === 401 ? 'Identifiant ou mot de passe incorrect.' : (e as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
      <div className="card auth-card">
        <h1>Connexion agent</h1>
        <p className="muted">Réservé aux agents municipaux.</p>
        <form className="form" onSubmit={submit}>
          {error && <div className="error" role="alert">{error}</div>}
          <label>Identifiant
            <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required autoFocus />
          </label>
          <label>Mot de passe
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
          </label>
          <button type="submit" disabled={busy}>{busy ? 'Connexion…' : 'Se connecter'}</button>
        </form>
      </div>
  );
}