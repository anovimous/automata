import { Badge } from "@/components/ui/badge";
import type { TicketAnswer, TicketStatus, TicketType } from "@/types/domain";

export const TICKET_TYPE_LABEL: Record<TicketType, string> = {
  APPROVE_ACTION: "Approve action",
  SCOPE_EXPANSION: "Scope expansion",
  CREDENTIAL: "Credential",
  QUESTION: "Question",
  INFRA: "Infra",
};

export const TICKET_ANSWER_LABEL: Record<TicketAnswer, string> = {
  APPROVED: "Approved",
  APPROVED_WITH_LIMITS: "Approved with limits",
  REJECTED: "Rejected",
  DONE: "Done",
  IGNORED: "Ignored",
  TENANT_RETIRED: "Tenant retired",
};

const STATUS: Record<TicketStatus, { label: string; variant: "warning" | "success" | "muted" }> = {
  WAITING: { label: "Waiting", variant: "warning" },
  ANSWERED: { label: "Answered", variant: "success" },
  EXPIRED: { label: "Expired", variant: "muted" },
  WITHDRAWN: { label: "Withdrawn", variant: "muted" },
};

export function TicketStatusPill({ status }: { status: TicketStatus }) {
  const s = STATUS[status] ?? { label: status, variant: "muted" as const };
  return <Badge variant={s.variant}>{s.label}</Badge>;
}

export function TicketTypePill({ type }: { type: TicketType }) {
  return <Badge variant="outline">{TICKET_TYPE_LABEL[type] ?? type}</Badge>;
}

/** The pattern of an APPROVE_ACTION ticket as `METHOD path`. */
export function patternOf(method: string | null | undefined, path: string | null | undefined) {
  return method && path ? `${method} ${path}` : null;
}
