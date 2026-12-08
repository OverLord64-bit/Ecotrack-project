import { NavLink, Navigate, Route, Routes } from 'react-router-dom';
import { Loading } from '../shared/Loading';
import { RequireSession, useSession } from '../shared/session';
import { LoginPage } from './LoginPage';
import { DashboardPage } from './pages/DashboardPage';
import { ReportPage } from './pages/ReportPage';

/** The agent space, served at /agent. It has no link to the citizen space. */
export function App() {
    const { user, signOut } = useSession();
    const guard = (page: JSX.Element) => <RequireSession loading={<Loading />}>{page}</RequireSession>;

    return (
        <>
            <header className="topbar">
                <strong>EcoTrack <span className="space">Espace agent</span></strong>
                {user && (
                    <nav aria-label="Navigation agent">
                        <NavLink to="/" end>Tableau de bord</NavLink>
                        <span className="topbar-user">{user.displayName}</span>
                        <button className="secondary" onClick={() => void signOut()}>Déconnexion</button>
                    </nav>
                )}
            </header>
            <main>
                <Routes>
                    <Route path="/login" element={<LoginPage />} />
                    <Route path="/" element={guard(<DashboardPage />)} />
                    <Route path="/reports/:id" element={guard(<ReportPage />)} />
                    <Route path="*" element={<Navigate to="/" replace />} />
                </Routes>
            </main>
        </>
    );
}