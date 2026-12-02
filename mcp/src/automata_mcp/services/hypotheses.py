"""What the hypothesis tools do around one call to the core.

The core enforces every rule (the transition table, the lock, the ranges, who may change what) and
its message is shown. These functions only build the body and report the hypothesis afterwards.
"""

from typing import Any
from uuid import UUID

from mcp.server.mcpserver.exceptions import ToolError

from automata_mcp.core.client import CoreClient
from automata_mcp.core.errors import CoreError
from automata_mcp.core.models.enums import HypothesisStatus, ParkReason
from automata_mcp.core.models.hypotheses import (
    HypothesisCreation,
    HypothesisPatch,
    HypothesisStatusChange,
)

CREATED_NEXT_STEP = "claim_hypothesis to start testing it, or leave it open for another agent."


async def create_hypothesis(core: CoreClient, context_uuid: UUID, **fields: Any) -> dict[str, Any]:
    """Create the hypothesis; the core sets its status, complexity and creator."""
    creation = HypothesisCreation.model_validate(fields)
    hypothesis_id = await core.create_hypothesis(context_uuid, creation)
    return {"hypothesisId": hypothesis_id, "next_step": CREATED_NEXT_STEP}


async def read_back(core: CoreClient, context_uuid: UUID, hypothesis_id: int) -> dict[str, Any]:
    """The hypothesis as it is now, or a note that the action worked but it could not be read."""
    try:
        return (await core.get_hypothesis(context_uuid, hypothesis_id)).to_output()
    except CoreError as error:
        return {
            "hypothesisId": hypothesis_id,
            "updated": True,
            "note": f"The change succeeded, but the hypothesis could not be read back: {error}",
        }


async def update_hypothesis(
    core: CoreClient, context_uuid: UUID, hypothesis_id: int, actor: str, **fields: Any
) -> dict[str, Any]:
    """Send only the fields that were given, then return the hypothesis as it is now."""
    given = {key: value for key, value in fields.items() if value is not None}
    if not given:
        raise ToolError(
            "Give at least one field to change: next_step, impact, likelihood, novelty, cost, "
            "tool_call_budget, tool_calls_used or observation."
        )
    patch = HypothesisPatch.model_validate({**given, "actor": actor})
    await core.patch_hypothesis(context_uuid, hypothesis_id, patch)
    return await read_back(core, context_uuid, hypothesis_id)


async def move_hypothesis(
    core: CoreClient,
    context_uuid: UUID,
    hypothesis_id: int,
    status: HypothesisStatus,
    actor: str,
    *,
    park_reason: ParkReason | None = None,
    conclusion: str | None = None,
    reason: str | None = None,
) -> dict[str, Any]:
    """Move the hypothesis through the one status route, then return it as it is now."""
    change = HypothesisStatusChange(
        status=status,
        park_reason=park_reason,
        conclusion=conclusion,
        reason=reason,
        actor=actor,
    )
    await core.change_hypothesis_status(context_uuid, hypothesis_id, change)
    return await read_back(core, context_uuid, hypothesis_id)
