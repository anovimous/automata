"""Tools that record, read and refine findings."""

from typing import Annotated, Any, Literal

from mcp.server.mcpserver import Context, MCPServer
from pydantic import Field

from automata_mcp.core.errors import CoreConflict, CoreNotFound
from automata_mcp.core.models.enums import FindingCreator, FindingStatus, HumanVerdict
from automata_mcp.services import findings as finding_service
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

FindingStatusName = Literal["SUGGESTED", "CONFIRMED"]
FindingId = Annotated[int, Field(description="Id of a finding (from list_findings).")]

CREATE_404 = (
    "A request is not readable in this context, a job is not one of your jobs, or the hypothesis "
    "is not one of this context."
)
GET_404 = "Not found, or not visible in this context."
EDIT_HINT = (
    "Only a finding you created in this context, and not yet reviewed by a human, can be edited."
)


def register(mcp: MCPServer[AppState]) -> None:
    @mcp.tool(annotations=CREATES)
    async def create_finding(
        context_uuid: ContextUuid,
        host_id: Annotated[
            int, Field(description="The host of your context (get_host gives its id).")
        ],
        vulnerability_id: Annotated[
            int, Field(description="Id of the vulnerability class (list_vulnerabilities).")
        ],
        severity: Annotated[float, Field(description="How serious it is, 0 to 10.")],
        confidence: Annotated[float, Field(description="How sure you are, 0 to 10.")],
        status: Annotated[
            FindingStatusName,
            Field(description="SUGGESTED, or CONFIRMED only with a reproducible proof."),
        ],
        evidence: Annotated[
            str, Field(description="What you observed. Mask tokens and credentials.")
        ],
        impact: Annotated[
            str, Field(description="What an attacker gains, in one or two sentences (up to 2,000).")
        ],
        reproduction_steps: Annotated[
            list[str],
            Field(description="Short steps to reproduce it, in order. At least one, always."),
        ],
        ctx: Context[AppState, Any],
        request_ids: Annotated[
            list[int] | None,
            Field(description="The requests it is about, readable in your context."),
        ] = None,
        job_ids: Annotated[
            list[int] | None, Field(description="Your own jobs that produced the evidence.")
        ] = None,
        caido_request_ids: Annotated[
            list[int] | None, Field(description="Ids of the requests in Caido, if you used it.")
        ] = None,
        hypothesis_id: Annotated[
            int | None, Field(description="The hypothesis it came from, one of your context.")
        ] = None,
        severity_vector: Annotated[
            str | None, Field(description="The CVSS 4.0 vector (up to 255 characters).")
        ] = None,
        preconditions: Annotated[
            list[str] | None, Field(description="What must be true for the attack to work.")
        ] = None,
        ai_description: Annotated[
            str | None, Field(description="A short description of the finding.")
        ] = None,
        finder_reasoning: Annotated[
            str | None, Field(description="Why you think it is a vulnerability (up to 2,000).")
        ] = None,
        state_changing: Annotated[
            bool | None, Field(description="True if reproducing it changes state on the target.")
        ] = None,
    ) -> dict[str, Any]:
        """Records a finding: a vulnerability you verified or suspect, on the host of your context.
        A human will review it, and their verdict will appear in get_finding.

        Read list_findings first: the human verdicts on earlier findings show what is considered
        real, and you avoid duplicates. Use status SUGGESTED unless you have a reproducible proof.
        `host_id` must be your context's host. `impact` and `reproduction_steps` (at least one
        step) are always required, also for SUGGESTED. `severity` and `confidence` are 0 to 10.
        `evidence` is what you observed: status codes, responses that differ, short snippets.
        Mask tokens and never paste a tenant's credentials into it. Pick `vulnerability_id`
        with list_vulnerabilities (the most specific class that fits). The requests are optional
        but each must be readable in your context (a finding with none is shown to every
        context of the host); every job must be one of your own AI jobs, and it need not have
        targeted those requests. The verdict of a person never changes the status.

        Returns the new `findingId`. The core checks every field and its message is shown if one
        is wrong.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: CREATE_404}):
            return await finding_service.create_finding(
                state.core,
                parse_context_uuid(context_uuid),
                host_id=host_id,
                vulnerability_id=vulnerability_id,
                severity=severity,
                confidence=confidence,
                status=status,
                evidence=evidence,
                impact=impact,
                reproduction_steps=reproduction_steps,
                request_ids=request_ids,
                job_ids=job_ids,
                caido_request_ids=caido_request_ids,
                hypothesis_id=hypothesis_id,
                severity_vector=severity_vector,
                preconditions=preconditions,
                ai_description=ai_description,
                finder_reasoning=finder_reasoning,
                state_changing=state_changing,
            )

    @mcp.tool(annotations=READ_ONLY)
    async def get_finding(
        context_uuid: ContextUuid, finding_id: FindingId, ctx: Context[AppState, Any]
    ) -> dict[str, Any]:
        """Returns one finding in full: its requests, jobs, hypothesis and vulnerability, severity
        (and vector), status, confidence, `evidence`, `impact`, `preconditions`,
        `reproductionSteps`, `finderReasoning`, `stateChanging`, who created it (`createdBy`) and
        its `origin` (THIS_CONTEXT, OTHER_CONTEXT or USER), and the human review: `humanVerdict`
        (TRUE_POSITIVE or FALSE_POSITIVE), `humanComment` and `reviewedAt`.

        The human verdict and comment are the learning signal: read them to see what people
        consider real before you record a similar finding. A finding about a request outside your
        context answers "not found".
        """
        state = get_state(ctx)
        with hints({CoreNotFound: GET_404}):
            finding = await state.core.get_finding(parse_context_uuid(context_uuid), finding_id)
        return finding.to_output()

    @mcp.tool(annotations=READ_ONLY)
    async def list_findings(
        context_uuid: ContextUuid,
        ctx: Context[AppState, Any],
        request_id: Annotated[
            int | None, Field(description="Only findings of this request.")
        ] = None,
        job_id: Annotated[int | None, Field(description="Only findings from this job.")] = None,
        hypothesis_id: Annotated[
            int | None, Field(description="Only findings of this hypothesis.")
        ] = None,
        status: Annotated[
            FindingStatusName | None, Field(description="Only SUGGESTED or only CONFIRMED.")
        ] = None,
        human_verdict: Annotated[
            Literal["TRUE_POSITIVE", "FALSE_POSITIVE"] | None,
            Field(description="Only findings a human judged so."),
        ] = None,
        created_by: Annotated[
            Literal["AI", "USER"] | None,
            Field(description="Only findings made by the AI or by a person."),
        ] = None,
        min_severity: Annotated[
            float | None, Field(description="Only findings with a severity of at least this.")
        ] = None,
        page: PageNumber = 0,
        size: Annotated[int, Field(description="Items per page, 1 to 100.")] = 20,
    ) -> dict[str, Any]:
        """Lists the findings you can see in the context, newest first: those about any request
        you can read, and those with no request on your host, including those of other contexts
        and of people, each with its `origin`, severity, status, confidence and `humanVerdict`.

        Read this before creating a finding: the human verdicts show what is considered real, and
        you can see whether the same issue is already recorded. A finding can be about an older
        member of an equality set that get_request can still read (see list_context_requests).
        Filter with `request_id`, `job_id`, `hypothesis_id`, `status`, `human_verdict`,
        `created_by` and `min_severity` (at least, the number itself counts). Results are paged:
        `nextPage` says which page to ask for next; get_finding gives one in full.
        """
        state = get_state(ctx)
        result = await state.core.list_findings(
            parse_context_uuid(context_uuid),
            request_id=request_id,
            job_id=job_id,
            hypothesis_id=hypothesis_id,
            status=FindingStatus(status) if status else None,
            human_verdict=HumanVerdict(human_verdict) if human_verdict else None,
            created_by=FindingCreator(created_by) if created_by else None,
            min_severity=min_severity,
            page=page,
            size=size,
        )
        return page_output(result, "findings")

    @mcp.tool(annotations=IDEMPOTENT_WRITE)
    async def update_finding(
        context_uuid: ContextUuid,
        finding_id: FindingId,
        ctx: Context[AppState, Any],
        severity: Annotated[float | None, Field(description="New severity, 0 to 10.")] = None,
        confidence: Annotated[float | None, Field(description="New confidence, 0 to 10.")] = None,
        status: Annotated[FindingStatusName | None, Field(description="New status.")] = None,
        evidence: Annotated[str | None, Field(description="New evidence text.")] = None,
        impact: Annotated[str | None, Field(description="New impact text.")] = None,
        severity_vector: Annotated[str | None, Field(description="New CVSS 4.0 vector.")] = None,
        ai_description: Annotated[str | None, Field(description="New description.")] = None,
        finder_reasoning: Annotated[str | None, Field(description="New reasoning.")] = None,
        state_changing: Annotated[
            bool | None, Field(description="Whether reproducing it changes state.")
        ] = None,
        hypothesis_id: Annotated[
            int | None, Field(description="The hypothesis of your context it came from.")
        ] = None,
        request_ids: Annotated[
            list[int] | None, Field(description="All the requests it is about (replaces the list).")
        ] = None,
        job_ids: Annotated[
            list[int] | None, Field(description="All the jobs behind it (replaces the list).")
        ] = None,
        caido_request_ids: Annotated[
            list[int] | None, Field(description="All the Caido request ids (replaces the list).")
        ] = None,
        preconditions: Annotated[
            list[str] | None, Field(description="All the preconditions (replaces the list).")
        ] = None,
        reproduction_steps: Annotated[
            list[str] | None,
            Field(description="All the steps, at least one (replaces the list)."),
        ] = None,
    ) -> dict[str, Any]:
        """Changes a finding you created. Only the fields you give are changed; the others stay.
        A list you send replaces the whole list, so send every entry you want kept.

        Only a finding you created in this context, and that no human has reviewed yet, can be
        edited; otherwise the core refuses. Use it to add evidence, correct the severity or
        confidence, link more requests or jobs, or move a SUGGESTED finding to CONFIRMED once you
        have a reproducible proof. Returns the finding as it is after the change.
        """
        state = get_state(ctx)
        with hints({CoreNotFound: GET_404, CoreConflict: EDIT_HINT}):
            return await finding_service.update_finding(
                state.core,
                parse_context_uuid(context_uuid),
                finding_id,
                severity=severity,
                confidence=confidence,
                status=status,
                evidence=evidence,
                impact=impact,
                severity_vector=severity_vector,
                ai_description=ai_description,
                finder_reasoning=finder_reasoning,
                state_changing=state_changing,
                hypothesis_id=hypothesis_id,
                request_ids=request_ids,
                job_ids=job_ids,
                caido_request_ids=caido_request_ids,
                preconditions=preconditions,
                reproduction_steps=reproduction_steps,
            )
