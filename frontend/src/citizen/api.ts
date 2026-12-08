import { createHttpClient, json } from '../shared/http';
import type { SessionUser } from '../shared/session';
import type { CitizenReport, CitizenReportDetail, CollectionPoint, NewReport, Page } from './types';

const http = createHttpClient('/api/v1/citizen');

export const citizenApi = {
  register: (email: string, fullName: string, password: string) =>
      http.request<SessionUser>('/auth/register', json('POST', { email, fullName, password })),
  login: (email: string, password: string) => http.request<SessionUser>('/auth/login', json('POST', { email, password })),
  logout: () => http.request<void>('/auth/logout', { method: 'POST' }),
  me: () => http.request<SessionUser>('/auth/me'),
  setUnauthorizedHandler: http.setUnauthorizedHandler,
  eventsUrl: http.eventsUrl,

  myReports: (size = 100) => http.request<Page<CitizenReport>>(`/reports?size=${size}`),
  getReport: (id: string) => http.request<CitizenReportDetail>(`/reports/${id}`),
  createReport: (body: NewReport) => http.request<CitizenReport>('/reports', json('POST', body)),
  uploadPhoto: (id: string, file: File) => {
    const form = new FormData();
    form.append('file', file);
    return http.request<CitizenReport>(`/reports/${id}/photo`, { method: 'POST', body: form });
  },
  collectionPoints: () => http.request<CollectionPoint[]>('/collection-points'),
};
