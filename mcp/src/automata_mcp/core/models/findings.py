from automata_mcp.core.models.base import CoreModel, CoreRequest
from automata_mcp.core.models.enums import FindingCreator, FindingStatus, HumanVerdict, Origin


class AgentFindingSummary(CoreModel):
    id: int
    request_ids: list[int] = []
    host_id: int | None = None
    hypothesis_id: int | None = None
    vulnerability_id: int | None = None
    severity: float
    status: FindingStatus
    confidence: float
    created_by: FindingCreator
    origin: Origin
    human_verdict: HumanVerdict | None = None
    creation_date: str | None = None


class AgentFindingDetailed(CoreModel):
    id: int
    creation_date: str | None = None
    request_ids: list[int] = []
    host_id: int | None = None
    job_ids: list[int] = []
    caido_request_ids: list[int] | None = None
    hypothesis_id: int | None = None
    vulnerability_id: int | None = None
    severity: float
    severity_vector: str | None = None
    status: FindingStatus
    confidence: float
    evidence: str
    impact: str | None = None
    ai_description: str | None = None
    preconditions: list[str] | None = None
    reproduction_steps: list[str] = []
    finder_reasoning: str | None = None
    state_changing: bool = False
    created_by: FindingCreator
    origin: Origin
    human_verdict: HumanVerdict | None = None
    human_comment: str | None = None
    reviewed_at: str | None = None


class AiFindingCreation(CoreRequest):
    """Body of ``POST .../findings``; the core sets the creator and the context."""

    host_id: int
    vulnerability_id: int
    severity: float
    status: FindingStatus
    confidence: float
    evidence: str
    impact: str
    reproduction_steps: list[str]
    request_ids: list[int] | None = None
    job_ids: list[int] | None = None
    caido_request_ids: list[int] | None = None
    hypothesis_id: int | None = None
    severity_vector: str | None = None
    preconditions: list[str] | None = None
    ai_description: str | None = None
    finder_reasoning: str | None = None
    state_changing: bool | None = None


class FindingPatch(CoreRequest):
    """Body of ``PATCH .../findings/{id}``: only the fields to change are sent, never a null.

    A list that is sent replaces the whole list. To clear a nullable text, set the matching
    ``set_..._null`` flag to True.
    """

    severity: float | None = None
    status: FindingStatus | None = None
    confidence: float | None = None
    evidence: str | None = None
    impact: str | None = None
    severity_vector: str | None = None
    set_severity_vector_null: bool | None = None
    ai_description: str | None = None
    set_ai_description_null: bool | None = None
    finder_reasoning: str | None = None
    set_finder_reasoning_null: bool | None = None
    state_changing: bool | None = None
    hypothesis_id: int | None = None
    set_hypothesis_null: bool | None = None
    request_ids: list[int] | None = None
    job_ids: list[int] | None = None
    caido_request_ids: list[int] | None = None
    preconditions: list[str] | None = None
    reproduction_steps: list[str] | None = None
