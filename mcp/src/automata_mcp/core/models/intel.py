from automata_mcp.core.models.base import CoreModel, CoreRequest
from automata_mcp.core.models.enums import IntelIssuer


class Intel(CoreModel):
    """A short fact about the target. It says nothing about the context it comes from."""

    id: int
    content: str
    issuer: IntelIssuer
    creation_date: str | None = None


class IntelCreation(CoreRequest):
    """Body of ``POST .../intel``; the core sets the context and the creation time."""

    content: str
    issuer: IntelIssuer
