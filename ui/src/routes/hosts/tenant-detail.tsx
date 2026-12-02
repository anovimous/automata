import * as React from "react";
import { useNavigate, useParams } from "@tanstack/react-router";
import { Plus, Save, Trash2, KeyRound } from "lucide-react";
import { useHost } from "@/hooks/useHosts";
import { useProgram } from "@/hooks/usePrograms";
import {
  useTenant,
  useDeleteTenant,
  usePatchTenant,
  usePutCredentials,
  usePutSession,
} from "@/hooks/useTenants";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input, Label } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { ConfirmDialog } from "@/components/common/confirm-dialog";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { formatDate } from "@/lib/utils";
import type {
  AuthNameValuePair,
  TenantCredentialsRequest,
  TenantSessionRequest,
} from "@/types/domain";

export function HostTenantDetailRoute() {
  const { programId, hostId, tenantId } = useParams({ strict: false }) as {
    programId: number;
    hostId: number;
    tenantId: number;
  };
  const navigate = useNavigate();
  const { toast } = useToast();

  const programQ = useProgram(programId);
  const hostQ = useHost(hostId);
  const tenantQ = useTenant(tenantId);
  const patchTenant = usePatchTenant();
  const deleteTenant = useDeleteTenant();
  const putCredentials = usePutCredentials();
  const putSession = usePutSession();

  const [deleteTenantOpen, setDeleteTenantOpen] = React.useState(false);
  const [name, setName] = React.useState("");
  const [email, setEmail] = React.useState("");

  React.useEffect(() => {
    if (tenantQ.data) {
      setName(tenantQ.data.name);
      setEmail(tenantQ.data.email ?? "");
    }
  }, [tenantQ.data]);

  useSetTopBar(
    [
      { label: "Programs", to: "/programs" },
      {
        label: programQ.data?.name ?? `#${programId}`,
        to: `/programs/${programId}` as string,
      },
      {
        label: hostQ.data?.host ?? `Host #${hostId}`,
        to: `/programs/${programId}/hosts/${hostId}` as string,
      },
      {
        label: "Tenants",
        to: `/programs/${programId}/hosts/${hostId}/tenants` as string,
      },
      { label: tenantQ.data?.name ?? `#${tenantId}` },
    ],
    null,
    [programQ.data?.name, hostQ.data?.host, tenantQ.data?.name, programId, hostId, tenantId],
  );

  async function saveTenant() {
    try {
      await patchTenant.mutateAsync({
        id: tenantId,
        req: {
          name: name.trim() || undefined,
          email: email.trim(),
        },
        hostId,
        programId,
      });
      toast({ title: "Tenant updated", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Update failed";
      toast({ title: "Update failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <PageContainer>
      <PageHeader
        title={tenantQ.data?.name ?? `Tenant #${tenantId}`}
        description={
          <span className="font-mono text-xs text-muted-foreground">
            on {hostQ.data?.host ?? `host #${hostId}`}
          </span>
        }
        actions={
          <Button
            variant="outline"
            size="icon"
            onClick={() => setDeleteTenantOpen(true)}
            aria-label="Delete tenant"
          >
            <Trash2 className="h-3.5 w-3.5" />
          </Button>
        }
      />

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <Card>
          <CardHeader>
            <CardTitle>Identity</CardTitle>
            <Button
              onClick={saveTenant}
              disabled={patchTenant.isPending || !name.trim() || !email.trim()}
              size="sm"
            >
              <Save className="h-3.5 w-3.5" />
              Save
            </Button>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="space-y-1.5">
              <Label htmlFor="t-name">Name</Label>
              <Input id="t-name" value={name} onChange={(e) => setName(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="t-email">Email</Label>
              <Input
                id="t-email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="alice@example.com"
              />
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <div className="flex items-center gap-2">
              <KeyRound className="h-3.5 w-3.5 text-muted-foreground" />
              <CardTitle>Credentials</CardTitle>
              {tenantQ.data?.credentials ? (
                <Badge variant="success">Set</Badge>
              ) : (
                <Badge variant="muted">Not set</Badge>
              )}
            </div>
          </CardHeader>
          <CardContent>
            <CredentialsEditor
              initialPassword={tenantQ.data?.credentials?.password ?? ""}
              initialTotpSeed={tenantQ.data?.credentials?.totpSeed ?? ""}
              onSave={(req) => putCredentials.mutateAsync({ tenantId, req, hostId, programId })}
            />
          </CardContent>
        </Card>

        <Card className="lg:col-span-2">
          <CardHeader>
            <div className="flex items-center gap-2">
              <KeyRound className="h-3.5 w-3.5 text-muted-foreground" />
              <CardTitle>Session</CardTitle>
              {tenantQ.data?.session ? (
                <Badge variant="success">Set</Badge>
              ) : (
                <Badge variant="muted">Not set</Badge>
              )}
            </div>
          </CardHeader>
          <CardContent>
            <SessionEditor
              session={tenantQ.data?.session ?? null}
              onSave={(req) => putSession.mutateAsync({ tenantId, req, hostId, programId })}
            />
          </CardContent>
        </Card>
      </div>

      <ConfirmDialog
        open={deleteTenantOpen}
        onOpenChange={setDeleteTenantOpen}
        title="Delete tenant?"
        destructive
        confirmLabel="Delete"
        onConfirm={async () => {
          try {
            await deleteTenant.mutateAsync({ id: tenantId, hostId, programId });
            toast({ title: "Tenant deleted", variant: "success" });
            navigate({
              to: "/programs/$programId/hosts/$hostId/tenants",
              params: { programId, hostId },
            });
          } catch (e) {
            const msg = e instanceof ApiError ? e.message : "Delete failed";
            toast({ title: "Delete failed", description: msg, variant: "destructive" });
          }
        }}
      />
    </PageContainer>
  );
}

// =============================================================================
// Credentials (what logs the account in) and session (what the jobs of the
// tenant send), each replaced as a whole. Nothing is masked.
// =============================================================================

// <input type="datetime-local"> wants "YYYY-MM-DDTHH:mm" in local time.
function toLocalInput(iso: string | null): string {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function CredentialsEditor({
  initialPassword,
  initialTotpSeed,
  onSave,
}: {
  initialPassword: string;
  initialTotpSeed: string;
  onSave: (req: TenantCredentialsRequest) => Promise<unknown>;
}) {
  const [password, setPassword] = React.useState(initialPassword);
  const [totpSeed, setTotpSeed] = React.useState(initialTotpSeed);
  const { toast } = useToast();

  React.useEffect(() => {
    setPassword(initialPassword);
    setTotpSeed(initialTotpSeed);
  }, [initialPassword, initialTotpSeed]);

  async function save() {
    try {
      await onSave({ password, totpSeed: totpSeed.trim() ? totpSeed.trim() : undefined });
      toast({ title: "Credentials saved", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Save failed";
      toast({ title: "Save failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <div className="space-y-3">
      <div className="space-y-1.5">
        <Label htmlFor="c-password">Password</Label>
        <Input
          id="c-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          className="font-mono"
        />
      </div>
      <div className="space-y-1.5">
        <Label htmlFor="c-totp">TOTP seed</Label>
        <Input
          id="c-totp"
          value={totpSeed}
          onChange={(e) => setTotpSeed(e.target.value)}
          placeholder="optional"
          className="font-mono"
        />
      </div>
      <div className="flex justify-end">
        <Button onClick={save} size="sm" disabled={!password.trim()}>
          <Save className="h-3.5 w-3.5" />
          Save
        </Button>
      </div>
    </div>
  );
}

function SessionEditor({
  session,
  onSave,
}: {
  session: {
    headers?: AuthNameValuePair[] | null;
    cookies?: AuthNameValuePair[] | null;
    queryParameters?: AuthNameValuePair[] | null;
    lifeTimeInSeconds?: string | null;
    populatedAt?: string | null;
  } | null;
  onSave: (req: TenantSessionRequest) => Promise<unknown>;
}) {
  const [headers, setHeaders] = React.useState<AuthNameValuePair[]>(session?.headers ?? []);
  const [cookies, setCookies] = React.useState<AuthNameValuePair[]>(session?.cookies ?? []);
  const [queryParameters, setQueryParameters] = React.useState<AuthNameValuePair[]>(
    session?.queryParameters ?? [],
  );
  const [expiry, setExpiry] = React.useState(toLocalInput(session?.lifeTimeInSeconds ?? null));
  const [populated, setPopulated] = React.useState(toLocalInput(session?.populatedAt ?? null));
  const { toast } = useToast();

  React.useEffect(() => {
    setHeaders(session?.headers ?? []);
    setCookies(session?.cookies ?? []);
    setQueryParameters(session?.queryParameters ?? []);
    setExpiry(toLocalInput(session?.lifeTimeInSeconds ?? null));
    setPopulated(toLocalInput(session?.populatedAt ?? null));
  }, [session]);

  const noLists = headers.length + cookies.length + queryParameters.length === 0;

  async function save() {
    try {
      await onSave({
        headers,
        cookies,
        queryParameters,
        // the backend names this lifeTimeInSeconds but stores an Instant
        lifeTimeInSeconds: expiry ? new Date(expiry).toISOString() : undefined,
        populatedAt: new Date(populated).toISOString(),
      });
      toast({ title: "Session saved", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Save failed";
      toast({ title: "Save failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <KvList title="Headers" items={headers} onChange={setHeaders} />
        <KvList title="Cookies" items={cookies} onChange={setCookies} />
        <KvList title="Query params" items={queryParameters} onChange={setQueryParameters} />
      </div>
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <div className="space-y-1.5">
          <Label>Populated at</Label>
          <Input
            type="datetime-local"
            value={populated}
            onChange={(e) => setPopulated(e.target.value)}
          />
          {session?.populatedAt && (
            <div className="text-[11px] text-muted-foreground">
              Stored {formatDate(session.populatedAt)}
            </div>
          )}
        </div>
        <div className="space-y-1.5">
          <Label>Valid until</Label>
          <Input
            type="datetime-local"
            value={expiry}
            onChange={(e) => setExpiry(e.target.value)}
          />
        </div>
      </div>
      <div className="flex items-center justify-end gap-3">
        {(noLists || !populated) && (
          <span className="text-[11px] text-muted-foreground">
            Needs a populated time and at least one header, cookie or query parameter.
          </span>
        )}
        <Button onClick={save} size="sm" disabled={noLists || !populated}>
          <Save className="h-3.5 w-3.5" />
          Save
        </Button>
      </div>
    </div>
  );
}

function KvList({
  title,
  items,
  onChange,
}: {
  title: string;
  items: AuthNameValuePair[];
  onChange: (next: AuthNameValuePair[]) => void;
}) {
  return (
    <div>
      <div className="flex items-center justify-between mb-1.5">
        <Label>{title}</Label>
        <Button
          variant="ghost"
          size="sm"
          onClick={() => onChange([...items, { key: "", value: "" }])}
          className="text-xs"
        >
          <Plus className="h-3 w-3" />
          Add
        </Button>
      </div>
      <div className="space-y-1.5">
        {items.length === 0 && (
          <div className="text-xs text-muted-foreground">None</div>
        )}
        {items.map((item, i) => (
          <div key={i} className="flex items-center gap-2">
            <Input
              value={item.key}
              onChange={(e) => {
                const next = [...items];
                next[i] = { ...next[i], key: e.target.value };
                onChange(next);
              }}
              placeholder="key"
              className="font-mono"
            />
            <Input
              value={item.value}
              onChange={(e) => {
                const next = [...items];
                next[i] = { ...next[i], value: e.target.value };
                onChange(next);
              }}
              placeholder="value"
              className="font-mono"
            />
            <Button
              variant="ghost"
              size="icon-sm"
              onClick={() => onChange(items.filter((_, ix) => ix !== i))}
              aria-label="Remove"
            >
              <Trash2 className="h-3.5 w-3.5" />
            </Button>
          </div>
        ))}
      </div>
    </div>
  );
}
