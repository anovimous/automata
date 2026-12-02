import { apiFetch } from "@/lib/fetcher";
import type { Pageable } from "@/types/pagination";
import { pageableToParams, type PageHolder } from "@/types/pagination";
import type {
  TenantCreationRequest,
  TenantCredentialsRequest,
  TenantDetailed,
  TenantPatchRequest,
  TenantSessionRequest,
  TenantSummary,
} from "@/types/domain";

const BASE = "/api/tenants";

export const tenantsApi = {
  list: (hostId: number, pageable?: Pageable) =>
    apiFetch<PageHolder<TenantSummary>>(BASE, {
      query: { hostId, ...pageableToParams(pageable) },
    }),
  get: (id: number) => apiFetch<TenantDetailed>(`${BASE}/${id}`),
  create: (req: TenantCreationRequest) =>
    apiFetch<void>(BASE, { method: "POST", body: req, responseType: "void" }),
  patch: (id: number, req: TenantPatchRequest) =>
    apiFetch<void>(`${BASE}/${id}`, { method: "PATCH", body: req, responseType: "void" }),
  delete: (id: number) =>
    apiFetch<void>(`${BASE}/${id}`, { method: "DELETE", responseType: "void" }),

  // Credentials and session: each is replaced as a whole, there is no delete
  putCredentials: (tenantId: number, req: TenantCredentialsRequest) =>
    apiFetch<void>(`${BASE}/${tenantId}/credentials`, {
      method: "PUT",
      body: req,
      responseType: "void",
    }),
  putSession: (tenantId: number, req: TenantSessionRequest) =>
    apiFetch<void>(`${BASE}/${tenantId}/session`, {
      method: "PUT",
      body: req,
      responseType: "void",
    }),
};
