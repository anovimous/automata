import * as React from "react";
import { KeyRound, Plus, Save, Trash2 } from "lucide-react";
import { useDeleteLoginGuide, useLoginGuide, usePutLoginGuide } from "@/hooks/useHosts";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input, Label, Textarea } from "@/components/ui/input";
import { ConfirmDialog } from "@/components/common/confirm-dialog";
import { useToast } from "@/components/ui/toast";
import { ApiError } from "@/lib/fetcher";
import { LOGIN_INSTRUCTIONS_MAX_LENGTH } from "@/types/domain";

/**
 * The login guide of a host: where to log in, how, and which URL tells whether a
 * session expired. A host may have none. Only a person writes it; the agent that
 * logs the research accounts in reads it. The URLs are not validated.
 */
export function LoginGuideCard({ hostId }: { hostId: number }) {
  const guideQ = useLoginGuide(hostId);
  const putGuide = usePutLoginGuide();
  const deleteGuide = useDeleteLoginGuide();
  const { toast } = useToast();

  const guide = guideQ.data ?? null;
  const [creating, setCreating] = React.useState(false);
  const [loginUrl, setLoginUrl] = React.useState("");
  const [instructions, setInstructions] = React.useState("");
  const [sessionCheckUrl, setSessionCheckUrl] = React.useState("");
  const [removeOpen, setRemoveOpen] = React.useState(false);

  React.useEffect(() => {
    setLoginUrl(guide?.loginUrl ?? "");
    setInstructions(guide?.loginInstructions ?? "");
    setSessionCheckUrl(guide?.sessionCheckUrl ?? "");
  }, [guide]);

  const showForm = guide !== null || creating;
  const complete = !!loginUrl.trim() && !!instructions.trim() && !!sessionCheckUrl.trim();
  const tooLong = instructions.length > LOGIN_INSTRUCTIONS_MAX_LENGTH;

  async function save() {
    try {
      await putGuide.mutateAsync({
        hostId,
        req: { loginUrl, loginInstructions: instructions, sessionCheckUrl },
      });
      setCreating(false);
      toast({ title: "Login guide saved", variant: "success" });
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : "Save failed";
      toast({ title: "Save failed", description: msg, variant: "destructive" });
    }
  }

  return (
    <Card className="mt-5">
      <CardHeader>
        <div className="flex items-center gap-2">
          <KeyRound className="h-3.5 w-3.5 text-muted-foreground" />
          <CardTitle>Login guide</CardTitle>
          {guide ? <Badge variant="success">Set</Badge> : <Badge variant="muted">None</Badge>}
        </div>
        {guide && (
          <Button
            variant="outline"
            size="icon"
            onClick={() => setRemoveOpen(true)}
            aria-label="Remove login guide"
          >
            <Trash2 className="h-3.5 w-3.5" />
          </Button>
        )}
      </CardHeader>
      <CardContent className="space-y-3">
        {!showForm ? (
          <div className="flex items-center justify-between gap-3">
            <div className="text-xs text-muted-foreground">
              This host has no login guide. Not every host needs one.
            </div>
            <Button size="sm" onClick={() => setCreating(true)}>
              <Plus className="h-3.5 w-3.5" />
              Create
            </Button>
          </div>
        ) : (
          <>
            <div className="space-y-1.5">
              <Label htmlFor="lg-login-url">Login URL</Label>
              <Input
                id="lg-login-url"
                value={loginUrl}
                onChange={(e) => setLoginUrl(e.target.value)}
                className="font-mono"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="lg-instructions">Login instructions</Label>
              <Textarea
                id="lg-instructions"
                value={instructions}
                onChange={(e) => setInstructions(e.target.value)}
                rows={5}
              />
              <div
                className={
                  tooLong
                    ? "text-[11px] text-destructive"
                    : "text-[11px] text-muted-foreground"
                }
              >
                {instructions.length} / {LOGIN_INSTRUCTIONS_MAX_LENGTH}
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="lg-check-url">Session check URL</Label>
              <Input
                id="lg-check-url"
                value={sessionCheckUrl}
                onChange={(e) => setSessionCheckUrl(e.target.value)}
                className="font-mono"
              />
              <div className="text-[11px] text-muted-foreground">
                A URL that tells whether a session has expired.
              </div>
            </div>
            <div className="flex justify-end gap-2">
              {creating && !guide && (
                <Button variant="ghost" size="sm" onClick={() => setCreating(false)}>
                  Cancel
                </Button>
              )}
              <Button
                size="sm"
                onClick={save}
                disabled={!complete || tooLong || putGuide.isPending}
              >
                <Save className="h-3.5 w-3.5" />
                Save
              </Button>
            </div>
          </>
        )}
      </CardContent>

      <ConfirmDialog
        open={removeOpen}
        onOpenChange={setRemoveOpen}
        title="Remove the login guide?"
        description="The host will have no login guide until a new one is written."
        destructive
        confirmLabel="Remove"
        onConfirm={async () => {
          try {
            await deleteGuide.mutateAsync({ hostId });
            toast({ title: "Login guide removed", variant: "success" });
          } catch (e) {
            const msg = e instanceof ApiError ? e.message : "Remove failed";
            toast({ title: "Remove failed", description: msg, variant: "destructive" });
          }
        }}
      />
    </Card>
  );
}
