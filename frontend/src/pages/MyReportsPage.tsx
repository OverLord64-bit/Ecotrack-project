import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client';
import type { Report, ReportStatus } from '../api/types';
import { useReportEvents } from '../api/useReportEvents';

const statusLabels: Record<ReportStatus, string> = {
  SUBMITTED: 'Envoyé',
  PENDING_PLANNING: 'En attente de planification',
  PLANNED: 'Planifié',
  IN_PROGRESS: 'En cours',
  RESOLVED: 'Résolu',
  REJECTED: 'Rejeté'
};

const categoryLabels: Record<string, string> = {
  HOUSEHOLD: 'Déchets ménagers',
  BULKY: 'Encombrants',
  CONSTRUCTION: 'Construction',
  OTHER: 'Autres'
};

function formatDate(value: string) {
  return new Date(value).toLocaleString('fr-FR');
}

export function MyReportsPage() {
  const [reports, setReports] = useState<Report[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  async function loadReports() {
    try {
      const page = await api.listReports(undefined, 100);
      setReports(page.items ?? []);
      setError('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Impossible de charger les signalements.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadReports();
  }, []);

  useReportEvents(() => {
    void loadReports();
  });

  return (
    <section className="citizen-page">
      <div className="citizen-page-heading citizen-heading-row">
        <div>
          <span className="citizen-eyebrow">Espace citoyen</span>
          <h1>Signalements</h1>
          <p>Consultez les signalements enregistrés et suivez leur évolution.</p>
        </div>
        <Link className="citizen-button citizen-link-button" to="/reports/new">
          Nouveau signalement
        </Link>
      </div>

      {error && <div className="citizen-alert citizen-alert-error" role="alert">{error}</div>}

      {loading ? (
        <div className="citizen-card citizen-empty">Chargement des signalements...</div>
      ) : reports.length === 0 ? (
        <div className="citizen-card citizen-empty">
          <h2>Aucun signalement disponible</h2>
          <p>Vous n’avez pas encore de signalement enregistré.</p>
          <Link className="citizen-button citizen-link-button" to="/reports/new">Créer un signalement</Link>
        </div>
      ) : (
        <div className="citizen-report-list">
          {reports.map((report) => (
            <article className="citizen-card citizen-report-card" key={report.id}>
              <div className="citizen-report-main">
                <div>
                  <span className="citizen-report-category">{categoryLabels[report.wasteCategory] ?? report.wasteCategory}</span>
                  <h2>{report.description}</h2>
                  <p className="citizen-muted">{report.address || 'Emplacement renseigné par coordonnées'}</p>
                </div>
                <span className={`badge badge-${report.status}`}>
                  {statusLabels[report.status] ?? report.status}
                </span>
              </div>
              <div className="citizen-report-footer">
                <span className="citizen-muted">Créé le {formatDate(report.createdAt)}</span>
                <Link to={`/reports/${report.id}`} className="citizen-text-link">Voir le suivi →</Link>
              </div>
            </article>
          ))}
        </div>
      )}
    </section>
  );
}