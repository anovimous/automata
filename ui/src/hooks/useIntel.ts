import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { intelApi } from "@/api";
import { recordActivity } from "@/lib/activity";
import type { Pageable } from "@/types/pagination";
import type { IntelCreationRequest } from "@/types/domain";

export const intelKeys = {
  all: ["intel"] as const,
  own: (contextId: number, pageable: Pageable | undefined) =>
    ["intel", "own", contextId, { pageable }] as const,
  other: (contextId: number, pageable: Pageable | undefined) =>
    ["intel", "other", contextId, { pageable }] as const,
};

export function useIntel(contextId: number | null | undefined, pageable?: Pageable) {
  return useQuery({
    enabled: contextId !== null && contextId !== undefined,
    queryKey: intelKeys.own(contextId ?? -1, pageable),
    queryFn: () => intelApi.list(contextId as number, pageable),
  });
}

export function useOtherContextsIntel(contextId: number | null | undefined, pageable?: Pageable) {
  return useQuery({
    enabled: contextId !== null && contextId !== undefined,
    queryKey: intelKeys.other(contextId ?? -1, pageable),
    queryFn: () => intelApi.listOtherContexts(contextId as number, pageable),
  });
}

export function useCreateIntel() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (req: IntelCreationRequest) => intelApi.create(req),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: intelKeys.all });
      recordActivity({ kind: "create-intel" });
    },
  });
}

export function useDeleteIntel() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => intelApi.delete(id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: intelKeys.all });
      recordActivity({ kind: "delete-intel" });
    },
  });
}
