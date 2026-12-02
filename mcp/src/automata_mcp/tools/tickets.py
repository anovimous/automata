"""Tools that raise and follow tickets: how an agent asks a person something without stopping."""

from typing import Annotated, Any, Literal

from mcp.server.mcpserver import Context, MCPServer
from pydantic import Field

from automata_mcp.core.errors import CoreConflict, CoreNotFound
from automata_mcp.core.models.enums import (
    Method,
    TicketAnswer,
    TicketStatus,
    TicketType,
)
from automata_mcp.core.models.tickets import TicketCreation, TicketWithdrawal
from automata_mcp.state import AppState, get_state
from automata_mcp.tools.common import (
    CREATES,
    IDEMPOTENT_WRITE,
    READ_ONLY,
    ContextUuid,
    PageNumber,
    hints,
    page_output,
    parse_context_uuid,
)

ActorLabel = Annotated[
    Literal[
        "HUNTER",
        "STRATEGIST",
        "CLASS_AGENT",
        "JS_ANALYST",
        "TRAFFIC_EXTENDER",
        "REQUEST_COMPONENTS_EXTENDER",
        "LOGIN_AGENT",
    ],
    Field(description="Which agent you are; the core stores it as who raised or withdrew it."),
]
TicketId = Annotated[int, Field(description="Id of a ticket (from list_tickets).")]
TicketTypeName = Literal["APPROVE_ACTION", "SCOPE_EXPANSION", "CREDENTIAL", "QUESTION", "INFRA"]
StatusName = Literal["WAITING", "ANSWERED", "EXPIRED", "WITHDRAWN"]
AnswerName = Literal[
    "APPROVED", "APPROVED_WITH_LIMITS", "REJECTED", "DONE", "IGNORED", "TENANT_RETIRED"
]

NOT_OF_CONTEXT = "Not found, or not a ticket of this context."
CREATE_404 = (
    "A request or the tenant is not one of this context, or the hypothesis is not a hypothesis "
    "of this context."
)
NOT_WAITING = "Only a ticket that is still WAITING can be withdrawn."


def register(mcp: MCPServer[AppState]) -> None:
    @mcp.tool(annotations=CREATES)
    async def create_ticket(
        context_uuid: ContextUuid,
        type: Annotated[TicketTypeName, Field(description="What you ask; see the tool text.")],
        description: Annotated[
            str, Field(description="What you want or ask, and why (up to 2,000 characters).")
        ],
        actor: ActorLabel,
        ctx: Context[AppState, Any],
        risk: Annotated[
            str | None, Field(description="APPROVE_ACTION only: what could go wrong (up to 1,000).")
        ] = None,
        method: Annotated[
            Literal["GET", "POST", "PUT", "PATCH", "DELETE", "HEAD"] | None,
            Field(description="APPROVE_ACTION only: the method of the request pattern."),
        ] = None,
        path: Annotated[
            str | None,
            Field(
                description=(
                    "APPROVE_ACTION only: the path pattern in Automata's variable format, for "
                    "example /api/v2/invoices/4@INT (a number segment is <position>@INT, a UUID "
                    "<position>@GUID)."
                )
            ),
        ] = None,
        request_ids: Annotated[
            list[int] | None,
            Field(description="SCOPE_EXPANSION only: the requests to add, of the host."),
        ] = None,
        tenant_id: Annotated[
            int | None, Field(description="CREDENTIAL only: the tenant that has the problem.")
        ] = None,
        hypothesis_id: Annotated[
            int | None, Field(description="The hypothesis this is about, one of your context.")
        ] = None,
    ) -> dict[str, Any]:
        """Raises a ticket: you ask a person something and carry on with other work. A person
        answers in the Automata UI; you cannot answer a ticket yourself.

        Types and what each needs: APPROVE_ACTION (permission for an action that changes state:
        `method` and `path`, a request pattern in Automata's variable format, optional `risk`; a
        hook may need an approved ticket before such a request), SCOPE_EXPANSION (requests to add
        to the scope: `request_ids` of the host), CREDENTIAL (a login problem: optional
        `tenant_id`), QUESTION (a question to a person) and INFRA (an infrastructure problem). A
        field that belongs to another type is refused. If you wait for the answer, park the
        hypothesis with park_reason WAITING_TICKET: the core opens it again by itself when no
        ticket of it is waiting. A ticket may expire after the hours the context sets (QUESTION,
        APPROVE_ACTION and SCOPE_EXPANSION only), which abandons its hypothesis.

        Returns the new `ticketId`. The core's message is shown if a field is wrong.
        """
        state = get_state(ctx)
        creation = TicketCreation(
            type=TicketType(type),
            description=description,
            risk=risk,
            method=Method(method) if method else None,
            path=path,
            request_ids=request_ids,
            tenant_id=tenant_id,
            hypothesis_id=hypothesis_id,
            actor=actor,
        )
        with hints({CoreNotFound: CREATE_404}):
            ticket_id = await state.core.create_ticket(parse_context_uuid(context_uuid), creation)
        return {
            "ticketId": ticket_id,
            "next_step": "a person answers it in the UI; read it again with get_ticket.",
        }

    @mcp.tool(annotations=READ_ONLY)
    async def list_tickets(
        context_uuid: ContextUuid,
        ctx: Context[AppState, Any],
        status: Annotated[
            list[StatusName] | None, Field(description="Only tickets in one of these statuses.")
        ] = None,
        type: Annotated[TicketTypeName | None, Field(description="Only this type.")] = None,
        hypothesis_id: Annotated[
            int | None, Field(description="Only the tickets of this hypothesis.")
        ] = None,
        answer: Annotated[
            list[AnswerName] | None, Field(description="Only tickets answered with one of these.")
        ] = None,
        page: PageNumber = 0,
        size: Annotated[int, Field(description="Items per page, 1 to 100.")] = 20,
    ) -> dict[str, Any]:
        """Lists the tickets of your context, newest first, each with its type, `status`,
        description, pattern or requests or tenant, hypothesis, who raised it, the `answer` and
        `answerText`, and the times (`answeredAt`, `expiresAt`).

        Filter `status` WAITING for what is still open; `type` APPROVE_ACTION with `status`
        ANSWERED and `answer` APPROVED or APPROVED_WITH_LIMITS for the approvals you have (the
        limits are in `answerText`). The core only stores the pattern and never matches a request
        against it, and it never stops returning an approved ticket. Results are paged:
        `nextPage` says which page to ask for next.
        """
        state = get_state(ctx)
        result = await state.core.list_tickets(
            parse_context_uuid(context_uuid),
            statuses=[TicketStatus(item) for item in status] if status else None,
            type=TicketType(type) if type else None,
            hypothesis_id=hypothesis_id,
            answers=[TicketAnswer(item) for item in answer] if answer else None,
            page=page,
            size=size,
        )
        return page_output(result, "tickets")

    @mcp.tool(annotations=READ_ONLY)
    async def get_ticket(
        context_uuid: ContextUuid, ticket_id: TicketId, ctx: Context[AppState, Any]
    ) -> dict[str, Any]:
        """Returns one ticket in full, with its answer, the text of the answer (a QUESTION is
        answered with text only, an approval with limits has them as text) and its times.

        A ticket of another context answers "not found".
        """
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_OF_CONTEXT}):
            ticket = await state.core.get_ticket(parse_context_uuid(context_uuid), ticket_id)
        return ticket.to_output()

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def withdraw_ticket(
        context_uuid: ContextUuid,
        ticket_id: TicketId,
        actor: ActorLabel,
        ctx: Context[AppState, Any],
    ) -> dict[str, Any]:
        """Withdraws a ticket you no longer need. Only a ticket that is still WAITING can be
        withdrawn; an answered, expired or withdrawn one cannot change.

        If it was the last waiting ticket of a hypothesis parked with WAITING_TICKET, the core
        opens the hypothesis again.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_OF_CONTEXT, CoreConflict: NOT_WAITING}):
            await state.core.withdraw_ticket(
                parse_context_uuid(context_uuid), ticket_id, TicketWithdrawal(actor=actor)
            )
        return {"ticketId": ticket_id, "withdrawn": True}
