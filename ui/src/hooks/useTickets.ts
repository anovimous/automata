import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ticketsApi } from "@/api";
import { recordActivity } from "@/lib/activity";
import type { Pageable } from "@/types/pagination";
import type { TicketAnswerRequest, TicketFilter } from "@/types/domain";

export const ticketsKeys = {
  all: ["tickets"] as const,
  list: (filter: TicketFilter | undefined, pageable: Pageable | undefined) =>
    ["tickets", "list", { filter, pageable }] as const,
  detail: (id: number) => ["tickets", "detail", id] as const,
  waiting: ["tickets", "waiting-count"] as const,
};

export function useTickets(filter?: TicketFilter, pageable?: Pageable) {
  return useQuery({
    queryKey: ticketsKeys.list(filter, pageable),
    queryFn: () => ticketsApi.list(filter, pageable),
  });
}

export function useTicket(id: number | null | undefined) {
  return useQuery({
    enabled: id !== null && id !== undefined,
    queryKey: ticketsKeys.detail(id ?? -1),
    queryFn: () => ticketsApi.get(id as number),
  });
}

/** The number of waiting tickets, from the list route (no route of its own), refetched every minute. */
export function useWaitingTicketCount() {
  return useQuery({
    queryKey: ticketsKeys.waiting,
    queryFn: async () =>
      (await ticketsApi.list({ status: ["WAITING"] }, { page: 0, size: 1 })).totalElements ?? 0,
    refetchInterval: 60_000,
  });
}

// An answer or a withdrawal can also move the hypothesis of the ticket, so both lists are refetched
export function useAnswerTicket() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, req }: { id: number; req: TicketAnswerRequest }) =>
      ticketsApi.answer(id, req),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ticketsKeys.all });
      qc.invalidateQueries({ queryKey: ["hypotheses"] });
      recordActivity({ kind: "answer-ticket" });
    },
  });
}

export function useWithdrawTicket() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => ticketsApi.withdraw(id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ticketsKeys.all });
      qc.invalidateQueries({ queryKey: ["hypotheses"] });
      recordActivity({ kind: "withdraw-ticket" });
    },
  });
}
