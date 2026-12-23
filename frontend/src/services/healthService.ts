import { apiClient } from './apiClient';
import type { HealthResponse } from '../types/health';

export async function checkBackendHealth(): Promise<HealthResponse> {
  const { data } = await apiClient.get<HealthResponse>('/api/health');
  return data;
}
