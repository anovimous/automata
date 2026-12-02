import * as React from "react";
import { Link, useNavigate, useParams } from "@tanstack/react-router";
import { ArrowLeft, Check, Save, Trash2, X } from "lucide-react";
import {
  useDeleteFinding,
  useFinding,
  usePatchFinding,
  useReviewFinding,
} from "@/hooks/useFindings";
import { useHost } from "@/hooks/useHosts";
import { useVulnerability } from "@/hooks/useResources";
import { useSetTopBar } from "@/components/layout/top-bar";
import { PageContainer, PageHeader } from "@/components/layout/page";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input, Label, Textarea } from "@/components/ui/input";
import { Checkbox } from "@/components/ui/primitives";
import { IdListEditor, StringListEditor, cleanSteps } from "@/components/finding/list-editors";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { CreatorPill, FindingStatusPill, SeverityPill, VerdictPill } from "@/components/job/pills";
import { ConfirmDialog } from "@/components/common/confirm-dialog";
import { ErrorState } from "@/components/common/states";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { formatDate } from "@/lib/utils";
import type { FindingStatus, HumanVerdict } from "@/types/domain";

const MAX_IMPACT = 2000;
const MAX_VECTOR = 255;
const MAX_REASONING = 2000;

function sameList<T>(a: T[], b: T[]): boolean {
  return a.length === b.length && a.every((v, i) => v === b[i]);
}

export function FindingDetailRoute() {
  const { findingId } = useParams({ strict: false }) as { findingId: number };
  const navigate = useNavigate();
  const { toast } = useToast();

  const findingQ = useFinding(findingId);
  const f = findingQ.data;
  const hostQ = useHost(f?.hostId ?? null);
  const vulnQ = useVulnerability(f?.vulnerabilityId ?? null);
  const patchMut = usePatchFinding();
  const reviewMut = useReviewFinding();
  const deleteMut = useDeleteFinding();

  const [severity, setSeverity] = React.useState("");
  const [confidence, setConfidence] = React.useState("");
  const [vector, setVector] = React.useState("");
  const [evidence, setEvidence] = React.useState("");
  const [impact, setImpact] = React.useState("");
  const [aiDescription, setAiDescription] = React.useState("");
  const [reasoning, setReasoning] = React.useState("");
  const [stateChanging, setStateChanging] = React.useState(false);
  const [preconditions, setPreconditions] = React.useState<string[]>([]);
  const [steps, setSteps] = React.useState<string[]>([]);
  const [requestIds, setRequestIds] = React.useState<number[]>([]);
  const [jobIds, setJobIds] = React.useState<number[]>([]);
  const [caidoIds, setCaidoIds] = React.useState<number[]>([]);
  const [hypothesisId, setHypothesisId] = React.useState("");
  // The status and the verdict are independent: each has its own control
  const [status, setStatus] = React.useState<FindingStatus>("SUGGESTED");
  const [comment, setComment] = React.useState("");
  const [deleteOpen, setDeleteOpen] = React.useState(false);

  React.useEffect(() => {
    if (f) {
      setSeverity(String(f.severity));
      setConfidence(String(f.confidence));
      setVector(f.severityVector ?? "");
      setEvidence(f.evidence ?? "");
      setImpact(f.impact ?? "");
      setAiDescription(f.aiDescription ?? "");
      setReasoning(f.finderReasoning ?? "");
      setStateChanging(f.stateChanging);
      setPreconditions(f.preconditions ?? []);
      setSteps(f.reproductionSteps ?? []);
      setRequestIds(f.requestIds ?? []);
      setJobIds(f.jobIds ?? []);
      setCaidoIds(f.caidoRequestIds ?? []);
      setHypothesisId(f.hypothesisId ? String(f.hypothesisId) : "");
      setStatus(f.status);
      setComment(f.humanComment ?? "");
    }
  }, [f]);

  useSetTopBar(
    [{ label: "Findings", to: "/findings" }, { label: `#${findingId}` }],
    null,
    [findingId],
  );

  if (findingQ.error) {
    return (
      <PageContainer>
        <ErrorState
          title="Failed to load finding"
          description={findingQ.error instanceof Error ? findingQ.error.message : ""}
        />
      </PageContainer>
    );
  }

  const programId = hostQ.data?.programId;
  const cleanedSteps = cleanSteps(steps);
  const problems: string[] = [];
  if (!evidence.trim()) problems.push("Evidence is required.");
  if (!impact.trim()) problems.push("Impact is required.");
  if (impact.length > MAX_IMPACT) problems.push(`Impact is at most ${MAX_IMPACT} characters.`);
  if (vector.length > MAX_VECTOR) problems.push(`The severity vector is at most ${MAX_VECTOR} characters.`);
  if (reasoning.length > MAX_REASONING)
    problems.push(`Finder reasoning is at most ${MAX_REASONING} characters.`);
  if (cleanedSteps.length === 0) problems.push("At least one reproduction step is required.");
  if (hypothesisId && !/^\d+$/.test(hypothesisId)) problems.push("The hypothesis id is a number.");

  async function save() {
    if (!f || problems.length > 0) return;
    const preconds = cleanSteps(preconditions);
    try {
      await patchMut.mutateAsync({
        id: findingId,
        req: {
          severity: Number(severity),
          confidence: Number(confidence),
          evidence: evidence.trim(),
          impact: impact.trim(),
          severityVector: vector.trim() || undefined,
          setSeverityVectorNull: !vector.trim() && !!f.severityVector,
          aiDescription: aiDescription.trim() || undefined,
          setAiDescriptionNull: !aiDescription.trim() && !!f.aiDescription,
          finderReasoning: reasoning.trim() || undefined,
          setFinderReasoningNull: !reasoning.trim() && !!f.finderReasoning,
          stateChanging,
          hypothesisId: hypothesisId ? Number(hypothesisId) : undefined,
          setHypothesisNull: !hypothesisId && !!f.hypothesisId,
          // a list that is sent replaces the whole list: send only the ones that changed
          requestIds: sameList(requestIds, f.requestIds ?? []) ? undefined : requestIds,
          jobIds: sameList(jobIds, f.jobIds ?? []) ? undefined : jobIds,
          caidoRequestIds: sameList(caidoIds, f.caidoRequestIds ?? []) ? undefined : caidoIds,
          preconditions: sameList(preconds, f.preconditions ?? []) ? undefined : preconds,
          reproductionSteps: sameList(cleanedSteps, f.reproductionSteps ?? [])
            ? undefined
            : cleanedSteps,
        },
      });
      toast({ title: "Finding updated", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Update failed";
      toast({ title: "Update failed", description: msg, variant: "destructive" });
    }
  }

  async function changeStatus() {
    try {
      await patchMut.mutateAsync({ id: findingId, req: { status } });
      toast({ title: "Status changed", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Update failed";
      toast({ title: "Update failed", description: msg, variant: "destructive" });
    }
  }

  async function review(verdict: HumanVerdict) {
    try {
      await reviewMut.mutateAsync({
        id: findingId,
        req: { verdict, comment: comment.trim() || undefined },
      });
      toast({
        title: verdict === "TRUE_POSITIVE" ? "Marked as true positive" : "Marked as false positive",
        variant: "success",
      });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Review failed";
      toast({ title: "Review failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <PageContainer>
      <Button
        variant="ghost"
        size="sm"
        className="mb-3 -ml-2"
        onClick={() => navigate({ to: "/findings" })}
      >
        <ArrowLeft className="h-3.5 w-3.5" />
        Back to findings
      </Button>

      <PageHeader
        title={
          <span className="flex items-center gap-3">
            <span>Finding #{findingId}</span>
            {f && <SeverityPill severity={f.severity} />}
            {f && <FindingStatusPill status={f.status} />}
            {f && <CreatorPill creator={f.createdBy} />}
          </span>
        }
        description={vulnQ.data?.name}
        actions={
          <>
            <Button onClick={save} disabled={patchMut.isPending || problems.length > 0}>
              <Save className="h-3.5 w-3.5" />
              Save
            </Button>
            <Button variant="outline" size="icon" onClick={() => setDeleteOpen(true)}>
              <Trash2 className="h-3.5 w-3.5" />
            </Button>
          </>
        }
      />

      {!f ? (
        <div className="text-xs text-muted-foreground">Loading…</div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-[1fr_340px] gap-4">
          <div className="space-y-4">
            <Card>
              <CardHeader>
                <CardTitle>Details</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                <div className="grid grid-cols-2 gap-3">
                  <div className="space-y-1.5">
                    <Label>Severity (CVSS)</Label>
                    <Input
                      type="number"
                      min={0}
                      max={10}
                      step={0.1}
                      value={severity}
                      onChange={(e) => setSeverity(e.target.value)}
                    />
                  </div>
                  <div className="space-y-1.5">
                    <Label>Confidence</Label>
                    <Input
                      type="number"
                      min={0}
                      max={10}
                      step={0.1}
                      value={confidence}
                      onChange={(e) => setConfidence(e.target.value)}
                    />
                  </div>
                </div>
                <div className="space-y-1.5">
                  <Label>Severity vector (CVSS 4.0)</Label>
                  <Input
                    value={vector}
                    onChange={(e) => setVector(e.target.value)}
                    className="font-mono"
                  />
                </div>
                <div className="space-y-1.5">
                  <Label>Evidence (required)</Label>
                  <Textarea value={evidence} onChange={(e) => setEvidence(e.target.value)} rows={5} />
                </div>
                <div className="space-y-1.5">
                  <Label>
                    Impact (required){" "}
                    <span className="text-muted-foreground font-normal">
                      {impact.length}/{MAX_IMPACT}
                    </span>
                  </Label>
                  <Textarea value={impact} onChange={(e) => setImpact(e.target.value)} rows={3} />
                </div>
                <div className="space-y-1.5">
                  <Label>Preconditions</Label>
                  <StringListEditor
                    value={preconditions}
                    onChange={setPreconditions}
                    placeholder="What must be true first"
                    addLabel="Add precondition"
                  />
                </div>
                <div className="space-y-1.5">
                  <Label>Reproduction steps (required)</Label>
                  <StringListEditor
                    value={steps}
                    onChange={setSteps}
                    placeholder="One short step"
                    addLabel="Add step"
                  />
                </div>
                <div className="space-y-1.5">
                  <Label>
                    Finder reasoning{" "}
                    <span className="text-muted-foreground font-normal">
                      {reasoning.length}/{MAX_REASONING}
                    </span>
                  </Label>
                  <Textarea value={reasoning} onChange={(e) => setReasoning(e.target.value)} rows={3} />
                </div>
                <div className="space-y-1.5">
                  <Label>AI description</Label>
                  <Textarea
                    value={aiDescription}
                    onChange={(e) => setAiDescription(e.target.value)}
                    rows={3}
                  />
                </div>
                <label className="flex items-center gap-2 text-sm">
                  <Checkbox
                    checked={stateChanging}
                    onCheckedChange={(c) => setStateChanging(c === true)}
                  />
                  The reproduction changes state on the target
                </label>
                {problems.length > 0 && (
                  <ul className="text-[11px] text-muted-foreground list-disc pl-4 space-y-0.5">
                    {problems.map((p) => (
                      <li key={p}>{p}</li>
                    ))}
                  </ul>
                )}
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Linked records</CardTitle>
              </CardHeader>
              <CardContent className="space-y-3">
                <div className="space-y-1.5">
                  <Label>Requests</Label>
                  <IdListEditor value={requestIds} onChange={setRequestIds} placeholder="Request id" />
                </div>
                <div className="space-y-1.5">
                  <Label>Jobs</Label>
                  <IdListEditor value={jobIds} onChange={setJobIds} placeholder="Job id" />
                </div>
                <div className="space-y-1.5">
                  <Label>Caido requests</Label>
                  <IdListEditor
                    value={caidoIds}
                    onChange={setCaidoIds}
                    placeholder="Caido request id"
                  />
                </div>
                <div className="space-y-1.5">
                  <Label>Hypothesis id</Label>
                  <Input
                    value={hypothesisId}
                    onChange={(e) => setHypothesisId(e.target.value)}
                    inputMode="numeric"
                    className="font-mono max-w-[200px]"
                  />
                </div>
                <div className="text-[11px] text-muted-foreground">
                  Saving sends a list only when you changed it, and a list that is sent replaces the
                  whole list.
                </div>
              </CardContent>
            </Card>
          </div>

          <div className="space-y-4">
            <Card>
              <CardHeader>
                <CardTitle>Status</CardTitle>
                <FindingStatusPill status={f.status} />
              </CardHeader>
              <CardContent className="space-y-3">
                <Select value={status} onValueChange={(v) => setStatus(v as FindingStatus)}>
                  <SelectTrigger>
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="SUGGESTED">Suggested</SelectItem>
                    <SelectItem value="CONFIRMED">Confirmed</SelectItem>
                  </SelectContent>
                </Select>
                <Button
                  variant="outline"
                  className="w-full"
                  disabled={patchMut.isPending || status === f.status}
                  onClick={changeStatus}
                >
                  Change status
                </Button>
                <div className="text-[11px] text-muted-foreground">
                  The status does not depend on the review below.
                </div>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Human review</CardTitle>
                <VerdictPill verdict={f.humanVerdict} />
              </CardHeader>
              <CardContent className="space-y-3">
                <Textarea
                  value={comment}
                  onChange={(e) => setComment(e.target.value)}
                  rows={3}
                  placeholder="Comment (optional)"
                />
                <div className="flex gap-2">
                  <Button
                    className="flex-1"
                    variant="outline"
                    disabled={reviewMut.isPending}
                    onClick={() => review("TRUE_POSITIVE")}
                  >
                    <Check className="h-3.5 w-3.5" />
                    True positive
                  </Button>
                  <Button
                    className="flex-1"
                    variant="outline"
                    disabled={reviewMut.isPending}
                    onClick={() => review("FALSE_POSITIVE")}
                  >
                    <X className="h-3.5 w-3.5" />
                    False positive
                  </Button>
                </div>
                {f.reviewedAt && (
                  <div className="text-[11px] text-muted-foreground">
                    Reviewed {formatDate(f.reviewedAt)}
                  </div>
                )}
                <div className="text-[11px] text-muted-foreground">
                  A verdict does not change the status.
                </div>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>Links</CardTitle>
              </CardHeader>
              <CardContent className="space-y-2 text-sm">
                <Row label="Host">
                  {programId ? (
                    <Link
                      to="/programs/$programId/hosts/$hostId"
                      params={{ programId, hostId: f.hostId }}
                      className="font-mono hover:underline"
                    >
                      {hostQ.data?.host ?? `#${f.hostId}`}
                    </Link>
                  ) : (
                    `#${f.hostId}`
                  )}
                </Row>
                <Row label="Requests">
                  {f.requestIds.length > 0 && programId ? (
                    <span className="flex flex-wrap justify-end gap-1.5">
                      {f.requestIds.map((id) => (
                        <Link
                          key={id}
                          to="/programs/$programId/hosts/$hostId/requests/$requestId"
                          params={{ programId, hostId: f.hostId, requestId: id }}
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
                <Row label="Jobs">
                  {f.jobIds.length > 0 ? (
                    <span className="flex flex-wrap justify-end gap-1.5">
                      {f.jobIds.map((id) => (
                        <Link
                          key={id}
                          to="/jobs/$jobId"
                          params={{ jobId: id }}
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
                <Row label="Hypothesis">
                  {f.hypothesisId ? (
                    <Link
                      to="/hypotheses/$hypothesisId"
                      params={{ hypothesisId: f.hypothesisId }}
                      className="font-mono hover:underline"
                    >
                      #{f.hypothesisId}
                    </Link>
                  ) : (
                    "—"
                  )}
                </Row>
                <Row label="Vulnerability">
                  <Link
                    to="/vulnerabilities/$id"
                    params={{ id: f.vulnerabilityId }}
                    className="hover:underline"
                  >
                    {vulnQ.data?.name ?? `#${f.vulnerabilityId}`}
                  </Link>
                </Row>
                <Row label="Created">{formatDate(f.creationDate)}</Row>
              </CardContent>
            </Card>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={deleteOpen}
        onOpenChange={setDeleteOpen}
        title="Delete finding?"
        destructive
        confirmLabel="Delete"
        onConfirm={async () => {
          try {
            await deleteMut.mutateAsync(findingId);
            toast({ title: "Finding deleted", variant: "success" });
            navigate({ to: "/findings" });
          } catch (e) {
            const msg = e instanceof ApiError ? e.message : "Delete failed";
            toast({ title: "Delete failed", description: msg, variant: "destructive" });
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
