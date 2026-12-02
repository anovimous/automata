import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { hypothesesApi } from "@/api";
import type { Pageable } from "@/types/pagination";
import type {
  HypothesisCreationRequest,
  HypothesisFilter,
  HypothesisPatchRequest,
  HypothesisStatusRequest,
} from "@/types/domain";

export const hypothesesKeys = {
  all: ["hypotheses"] as const,
  list: (filter: HypothesisFilter | undefined, pageable: Pageable | undefined) =>
    ["hypotheses", "list", { filter, pageable }] as const,
  detail: (id: number) => ["hypotheses", "detail", id] as const,
  events: (id: number, pageable: Pageable | undefined) =>
    ["hypotheses", "events", id, { pageable }] as const,
};

export function useHypotheses(filter?: HypothesisFilter, pageable?: Pageable) {
  return useQuery({
    queryKey: hypothesesKeys.list(filter, pageable),
    queryFn: () => hypothesesApi.list(filter, pageable),
  });
}

export function useHypothesis(id: number | null | undefined) {
  return useQuery({
    enabled: id !== null && id !== undefined,
    queryKey: hypothesesKeys.detail(id ?? -1),
    queryFn: () => hypothesesApi.get(id as number),
  });
}

export function useHypothesisEvents(id: number | null | undefined, pageable?: Pageable) {
  return useQuery({
    enabled: id !== null && id !== undefined,
    queryKey: hypothesesKeys.events(id ?? -1, pageable),
    queryFn: () => hypothesesApi.events(id as number, pageable),
  });
}

// Every change can add a line to the history and moves the lists, so they are all refetched
export function useCreateHypothesis() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (req: HypothesisCreationRequest) => hypothesesApi.create(req),
    onSuccess: () => qc.invalidateQueries({ queryKey: hypothesesKeys.all }),
  });
}

export function usePatchHypothesis() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, req }: { id: number; req: HypothesisPatchRequest }) =>
      hypothesesApi.patch(id, req),
    onSuccess: () => qc.invalidateQueries({ queryKey: hypothesesKeys.all }),
  });
}

export function useSetHypothesisLock() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, locked }: { id: number; locked: boolean }) =>
      locked ? hypothesesApi.lock(id) : hypothesesApi.unlock(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: hypothesesKeys.all }),
  });
}

export function useChangeHypothesisStatus() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, req }: { id: number; req: HypothesisStatusRequest }) =>
      hypothesesApi.changeStatus(id, req),
    onSuccess: () => qc.invalidateQueries({ queryKey: hypothesesKeys.all }),
  });
}
