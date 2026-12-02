import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { tenantsApi } from "@/api";
import { recordActivity } from "@/lib/activity";
import type { Pageable } from "@/types/pagination";
import type {
  TenantCreationRequest,
  TenantCredentialsRequest,
  TenantPatchRequest,
  TenantSessionRequest,
} from "@/types/domain";

export const tenantsKeys = {
  all: ["tenants"] as const,
  list: (hostId: number, pageable?: Pageable) =>
    ["tenants", "list", { hostId, pageable }] as const,
  detail: (id: number) => ["tenants", "detail", id] as const,
};

export function useTenants(hostId: number | null | undefined, pageable?: Pageable) {
  return useQuery({
    enabled: hostId !== null && hostId !== undefined,
    queryKey: tenantsKeys.list(hostId ?? -1, pageable),
    queryFn: () => tenantsApi.list(hostId as number, pageable),
  });
}

export function useTenant(id: number | null | undefined) {
  return useQuery({
    enabled: id !== null && id !== undefined,
    queryKey: tenantsKeys.detail(id ?? -1),
    queryFn: () => tenantsApi.get(id as number),
  });
}

export function useCreateTenant() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (req: TenantCreationRequest & { programId?: number; hostName?: string }) =>
      tenantsApi.create({ name: req.name, email: req.email, hostId: req.hostId }),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: tenantsKeys.all });
      recordActivity({
        kind: "create-tenant",
        hostId: vars.hostId,
        programId: vars.programId,
        hostName: vars.hostName,
      });
    },
  });
}

export function usePatchTenant() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      id,
      req,
    }: {
      id: number;
      req: TenantPatchRequest;
      hostId?: number;
      programId?: number;
    }) => tenantsApi.patch(id, req),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: tenantsKeys.all });
      recordActivity({
        kind: "patch-tenant",
        hostId: vars.hostId,
        programId: vars.programId,
      });
    },
  });
}

export function useDeleteTenant() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id }: { id: number; hostId?: number; programId?: number }) =>
      tenantsApi.delete(id),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: tenantsKeys.all });
      recordActivity({
        kind: "delete-tenant",
        hostId: vars.hostId,
        programId: vars.programId,
      });
    },
  });
}

export function usePutCredentials() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      tenantId,
      req,
    }: {
      tenantId: number;
      req: TenantCredentialsRequest;
      hostId?: number;
      programId?: number;
    }) => tenantsApi.putCredentials(tenantId, req),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: tenantsKeys.detail(vars.tenantId) });
      recordActivity({
        kind: "set-tenant-credentials",
        hostId: vars.hostId,
        programId: vars.programId,
      });
    },
  });
}

export function usePutSession() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({
      tenantId,
      req,
    }: {
      tenantId: number;
      req: TenantSessionRequest;
      hostId?: number;
      programId?: number;
    }) => tenantsApi.putSession(tenantId, req),
    onSuccess: (_, vars) => {
      qc.invalidateQueries({ queryKey: tenantsKeys.detail(vars.tenantId) });
      recordActivity({
        kind: "set-tenant-session",
        hostId: vars.hostId,
        programId: vars.programId,
      });
    },
  });
}
