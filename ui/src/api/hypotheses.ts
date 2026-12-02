import { apiCreateReturningId, apiFetch } from "@/lib/fetcher";
import type { Pageable } from "@/types/pagination";
import { pageableToParams, type PageHolder } from "@/types/pagination";
import type {
  HypothesisCreationRequest,
  HypothesisDetailed,
  HypothesisEvent,
  HypothesisFilter,
  HypothesisPatchRequest,
  HypothesisStatusRequest,
  HypothesisSummary,
} from "@/types/domain";

const BASE = "/api/hypotheses";

function filterToParams(f: HypothesisFilter | undefined): Record<string, string | number | boolean | undefined> {
  if (!f) return {};
  return {
    contextId: f.contextId,
    hostId: f.hostId,
    status: f.status && f.status.length > 0 ? f.status.join(",") : undefined,
    complexity: f.complexity,
    vulnerabilityId: f.vulnerabilityId,
    parent: f.parent,
    locked: f.locked,
  };
}

// The routes of a person. The agent has its own, scoped to its context.
export const hypothesesApi = {
  list: (filter?: HypothesisFilter, pageable?: Pageable) =>
    apiFetch<PageHolder<HypothesisSummary>>(BASE, {
      query: { ...filterToParams(filter), ...pageableToParams(pageable) },
    }),
  get: (id: number) => apiFetch<HypothesisDetailed>(`${BASE}/${id}`),
  events: (id: number, pageable?: Pageable) =>
    apiFetch<PageHolder<HypothesisEvent>>(`${BASE}/${id}/events`, {
      query: { ...pageableToParams(pageable) },
    }),
  create: (req: HypothesisCreationRequest) => apiCreateReturningId(BASE, req),
  patch: (id: number, req: HypothesisPatchRequest) =>
    apiFetch<void>(`${BASE}/${id}`, { method: "PATCH", body: req, responseType: "void" }),
  lock: (id: number) =>
    apiFetch<void>(`${BASE}/${id}/lock`, { method: "POST", responseType: "void" }),
  unlock: (id: number) =>
    apiFetch<void>(`${BASE}/${id}/unlock`, { method: "POST", responseType: "void" }),
  changeStatus: (id: number, req: HypothesisStatusRequest) =>
    apiFetch<void>(`${BASE}/${id}/status`, { method: "POST", body: req, responseType: "void" }),
};
