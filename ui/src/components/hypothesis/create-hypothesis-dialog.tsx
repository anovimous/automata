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
import { Checkbox } from "@/components/ui/primitives";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { VulnerabilityMultiPicker } from "@/components/common/vulnerability-picker";
import { useAgentContexts, useResolvedTargets } from "@/hooks/useAgentContexts";
import { useCreateHypothesis, useHypotheses } from "@/hooks/useHypotheses";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";

const NONE = "__none__";
const THESIS_MAX = 2000;

function score(text: string): number | undefined {
  return text.trim() === "" ? undefined : Number(text);
}

/**
 * A person creates a hypothesis in the UI. The thesis, the requests (at least one, readable in the context)
 * and the classes (at least one) can never change afterwards; the core derives the complexity from them.
 */
export function CreateHypothesisDialog({
  open,
  onOpenChange,
  initialContextId,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  initialContextId?: number;
  onCreated?: (id: number | null) => void;
}) {
  const [contextId, setContextId] = React.useState("");
  const [thesis, setThesis] = React.useState("");
  const [requestIds, setRequestIds] = React.useState<number[]>([]);
  const [otherRequests, setOtherRequests] = React.useState("");
  const [vulnerabilityIds, setVulnerabilityIds] = React.useState<number[]>([]);
  const [parentId, setParentId] = React.useState(NONE);
  const [nextStep, setNextStep] = React.useState("");
  const [impact, setImpact] = React.useState("");
  const [likelihood, setLikelihood] = React.useState("");
  const [novelty, setNovelty] = React.useState("");
  const [cost, setCost] = React.useState("");
  const [budget, setBudget] = React.useState("");

  const contexts = useAgentContexts(undefined, { page: 0, size: 200 });
  const numericContext = contextId ? Number(contextId) : undefined;
  const targets = useResolvedTargets(numericContext ?? null);
  const parents = useHypotheses(
    numericContext ? { contextId: numericContext } : undefined,
    { page: 0, size: 100, sort: ["creationDate,desc"] },
  );
  const createMut = useCreateHypothesis();
  const { toast } = useToast();

  React.useEffect(() => {
    if (open) {
      setContextId(initialContextId ? String(initialContextId) : "");
      setThesis("");
      setRequestIds([]);
      setOtherRequests("");
      setVulnerabilityIds([]);
      setParentId(NONE);
      setNextStep("");
      setImpact("");
      setLikelihood("");
      setNovelty("");
      setCost("");
      setBudget("");
    }
  }, [open, initialContextId]);

  // the requests of another context do not apply
  React.useEffect(() => {
    setRequestIds([]);
    setParentId(NONE);
  }, [contextId]);

  const typedRequests = otherRequests
    .split(/[\s,]+/)
    .filter(Boolean)
    .map(Number)
    .filter((n) => Number.isInteger(n) && n > 0);
  const allRequests = Array.from(new Set([...requestIds, ...typedRequests]));
  const valid =
    !!numericContext &&
    thesis.trim().length > 0 &&
    thesis.length <= THESIS_MAX &&
    allRequests.length > 0 &&
    vulnerabilityIds.length > 0;

  function toggleRequest(id: number) {
    setRequestIds((prev) => (prev.includes(id) ? prev.filter((r) => r !== id) : [...prev, id]));
  }

  async function submit() {
    if (!valid || !numericContext) return;
    try {
      const id = await createMut.mutateAsync({
        contextId: numericContext,
        thesis: thesis.trim(),
        requestIds: allRequests,
        vulnerabilityIds,
        parentId: parentId === NONE ? undefined : Number(parentId),
        nextStep: nextStep.trim() || undefined,
        impact: score(impact),
        likelihood: score(likelihood),
        novelty: score(novelty),
        cost: score(cost),
        toolCallBudget: budget.trim() ? Number(budget) : undefined,
      });
      toast({ title: "Hypothesis created", variant: "success" });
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
          <DialogTitle>New hypothesis</DialogTitle>
          <DialogDescription>
            One idea to test. The thesis, the requests and the classes cannot change later.
          </DialogDescription>
        </DialogHeader>
        <div className="px-5 py-4 space-y-3 max-h-[70vh] overflow-y-auto">
          <div className="space-y-1.5">
            <Label>Agent context</Label>
            <Select value={contextId} onValueChange={setContextId}>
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
          <div className="space-y-1.5">
            <Label>Thesis</Label>
            <Textarea
              value={thesis}
              onChange={(e) => setThesis(e.target.value)}
              rows={3}
              placeholder="The invoice id is not checked against the caller"
            />
            <div
              className={
                thesis.length > THESIS_MAX
                  ? "text-[11px] text-destructive"
                  : "text-[11px] text-muted-foreground"
              }
            >
              {thesis.length} / {THESIS_MAX}
            </div>
          </div>
          <div className="space-y-1.5">
            <Label>Requests (at least one)</Label>
            {!numericContext ? (
              <div className="text-xs text-muted-foreground">Pick a context first.</div>
            ) : (
              <div className="max-h-40 overflow-y-auto rounded-md border border-border divide-y divide-border">
                {targets.data?.map((t) => (
                  <label
                    key={t.requestId}
                    className="flex items-center gap-2 px-2.5 py-1.5 text-[13px] cursor-pointer hover:bg-accent/40"
                  >
                    <Checkbox
                      checked={requestIds.includes(t.requestId)}
                      onCheckedChange={() => toggleRequest(t.requestId)}
                    />
                    <span className="font-mono text-xs">#{t.requestId}</span>
                  </label>
                ))}
                {targets.data && targets.data.length === 0 && (
                  <div className="px-2.5 py-3 text-xs text-muted-foreground">
                    The context has no resolved request.
                  </div>
                )}
              </div>
            )}
            <Input
              value={otherRequests}
              onChange={(e) => setOtherRequests(e.target.value)}
              placeholder="Other request ids readable in the context, e.g. 12, 15"
              className="font-mono"
            />
          </div>
          <div className="space-y-1.5">
            <Label>Classes (at least one)</Label>
            <VulnerabilityMultiPicker value={vulnerabilityIds} onChange={setVulnerabilityIds} />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1.5">
              <Label>Parent (optional)</Label>
              <Select value={parentId} onValueChange={setParentId} disabled={!numericContext}>
                <SelectTrigger>
                  <SelectValue placeholder="—" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE}>None</SelectItem>
                  {parents.data?.content.map((h) => (
                    <SelectItem key={h.id} value={String(h.id)}>
                      #{h.id} {h.thesis.slice(0, 40)}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label>Tool call budget</Label>
              <Input
                type="number"
                min={1}
                value={budget}
                onChange={(e) => setBudget(e.target.value)}
                placeholder="200"
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label>Next step (optional)</Label>
            <Input value={nextStep} onChange={(e) => setNextStep(e.target.value)} />
          </div>
          <div className="grid grid-cols-4 gap-3">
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
          </div>
        </div>
        <DialogFooter>
          <Button variant="ghost" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <Button onClick={submit} disabled={!valid || createMut.isPending}>
            Create
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
