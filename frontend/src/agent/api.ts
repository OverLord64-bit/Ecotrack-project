import { createHttpClient, json } from '../shared/http';
import type { SessionUser } from '../shared/session';
import type { CollectionInfo, HistoryEntry, Page, Report, ReportStatus } from './types';

const http = createHttpClient('/api/v1/agent');

export const agentApi = {
  login: (username: string, password: string) => http.request<SessionUser>('/auth/login', json('POST', { username, password })),
  logout: () => http.request<void>('/auth/logout', { method: 'POST' }),
  me: () => http.request<SessionUser>('/auth/me'),
  setUnauthorizedHandler: http.setUnauthorizedHandler,
  eventsUrl: http.eventsUrl,

  listReports: (status?: ReportStatus, size = 100) =>
      http.request<Page<Report>>(`/reports?size=${size}${status ? `&status=${status}` : ''}`),
  getReport: (id: string) => http.request<Report>(`/reports/${id}`),
  history: (id: string) => http.request<HistoryEntry[]>(`/reports/${id}/history`),
  // report-service requires a future date and a priority; the agent UI plans the collection one hour ahead.
  validate: (id: string) => http.request<Report>(`/reports/${id}/validate`, json('POST', {
    scheduledFor: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
    priority: 'PRIORITY_NORMAL',
  })),
  reject: (id: string, comment: string) => http.request<Report>(`/reports/${id}/reject`, json('POST', { comment })),
  collection: (id: string) => http.request<CollectionInfo>(`/reports/${id}/collection`),
};
