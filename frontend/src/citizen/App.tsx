import { NavLink, Navigate, Route, Routes } from 'react-router-dom';
import { RequireSession, useSession } from '../shared/session';
import { LoginPage, RegisterPage } from './AuthPages';
import { MyReportsPage } from './pages/MyReportsPage';
import { NewReportPage } from './pages/NewReportPage';
import { PointsMapPage } from './pages/PointsMapPage';
import { ReportDetailPage } from './pages/ReportDetailPage';

const Checking = () => <section className="citizen-card citizen-empty">Chargement…</section>;

/** The citizen space, served at /citizen. It has no link to, and no access to, the agent space. */
export function App() {
  const { user, signOut } = useSession();
  const guard = (page: JSX.Element) => <RequireSession loading={<Checking />}>{page}</RequireSession>;

  return (
    <>
      <header className="topbar citizen-topbar">
        <NavLink to={user ? '/reports/new' : '/login'} className="citizen-brand">EcoTrack</NavLink>
        <nav aria-label="Navigation principale">
          {user ? (
            <>
              <NavLink to="/reports/new" end>Signaler</NavLink>
              <NavLink to="/reports" end>Mes signalements</NavLink>
              <NavLink to="/points-map">Points de collecte</NavLink>
              <span className="citizen-user">{user.displayName}</span>
              <button className="citizen-button citizen-button-light citizen-logout" onClick={() => void signOut()}>Déconnexion</button>
            </>
          ) : (
            <>
              <NavLink to="/login">Connexion</NavLink>
              <NavLink to="/register">Créer un compte</NavLink>
            </>
          )}
        </nav>
      </header>

      <main className="citizen-main">
        <Routes>
          <Route path="/" element={<Navigate to="/reports/new" replace />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/reports/new" element={guard(<NewReportPage />)} />
          <Route path="/reports" element={guard(<MyReportsPage />)} />
          <Route path="/reports/:id" element={guard(<ReportDetailPage />)} />
          <Route path="/points-map" element={guard(<PointsMapPage />)} />
          <Route
            path="*"
            element={
              <section className="citizen-card">
                <h1>Page introuvable</h1>
                <NavLink to="/reports/new">Retour à l’accueil</NavLink>
              </section>
            }
          />
        </Routes>
      </main>
    </>
  );
}
