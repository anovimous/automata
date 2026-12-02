import { apiFetch } from "@/lib/fetcher";
import type { Pageable } from "@/types/pagination";
import { pageableToParams, type PageHolder } from "@/types/pagination";
import type { Ticket, TicketAnswerRequest, TicketFilter } from "@/types/domain";

const BASE = "/api/tickets";

function filterToParams(f: TicketFilter | undefined): Record<string, string | number | undefined> {
  if (!f) return {};
  return {
    contextId: f.contextId,
    status: f.status && f.status.length > 0 ? f.status.join(",") : undefined,
    type: f.type,
    hypothesisId: f.hypothesisId,
    answer: f.answer && f.answer.length > 0 ? f.answer.join(",") : undefined,
  };
}

// The routes of a person: a person answers or withdraws a ticket but never creates one.
export const ticketsApi = {
  list: (filter?: TicketFilter, pageable?: Pageable) =>
    apiFetch<PageHolder<Ticket>>(BASE, {
      query: { ...filterToParams(filter), ...pageableToParams(pageable) },
    }),
  get: (id: number) => apiFetch<Ticket>(`${BASE}/${id}`),
  answer: (id: number, req: TicketAnswerRequest) =>
    apiFetch<void>(`${BASE}/${id}/answer`, { method: "POST", body: req, responseType: "void" }),
  withdraw: (id: number) =>
    apiFetch<void>(`${BASE}/${id}/withdraw`, { method: "POST", responseType: "void" }),
};
