import * as React from "react";
import { Link, useNavigate, useSearch } from "@tanstack/react-router";
import { Plus, X } from "lucide-react";
import { useHypotheses } from "@/hooks/useHypotheses";
import { useAgentContexts } from "@/hooks/useAgentContexts";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { DataTable } from "@/components/data-table/data-table";
import { Pagination } from "@/components/data-table/pagination";
import { Button } from "@/components/ui/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  ComplexityPill,
  HypothesisStatusPill,
  LockedMark,
} from "@/components/hypothesis/pills";
import { CreateHypothesisDialog } from "@/components/hypothesis/create-hypothesis-dialog";
import { relativeTime, truncate } from "@/lib/utils";
import type { HypothesisComplexity, HypothesisFilter, HypothesisStatus } from "@/types/domain";

export interface HypothesesSearch {
  page?: number;
  size?: number;
  contextId?: number;
  status?: string;
  complexity?: string;
  locked?: string;
  create?: boolean;
}

const ANY = "__any__";

function score(value: number | null | undefined): string {
  return value == null ? "—" : value.toFixed(1);
}

export function HypothesesListRoute() {
  useSetTopBar([{ label: "Hypotheses" }]);
  const navigate = useNavigate();
  const search = useSearch({ strict: false }) as HypothesesSearch;

  const page = search.page ?? 0;
  const size = search.size ?? 25;

  const filter: HypothesisFilter = {
    contextId: search.contextId,
    status: search.status ? [search.status as HypothesisStatus] : undefined,
    complexity: (search.complexity as HypothesisComplexity) || undefined,
    locked: search.locked === undefined ? undefined : search.locked === "true",
  };

  const { data, isLoading } = useHypotheses(filter, {
    page,
    size,
    sort: ["creationDate,desc"],
  });
  const contexts = useAgentContexts(undefined, { page: 0, size: 200 });
  const contextName = (id: number) =>
    contexts.data?.content.find((c) => c.id === id)?.name ?? `#${id}`;

  const [createOpen, setCreateOpen] = React.useState(!!search.create);

  function update(patch: Partial<HypothesesSearch>) {
    navigate({ to: "/hypotheses", search: { ...search, create: undefined, ...patch } as never });
  }

  return (
    <PageContainer>
      <PageHeader
        title="Hypotheses"
        description="The ideas under test: one thesis on some requests for some vulnerability classes."
        actions={
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="h-3.5 w-3.5" />
            New hypothesis
          </Button>
        }
      />

      <div className="flex flex-wrap items-center gap-2 mb-3">
        <FilterSelect
          value={search.contextId ? String(search.contextId) : undefined}
          placeholder="Context"
          options={(contexts.data?.content ?? []).map((c) => [String(c.id), c.name])}
          onChange={(v) => update({ contextId: v ? Number(v) : undefined, page: 0 })}
        />
        <FilterSelect
          value={search.status}
          placeholder="Status"
          options={[
            ["OPEN", "Open"],
            ["IN_TEST", "In test"],
            ["PARKED", "Parked"],
            ["ABANDONED", "Abandoned"],
            ["KILLED", "Killed"],
            ["CONCLUDED", "Concluded"],
          ]}
          onChange={(v) => update({ status: v, page: 0 })}
        />
        <FilterSelect
          value={search.complexity}
          placeholder="Complexity"
          options={[
            ["SIMPLE", "Simple"],
            ["COMPLEX", "Complex"],
            ["EXTREME", "Extreme"],
          ]}
          onChange={(v) => update({ complexity: v, page: 0 })}
        />
        <FilterSelect
          value={search.locked}
          placeholder="Lock"
          options={[
            ["true", "Locked"],
            ["false", "Unlocked"],
          ]}
          onChange={(v) => update({ locked: v, page: 0 })}
        />
        {(search.contextId || search.status || search.complexity || search.locked) && (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => navigate({ to: "/hypotheses", search: {} as never })}
          >
            <X className="h-3 w-3" />
            Clear
          </Button>
        )}
      </div>

      <div className="border border-border rounded-lg overflow-hidden">
        <DataTable
          data={data?.content ?? []}
          rowKey={(r) => r.id}
          isLoading={isLoading}
          emptyMessage="No hypotheses match these filters."
          onRowClick={(r) =>
            navigate({ to: "/hypotheses/$hypothesisId", params: { hypothesisId: r.id } })
          }
          columns={[
            {
              key: "thesis",
              header: "Thesis",
              cell: (r) => (
                <div className="flex items-center gap-2 min-w-0">
                  <Link
                    to="/hypotheses/$hypothesisId"
                    params={{ hypothesisId: r.id }}
                    className="font-medium hover:underline truncate max-w-[420px]"
                  >
                    {truncate(r.thesis, 90)}
                  </Link>
                  <LockedMark locked={r.locked} />
                </div>
              ),
            },
            {
              key: "context",
              header: "Context",
              cell: (r) => <span className="text-muted-foreground">{contextName(r.contextId)}</span>,
            },
            {
              key: "status",
              header: "Status",
              cell: (r) => <HypothesisStatusPill status={r.status} parkReason={r.parkReason} />,
            },
            {
              key: "complexity",
              header: "Complexity",
              cell: (r) => <ComplexityPill complexity={r.complexity} />,
            },
            {
              key: "classes",
              header: "Classes",
              align: "right",
              cell: (r) => <span className="font-mono tabular-nums">{r.vulnerabilityIds.length}</span>,
            },
            {
              key: "score",
              header: "I / L / N / C",
              cell: (r) => (
                <span className="font-mono tabular-nums text-xs text-muted-foreground">
                  {score(r.impact)} / {score(r.likelihood)} / {score(r.novelty)} / {score(r.cost)}
                </span>
              ),
            },
            {
              key: "budget",
              header: "Budget",
              align: "right",
              cell: (r) => (
                <span className="font-mono tabular-nums text-xs">
                  {r.toolCallsUsed}/{r.toolCallBudget}
                </span>
              ),
            },
            {
              key: "next",
              header: "Next step",
              cell: (r) => (
                <span className="text-muted-foreground">{truncate(r.nextStep, 50) || "—"}</span>
              ),
            },
            {
              key: "created",
              header: "Created",
              cell: (r) => (
                <span className="text-muted-foreground">{relativeTime(r.creationDate)}</span>
              ),
            },
          ]}
        />
        <Pagination
          page={page}
          size={size}
          total={data?.totalElements}
          onPageChange={(p) => update({ page: p })}
          onSizeChange={(s) => update({ size: s, page: 0 })}
        />
      </div>

      <CreateHypothesisDialog
        open={createOpen}
        onOpenChange={(o) => {
          setCreateOpen(o);
          if (!o && search.create) update({});
        }}
        initialContextId={search.contextId}
        onCreated={(id) => {
          if (id) navigate({ to: "/hypotheses/$hypothesisId", params: { hypothesisId: id } });
        }}
      />
    </PageContainer>
  );
}

function FilterSelect({
  value,
  placeholder,
  options,
  onChange,
}: {
  value: string | undefined;
  placeholder: string;
  options: string[][];
  onChange: (v: string | undefined) => void;
}) {
  return (
    <Select value={value ?? ANY} onValueChange={(v) => onChange(v === ANY ? undefined : v)}>
      <SelectTrigger className="w-[160px] h-8">
        <SelectValue placeholder={placeholder} />
      </SelectTrigger>
      <SelectContent>
        <SelectItem value={ANY}>Any {placeholder.toLowerCase()}</SelectItem>
        {options.map(([v, label]) => (
          <SelectItem key={v} value={v}>
            {label}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
