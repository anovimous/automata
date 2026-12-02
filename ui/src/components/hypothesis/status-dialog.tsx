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
import { Label, Textarea } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useChangeHypothesisStatus } from "@/hooks/useHypotheses";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import type { HypothesisStatus, ParkReason } from "@/types/domain";

/** One status move of the human, with what the core asks for it (the core checks the table and answers 409). */
export interface StatusAction {
  key: string;
  label: string;
  status: HypothesisStatus;
  /** claim and release are the only moves that need no reason */
  reasonRequired: boolean;
  asksParkReason?: boolean;
  asksConclusion?: boolean;
  destructive?: boolean;
}

export const STATUS_ACTIONS: Record<string, StatusAction> = {
  claim: { key: "claim", label: "Claim", status: "IN_TEST", reasonRequired: false },
  release: { key: "release", label: "Release", status: "OPEN", reasonRequired: false },
  conclude: {
    key: "conclude",
    label: "Conclude",
    status: "CONCLUDED",
    reasonRequired: true,
    asksConclusion: true,
  },
  park: { key: "park", label: "Park", status: "PARKED", reasonRequired: true, asksParkReason: true },
  kill: { key: "kill", label: "Kill", status: "KILLED", reasonRequired: true, destructive: true },
  abandon: {
    key: "abandon",
    label: "Abandon",
    status: "ABANDONED",
    reasonRequired: true,
    destructive: true,
  },
  reopen: { key: "reopen", label: "Reopen", status: "OPEN", reasonRequired: true },
};

/** The moves worth offering from a status, following the table of the core. */
export function actionsFor(status: HypothesisStatus): StatusAction[] {
  const a = STATUS_ACTIONS;
  switch (status) {
    case "OPEN":
      return [a.claim, a.conclude, a.park, a.kill, a.abandon];
    case "IN_TEST":
      return [a.release, a.conclude, a.park, a.kill, a.abandon];
    case "PARKED":
      return [a.reopen, a.kill, a.abandon];
    default:
      return [a.reopen];
  }
}

const PARK_REASONS: ParkReason[] = ["HUMAN", "OTHER", "MODEL_REFUSAL", "STRATEGIST", "WAITING_TICKET"];

export function StatusDialog({
  hypothesisId,
  action,
  onClose,
}: {
  hypothesisId: number;
  action: StatusAction | null;
  onClose: () => void;
}) {
  const [reason, setReason] = React.useState("");
  const [conclusion, setConclusion] = React.useState("");
  const [parkReason, setParkReason] = React.useState<ParkReason>("HUMAN");
  const changeMut = useChangeHypothesisStatus();
  const { toast } = useToast();

  React.useEffect(() => {
    if (action) {
      setReason("");
      setConclusion("");
      setParkReason("HUMAN");
    }
  }, [action]);

  if (!action) return null;

  const disabled = (action.reasonRequired && !reason.trim()) || changeMut.isPending;

  async function submit() {
    if (!action) return;
    try {
      await changeMut.mutateAsync({
        id: hypothesisId,
        req: {
          status: action.status,
          parkReason: action.asksParkReason ? parkReason : undefined,
          conclusion: action.asksConclusion && conclusion.trim() ? conclusion.trim() : undefined,
          reason: reason.trim() || undefined,
        },
      });
      toast({ title: `${action.label}: done`, variant: "success" });
      onClose();
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "The move failed";
      toast({ title: `${action.label} failed`, description: msg, variant: "destructive" });
    }
  }

  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{action.label} hypothesis #{hypothesisId}</DialogTitle>
          <DialogDescription>
            It moves to {action.status.replace("_", " ").toLowerCase()}.
            {action.reasonRequired ? " A reason is required." : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="px-5 py-4 space-y-3">
          {action.asksParkReason && (
            <div className="space-y-1.5">
              <Label>Park reason</Label>
              <Select value={parkReason} onValueChange={(v) => setParkReason(v as ParkReason)}>
                <SelectTrigger>
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {PARK_REASONS.map((r) => (
                    <SelectItem key={r} value={r}>
                      {r.toLowerCase().replace("_", " ")}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          )}
          {action.asksConclusion && (
            <div className="space-y-1.5">
              <Label>Conclusion (optional)</Label>
              <Textarea value={conclusion} onChange={(e) => setConclusion(e.target.value)} rows={3} />
            </div>
          )}
          <div className="space-y-1.5">
            <Label>Reason{action.reasonRequired ? "" : " (optional)"}</Label>
            <Textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={2} />
          </div>
        </div>
        <DialogFooter>
          <Button variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button
            variant={action.destructive ? "destructive" : "default"}
            onClick={submit}
            disabled={disabled}
          >
            {action.label}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
