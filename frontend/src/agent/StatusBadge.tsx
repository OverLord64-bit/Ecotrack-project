import type { TransmissionStatus, ReportStatus } from './types';

const LABELS: Record<string, string> = {
  SUBMITTED: 'Nouveau',
  PENDING_PLANNING: 'En attente de planification',
  PLANNED: 'Planifié',
  IN_PROGRESS: 'En cours',
  RESOLVED: 'Collecté',
  REJECTED: 'Rejeté',
  COMPLETED: 'Terminée',
  PENDING_TRANSMISSION: 'En attente d’envoi',
  TRANSMITTED: 'Envoyé',
  REFUSED: 'Refusé',
};

export function StatusBadge({ status }: { status: ReportStatus | TransmissionStatus | string }) {
  return <span className={`badge badge-${status}`}>{LABELS[status] ?? 'Inconnu'}</span>;
}