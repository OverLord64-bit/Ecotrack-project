// Citizen space types: only what the citizen submitted and how far the collection has got.
export type WasteCategory = 'HOUSEHOLD' | 'BULKY' | 'CONSTRUCTION' | 'OTHER';
export const WASTE_CATEGORIES: WasteCategory[] = ['HOUSEHOLD', 'BULKY', 'CONSTRUCTION', 'OTHER'];

/** RECEIVED -> SCHEDULED -> IN_PROGRESS -> COLLECTED, or CLOSED when no collection takes place. */
export type CitizenStage = 'RECEIVED' | 'SCHEDULED' | 'IN_PROGRESS' | 'COLLECTED' | 'CLOSED';

export interface CitizenReport {
  id: string;
  description: string;
  wasteCategory: WasteCategory;
  latitude: number;
  longitude: number;
  address?: string;
  photoUrl?: string;
  stage: CitizenStage;
  createdAt: string;
  updatedAt: string;
  collectedAt?: string;
}

export interface ProgressStep { stage: CitizenStage; reachedAt: string }

export interface CitizenReportDetail {
  report: CitizenReport;
  progress: ProgressStep[];
  collectionScheduledFor?: string;
}

export interface Page<T> { items: T[]; page: number; size: number; totalElements: number; totalPages: number }

export interface CitizenReportEvent { reportId: string; stage: CitizenStage; at: string }

export interface CollectionPoint {
  id: string; name: string; description?: string; latitude: number; longitude: number;
  address?: string; wasteTypes: WasteCategory[]; active: boolean;
}

export interface NewReport {
  description: string; wasteCategory: WasteCategory;
  latitude: number; longitude: number; address?: string;
}

export const STAGE_LABELS: Record<CitizenStage, string> = {
  RECEIVED: 'Reçu',
  SCHEDULED: 'Collecte planifiée',
  IN_PROGRESS: 'Collecte en cours',
  COLLECTED: 'Collecté',
  CLOSED: 'Clôturé',
};
