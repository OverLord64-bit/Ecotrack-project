import { NavLink, Navigate, Route, Routes } from 'react-router-dom';
import { AgentDashboardPage } from './pages/AgentDashboardPage';
import { AgentReportPage } from './pages/AgentReportPage';
import { NewReportPage } from './pages/NewReportPage';
import { MyReportsPage } from './pages/MyReportsPage';
import { ReportDetailPage } from './pages/ReportDetailPage';
import { PointsMapPage } from './pages/PointsMapPage';

export function App() {
  return (
    <>
      <header className="topbar citizen-topbar">
        <NavLink to="/reports/new" className="citizen-brand">EcoTrack</NavLink>
        <nav aria-label="Navigation principale">
          <NavLink to="/reports/new" end>Signaler</NavLink>
          <NavLink to="/reports">Les signalements</NavLink>
          <NavLink to="/points-map">Points de collecte</NavLink>
          <NavLink to="/agent">Espace agent</NavLink>
        </nav>
      </header>

      <main className="citizen-main">
        <Routes>
          <Route path="/" element={<Navigate to="/reports/new" replace />} />
          <Route path="/reports/new" element={<NewReportPage />} />
          <Route path="/reports" element={<MyReportsPage />} />
          <Route path="/reports/:id" element={<ReportDetailPage />} />
          <Route path="/points-map" element={<PointsMapPage />} />

          {/* Routes de l'espace agent conservées sans modifier ses pages. */}
          <Route path="/agent" element={<AgentDashboardPage />} />
          <Route path="/agent/reports/:id" element={<AgentReportPage />} />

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