import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { agentApi as api } from '../api';
import { CATEGORY_LABELS, type Report } from '../types';
import { useEventStream } from '../../shared/useEventStream';
import { Empty, ErrorBox, Loading } from '../../shared/Loading';
import { StatusBadge } from '../StatusBadge';

export function DashboardPage() {
  const [reports, setReports] = useState<Report[]>();
  const [error, setError] = useState<unknown>();
  const [actionError, setActionError] = useState<unknown>();

  const load = useCallback(() => { api.listReports().then((p) => setReports(p.items)).catch(setError); }, []);
  useEffect(load, [load]);
  useEventStream(api.eventsUrl, () => load());

  async function validate(id: string) {
    setActionError(undefined);
    try { await api.validate(id); load(); } catch (e) { setActionError(e); }
  }
  async function reject(id: string) {
    const comment = window.prompt('Motif du rejet ?');
    if (!comment) return;
    setActionError(undefined);
    try { await api.reject(id, comment); load(); } catch (e) { setActionError(e); }
  }

  if (error) return <ErrorBox error={error} />;
  if (!reports) return <Loading />;

  const toValidate = reports.filter((r) => r.status === 'SUBMITTED' || r.status === 'PENDING_PLANNING');
  const followed = reports.filter((r) => ['PLANNED', 'IN_PROGRESS', 'RESOLVED'].includes(r.status));

  return (
      <>
        <ErrorBox error={actionError} />
        <div className="card">
          <h1>Signalements à valider</h1>
          {toValidate.length === 0 ? <Empty>Aucun signalement à valider.</Empty> : (
              <table>
                <thead><tr><th>Catégorie</th><th>Description</th><th>État</th><th /></tr></thead>
                <tbody>
                {toValidate.map((r) => (
                    <tr key={r.id}>
                      <td>{CATEGORY_LABELS[r.wasteCategory] ?? 'Autres déchets'}</td>
                      <td>{r.description}</td>
                      <td><StatusBadge status={r.status} /></td>
                      <td className="actions">
                        <button onClick={() => validate(r.id)}>Valider et planifier</button>
                        <button className="secondary" onClick={() => reject(r.id)}>Rejeter</button>
                      </td>
                    </tr>
                ))}
                </tbody>
              </table>
          )}
        </div>
        <div className="card">
          <h1>Collectes et dossiers municipaux</h1>
          {followed.length === 0 ? <Empty>Aucune collecte pour le moment.</Empty> : (
              <table>
                <thead><tr><th>Description</th><th>Signalement</th><th>Dossier municipal</th></tr></thead>
                <tbody>
                {followed.map((r) => (
                    <tr key={r.id}>
                      <td><Link to={`/reports/${r.id}`}>{r.description}</Link></td>
                      <td><StatusBadge status={r.status} /></td>
                      <td>{r.transmissionStatus ? <><StatusBadge status={r.transmissionStatus} /> {r.transmissionReference}</> : <span className="muted">—</span>}</td>
                    </tr>
                ))}
                </tbody>
              </table>
          )}
        </div>
      </>
  );
}