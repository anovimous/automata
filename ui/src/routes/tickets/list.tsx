import { Link, useNavigate, useSearch } from "@tanstack/react-router";
import { X } from "lucide-react";
import { useTickets } from "@/hooks/useTickets";
import { useAgentContexts } from "@/hooks/useAgentContexts";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { DataTable } from "@/components/data-table/data-table";
import { Pagination } from "@/components/data-table/pagination";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { TICKET_TYPE_LABEL, TicketStatusPill, TicketTypePill } from "@/components/ticket/pills";
import { relativeTime, truncate } from "@/lib/utils";
import type { TicketFilter, TicketStatus, TicketType } from "@/types/domain";

export interface TicketsSearch {
  page?: number;
  size?: number;
  contextId?: number;
  status?: string;
  type?: string;
  hypothesisId?: number;
}

const ANY = "__any__";

export function TicketsListRoute() {
  useSetTopBar([{ label: "Tickets" }]);
  const navigate = useNavigate();
  const search = useSearch({ strict: false }) as TicketsSearch;

  const page = search.page ?? 0;
  const size = search.size ?? 20;

  const filter: TicketFilter = {
    contextId: search.contextId,
    status: search.status ? [search.status as TicketStatus] : undefined,
    type: (search.type as TicketType) || undefined,
    hypothesisId: search.hypothesisId,
  };
  const { data, isLoading } = useTickets(filter, { page, size });
  const contexts = useAgentContexts(undefined, { page: 0, size: 200 });

  function update(patch: Partial<TicketsSearch>) {
    navigate({ to: "/tickets", search: { ...search, ...patch } as never });
  }

  const filtered = search.contextId || search.status || search.type || search.hypothesisId;

  return (
    <PageContainer>
      <PageHeader
        title="Tickets"
        description="What the agents ask you without stopping: approvals, scope, credentials, questions and infrastructure."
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
            ["WAITING", "Waiting"],
            ["ANSWERED", "Answered"],
            ["EXPIRED", "Expired"],
            ["WITHDRAWN", "Withdrawn"],
          ]}
          onChange={(v) => update({ status: v, page: 0 })}
        />
        <FilterSelect
          value={search.type}
          placeholder="Type"
          options={Object.entries(TICKET_TYPE_LABEL)}
          onChange={(v) => update({ type: v, page: 0 })}
        />
        {search.hypothesisId && (
          <Badge variant="accent" className="gap-1">
            Hypothesis #{search.hypothesisId}
            <button
              type="button"
              aria-label="Clear filter"
              onClick={() => update({ hypothesisId: undefined, page: 0 })}
            >
              <X className="h-3 w-3" />
            </button>
          </Badge>
        )}
        {filtered && (
          <Button variant="ghost" size="sm" onClick={() => navigate({ to: "/tickets", search: {} as never })}>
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
          emptyMessage="No tickets match these filters."
          onRowClick={(r) => navigate({ to: "/tickets/$ticketId", params: { ticketId: r.id } })}
          columns={[
            {
              key: "id",
              header: "Ticket",
              width: "w-20",
              cell: (r) => (
                <Link
                  to="/tickets/$ticketId"
                  params={{ ticketId: r.id }}
                  className="font-mono tabular-nums text-xs hover:underline"
                >
                  #{r.id}
                </Link>
              ),
            },
            { key: "type", header: "Type", cell: (r) => <TicketTypePill type={r.type} /> },
            { key: "status", header: "Status", cell: (r) => <TicketStatusPill status={r.status} /> },
            {
              key: "description",
              header: "Description",
              cell: (r) => <span className="text-sm">{truncate(r.description, 80)}</span>,
            },
            {
              key: "hypothesis",
              header: "Hypothesis",
              cell: (r) =>
                r.hypothesisId ? (
                  <Link
                    to="/hypotheses/$hypothesisId"
                    params={{ hypothesisId: r.hypothesisId }}
                    className="font-mono text-xs hover:underline"
                    onClick={(e) => e.stopPropagation()}
                  >
                    #{r.hypothesisId}
                  </Link>
                ) : (
                  <span className="text-muted-foreground">—</span>
                ),
            },
            {
              key: "raisedBy",
              header: "Raised by",
              cell: (r) => (
                <span className="text-xs text-muted-foreground">
                  {r.raisedBy.toLowerCase().replace(/_/g, " ")}
                </span>
              ),
            },
            {
              key: "created",
              header: "Created",
              cell: (r) => <span className="text-muted-foreground">{relativeTime(r.creationDate)}</span>,
            },
            {
              key: "expires",
              header: "Expires",
              cell: (r) => (
                <span className="text-muted-foreground">
                  {r.expiresAt ? relativeTime(r.expiresAt) : "never"}
                </span>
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
  options: (string[] | [string, string])[];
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
