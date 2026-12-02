import { Lock } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import type { HypothesisComplexity, HypothesisStatus, ParkReason } from "@/types/domain";

const STATUS: Record<HypothesisStatus, { label: string; variant: "success" | "warning" | "muted" | "accent" | "destructive" }> = {
  OPEN: { label: "Open", variant: "accent" },
  IN_TEST: { label: "In test", variant: "success" },
  PARKED: { label: "Parked", variant: "warning" },
  ABANDONED: { label: "Abandoned", variant: "muted" },
  KILLED: { label: "Killed", variant: "destructive" },
  CONCLUDED: { label: "Concluded", variant: "muted" },
};

export function HypothesisStatusPill({
  status,
  parkReason,
}: {
  status: HypothesisStatus;
  parkReason?: ParkReason | null;
}) {
  const s = STATUS[status] ?? { label: status, variant: "muted" as const };
  return (
    <Badge variant={s.variant}>
      {s.label}
      {status === "PARKED" && parkReason ? ` · ${parkReason.toLowerCase().replace("_", " ")}` : ""}
    </Badge>
  );
}

export function ComplexityPill({ complexity }: { complexity: HypothesisComplexity }) {
  return (
    <Badge variant={complexity === "EXTREME" ? "destructive" : complexity === "COMPLEX" ? "warning" : "muted"}>
      {complexity.toLowerCase()}
    </Badge>
  );
}

export function LockedMark({ locked }: { locked: boolean }) {
  if (!locked) return null;
  return <Lock className="h-3 w-3 text-muted-foreground" aria-label="Locked" />;
}
