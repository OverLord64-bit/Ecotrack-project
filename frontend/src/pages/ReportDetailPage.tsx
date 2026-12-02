import { useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { api } from '../api/client';
import type { CollectionInfo, HistoryEntry, Report, ReportStatus } from '../api/types';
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
  CONSTRUCTION: 'Déchets de construction',
  OTHER: 'Autres'
};

function formatDate(value?: string) {
  if (!value) return 'Non disponible';

  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString('fr-FR');
}

export function ReportDetailPage() {
  const { id } = useParams();
  const location = useLocation();
  const notice = (location.state as { notice?: string } | null)?.notice;

  const [report, setReport] = useState<Report | null>(null);
  const [history, setHistory] = useState<HistoryEntry[]>([]);
  const [collection, setCollection] = useState<CollectionInfo | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  async function loadDetails() {
    if (!id) {
      setError('Identifiant du signalement manquant.');
      setLoading(false);
      return;
    }

    try {
      const [reportData, historyData] = await Promise.all([
        api.getReport(id),
        api.history(id).catch(() => [])
      ]);

      setReport(reportData);
      setHistory(historyData ?? []);

      if (reportData.collectionId) {
        const collectionData = await api.collection(id).catch(() => null);
        setCollection(collectionData);
      } else {
        setCollection(null);
      }

      setError('');
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : 'Impossible de charger ce signalement.'
      );
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    setLoading(true);
    void loadDetails();
  }, [id]);

  useReportEvents((event) => {
    if (event.reportId === id) {
      void loadDetails();
    }
  });

  if (loading) {
    return (
      <section className="citizen-card citizen-empty">
        Chargement du signalement...
      </section>
    );
  }

  if (error || !report) {
    return (
      <section className="citizen-page">
        <div className="citizen-alert citizen-alert-error" role="alert">
          {error || 'Signalement introuvable.'}
        </div>
        <Link to="/reports" className="citizen-text-link">
          Retour aux signalements
        </Link>
      </section>
    );
  }

  return (
    <section className="citizen-page">
      <div className="citizen-page-heading">
        <span className="citizen-eyebrow">Espace citoyen</span>
        <h1>Détail du signalement</h1>
        <p>Consultez les informations et l'évolution de votre signalement.</p>
        {notice && (
          <div className="citizen-alert" role="status">
            {notice}
          </div>
        )}
      </div>

      <article className="citizen-card">
        <div className="citizen-report-main">
          <div>
            <span className="citizen-report-category">
              {categoryLabels[report.wasteCategory] ?? report.wasteCategory}
            </span>
            <h2>{report.description}</h2>
            <p className="citizen-muted">
              {report.address || 'Emplacement renseigné par coordonnées'}
            </p>
          </div>
          <span className={`badge badge-${report.status}`}>
            {statusLabels[report.status] ?? report.status}
          </span>
        </div>

        {report.photoUrl && (
          <div className="citizen-detail-photo">
            <img
              src={report.photoUrl}
              alt="Photo du signalement"
            />
          </div>
        )}

        <div className="citizen-detail-grid">
          <div>
            <span className="citizen-muted">Identifiant</span>
            <p>{report.id}</p>
          </div>
          <div>
            <span className="citizen-muted">Date de création</span>
            <p>{formatDate(report.createdAt)}</p>
          </div>
          <div>
            <span className="citizen-muted">Dernière mise à jour</span>
            <p>{formatDate(report.updatedAt)}</p>
          </div>
          <div>
            <span className="citizen-muted">Coordonnées</span>
            <p>{report.latitude}, {report.longitude}</p>
          </div>
        </div>
      </article>

      {collection && (
        <article className="citizen-card">
          <h2>Informations de collecte</h2>
          <div className="citizen-detail-grid">
            <div>
              <span className="citizen-muted">Statut</span>
              <p>{collection.status}</p>
            </div>
            <div>
              <span className="citizen-muted">Priorité</span>
              <p>{collection.priority}</p>
            </div>
            <div>
              <span className="citizen-muted">Date prévue</span>
              <p>{formatDate(collection.scheduledFor)}</p>
            </div>
            <div>
              <span className="citizen-muted">Adresse</span>
              <p>{collection.address || 'Non disponible'}</p>
            </div>
          </div>
        </article>
      )}

      <article className="citizen-card">
        <h2>Historique du signalement</h2>

        {history.length === 0 ? (
          <p className="citizen-muted">
            Aucun historique disponible pour le moment.
          </p>
        ) : (
          <div className="citizen-history">
            {history.map((entry, index) => (
              <div className="citizen-history-item" key={`${entry.changedAt}-${index}`}>
                <div>
                  <strong>
                    {entry.oldStatus
                      ? `${statusLabels[entry.oldStatus]} → ${statusLabels[entry.newStatus]}`
                      : statusLabels[entry.newStatus]}
                  </strong>
                  <p className="citizen-muted">
                    {formatDate(entry.changedAt)}
                  </p>
                  {entry.comment && <p>{entry.comment}</p>}
                  {entry.changedBy && (
                    <p className="citizen-muted">
                      Modifié par : {entry.changedBy}
                    </p>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </article>

      <Link to="/reports" className="citizen-text-link">
        Retour aux signalements
      </Link>
    </section>
  );
}