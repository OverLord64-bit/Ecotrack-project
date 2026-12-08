import { useCallback, useEffect, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { useEventStream } from '../../shared/useEventStream';
import { citizenApi as api } from '../api';
import { STAGE_LABELS, type CitizenReportDetail, type CitizenReportEvent, type CitizenStage } from '../types';

const categoryLabels: Record<string, string> = {
  HOUSEHOLD: 'Déchets ménagers',
  BULKY: 'Encombrants',
  CONSTRUCTION: 'Déchets de construction',
  OTHER: 'Autres'
};

/** The normal path of a report; CLOSED replaces the remaining steps when no collection takes place. */
const PATH: CitizenStage[] = ['RECEIVED', 'SCHEDULED', 'IN_PROGRESS', 'COLLECTED'];

function formatDate(value?: string) {
  if (!value) return 'Non disponible';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('fr-FR');
}

/**
 * A citizen's own report: what they submitted and the progress of its collection. Nothing about the agents' work
 * (decisions, comments, municipal records) is available here — the citizen API does not return it.
 */
export function ReportDetailPage() {
  const { id = '' } = useParams();
  const location = useLocation();
  const notice = (location.state as { notice?: string } | null)?.notice;

  const [detail, setDetail] = useState<CitizenReportDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    try {
      setDetail(await api.getReport(id));
      setError('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Impossible de charger ce signalement.');
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    setLoading(true);
    void load();
  }, [load]);

  useEventStream<CitizenReportEvent>(api.eventsUrl, (event) => {
    if (event.reportId === id) void load();
  });

  if (loading) {
    return <section className="citizen-card citizen-empty">Chargement du signalement...</section>;
  }

  if (error || !detail) {
    return (
        <section className="citizen-page">
          <div className="citizen-alert citizen-alert-error" role="alert">{error || 'Signalement introuvable.'}</div>
          <Link to="/reports" className="citizen-text-link">Retour à mes signalements</Link>
        </section>
    );
  }

  const { report, progress, collectionScheduledFor } = detail;
  const reachedAt = new Map(progress.map((step) => [step.stage, step.reachedAt]));
  const closed = report.stage === 'CLOSED';
  const currentIndex = PATH.indexOf(report.stage);
  const steps: CitizenStage[] = closed ? [...PATH.filter((s) => reachedAt.has(s)), 'CLOSED'] : PATH;

  return (
      <section className="citizen-page">
        <div className="citizen-page-heading">
          <span className="citizen-eyebrow">Espace citoyen</span>
          <h1>Suivi du signalement</h1>
          <p>Les informations de votre signalement et l’avancement de la collecte, mis à jour en direct.</p>
          {notice && <div className="citizen-alert" role="status">{notice}</div>}
        </div>

        <article className="citizen-card">
          <h2>Avancement de la collecte</h2>
          <ol className="citizen-progress">
            {steps.map((stage, index) => {
              const done = closed ? true : index <= currentIndex;
              const current = stage === report.stage;
              return (
                  <li key={stage} className={`${done ? 'is-done' : ''} ${current ? 'is-current' : ''}`}>
                    <span className="citizen-progress-dot" aria-hidden="true" />
                    <div>
                      <strong>{STAGE_LABELS[stage]}</strong>
                      <small>{reachedAt.has(stage) ? formatDate(reachedAt.get(stage)) : 'À venir'}</small>
                    </div>
                  </li>
              );
            })}
          </ol>
          {collectionScheduledFor && (report.stage === 'SCHEDULED' || report.stage === 'IN_PROGRESS') && (
              <p className="citizen-live-note">Collecte prévue le {formatDate(collectionScheduledFor)}.</p>
          )}
          {report.stage === 'COLLECTED' && report.collectedAt && (
              <p className="citizen-live-note">Déchets collectés le {formatDate(report.collectedAt)}. Merci pour votre signalement !</p>
          )}
          {closed && (
              <p className="citizen-muted">Ce signalement a été clôturé sans collecte.</p>
          )}
        </article>

        <article className="citizen-card">
          <div className="citizen-report-main">
            <div>
            <span className="citizen-report-category">
              {categoryLabels[report.wasteCategory] ?? report.wasteCategory}
            </span>
              <h2>{report.description}</h2>
              <p className="citizen-muted">{report.address || 'Emplacement renseigné par coordonnées'}</p>
            </div>
            <span className={`badge stage-${report.stage}`}>{STAGE_LABELS[report.stage]}</span>
          </div>

          {report.photoUrl && (
              <div className="citizen-detail-photo">
                <img className="citizen-report-photo" src={report.photoUrl} alt="Photo du signalement" />
              </div>
          )}

          <div className="citizen-detail-grid">
            <div>
              <span>Numéro de suivi</span>
              <strong>{report.id}</strong>
            </div>
            <div>
              <span>Date d’envoi</span>
              <strong>{formatDate(report.createdAt)}</strong>
            </div>
            <div>
              <span>Dernière mise à jour</span>
              <strong>{formatDate(report.updatedAt)}</strong>
            </div>
            <div>
              <span>Coordonnées</span>
              <strong>{report.latitude}, {report.longitude}</strong>
            </div>
          </div>
        </article>

        <Link to="/reports" className="citizen-text-link">Retour à mes signalements</Link>
      </section>
  );
}