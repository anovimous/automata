import * as React from "react";
import { ArrowDown, ArrowUp, Plus, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";

/** An ordered list of texts with add, remove and reorder rows (the preconditions, the reproduction steps). */
export function StringListEditor({
  value,
  onChange,
  placeholder,
  addLabel,
}: {
  value: string[];
  onChange: (next: string[]) => void;
  placeholder?: string;
  addLabel: string;
}) {
  function set(i: number, text: string) {
    onChange(value.map((v, j) => (j === i ? text : v)));
  }
  function move(i: number, by: -1 | 1) {
    const j = i + by;
    if (j < 0 || j >= value.length) return;
    const next = [...value];
    [next[i], next[j]] = [next[j], next[i]];
    onChange(next);
  }
  return (
    <div className="space-y-1.5">
      {value.map((text, i) => (
        <div key={i} className="flex items-center gap-1.5">
          <span className="w-5 text-right text-[11px] font-mono tabular-nums text-muted-foreground">
            {i + 1}.
          </span>
          <Input value={text} onChange={(e) => set(i, e.target.value)} placeholder={placeholder} />
          <Button
            type="button"
            variant="ghost"
            size="icon"
            aria-label="Move up"
            disabled={i === 0}
            onClick={() => move(i, -1)}
          >
            <ArrowUp className="h-3.5 w-3.5" />
          </Button>
          <Button
            type="button"
            variant="ghost"
            size="icon"
            aria-label="Move down"
            disabled={i === value.length - 1}
            onClick={() => move(i, 1)}
          >
            <ArrowDown className="h-3.5 w-3.5" />
          </Button>
          <Button
            type="button"
            variant="ghost"
            size="icon"
            aria-label="Remove"
            onClick={() => onChange(value.filter((_, j) => j !== i))}
          >
            <X className="h-3.5 w-3.5" />
          </Button>
        </div>
      ))}
      <Button type="button" variant="outline" size="sm" onClick={() => onChange([...value, ""])}>
        <Plus className="h-3 w-3" />
        {addLabel}
      </Button>
    </div>
  );
}

/** A list of numeric ids shown as chips, with a field to add one (requests, jobs, Caido requests). */
export function IdListEditor({
  value,
  onChange,
  placeholder,
}: {
  value: number[];
  onChange: (next: number[]) => void;
  placeholder: string;
}) {
  const [draft, setDraft] = React.useState("");
  const valid = /^\d+$/.test(draft.trim());
  function add() {
    if (!valid) return;
    const id = Number(draft.trim());
    if (!value.includes(id)) onChange([...value, id]);
    setDraft("");
  }
  return (
    <div className="space-y-1.5">
      <div className="flex flex-wrap gap-1.5">
        {value.length === 0 && <span className="text-xs text-muted-foreground">None</span>}
        {value.map((id) => (
          <Badge key={id} variant="accent" className="gap-1 font-mono normal-case">
            #{id}
            <button
              type="button"
              aria-label={`Remove ${id}`}
              onClick={() => onChange(value.filter((v) => v !== id))}
            >
              <X className="h-3 w-3" />
            </button>
          </Badge>
        ))}
      </div>
      <div className="flex gap-1.5">
        <Input
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter") {
              e.preventDefault();
              add();
            }
          }}
          inputMode="numeric"
          placeholder={placeholder}
          className="font-mono"
        />
        <Button type="button" variant="outline" disabled={!valid} onClick={add}>
          Add
        </Button>
      </div>
    </div>
  );
}

/** The steps as the core wants them: blank ones dropped, text trimmed. */
export function cleanSteps(steps: string[]): string[] {
  return steps.map((s) => s.trim()).filter((s) => s.length > 0);
}
