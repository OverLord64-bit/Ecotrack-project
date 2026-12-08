import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ApiError } from '../shared/http';
import { useSession } from '../shared/session';
import { citizenApi } from './api';

function errorMessage(e: unknown, fallback: string) {
  if (e instanceof ApiError) {
    if (e.status === 401) return 'Adresse e-mail ou mot de passe incorrect.';
    if (e.status === 409) return 'Un compte existe déjà pour cette adresse e-mail.';
    return e.message;
  }
  return fallback;
}

/** Citizen login. Separate from the agent login (/agent/login): an agent account cannot sign in here. */
export function LoginPage() {
  const { user, signedIn } = useSession();
  const navigate = useNavigate();
  const from = (useLocation().state as { from?: string } | null)?.from ?? '/reports';
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to="/reports" replace />;

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError('');
    setBusy(true);
    try {
      signedIn(await citizenApi.login(email, password));
      navigate(from, { replace: true });
    } catch (e) {
      setError(errorMessage(e, 'Connexion impossible.'));
    } finally {
      setBusy(false);
    }
  }

  return (
      <section className="citizen-page citizen-auth">
        <div className="citizen-page-heading">
          <span className="citizen-eyebrow">Espace citoyen</span>
          <h1>Connexion</h1>
          <p>Connectez-vous pour signaler un dépôt de déchets et suivre vos signalements.</p>
        </div>
        <form className="citizen-card citizen-form" onSubmit={submit}>
          {error && <div className="citizen-alert citizen-alert-error" role="alert">{error}</div>}
          <label>Adresse e-mail
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" required autoFocus />
          </label>
          <label>Mot de passe
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
          </label>
          <div className="citizen-form-footer">
            <p>Pas encore de compte ? <Link className="citizen-text-link" to="/register">Créer un compte</Link></p>
            <button className="citizen-button" type="submit" disabled={busy}>{busy ? 'Connexion…' : 'Se connecter'}</button>
          </div>
        </form>
      </section>
  );
}

export function RegisterPage() {
  const { user, signedIn } = useSession();
  const navigate = useNavigate();
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to="/reports" replace />;

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError('');
    setBusy(true);
    try {
      signedIn(await citizenApi.register(email, fullName, password));
      navigate('/reports/new', { replace: true });
    } catch (e) {
      setError(errorMessage(e, 'Création du compte impossible.'));
    } finally {
      setBusy(false);
    }
  }

  return (
      <section className="citizen-page citizen-auth">
        <div className="citizen-page-heading">
          <span className="citizen-eyebrow">Espace citoyen</span>
          <h1>Créer un compte</h1>
          <p>Votre compte vous permet de retrouver vos signalements et de suivre leur collecte.</p>
        </div>
        <form className="citizen-card citizen-form" onSubmit={submit}>
          {error && <div className="citizen-alert citizen-alert-error" role="alert">{error}</div>}
          <label>Nom et prénom
            <input value={fullName} onChange={(e) => setFullName(e.target.value)} maxLength={150} autoComplete="name" required autoFocus />
          </label>
          <label>Adresse e-mail
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} maxLength={254} autoComplete="email" required />
          </label>
          <label>Mot de passe <span className="citizen-optional">(8 caractères minimum)</span>
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} minLength={8} maxLength={72} autoComplete="new-password" required />
          </label>
          <div className="citizen-form-footer">
            <p>Déjà inscrit ? <Link className="citizen-text-link" to="/login">Se connecter</Link></p>
            <button className="citizen-button" type="submit" disabled={busy}>{busy ? 'Création…' : 'Créer mon compte'}</button>
          </div>
        </form>
      </section>
  );
}