from automata_mcp.core.models.base import CoreModel, CoreRequest
from automata_mcp.core.models.enums import Method, TicketAnswer, TicketStatus, TicketType


class Ticket(CoreModel):
    """A ticket of the context. It never carries the id of a context."""

    id: int
    type: TicketType
    status: TicketStatus
    description: str
    risk: str | None = None
    method: Method | None = None
    path: str | None = None
    request_ids: list[int] = []
    tenant_id: int | None = None
    hypothesis_id: int | None = None
    answer: TicketAnswer | None = None
    answer_text: str | None = None
    raised_by: str | None = None
    creation_date: str | None = None
    answered_at: str | None = None
    expires_at: str | None = None


class TicketCreation(CoreRequest):
    """Body of ``POST .../tickets``; the core sets the status and the expiry."""

    type: TicketType
    description: str
    risk: str | None = None
    method: Method | None = None
    path: str | None = None
    request_ids: list[int] | None = None
    tenant_id: int | None = None
    hypothesis_id: int | None = None
    actor: str


class TicketWithdrawal(CoreRequest):
    """Body of ``POST .../tickets/{id}/withdraw``."""

    actor: str
