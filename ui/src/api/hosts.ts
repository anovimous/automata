import { ApiError, apiFetch } from "@/lib/fetcher";
import type { Pageable } from "@/types/pagination";
import { pageableToParams, type PageHolder } from "@/types/pagination";
import type {
  HostCreationRequest,
  HostDetailed,
  HostSummary,
  LoginGuide,
  LoginGuideRequest,
  PatchHostRequest,
} from "@/types/domain";

const BASE = "/api/hosts";

export const hostsApi = {
  /** Without `programId` the hosts of every program are searched. */
  list: (programId: number | undefined, query?: string, pageable?: Pageable) =>
    apiFetch<PageHolder<HostSummary>>(BASE, {
      query: { programId, query, ...pageableToParams(pageable) },
    }),
  get: (id: number) => apiFetch<HostDetailed>(`${BASE}/${id}`),
  create: (req: HostCreationRequest) =>
    apiFetch<void>(BASE, { method: "POST", body: req, responseType: "void" }),
  patch: (id: number, req: PatchHostRequest) =>
    apiFetch<void>(`${BASE}/${id}`, { method: "PATCH", body: req, responseType: "void" }),
  delete: (id: number) =>
    apiFetch<void>(`${BASE}/${id}`, { method: "DELETE", responseType: "void" }),

  // Login guide: at most one per host, a 404 means the host has none
  getLoginGuide: async (hostId: number): Promise<LoginGuide | null> => {
    try {
      return await apiFetch<LoginGuide>(`${BASE}/${hostId}/login-guide`);
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) return null;
      throw e;
    }
  },
  putLoginGuide: (hostId: number, req: LoginGuideRequest) =>
    apiFetch<void>(`${BASE}/${hostId}/login-guide`, {
      method: "PUT",
      body: req,
      responseType: "void",
    }),
  deleteLoginGuide: (hostId: number) =>
    apiFetch<void>(`${BASE}/${hostId}/login-guide`, { method: "DELETE", responseType: "void" }),
};
