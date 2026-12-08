import { useCallback, useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { agentApi as api } from '../api';
import type { CollectionInfo, Report, ReportEvent } from '../types';
import { useEventStream } from '../../shared/useEventStream';
import { ErrorBox, Loading } from '../../shared/Loading';
import { StatusBadge } from '../StatusBadge';

const STEPS = ['PLANNED', 'IN_PROGRESS', 'COMPLETED'] as const;
const STEP_LABELS: Record<(typeof STEPS)[number], string> = {
  PLANNED: 'Planifiée',
  IN_PROGRESS: 'En cours',
  COMPLETED: 'Terminée',
};

/** Live follow-up of one collection: updates arrive without refreshing the page. */
export function ReportPage() {
  const { id = '' } = useParams();
  const [report, setReport] = useState<Report>();
  const [collection, setCollection] = useState<CollectionInfo>();
  const [error, setError] = useState<unknown>();

  const load = useCallback(() => {
    api.getReport(id).then((r) => {
      setReport(r);
      if (r.collectionId) api.collection(id).then(setCollection).catch(() => undefined);
    }).catch(setError);
  }, [id]);
  useEffect(load, [load]);
  useEventStream<ReportEvent>(api.eventsUrl, (e) => { if (e.reportId === id) load(); });

  if (error) return <ErrorBox error={error} />;
  if (!report) return <Loading />;
  const current = collection ? STEPS.indexOf(collection.status) : -1;

  return (
      <div className="card">
        <h1>{report.description}</h1>
        <p>Signalement : <StatusBadge status={report.status} /></p>

        <h2>Collecte</h2>
        {collection ? (
            <ol className="steps">
              {STEPS.map((s, i) => <li key={s} className={i <= current ? 'done' : ''}>{STEP_LABELS[s]}</li>)}
            </ol>
        ) : <p className="muted">Aucune collecte planifiée pour le moment.</p>}

        <h2>Dossier municipal</h2>
        {report.transmissionStatus ? (
            <>
              <p><StatusBadge status={report.transmissionStatus} /> {report.transmissionReference && <>Référence : <strong>{report.transmissionReference}</strong></>}</p>
              {report.transmissionStatus === 'PENDING_TRANSMISSION' && (
                  <p className="muted">Les services municipaux sont momentanément injoignables ({report.transmissionAttempts} tentative(s)). Un nouvel envoi sera fait automatiquement.</p>
              )}
            </>
        ) : <p className="muted">Disponible une fois la collecte terminée.</p>}
      </div>
  );
}