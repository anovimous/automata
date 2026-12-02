import * as React from "react";
import { useNavigate, useSearch } from "@tanstack/react-router";
import { Plus, Trash2 } from "lucide-react";
import { useCreateIntel, useDeleteIntel, useIntel, useOtherContextsIntel } from "@/hooks/useIntel";
import { useAgentContexts } from "@/hooks/useAgentContexts";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Label, Textarea } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Pagination } from "@/components/data-table/pagination";
import { ConfirmDialog } from "@/components/common/confirm-dialog";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { relativeTime } from "@/lib/utils";
import type { Intel } from "@/types/domain";

export interface IntelSearch {
  contextId?: number;
  page?: number;
  otherPage?: number;
  size?: number;
}

const MAX_CONTENT = 250;

export function IntelListRoute() {
  useSetTopBar([{ label: "Intel" }]);
  const navigate = useNavigate();
  const { toast } = useToast();
  const search = useSearch({ strict: false }) as IntelSearch;

  const contextId = search.contextId;
  const page = search.page ?? 0;
  const otherPage = search.otherPage ?? 0;
  const size = search.size ?? 20;

  const contexts = useAgentContexts(undefined, { page: 0, size: 200 });
  const own = useIntel(contextId, { page, size });
  const other = useOtherContextsIntel(contextId, { page: otherPage, size });
  const createMut = useCreateIntel();
  const deleteMut = useDeleteIntel();

  const [content, setContent] = React.useState("");
  const [toDelete, setToDelete] = React.useState<Intel | null>(null);

  function update(patch: Partial<IntelSearch>) {
    navigate({ to: "/intel", search: { ...search, ...patch } as never });
  }

  async function add() {
    if (!contextId || !content.trim() || content.length > MAX_CONTENT) return;
    try {
      await createMut.mutateAsync({ contextId, content: content.trim() });
      setContent("");
      toast({ title: "Intel added", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Create failed";
      toast({ title: "Create failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <PageContainer>
      <PageHeader
        title="Intel"
        description="Short facts about the target that the agents of a context write down, and that you can add or delete."
      />

      <div className="mb-4 max-w-sm space-y-1.5">
        <Label>Agent context</Label>
        <Select
          value={contextId ? String(contextId) : undefined}
          onValueChange={(v) => update({ contextId: Number(v), page: 0, otherPage: 0 })}
        >
          <SelectTrigger>
            <SelectValue placeholder="Pick a context" />
          </SelectTrigger>
          <SelectContent>
            {contexts.data?.content.map((c) => (
              <SelectItem key={c.id} value={String(c.id)}>
                {c.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      {!contextId ? (
        <div className="text-xs text-muted-foreground">Pick a context to see its intel.</div>
      ) : (
        <div className="grid grid-cols-1 xl:grid-cols-2 gap-4">
          <Card>
            <CardHeader>
              <CardTitle>This context</CardTitle>
              <Badge variant="muted">{own.data?.totalElements ?? 0}</Badge>
            </CardHeader>
            <CardContent className="space-y-3">
              <div className="space-y-1.5">
                <Label>
                  New intel{" "}
                  <span className="text-muted-foreground font-normal">
                    {content.length}/{MAX_CONTENT}
                  </span>
                </Label>
                <Textarea
                  value={content}
                  onChange={(e) => setContent(e.target.value)}
                  rows={2}
                  placeholder="One short fact about the target"
                />
                <Button
                  size="sm"
                  onClick={add}
                  disabled={
                    createMut.isPending || !content.trim() || content.length > MAX_CONTENT
                  }
                >
                  <Plus className="h-3.5 w-3.5" />
                  Add
                </Button>
              </div>
              <IntelList
                items={own.data?.content}
                loading={own.isLoading}
                empty="This context has no intel yet."
                onDelete={setToDelete}
              />
              <Pagination
                page={page}
                size={size}
                total={own.data?.totalElements}
                onPageChange={(p) => update({ page: p })}
                onSizeChange={(s) => update({ size: s, page: 0, otherPage: 0 })}
              />
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle>Other contexts of the same host</CardTitle>
              <Badge variant="muted">{other.data?.totalElements ?? 0}</Badge>
            </CardHeader>
            <CardContent className="space-y-3">
              <div className="text-[11px] text-muted-foreground">
                Read only. These facts belong to other contexts of this host, not to this one.
              </div>
              <IntelList
                items={other.data?.content}
                loading={other.isLoading}
                empty="The other contexts of this host have no intel."
              />
              <Pagination
                page={otherPage}
                size={size}
                total={other.data?.totalElements}
                onPageChange={(p) => update({ otherPage: p })}
                onSizeChange={(s) => update({ size: s, page: 0, otherPage: 0 })}
              />
            </CardContent>
          </Card>
        </div>
      )}

      <ConfirmDialog
        open={!!toDelete}
        onOpenChange={(o) => !o && setToDelete(null)}
        title="Delete this intel?"
        description={toDelete?.content}
        destructive
        confirmLabel="Delete"
        onConfirm={async () => {
          if (!toDelete) return;
          try {
            await deleteMut.mutateAsync(toDelete.id);
            toast({ title: "Intel deleted", variant: "success" });
          } catch (e) {
            const msg = e instanceof ApiError ? e.message : "Delete failed";
            toast({ title: "Delete failed", description: msg, variant: "destructive" });
          }
          setToDelete(null);
        }}
      />
    </PageContainer>
  );
}

function IntelList({
  items,
  loading,
  empty,
  onDelete,
}: {
  items: Intel[] | undefined;
  loading: boolean;
  empty: string;
  onDelete?: (i: Intel) => void;
}) {
  if (loading) return <div className="text-xs text-muted-foreground">Loading…</div>;
  if (!items || items.length === 0)
    return <div className="text-xs text-muted-foreground">{empty}</div>;
  return (
    <ul className="divide-y divide-border">
      {items.map((i) => (
        <li key={i.id} className="py-2 flex items-start gap-3">
          <div className="min-w-0 flex-1">
            <div className="text-sm whitespace-pre-wrap break-words">{i.content}</div>
            <div className="mt-1 flex items-center gap-2 text-[11px] text-muted-foreground">
              <Badge variant={i.issuer === "HUMAN" ? "accent" : "muted"}>
                {i.issuer.toLowerCase().replace(/_/g, " ")}
              </Badge>
              <span>{relativeTime(i.creationDate)}</span>
            </div>
          </div>
          {onDelete && (
            <Button
              variant="ghost"
              size="icon"
              aria-label="Delete intel"
              onClick={() => onDelete(i)}
            >
              <Trash2 className="h-3.5 w-3.5" />
            </Button>
          )}
        </li>
      ))}
    </ul>
  );
}
