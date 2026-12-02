"""Tools that record and read intel: short facts about the target that agents share."""

from typing import Annotated, Any, Literal

from mcp.server.mcpserver import Context, MCPServer
from pydantic import Field

from automata_mcp.core.models.enums import IntelIssuer
from automata_mcp.core.models.intel import IntelCreation
from automata_mcp.state import AppState, get_state
from automata_mcp.tools.common import (
    CREATES,
    READ_ONLY,
    ContextUuid,
    PageNumber,
    page_output,
    parse_context_uuid,
)

IssuerName = Literal[
    "JS_ANALYST",
    "TRAFFIC_EXTENDER",
    "REQUEST_COMPONENTS_EXTENDER",
    "HUNTER",
    "CLASS_AGENT",
    "LOGIN_AGENT",
]
IntelPageSize = Annotated[int, Field(description="Items per page, 1 to 100.")]


def register(mcp: MCPServer[AppState]) -> None:
    @mcp.tool(annotations=CREATES)
    async def add_intel(
        context_uuid: ContextUuid,
        content: Annotated[
            str, Field(description="One short fact about the target, at most 250 characters.")
        ],
        issuer: Annotated[
            IssuerName, Field(description="Which kind of agent you are (HUMAN is for people).")
        ],
        ctx: Context[AppState, Any],
    ) -> dict[str, Any]:
        """Records one short fact about the target that other agents will read, for example "the
        API reads an X-Tenant header" or "uploads go to /files/{id}". `content` is at most 250
        characters; `issuer` says what kind of agent you are.

        Nothing can edit or delete an intel, and the core does not check for duplicates, so read
        list_intel first and add only what is new. Keep it to facts, never secrets or
        credentials. Returns the new `intelId`; the core's message is shown if the content is
        blank or too long.
        """
        state = get_state(ctx)
        creation = IntelCreation(content=content, issuer=IntelIssuer(issuer))
        intel_id = await state.core.create_intel(parse_context_uuid(context_uuid), creation)
        return {"intelId": intel_id}

    @mcp.tool(annotations=READ_ONLY)
    async def list_intel(
        context_uuid: ContextUuid,
        ctx: Context[AppState, Any],
        page: PageNumber = 0,
        size: IntelPageSize = 20,
    ) -> dict[str, Any]:
        """Lists the intel of your context, newest first: the facts that agents (and people)
        recorded about the target, each with its `issuer` and `creationDate`.

        Read it at the start of a session and before add_intel. It never includes the intel of
        other contexts (see list_other_contexts_intel). Results are paged: `nextPage` says which
        page to ask for next.
        """
        state = get_state(ctx)
        result = await state.core.list_intel(parse_context_uuid(context_uuid), page=page, size=size)
        return page_output(result, "intel")

    @mcp.tool(annotations=READ_ONLY)
    async def list_other_contexts_intel(
        context_uuid: ContextUuid,
        ctx: Context[AppState, Any],
        page: PageNumber = 0,
        size: IntelPageSize = 20,
    ) -> dict[str, Any]:
        """Lists the intel recorded in the other contexts of the same host, newest first. It is not
        about your own work and says nothing about which context wrote it: read it as hints
        about the host, and check them before you rely on them.

        Your own intel is in list_intel and is never mixed with this. Results are paged:
        `nextPage` says which page to ask for next.
        """
        state = get_state(ctx)
        result = await state.core.list_other_contexts_intel(
            parse_context_uuid(context_uuid), page=page, size=size
        )
        return page_output(result, "intel")
