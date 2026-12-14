const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "/api/v1";

export interface HealthStatus {
  service: string;
  status: string;
  database: string;
  pgvector: boolean;
  timestamp: string;
}

export async function fetchHealth(): Promise<HealthStatus> {
  const res = await fetch(`${API_BASE}/health`);
  if (!res.ok) {
    throw new Error(`Health check failed: ${res.status}`);
  }
  return res.json();
}
