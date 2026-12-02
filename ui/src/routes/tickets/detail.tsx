import * as React from "react";
import { Link, useNavigate, useParams } from "@tanstack/react-router";
import { ArrowLeft, Undo2 } from "lucide-react";
import { useAnswerTicket, useTicket, useWithdrawTicket } from "@/hooks/useTickets";
import { useAgentContext } from "@/hooks/useAgentContexts";
import { useHost } from "@/hooks/useHosts";
import { useTenant } from "@/hooks/useTenants";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Label, Textarea } from "@/components/ui/input";
import {
  TICKET_ANSWER_LABEL,
  TicketStatusPill,
  TicketTypePill,
  patternOf,
} from "@/components/ticket/pills";
import { ConfirmDialog } from "@/components/common/confirm-dialog";
import { ErrorState } from "@/components/common/states";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { formatDate } from "@/lib/utils";
import type { TicketAnswer, TicketType } from "@/types/domain";

// The choices a person has for each type; a QUESTION has no choice, only a text
const CHOICES: Record<TicketType, { answer: TicketAnswer; label: string; primary?: boolean }[]> = {
  APPROVE_ACTION: [
    { answer: "APPROVED", label: "Approve", primary: true },
    { answer: "APPROVED_WITH_LIMITS", label: "Approve with limits" },
    { answer: "REJECTED", label: "Reject" },
  ],
  SCOPE_EXPANSION: [
    { answer: "APPROVED", label: "Approve", primary: true },
    { answer: "REJECTED", label: "Reject" },
  ],
  CREDENTIAL: [
    { answer: "DONE", label: "Done", primary: true },
    { answer: "TENANT_RETIRED", label: "Tenant retired" },
  ],
  INFRA: [
    { answer: "DONE", label: "Done", primary: true },
    { answer: "IGNORED", label: "Ignore" },
  ],
  QUESTION: [],
};

export function TicketDetailRoute() {
  const { ticketId } = useParams({ strict: false }) as { ticketId: number };
  const navigate = useNavigate();
  const { toast } = useToast();

  const ticketQ = useTicket(ticketId);
  const t = ticketQ.data;
  const contextQ = useAgentContext(t?.contextId ?? null);
  const hostQ = useHost(contextQ.data?.hostId ?? null);
  const tenantQ = useTenant(t?.tenantId ?? null);
  const answerMut = useAnswerTicket();
  const withdrawMut = useWithdrawTicket();

  const [text, setText] = React.useState("");
  const [withdrawOpen, setWithdrawOpen] = React.useState(false);

  useSetTopBar([{ label: "Tickets", to: "/tickets" }, { label: `#${ticketId}` }], null, [ticketId]);

  if (ticketQ.error) {
    return (
      <PageContainer>
        <ErrorState
          title="Failed to load ticket"
          description={ticketQ.error instanceof Error ? ticketQ.error.message : ""}
        />
      </PageContainer>
    );
  }

  const hostId = contextQ.data?.hostId;
  const programId = hostQ.data?.programId;

  async function answer(choice: TicketAnswer | undefined) {
    if (!t) return;
    try {
      await answerMut.mutateAsync({
        id: ticketId,
        req: { answer: choice, answerText: text.trim() || undefined },
      });
      setText("");
      toast({ title: "Ticket answered", variant: "success" });
    } catch (e) {
      // the core's 400 and 409 messages are shown as they are
      const msg = e instanceof ApiError ? e.message : "Answer failed";
      toast({ title: "Answer failed", description: msg, variant: "destructive" });
    }
  }

  const waiting = t?.status === "WAITING";
  const pattern = t ? patternOf(t.method, t.path) : null;

  return (
    <PageContainer>
      <Button
        variant="ghost"
        size="sm"
        className="mb-3 -ml-2"
        onClick={() => navigate({ to: "/tickets" })}
      >
        <ArrowLeft className="h-3.5 w-3.5" />
        Back to tickets
      </Button>

      <PageHeader
        title={
          <span className="flex items-center gap-3">
            <span>Ticket #{ticketId}</span>
            {t && <TicketTypePill type={t.type} />}
            {t && <TicketStatusPill status={t.status} />}
          </span>
        }
        actions={
          waiting ? (
            <Button variant="outline" onClick={() => setWithdrawOpen(true)}>
              <Undo2 className="h-3.5 w-3.5" />
              Withdraw
            </Button>
          ) : undefined
        }
      />

      {!t ? (
        <div className="text-xs text-muted-foreground">Loading…</div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-[1fr_340px] gap-4">
          <div className="space-y-4">
            <Card>
              <CardHeader>
                <CardTitle>Request</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                <div className="text-sm whitespace-pre-wrap">{t.description}</div>
                {pattern && (
                  <div>
                    <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                      Pattern to approve
                    </div>
                    <code className="font-mono text-xs rounded bg-muted px-1.5 py-1">{pattern}</code>
                  </div>
                )}
                {t.risk && (
                  <div>
                    <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                      Risk
                    </div>
                    <div className="text-sm whitespace-pre-wrap">{t.risk}</div>
                  </div>
                )}
              </CardContent>
            </Card>

            {waiting ? (
              <Card>
                <CardHeader>
                  <CardTitle>Answer</CardTitle>
                </CardHeader>
                <CardContent className="space-y-3">
                  <div className="space-y-1.5">
                    <Label>
                      {t.type === "QUESTION"
                        ? "Your answer"
                        : t.type === "APPROVE_ACTION"
                          ? "Limits (required to approve with limits)"
                          : "Note (optional)"}
                    </Label>
                    <Textarea value={text} onChange={(e) => setText(e.target.value)} rows={4} />
                  </div>
                  {t.type === "QUESTION" ? (
                    <Button
                      disabled={answerMut.isPending || !text.trim()}
                      onClick={() => answer(undefined)}
                    >
                      Send answer
                    </Button>
                  ) : (
                    <div className="flex flex-wrap gap-2">
                      {CHOICES[t.type].map((c) => (
                        <Button
                          key={c.answer}
                          variant={c.primary ? "default" : "outline"}
                          disabled={
                            answerMut.isPending ||
                            (c.answer === "APPROVED_WITH_LIMITS" && !text.trim())
                          }
                          onClick={() => answer(c.answer)}
                        >
                          {c.label}
                        </Button>
                      ))}
                    </div>
                  )}
                </CardContent>
              </Card>
            ) : (
              <Card>
                <CardHeader>
                  <CardTitle>Answer</CardTitle>
                </CardHeader>
                <CardContent className="space-y-2 text-sm">
                  {t.answer ? (
                    <div>{TICKET_ANSWER_LABEL[t.answer] ?? t.answer}</div>
                  ) : (
                    <div className="text-muted-foreground">
                      {t.status === "ANSWERED" ? "Answered with a text." : `This ticket is ${t.status.toLowerCase()}.`}
                    </div>
                  )}
                  {t.answerText && <div className="whitespace-pre-wrap">{t.answerText}</div>}
                  {t.answeredAt && (
                    <div className="text-[11px] text-muted-foreground">
                      Answered {formatDate(t.answeredAt)}
                    </div>
                  )}
                </CardContent>
              </Card>
            )}
          </div>

          <div className="space-y-4">
            <Card>
              <CardHeader>
                <CardTitle>Details</CardTitle>
              </CardHeader>
              <CardContent className="space-y-2 text-sm">
                <Row label="Raised by">{t.raisedBy.toLowerCase().replace(/_/g, " ")}</Row>
                <Row label="Created">{formatDate(t.creationDate)}</Row>
                <Row label="Expires">{t.expiresAt ? formatDate(t.expiresAt) : "never"}</Row>
                <Row label="Context">
                  <Link
                    to="/agent-contexts/$contextId"
                    params={{ contextId: t.contextId }}
                    className="hover:underline"
                  >
                    {contextQ.data?.name ?? `#${t.contextId}`}
                  </Link>
                </Row>
                <Row label="Hypothesis">
                  {t.hypothesisId ? (
                    <Link
                      to="/hypotheses/$hypothesisId"
                      params={{ hypothesisId: t.hypothesisId }}
                      className="font-mono hover:underline"
                    >
                      #{t.hypothesisId}
                    </Link>
                  ) : (
                    "—"
                  )}
                </Row>
                {t.type === "CREDENTIAL" && (
                  <Row label="Tenant">
                    {t.tenantId ? (tenantQ.data?.name ?? `#${t.tenantId}`) : "—"}
                  </Row>
                )}
                {t.type === "SCOPE_EXPANSION" && (
                  <Row label="Requests">
                    {t.requestIds && t.requestIds.length > 0 && programId && hostId ? (
                      <span className="flex flex-wrap justify-end gap-1.5">
                        {t.requestIds.map((id) => (
                          <Link
                            key={id}
                            to="/programs/$programId/hosts/$hostId/requests/$requestId"
                            params={{ programId, hostId, requestId: id }}
                            className="font-mono hover:underline"
                          >
                            #{id}
                          </Link>
                        ))}
                      </span>
                    ) : (
                      "—"
                    )}
                  </Row>
                )}
              </CardContent>
            </Card>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={withdrawOpen}
        onOpenChange={setWithdrawOpen}
        title="Withdraw this ticket?"
        description="The agent is told the ticket is withdrawn. A hypothesis parked for it goes back to open when it was its last waiting ticket."
        confirmLabel="Withdraw"
        onConfirm={async () => {
          try {
            await withdrawMut.mutateAsync(ticketId);
            toast({ title: "Ticket withdrawn", variant: "success" });
          } catch (e) {
            const msg = e instanceof ApiError ? e.message : "Withdraw failed";
            toast({ title: "Withdraw failed", description: msg, variant: "destructive" });
          }
        }}
      />
    </PageContainer>
  );
}

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-3">
      <span className="text-[10px] uppercase tracking-wider text-muted-foreground">{label}</span>
      <span className="text-sm text-right min-w-0 truncate">{children}</span>
    </div>
  );
}
