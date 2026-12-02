"""Tools for the hypotheses of the context: the ideas under test and their lifecycle."""

from typing import Annotated, Any, Literal

from mcp.server.mcpserver import Context, MCPServer
from pydantic import Field

from automata_mcp.core.errors import CoreConflict, CoreNotFound
from automata_mcp.core.models.enums import (
    Complexity,
    HypothesisStatus,
    ParkReason,
)
from automata_mcp.services import hypotheses as hypothesis_service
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
    Field(description="Which agent you are; the core stores it in the history of the hypothesis."),
]
HypothesisId = Annotated[int, Field(description="Id of a hypothesis (from list_hypotheses).")]
StatusName = Literal["OPEN", "IN_TEST", "PARKED", "ABANDONED", "KILLED", "CONCLUDED"]
ParkReasonName = Literal["MODEL_REFUSAL", "STRATEGIST", "HUMAN", "WAITING_TICKET", "OTHER"]
Score = Annotated[float | None, Field(description="A number from 0.0 to 1.0.")]
ReasonText = Annotated[
    str | None, Field(description="Why, in a sentence. Required for every move but claim/release.")
]

NOT_OF_CONTEXT = "Not found, or not a hypothesis of this context."
CREATE_404 = (
    "A request is not readable in this context, a vulnerability does not exist, or the parent is "
    "not a hypothesis of this context."
)
LOCKED_OR_REFUSED = (
    "The move is not allowed from the hypothesis's current status, or it is locked (only a person "
    "can change a locked hypothesis, except `tool_calls_used`)."
)


def register(mcp: MCPServer[AppState]) -> None:
    @mcp.tool(annotations=CREATES)
    async def create_hypothesis(
        context_uuid: ContextUuid,
        thesis: Annotated[
            str, Field(description="The idea to test, in one or two sentences (up to 2,000).")
        ],
        request_ids: Annotated[
            list[int],
            Field(description="The requests it is about; each must be readable in your context."),
        ],
        vulnerability_ids: Annotated[
            list[int], Field(description="The vulnerability classes it is about (the ids).")
        ],
        actor: ActorLabel,
        ctx: Context[AppState, Any],
        parent_id: Annotated[
            int | None, Field(description="A hypothesis of your context this one comes from.")
        ] = None,
        next_step: Annotated[str | None, Field(description="What to do next to test it.")] = None,
        impact: Score = None,
        likelihood: Score = None,
        novelty: Score = None,
        cost: Score = None,
        tool_call_budget: Annotated[
            int | None, Field(description="Tool calls allowed for it; the core's default is 200.")
        ] = None,
    ) -> dict[str, Any]:
        """Records a hypothesis: one idea to test on some requests for some vulnerability classes.
        It starts OPEN. Read list_hypotheses first so you do not repeat an idea.

        The `thesis`, the requests (at least one) and the classes (at least one) are fixed: they
        can never change, so choose them well. The core derives `complexity` from them: SIMPLE (one
        request, one class), COMPLEX (several requests, one class) or EXTREME (several classes).
        The four scores (impact, likelihood, novelty, cost) are optional numbers from 0 to 1; no
        total is kept. `actor` says which agent you are.

        Returns the new `hypothesisId`. The core checks every field and its message is shown.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: CREATE_404}):
            return await hypothesis_service.create_hypothesis(
                state.core,
                parse_context_uuid(context_uuid),
                thesis=thesis,
                request_ids=request_ids,
                vulnerability_ids=vulnerability_ids,
                actor=actor,
                parent_id=parent_id,
                next_step=next_step,
                impact=impact,
                likelihood=likelihood,
                novelty=novelty,
                cost=cost,
                tool_call_budget=tool_call_budget,
            )

    @mcp.tool(annotations=READ_ONLY)
    async def list_hypotheses(
        context_uuid: ContextUuid,
        ctx: Context[AppState, Any],
        status: Annotated[
            list[StatusName] | None, Field(description="Only hypotheses in one of these statuses.")
        ] = None,
        complexity: Annotated[
            Literal["SIMPLE", "COMPLEX", "EXTREME"] | None,
            Field(description="Only this complexity."),
        ] = None,
        vulnerability_id: Annotated[
            int | None, Field(description="Only hypotheses about this vulnerability class.")
        ] = None,
        parent_id: Annotated[
            int | None, Field(description="Only the children of this hypothesis.")
        ] = None,
        locked: Annotated[
            bool | None, Field(description="Only locked (true) or unlocked (false) ones.")
        ] = None,
        page: PageNumber = 0,
        size: Annotated[int, Field(description="Items per page, 1 to 100.")] = 20,
    ) -> dict[str, Any]:
        """Lists the hypotheses of your context, newest first: the ledger of ideas. Each has its
        `status`, `complexity`, `locked`, requests, classes, scores, next step and tool-call usage.

        Read it before creating a hypothesis (do not repeat an idea) and to pick one to work on:
        filter `status` OPEN for what nobody is testing. Hypotheses of other contexts are never
        shown. Results are paged: `nextPage` says which page to ask for next; get_hypothesis gives
        one in full.
        """
        state = get_state(ctx)
        result = await state.core.list_hypotheses(
            parse_context_uuid(context_uuid),
            statuses=[HypothesisStatus(item) for item in status] if status else None,
            complexity=Complexity(complexity) if complexity else None,
            vulnerability_id=vulnerability_id,
            parent_id=parent_id,
            locked=locked,
            page=page,
            size=size,
        )
        return page_output(result, "hypotheses")

    @mcp.tool(annotations=READ_ONLY)
    async def get_hypothesis(
        context_uuid: ContextUuid, hypothesis_id: HypothesisId, ctx: Context[AppState, Any]
    ) -> dict[str, Any]:
        """Returns one hypothesis in full: thesis, status (and the park reason when parked),
        complexity, `locked`, requests, classes, parent and children, scores, `nextStep`, the tool
        call budget and usage, your `observation`, the `conclusion` and the last `reason`.

        A hypothesis of another context answers "not found". The history of the changes is in
        list_hypothesis_events.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_OF_CONTEXT}):
            hypothesis = await state.core.get_hypothesis(
                parse_context_uuid(context_uuid), hypothesis_id
            )
        return hypothesis.to_output()

    @mcp.tool(annotations=READ_ONLY)
    async def list_hypothesis_events(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        ctx: Context[AppState, Any],
        page: PageNumber = 0,
        size: Annotated[int, Field(description="Items per page, 1 to 100.")] = 20,
    ) -> dict[str, Any]:
        """Lists the history of a hypothesis, newest first: who (`actorType` and `actorLabel`)
        did what and when: created, status changes with their `reason` (and the `parkReason` of a
        park), locks and unlocks, and changes of the next step or the budget.

        Read it to see why a hypothesis was parked, killed or reopened before you act on it.
        Results are paged: `nextPage` says which page to ask for next.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_OF_CONTEXT}):
            result = await state.core.list_hypothesis_events(
                parse_context_uuid(context_uuid), hypothesis_id, page=page, size=size
            )
        return page_output(result, "events")

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def update_hypothesis(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        actor: ActorLabel,
        ctx: Context[AppState, Any],
        next_step: Annotated[str | None, Field(description="What to do next to test it.")] = None,
        impact: Score = None,
        likelihood: Score = None,
        novelty: Score = None,
        cost: Score = None,
        tool_call_budget: Annotated[
            int | None, Field(description="New budget of tool calls, at least 1.")
        ] = None,
        tool_calls_used: Annotated[
            int | None, Field(description="How many tool calls were used so far, at least 0.")
        ] = None,
        observation: Annotated[
            str | None,
            Field(description="What you saw while testing; it replaces the previous text."),
        ] = None,
    ) -> dict[str, Any]:
        """Changes a hypothesis: only the fields you give change. You can set the next step, the
        four scores, the tool-call budget and usage, and your `observation` (what you saw while
        testing: it replaces the earlier text, so include what is still true).

        You cannot change the thesis, the requests, the classes or the parent. Only you write the
        observation.
        A locked hypothesis refuses every change of an agent except `tool_calls_used`; only
        a person locks, unlocks, reopens or abandons.
        Returns the hypothesis as it is after the change.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_OF_CONTEXT, CoreConflict: LOCKED_OR_REFUSED}):
            return await hypothesis_service.update_hypothesis(
                state.core,
                parse_context_uuid(context_uuid),
                hypothesis_id,
                actor,
                next_step=next_step,
                impact=impact,
                likelihood=likelihood,
                novelty=novelty,
                cost=cost,
                tool_call_budget=tool_call_budget,
                tool_calls_used=tool_calls_used,
                observation=observation,
            )

    async def move(
        context_uuid: str,
        hypothesis_id: int,
        status: HypothesisStatus,
        actor: str,
        ctx: Context[AppState, Any],
        *,
        park_reason: ParkReason | None = None,
        conclusion: str | None = None,
        reason: str | None = None,
    ) -> dict[str, Any]:
        state = get_state(ctx)
        with hints({CoreNotFound: NOT_OF_CONTEXT, CoreConflict: LOCKED_OR_REFUSED}):
            return await hypothesis_service.move_hypothesis(
                state.core,
                parse_context_uuid(context_uuid),
                hypothesis_id,
                status,
                actor,
                park_reason=park_reason,
                conclusion=conclusion,
                reason=reason,
            )

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def claim_hypothesis(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        actor: ActorLabel,
        ctx: Context[AppState, Any],
        reason: ReasonText = None,
    ) -> dict[str, Any]:
        """Claims an OPEN hypothesis: it becomes IN_TEST, so no other agent starts the same work.
        Only an OPEN hypothesis can be claimed; a reason is not needed.

        If you cannot finish, give it back with release_hypothesis. Nothing releases a claim
        by itself: a person releases a stuck one.
        A locked hypothesis refuses every change of an agent except `tool_calls_used`; only
        a person locks, unlocks, reopens or abandons.
        Returns the hypothesis as it is after the move.
        """
        return await move(
            context_uuid, hypothesis_id, HypothesisStatus.IN_TEST, actor, ctx, reason=reason
        )

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def release_hypothesis(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        actor: ActorLabel,
        ctx: Context[AppState, Any],
        reason: ReasonText = None,
    ) -> dict[str, Any]:
        """Releases a hypothesis you claimed: IN_TEST goes back to OPEN so another agent can take
        it. Use it when you stop without a result. A reason is not needed, but say what you
        learned in `observation` (update_hypothesis) before you let go.
        A locked hypothesis refuses every change of an agent except `tool_calls_used`; only
        a person locks, unlocks, reopens or abandons.
        Returns the hypothesis as it is after the move.
        """
        return await move(
            context_uuid, hypothesis_id, HypothesisStatus.OPEN, actor, ctx, reason=reason
        )

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def conclude_hypothesis(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        actor: ActorLabel,
        reason: Annotated[
            str, Field(description="Why you conclude, in a sentence (the core requires it).")
        ],
        ctx: Context[AppState, Any],
        conclusion: Annotated[
            str | None,
            Field(description="The result: what was found or ruled out (up to 5,000)."),
        ] = None,
    ) -> dict[str, Any]:
        """Concludes an IN_TEST hypothesis: the test is done. Give the `conclusion` (what was
        found or ruled out) and a `reason`. If it showed a vulnerability, record it with
        create_finding too; a conclusion is not a finding.

        Only a hypothesis you claimed (IN_TEST) can be concluded by an agent; a person can reopen
        a concluded one.
        A locked hypothesis refuses every change of an agent except `tool_calls_used`; only
        a person locks, unlocks, reopens or abandons.
        Returns the hypothesis as it is after the move.
        """
        return await move(
            context_uuid,
            hypothesis_id,
            HypothesisStatus.CONCLUDED,
            actor,
            ctx,
            conclusion=conclusion,
            reason=reason,
        )

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def park_hypothesis(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        actor: ActorLabel,
        park_reason: Annotated[
            ParkReasonName,
            Field(
                description=(
                    "Why it waits: MODEL_REFUSAL (you refused or could not), STRATEGIST, HUMAN, "
                    "WAITING_TICKET (a ticket must be answered first) or OTHER."
                )
            ),
        ],
        reason: Annotated[str, Field(description="Why you park it, in a sentence.")],
        ctx: Context[AppState, Any],
    ) -> dict[str, Any]:
        """Parks an OPEN or IN_TEST hypothesis: it waits and nobody tests it. Give a structured
        `park_reason` and a `reason`. With WAITING_TICKET the core opens the hypothesis again by
        itself once the tickets it waits for are answered or withdrawn.

        Any other park stays until a person reopens it.
        A locked hypothesis refuses every change of an agent except `tool_calls_used`; only
        a person locks, unlocks, reopens or abandons. Returns the
        hypothesis as it is after the move.
        """
        return await move(
            context_uuid,
            hypothesis_id,
            HypothesisStatus.PARKED,
            actor,
            ctx,
            park_reason=ParkReason(park_reason),
            reason=reason,
        )

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def kill_hypothesis(
        context_uuid: ContextUuid,
        hypothesis_id: HypothesisId,
        actor: ActorLabel,
        reason: Annotated[str, Field(description="Why the idea is dead, in a sentence.")],
        ctx: Context[AppState, Any],
    ) -> dict[str, Any]:
        """Kills an OPEN, IN_TEST or PARKED hypothesis: the idea is wrong or pointless. This
        ends it; only a person can reopen a killed hypothesis. Give the `reason`.

        Prefer conclude_hypothesis when the test finished with a result, and park_hypothesis when
        the idea may still be good.
        A locked hypothesis refuses every change of an agent except `tool_calls_used`; only
        a person locks, unlocks, reopens or abandons. Returns the hypothesis as it is after
        the move.
        """
        return await move(
            context_uuid, hypothesis_id, HypothesisStatus.KILLED, actor, ctx, reason=reason
        )
