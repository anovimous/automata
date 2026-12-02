"""Tools for the credentials and the session of a tenant of the context."""

from typing import Annotated, Any

from mcp.server.mcpserver import Context, MCPServer
from pydantic import Field

from automata_mcp.core.errors import CoreNotFound
from automata_mcp.core.models.tenants import AuthNameValuePair, TenantSessionPayload
from automata_mcp.state import AppState, get_state
from automata_mcp.tools.common import (
    IDEMPOTENT_WRITE,
    READ_ONLY,
    ContextUuid,
    hints,
    parse_context_uuid,
)

TenantId = Annotated[int, Field(description="Id of a tenant of the context (see list_tenants).")]
NOT_IN_CONTEXT = "Not found, or not a tenant of this context."
NO_CREDENTIALS = " A tenant has no credentials until a person sets them."


def register(mcp: MCPServer[AppState]) -> None:
    @mcp.tool(annotations=READ_ONLY)
    async def get_tenant_credentials(
        context_uuid: ContextUuid, tenant_id: TenantId, ctx: Context[AppState, Any]
    ) -> dict[str, Any]:
        """Returns the credentials of a tenant of the context: its `password` and, when it has
        one, its `totpSeed`, so you can log the research account in.

        Use them only to log the account in, then record the session with set_tenant_session.
        They are secrets: never copy them into a finding, a job description or any other text. A
        tenant that is not in your context answers "not found", and so does a tenant a person has
        not set credentials for.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_IN_CONTEXT + NO_CREDENTIALS}):
            credentials = await state.core.get_tenant_credentials(
                parse_context_uuid(context_uuid), tenant_id
            )
        return credentials.to_output()

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def set_tenant_session(
        context_uuid: ContextUuid,
        tenant_id: TenantId,
        populated_at: Annotated[
            str,
            Field(
                description=(
                    "When you obtained this session, an ISO-8601 instant such as "
                    "2026-10-20T09:00:00Z."
                )
            ),
        ],
        ctx: Context[AppState, Any],
        headers: Annotated[
            list[AuthNameValuePair] | None,
            Field(description="Headers every job of the tenant sends: [{key, value}]."),
        ] = None,
        cookies: Annotated[
            list[AuthNameValuePair] | None,
            Field(description="Cookies every job of the tenant sends: [{key, value}]."),
        ] = None,
        query_parameters: Annotated[
            list[AuthNameValuePair] | None,
            Field(description="Query parameters of the session: [{key, value}]."),
        ] = None,
        life_time_in_seconds: Annotated[
            str | None,
            Field(
                description=(
                    "When the session stops being valid, as an ISO-8601 instant (the name says "
                    "seconds but it is a date and time). Leave it out when you do not know."
                )
            ),
        ] = None,
    ) -> dict[str, Any]:
        """Replaces the whole session of a tenant of your context: what the jobs that run as this
        tenant send to the host (headers, cookies, query parameters). Whatever the tenant had
        before is gone, so give every header and cookie you want kept.

        Give `populated_at` (when you logged in) and at least one non-empty list; the core
        refuses the rest. The core only stores the session: it does not check whether it has
        expired, so write the lifetime when you know it. The jobs created afterwards use this
        session; a job already prepared keeps what it was prepared with.
        """
        state = get_state(ctx)
        session = TenantSessionPayload(
            headers=headers or [],
            cookies=cookies or [],
            query_parameters=query_parameters or [],
            life_time_in_seconds=life_time_in_seconds,
            populated_at=populated_at,
        )
        with hints({CoreNotFound: NOT_IN_CONTEXT}):
            await state.core.set_tenant_session(
                parse_context_uuid(context_uuid), tenant_id, session
            )
        return {"tenantId": tenant_id, "sessionSet": True, "populatedAt": populated_at}
