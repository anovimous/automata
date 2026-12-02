import * as React from "react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input, Label, Textarea } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useCreateFinding } from "@/hooks/useFindings";
import { useVulnerabilities } from "@/hooks/useResources";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { useHost } from "@/hooks/useHosts";
import { Checkbox } from "@/components/ui/primitives";
import { IdListEditor, StringListEditor, cleanSteps } from "./list-editors";
import type { FindingStatus } from "@/types/domain";

const MAX_IMPACT = 2000;
const MAX_VECTOR = 255;
const MAX_REASONING = 2000;

/** Report a finding by hand (the AI agent reports its own through the MCP server). */
export function CreateFindingDialog({
  open,
  onOpenChange,
  initialHostId,
  initialRequestId,
  initialJobId,
  initialHypothesisId,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  initialHostId?: number;
  initialRequestId?: number;
  initialJobId?: number;
  initialHypothesisId?: number;
  onCreated?: (id: number | null) => void;
}) {
  const [hostId, setHostId] = React.useState("");
  const [requestIds, setRequestIds] = React.useState<number[]>([]);
  const [jobIds, setJobIds] = React.useState<number[]>([]);
  const [caidoIds, setCaidoIds] = React.useState<number[]>([]);
  const [hypothesisId, setHypothesisId] = React.useState("");
  const [vulnId, setVulnId] = React.useState("");
  const [severity, setSeverity] = React.useState("5");
  const [vector, setVector] = React.useState("");
  const [confidence, setConfidence] = React.useState("5");
  const [status, setStatus] = React.useState<FindingStatus>("SUGGESTED");
  const [evidence, setEvidence] = React.useState("");
  const [impact, setImpact] = React.useState("");
  const [preconditions, setPreconditions] = React.useState<string[]>([]);
  const [steps, setSteps] = React.useState<string[]>([""]);
  const [reasoning, setReasoning] = React.useState("");
  const [stateChanging, setStateChanging] = React.useState(false);

  const vulns = useVulnerabilities({ pageable: { page: 0, size: 200 } });
  const hostQ = useHost(/^\d+$/.test(hostId) ? Number(hostId) : null);
  const createMut = useCreateFinding();
  const { toast } = useToast();

  React.useEffect(() => {
    if (open) {
      setHostId(initialHostId ? String(initialHostId) : "");
      setRequestIds(initialRequestId ? [initialRequestId] : []);
      setJobIds(initialJobId ? [initialJobId] : []);
      setCaidoIds([]);
      setHypothesisId(initialHypothesisId ? String(initialHypothesisId) : "");
      setVulnId("");
      setSeverity("5");
      setVector("");
      setConfidence("5");
      setStatus("SUGGESTED");
      setEvidence("");
      setImpact("");
      setPreconditions([]);
      setSteps([""]);
      setReasoning("");
      setStateChanging(false);
    }
  }, [open, initialHostId, initialRequestId, initialJobId, initialHypothesisId]);

  const sev = Number(severity);
  const conf = Number(confidence);
  const cleanedSteps = cleanSteps(steps);
  const problems: string[] = [];
  if (!/^\d+$/.test(hostId)) problems.push("The host id is required.");
  if (hypothesisId && !/^\d+$/.test(hypothesisId)) problems.push("The hypothesis id is a number.");
  if (!vulnId) problems.push("Pick the vulnerability.");
  if (!(sev >= 0 && sev <= 10)) problems.push("Severity is between 0 and 10.");
  if (!(conf >= 0 && conf <= 10)) problems.push("Confidence is between 0 and 10.");
  if (vector.length > MAX_VECTOR) problems.push(`The severity vector is at most ${MAX_VECTOR} characters.`);
  if (!evidence.trim()) problems.push("Evidence is required.");
  if (!impact.trim()) problems.push("Impact is required.");
  if (impact.length > MAX_IMPACT) problems.push(`Impact is at most ${MAX_IMPACT} characters.`);
  if (reasoning.length > MAX_REASONING)
    problems.push(`Finder reasoning is at most ${MAX_REASONING} characters.`);
  if (cleanedSteps.length === 0) problems.push("At least one reproduction step is required.");

  async function submit() {
    if (problems.length > 0) return;
    try {
      const preconds = cleanSteps(preconditions);
      const id = await createMut.mutateAsync({
        hostId: Number(hostId),
        requestIds,
        jobIds,
        caidoRequestIds: caidoIds,
        hypothesisId: hypothesisId ? Number(hypothesisId) : undefined,
        vulnerabilityId: Number(vulnId),
        severity: sev,
        severityVector: vector.trim() || undefined,
        confidence: conf,
        status,
        evidence: evidence.trim(),
        impact: impact.trim(),
        preconditions: preconds.length > 0 ? preconds : undefined,
        reproductionSteps: cleanedSteps,
        finderReasoning: reasoning.trim() || undefined,
        stateChanging,
        createdBy: "USER",
      });
      toast({ title: "Finding created", variant: "success" });
      onOpenChange(false);
      onCreated?.(id);
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Create failed";
      toast({ title: "Create failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-2xl">
        <DialogHeader>
          <DialogTitle>Report a finding</DialogTitle>
          <DialogDescription>
            The host is required and is not derived from the requests. Severity is CVSS (0–10).
            Requests and jobs are optional.
          </DialogDescription>
        </DialogHeader>
        <div className="px-5 py-4 space-y-3 max-h-[70vh] overflow-y-auto">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1.5">
              <Label>Host id</Label>
              <Input
                value={hostId}
                onChange={(e) => setHostId(e.target.value)}
                inputMode="numeric"
                className="font-mono"
              />
              {hostQ.data && (
                <div className="text-[11px] text-muted-foreground font-mono">{hostQ.data.host}</div>
              )}
            </div>
            <div className="space-y-1.5">
              <Label>Hypothesis id (optional)</Label>
              <Input
                value={hypothesisId}
                onChange={(e) => setHypothesisId(e.target.value)}
                inputMode="numeric"
                className="font-mono"
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label>Requests (optional)</Label>
            <IdListEditor value={requestIds} onChange={setRequestIds} placeholder="Request id" />
          </div>
          <div className="space-y-1.5">
            <Label>Jobs (optional)</Label>
            <IdListEditor value={jobIds} onChange={setJobIds} placeholder="Job id" />
          </div>
          <div className="space-y-1.5">
            <Label>Caido requests (optional)</Label>
            <IdListEditor value={caidoIds} onChange={setCaidoIds} placeholder="Caido request id" />
          </div>
          <div className="space-y-1.5">
            <Label>Vulnerability</Label>
            <Select value={vulnId} onValueChange={setVulnId}>
              <SelectTrigger>
                <SelectValue placeholder="Pick one" />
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
          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1.5">
              <Label>Severity</Label>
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
            <div className="space-y-1.5">
              <Label>Status</Label>
              <Select value={status} onValueChange={(v) => setStatus(v as FindingStatus)}>
                <SelectTrigger>
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="SUGGESTED">Suggested</SelectItem>
                  <SelectItem value="CONFIRMED">Confirmed</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1.5">
            <Label>Severity vector (optional, CVSS 4.0)</Label>
            <Input value={vector} onChange={(e) => setVector(e.target.value)} className="font-mono" />
          </div>
          <div className="space-y-1.5">
            <Label>Evidence (required)</Label>
            <Textarea value={evidence} onChange={(e) => setEvidence(e.target.value)} rows={3} />
          </div>
          <div className="space-y-1.5">
            <Label>
              Impact (required){" "}
              <span className="text-muted-foreground font-normal">
                {impact.length}/{MAX_IMPACT}
              </span>
            </Label>
            <Textarea value={impact} onChange={(e) => setImpact(e.target.value)} rows={2} />
          </div>
          <div className="space-y-1.5">
            <Label>Preconditions (optional)</Label>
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
            <Label>Finder reasoning (optional)</Label>
            <Textarea value={reasoning} onChange={(e) => setReasoning(e.target.value)} rows={2} />
          </div>
          <label className="flex items-center gap-2 text-sm">
            <Checkbox checked={stateChanging} onCheckedChange={(c) => setStateChanging(c === true)} />
            The reproduction changes state on the target
          </label>
          {problems.length > 0 && (
            <ul className="text-[11px] text-muted-foreground list-disc pl-4 space-y-0.5">
              {problems.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          )}
        </div>
        <DialogFooter>
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <Button onClick={submit} disabled={problems.length > 0 || createMut.isPending}>
            Create
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
