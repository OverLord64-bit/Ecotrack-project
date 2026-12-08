import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useEventStream } from '../../shared/useEventStream';
import { citizenApi as api } from '../api';
import { STAGE_LABELS, type CitizenReport } from '../types';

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
  const [reports, setReports] = useState<CitizenReport[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  async function loadReports() {
    try {
      const page = await api.myReports(100);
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

  useEventStream(api.eventsUrl, () => {
    void loadReports();
  });

  return (
    <section className="citizen-page">
      <div className="citizen-page-heading citizen-heading-row">
        <div>
          <span className="citizen-eyebrow">Espace citoyen</span>
          <h1>Mes signalements</h1>
          <p>Retrouvez vos signalements et suivez l’avancement de leur collecte.</p>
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
                <span className={`badge stage-${report.stage}`}>
                  {STAGE_LABELS[report.stage]}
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