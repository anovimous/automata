import { apiCreateReturningId, apiFetch } from "@/lib/fetcher";
import type { Pageable } from "@/types/pagination";
import { pageableToParams, type PageHolder } from "@/types/pagination";
import type { Intel, IntelCreationRequest } from "@/types/domain";

const BASE = "/api/intel";

// The routes of a person: both lists need the context, the agent has its own scoped routes.
export const intelApi = {
  list: (contextId: number, pageable?: Pageable) =>
    apiFetch<PageHolder<Intel>>(BASE, { query: { contextId, ...pageableToParams(pageable) } }),
  listOtherContexts: (contextId: number, pageable?: Pageable) =>
    apiFetch<PageHolder<Intel>>(`${BASE}/other-contexts`, {
      query: { contextId, ...pageableToParams(pageable) },
    }),
  create: (req: IntelCreationRequest) => apiCreateReturningId(BASE, req),
  delete: (id: number) => apiFetch<void>(`${BASE}/${id}`, { method: "DELETE", responseType: "void" }),
};
