import * as React from "react";
import { Link, useNavigate, useParams } from "@tanstack/react-router";
import { ArrowLeft, Lock, Save, Unlock } from "lucide-react";
import {
  useHypothesis,
  useHypothesisEvents,
  usePatchHypothesis,
  useSetHypothesisLock,
} from "@/hooks/useHypotheses";
import { useAgentContext } from "@/hooks/useAgentContexts";
import { useTickets } from "@/hooks/useTickets";
import { useJobs } from "@/hooks/useJobs";
import { JobStatePill } from "@/components/job/pills";
import { TicketStatusPill, TicketTypePill } from "@/components/ticket/pills";
import { useHost } from "@/hooks/useHosts";
import { useVulnerability } from "@/hooks/useResources";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input, Label } from "@/components/ui/input";
import { ComplexityPill, HypothesisStatusPill } from "@/components/hypothesis/pills";
import {
  actionsFor,
  StatusDialog,
  type StatusAction,
} from "@/components/hypothesis/status-dialog";
import { ErrorState } from "@/components/common/states";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { formatDate } from "@/lib/utils";
import type { HypothesisEvent } from "@/types/domain";

function scoreText(value: number | null | undefined): string {
  return value == null ? "" : String(value);
}

function parseScore(text: string): number | undefined {
  return text.trim() === "" ? undefined : Number(text);
}

export function HypothesisDetailRoute() {
  const { hypothesisId } = useParams({ strict: false }) as { hypothesisId: number };
  const navigate = useNavigate();
  const { toast } = useToast();

  const hypothesisQ = useHypothesis(hypothesisId);
  const h = hypothesisQ.data;
  const ctxQ = useAgentContext(h?.contextId ?? null);
  const hostQ = useHost(ctxQ.data?.hostId ?? null);
  const programId = hostQ.data?.programId;
  const hostId = ctxQ.data?.hostId;
  const [eventsPage, setEventsPage] = React.useState(0);
  const jobsQ = useJobs({ hypothesisId }, { page: 0, size: 20, sort: ["id,desc"] }, { poll: false });
  const ticketsQ = useTickets({ hypothesisId }, { page: 0, size: 20 });
  const eventsQ = useHypothesisEvents(hypothesisId, { page: eventsPage, size: 20 });
  const patchMut = usePatchHypothesis();
  const lockMut = useSetHypothesisLock();

  const [nextStep, setNextStep] = React.useState("");
  const [impact, setImpact] = React.useState("");
  const [likelihood, setLikelihood] = React.useState("");
  const [novelty, setNovelty] = React.useState("");
  const [cost, setCost] = React.useState("");
  const [budget, setBudget] = React.useState("");
  const [action, setAction] = React.useState<StatusAction | null>(null);

  React.useEffect(() => {
    if (h) {
      setNextStep(h.nextStep ?? "");
      setImpact(scoreText(h.impact));
      setLikelihood(scoreText(h.likelihood));
      setNovelty(scoreText(h.novelty));
      setCost(scoreText(h.cost));
      setBudget(String(h.toolCallBudget));
    }
  }, [h]);

  useSetTopBar(
    [{ label: "Hypotheses", to: "/hypotheses" }, { label: `#${hypothesisId}` }],
    null,
    [hypothesisId],
  );

  if (hypothesisQ.error) {
    return (
      <PageContainer>
        <ErrorState
          title="Failed to load hypothesis"
          description={hypothesisQ.error instanceof Error ? hypothesisQ.error.message : ""}
        />
      </PageContainer>
    );
  }

  async function save() {
    if (!h) return;
    try {
      await patchMut.mutateAsync({
        id: hypothesisId,
        req: {
          nextStep: nextStep.trim() || undefined,
          setNextStepNull: !nextStep.trim() && !!h.nextStep,
          impact: parseScore(impact),
          setImpactNull: impact.trim() === "" && h.impact != null,
          likelihood: parseScore(likelihood),
          setLikelihoodNull: likelihood.trim() === "" && h.likelihood != null,
          novelty: parseScore(novelty),
          setNoveltyNull: novelty.trim() === "" && h.novelty != null,
          cost: parseScore(cost),
          setCostNull: cost.trim() === "" && h.cost != null,
          toolCallBudget: budget.trim() ? Number(budget) : undefined,
        },
      });
      toast({ title: "Hypothesis updated", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Update failed";
      toast({ title: "Update failed", description: msg, variant: "destructive" });
    }
  }

  async function setLock(locked: boolean) {
    try {
      await lockMut.mutateAsync({ id: hypothesisId, locked });
      toast({ title: locked ? "Hypothesis locked" : "Hypothesis unlocked", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Failed";
      toast({ title: "Lock change failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <PageContainer>
      <Button
        variant="ghost"
        size="sm"
        className="mb-3 -ml-2"
        onClick={() => navigate({ to: "/hypotheses" })}
      >
        <ArrowLeft className="h-3.5 w-3.5" />
        Back to hypotheses
      </Button>

      <PageHeader
        title={
          <span className="flex items-center gap-3">
            <span>Hypothesis #{hypothesisId}</span>
            {h && <HypothesisStatusPill status={h.status} parkReason={h.parkReason} />}
            {h && <ComplexityPill complexity={h.complexity} />}
            {h?.locked && (
              <Badge variant="outline" className="gap-1">
                <Lock className="h-3 w-3" />
                Locked
              </Badge>
            )}
          </span>
        }
        description={ctxQ.data ? `Context: ${ctxQ.data.name}` : undefined}
        actions={
          h && (
            <>
              <Button onClick={save} disabled={patchMut.isPending}>
                <Save className="h-3.5 w-3.5" />
                Save
              </Button>
              <Button
                variant="outline"
                onClick={() => setLock(!h.locked)}
                disabled={lockMut.isPending}
              >
                {h.locked ? <Unlock className="h-3.5 w-3.5" /> : <Lock className="h-3.5 w-3.5" />}
                {h.locked ? "Unlock" : "Lock"}
              </Button>
            </>
          )
        }
      />

      {!h ? (
        <div className="text-xs text-muted-foreground">Loading…</div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-[1fr_360px] gap-4">
          <div className="space-y-4">
            <Card>
              <CardHeader>
                <CardTitle>Thesis</CardTitle>
              </CardHeader>
              <CardContent className="text-sm whitespace-pre-wrap">{h.thesis}</CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Work</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                <div className="space-y-1.5">
                  <Label>Next step</Label>
                  <Input value={nextStep} onChange={(e) => setNextStep(e.target.value)} />
                </div>
                <div className="grid grid-cols-2 md:grid-cols-5 gap-3">
                  {(
                    [
                      ["Impact", impact, setImpact],
                      ["Likelihood", likelihood, setLikelihood],
                      ["Novelty", novelty, setNovelty],
                      ["Cost", cost, setCost],
                    ] as const
                  ).map(([label, value, set]) => (
                    <div key={label} className="space-y-1.5">
                      <Label>{label}</Label>
                      <Input
                        type="number"
                        min={0}
                        max={1}
                        step={0.1}
                        value={value}
                        onChange={(e) => set(e.target.value)}
                        placeholder="0–1"
                      />
                    </div>
                  ))}
                  <div className="space-y-1.5">
                    <Label>Tool call budget</Label>
                    <Input
                      type="number"
                      min={1}
                      value={budget}
                      onChange={(e) => setBudget(e.target.value)}
                    />
                    <div className="text-[11px] text-muted-foreground">
                      Used {h.toolCallsUsed} of {h.toolCallBudget}
                    </div>
                  </div>
                </div>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Observation and conclusion</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3 text-sm">
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                    Observation (written by the agent)
                  </div>
                  <div className="whitespace-pre-wrap">{h.observation || "—"}</div>
                </div>
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                    Conclusion
                  </div>
                  <div className="whitespace-pre-wrap">{h.conclusion || "—"}</div>
                </div>
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                    Last reason
                  </div>
                  <div className="whitespace-pre-wrap">{h.reason || "—"}</div>
                </div>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Jobs</CardTitle>
                <Badge variant="muted">{jobsQ.data?.totalElements ?? 0}</Badge>
              </CardHeader>
              <CardContent className="space-y-2">
                {jobsQ.data && jobsQ.data.content.length > 0 ? (
                  <ul className="divide-y divide-border">
                    {jobsQ.data.content.map((j) => (
                      <li key={j.id} className="py-2 flex items-center gap-2 text-sm">
                        <Link
                          to="/jobs/$jobId"
                          params={{ jobId: j.id }}
                          className="font-mono text-xs hover:underline"
                        >
                          #{j.id}
                        </Link>
                        <JobStatePill state={j.currentState} />
                        <span className="text-muted-foreground">{j.routineKey}</span>
                      </li>
                    ))}
                  </ul>
                ) : (
                  <div className="text-xs text-muted-foreground">
                    No job tests this hypothesis yet.
                  </div>
                )}
                <Link to="/jobs" search={{ hypothesisId, tab: "all" }} className="text-xs hover:underline">
                  All jobs of this hypothesis
                </Link>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Tickets</CardTitle>
                <Badge variant="muted">{ticketsQ.data?.totalElements ?? 0}</Badge>
              </CardHeader>
              <CardContent>
                {ticketsQ.data && ticketsQ.data.content.length > 0 ? (
                  <ul className="divide-y divide-border">
                    {ticketsQ.data.content.map((t) => (
                      <li key={t.id} className="py-2 flex items-center gap-2 text-sm">
                        <Link
                          to="/tickets/$ticketId"
                          params={{ ticketId: t.id }}
                          className="font-mono text-xs hover:underline"
                        >
                          #{t.id}
                        </Link>
                        <TicketTypePill type={t.type} />
                        <TicketStatusPill status={t.status} />
                        <span className="truncate text-muted-foreground">{t.description}</span>
                      </li>
                    ))}
                  </ul>
                ) : (
                  <div className="text-xs text-muted-foreground">
                    No ticket was raised for this hypothesis.
                  </div>
                )}
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>History</CardTitle>
                <Badge variant="muted">{eventsQ.data?.totalElements ?? 0}</Badge>
              </CardHeader>
              <CardContent>
                <ul className="space-y-2">
                  {eventsQ.data?.content.map((e) => (
                    <li key={e.id} className="text-sm flex gap-3">
                      <span className="text-[11px] text-muted-foreground w-36 shrink-0">
                        {formatDate(e.createdAt)}
                      </span>
                      <span className="min-w-0">
                        <EventText event={e} />
                      </span>
                    </li>
                  ))}
                </ul>
                {eventsQ.data && !eventsQ.data.last && (
                  <Button
                    variant="ghost"
                    size="sm"
                    className="mt-2"
                    onClick={() => setEventsPage((p) => p + 1)}
                  >
                    Older
                  </Button>
                )}
                {eventsPage > 0 && (
                  <Button
                    variant="ghost"
                    size="sm"
                    className="mt-2"
                    onClick={() => setEventsPage((p) => Math.max(0, p - 1))}
                  >
                    Newer
                  </Button>
                )}
              </CardContent>
            </Card>
          </div>

          <div className="space-y-4">
            <Card>
              <CardHeader>
                <CardTitle>Actions</CardTitle>
              </CardHeader>
              <CardContent className="flex flex-wrap gap-2">
                {actionsFor(h.status).map((a) => (
                  <Button
                    key={a.key}
                    size="sm"
                    variant={a.destructive ? "outline" : "secondary"}
                    onClick={() => setAction(a)}
                  >
                    {a.label}
                  </Button>
                ))}
                <div className="w-full text-[11px] text-muted-foreground">
                  The core refuses a move the table does not allow.
                </div>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Links</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3 text-sm">
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                    Requests
                  </div>
                  <div className="flex flex-wrap gap-1">
                    {h.requestIds.map((id) =>
                      programId && hostId ? (
                        <Link
                          key={id}
                          to="/programs/$programId/hosts/$hostId/requests/$requestId"
                          params={{ programId, hostId, requestId: id }}
                        >
                          <Badge variant="accent">#{id}</Badge>
                        </Link>
                      ) : (
                        <Badge key={id} variant="accent">
                          #{id}
                        </Badge>
                      ),
                    )}
                  </div>
                </div>
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                    Classes
                  </div>
                  <div className="flex flex-wrap gap-1">
                    {h.vulnerabilityIds.map((id) => (
                      <VulnerabilityLink key={id} id={id} />
                    ))}
                  </div>
                </div>
                <div>
                  <div className="text-[10px] uppercase tracking-wider text-muted-foreground mb-1">
                    Parent and children
                  </div>
                  <div className="flex flex-wrap gap-1">
                    {h.parentId ? (
                      <Link to="/hypotheses/$hypothesisId" params={{ hypothesisId: h.parentId }}>
                        <Badge variant="outline">parent #{h.parentId}</Badge>
                      </Link>
                    ) : (
                      <span className="text-xs text-muted-foreground">No parent.</span>
                    )}
                    {h.childIds.map((id) => (
                      <Link key={id} to="/hypotheses/$hypothesisId" params={{ hypothesisId: id }}>
                        <Badge variant="muted">child #{id}</Badge>
                      </Link>
                    ))}
                  </div>
                </div>
                <div>
                  <Link
                    to="/findings"
                    search={{ hypothesisId }}
                    className="text-xs hover:underline"
                  >
                    Findings of this hypothesis
                  </Link>
                </div>
                <div className="text-[11px] text-muted-foreground">
                  Created {formatDate(h.creationDate)} by{" "}
                  {h.creatorType === "HUMAN" ? "a person" : (h.creatorLabel ?? "an agent")}
                </div>
              </CardContent>
            </Card>
          </div>
        </div>
      )}

      <StatusDialog hypothesisId={hypothesisId} action={action} onClose={() => setAction(null)} />
    </PageContainer>
  );
}

function VulnerabilityLink({ id }: { id: number }) {
  const vulnQ = useVulnerability(id);
  return (
    <Link to="/vulnerabilities/$id" params={{ id }}>
      <Badge variant="accent">{vulnQ.data?.key ?? vulnQ.data?.name ?? `#${id}`}</Badge>
    </Link>
  );
}

function EventText({ event }: { event: HypothesisEvent }) {
  const who =
    event.actorType === "AGENT"
      ? (event.actorLabel ?? "agent")
      : event.actorType === "HUMAN"
        ? "a person"
        : "the system";
  const detail = (() => {
    switch (event.kind) {
      case "CREATED":
        return "created it";
      case "STATUS_CHANGED":
        return `moved it from ${event.fromValue} to ${event.toValue}${
          event.parkReason ? ` (${event.parkReason.toLowerCase().replace("_", " ")})` : ""
        }`;
      case "LOCKED":
        return "locked it";
      case "UNLOCKED":
        return "unlocked it";
      case "NEXT_STEP_CHANGED":
        return `changed the next step to “${event.toValue ?? ""}”`;
      case "BUDGET_CHANGED":
        return `changed the tool call budget from ${event.fromValue} to ${event.toValue}`;
      default:
        return event.kind;
    }
  })();
  return (
    <span>
      <span className="font-medium">{who}</span> {detail}
      {event.reason ? <span className="text-muted-foreground"> — {event.reason}</span> : null}
    </span>
  );
}
