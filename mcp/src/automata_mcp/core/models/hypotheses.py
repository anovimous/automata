from automata_mcp.core.models.base import CoreModel, CoreRequest
from automata_mcp.core.models.enums import Complexity, HypothesisStatus, ParkReason


class HypothesisSummary(CoreModel):
    """A hypothesis of the context, as listed by ``list_hypotheses``."""

    id: int
    thesis: str
    status: HypothesisStatus
    park_reason: ParkReason | None = None
    complexity: Complexity
    locked: bool = False
    request_ids: list[int] = []
    vulnerability_ids: list[int] = []
    parent_id: int | None = None
    next_step: str | None = None
    impact: float | None = None
    likelihood: float | None = None
    novelty: float | None = None
    cost: float | None = None
    tool_call_budget: int
    tool_calls_used: int
    creation_date: str | None = None
    updated_at: str | None = None


class HypothesisDetailed(HypothesisSummary):
    """One hypothesis in full, with its children, observation and conclusion."""

    child_ids: list[int] = []
    observation: str | None = None
    conclusion: str | None = None
    reason: str | None = None
    creator_type: str | None = None
    creator_label: str | None = None


class HypothesisEvent(CoreModel):
    """One line of the history of a hypothesis."""

    id: int
    created_at: str | None = None
    actor_type: str
    actor_label: str | None = None
    kind: str
    from_value: str | None = None
    to_value: str | None = None
    park_reason: ParkReason | None = None
    reason: str | None = None


class HypothesisCreation(CoreRequest):
    """Body of ``POST .../hypotheses``; the core sets the status, the complexity and the creator."""

    thesis: str
    request_ids: list[int]
    vulnerability_ids: list[int]
    parent_id: int | None = None
    next_step: str | None = None
    impact: float | None = None
    likelihood: float | None = None
    novelty: float | None = None
    cost: float | None = None
    tool_call_budget: int | None = None
    actor: str


class HypothesisPatch(CoreRequest):
    """Body of ``PATCH .../hypotheses/{id}``: only the fields to change are sent, never a null."""

    next_step: str | None = None
    impact: float | None = None
    likelihood: float | None = None
    novelty: float | None = None
    cost: float | None = None
    tool_call_budget: int | None = None
    tool_calls_used: int | None = None
    observation: str | None = None
    actor: str


class HypothesisStatusChange(CoreRequest):
    """Body of ``POST .../hypotheses/{id}/status``: one route for every move."""

    status: HypothesisStatus
    park_reason: ParkReason | None = None
    conclusion: str | None = None
    reason: str | None = None
    actor: str
