"""What the finding tools do around one call to the core.

The core scopes the findings to the context and enforces every rule (what may be edited, what each
field must hold, the ranges, the visibility). These functions only build the body and report the
outcome.
"""

from typing import Any
from uuid import UUID

from mcp.server.mcpserver.exceptions import ToolError

from automata_mcp.core.client import CoreClient
from automata_mcp.core.errors import CoreError
from automata_mcp.core.models.findings import AiFindingCreation, FindingPatch

REVIEW_NOTE = (
    "A human will review this finding; their verdict (TRUE_POSITIVE or FALSE_POSITIVE) and "
    "comment will appear in get_finding."
)

UPDATABLE = (
    "severity, confidence, status, evidence, impact, severity_vector, ai_description, "
    "finder_reasoning, state_changing, hypothesis_id, request_ids, job_ids, caido_request_ids, "
    "preconditions or reproduction_steps"
)


async def create_finding(core: CoreClient, context_uuid: UUID, **fields: Any) -> dict[str, Any]:
    """Create the finding; the core sets the creator and the context and checks every field."""
    creation = AiFindingCreation.model_validate(fields)
    finding_id = await core.create_finding(context_uuid, creation)
    return {"findingId": finding_id, "next_step": REVIEW_NOTE}


async def update_finding(
    core: CoreClient, context_uuid: UUID, finding_id: int, **fields: Any
) -> dict[str, Any]:
    """Send only the fields that were given (a list replaces the whole list), then return the
    finding as it is now."""
    given = {key: value for key, value in fields.items() if value is not None}
    if not given:
        raise ToolError(f"Give at least one field to change: {UPDATABLE}.")
    patch = FindingPatch.model_validate(given)
    await core.update_finding(context_uuid, finding_id, patch)
    try:
        return (await core.get_finding(context_uuid, finding_id)).to_output()
    except CoreError as error:
        return {
            "findingId": finding_id,
            "updated": True,
            "note": f"The update succeeded, but the finding could not be read back: {error}",
        }
