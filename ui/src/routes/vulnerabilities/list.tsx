import * as React from "react";
import { Link, useNavigate } from "@tanstack/react-router";
import { Plus, Search, Trash2 } from "lucide-react";
import {
  useCreateVulnerability,
  useDeleteVulnerability,
  useVulnerabilities,
} from "@/hooks/useResources";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { DataTable } from "@/components/data-table/data-table";
import { Pagination } from "@/components/data-table/pagination";
import { Button } from "@/components/ui/button";
import { Input, Label } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ConfirmDialog } from "@/components/common/confirm-dialog";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";

export function VulnerabilitiesListRoute() {
  useSetTopBar([{ label: "Vulnerabilities" }]);
  const navigate = useNavigate();
  const { toast } = useToast();
  const [page, setPage] = React.useState(0);
  const [size, setSize] = React.useState(25);

  const [query, setQuery] = React.useState("");
  const [debouncedQuery, setDebouncedQuery] = React.useState("");
  React.useEffect(() => {
    const t = setTimeout(() => {
      setDebouncedQuery(query);
      setPage(0);
    }, 200);
    return () => clearTimeout(t);
  }, [query]);

  const { data, isLoading } = useVulnerabilities({
    query: debouncedQuery || undefined,
    pageable: { page, size },
  });
  const deleteMut = useDeleteVulnerability();
  const [createOpen, setCreateOpen] = React.useState(false);
  const [pendingDelete, setPendingDelete] = React.useState<number | null>(null);

  return (
    <PageContainer>
      <PageHeader
        title="Vulnerabilities"
        description="The vulnerability taxonomy referenced by routines and wordlists."
        actions={
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="h-3.5 w-3.5" />
            New vulnerability
          </Button>
        }
      />

      <div className="flex items-center gap-2 mb-3">
        <div className="relative flex-1 max-w-md">
          <Search className="absolute left-2 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted-foreground" />
          <Input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search vulnerabilities…"
            className="pl-8"
          />
        </div>
      </div>

      <div className="border border-border rounded-lg overflow-hidden">
        <DataTable
          data={data?.content ?? []}
          rowKey={(r) => r.id}
          isLoading={isLoading}
          emptyMessage="No vulnerabilities."
          onRowClick={(r) => navigate({ to: "/vulnerabilities/$id", params: { id: r.id } })}
          columns={[
            {
              key: "name",
              header: "Name",
              cell: (r) => (
                <Link
                  to="/vulnerabilities/$id"
                  params={{ id: r.id }}
                  className="font-medium hover:underline"
                >
                  {r.name}
                </Link>
              ),
            },
            {
              key: "key",
              header: "Key",
              cell: (r) => <span className="text-xs font-mono text-muted-foreground">{r.key}</span>,
            },
            {
              key: "id",
              header: "ID",
              width: "w-20",
              cell: (r) => (
                <span className="text-xs font-mono text-muted-foreground">#{r.id}</span>
              ),
            },
            {
              key: "actions",
              header: "",
              align: "right",
              cell: (r) => (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  data-stop-row-click
                  onClick={(e) => {
                    e.stopPropagation();
                    setPendingDelete(r.id);
                  }}
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </Button>
              ),
            },
          ]}
        />
        <Pagination
          page={page}
          size={size}
          total={data?.totalElements}
          onPageChange={setPage}
          onSizeChange={(s) => {
            setSize(s);
            setPage(0);
          }}
        />
      </div>

      <CreateVulnDialog open={createOpen} onOpenChange={setCreateOpen} />

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(o) => !o && setPendingDelete(null)}
        title="Delete vulnerability?"
        destructive
        confirmLabel="Delete"
        onConfirm={async () => {
          if (pendingDelete === null) return;
          try {
            await deleteMut.mutateAsync(pendingDelete);
            toast({ title: "Deleted", variant: "success" });
          } catch (e) {
            const msg = e instanceof ApiError ? e.message : "Delete failed";
            toast({ title: "Delete failed", description: msg, variant: "destructive" });
          }
        }}
      />
    </PageContainer>
  );
}

function CreateVulnDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const [name, setName] = React.useState("");
  const [vulnKey, setVulnKey] = React.useState("");
  const [parentId, setParentId] = React.useState<string>("");
  const createMut = useCreateVulnerability();
  const vulns = useVulnerabilities({ pageable: { page: 0, size: 200 } });
  const { toast } = useToast();

  React.useEffect(() => {
    if (open) {
      setName("");
      setVulnKey("");
      setParentId("");
    }
  }, [open]);

  async function submit() {
    if (!name.trim() || !vulnKey.trim()) return;
    try {
      await createMut.mutateAsync({
        name: name.trim(),
        key: vulnKey.trim(),
        parentId: parentId ? Number(parentId) : undefined,
      });
      toast({ title: "Created", variant: "success" });
      onOpenChange(false);
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Create failed";
      toast({ title: "Create failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>New vulnerability</DialogTitle>
        </DialogHeader>
        <div className="px-5 py-4 space-y-3">
          <div className="space-y-1.5">
            <Label>Name</Label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              autoFocus
              placeholder="SQL Injection"
            />
          </div>
          <div className="space-y-1.5">
            <Label>Key</Label>
            <Input
              value={vulnKey}
              onChange={(e) => setVulnKey(e.target.value)}
              placeholder="sql-injection"
              className="font-mono"
              maxLength={50}
            />
            <div className="text-[11px] text-muted-foreground">
              Lower-case letters and hyphens, at most 50. It cannot be changed later.
            </div>
          </div>
          <div className="space-y-1.5">
            <Label>Parent (optional)</Label>
            <Select value={parentId} onValueChange={setParentId}>
              <SelectTrigger>
                <SelectValue placeholder="—" />
              </SelectTrigger>
              <SelectContent>
                {vulns.data?.content.map((v) => (
                  <SelectItem key={v.id} value={String(v.id)}>
                    {v.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        <DialogFooter>
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <Button onClick={submit} disabled={!name.trim() || !vulnKey.trim() || createMut.isPending}>
            Create
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
