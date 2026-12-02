from automata_mcp.core.models.base import CoreModel, CoreRequest


class AuthNameValuePair(CoreModel):
    key: str
    value: str


class TenantSession(CoreModel):
    """What the jobs of a tenant send to the host once it is logged in (flat, no ``data``)."""

    headers: list[AuthNameValuePair] = []
    cookies: list[AuthNameValuePair] = []
    query_parameters: list[AuthNameValuePair] = []
    # Instants, despite the name (the core serializes an Instant): kept as the ISO strings.
    life_time_in_seconds: str | None = None
    populated_at: str | None = None


class TenantCredentials(CoreModel):
    """What logs the research account of a tenant in."""

    password: str
    totp_seed: str | None = None


class TenantSessionPayload(CoreRequest):
    """Body of ``PUT .../tenants/{id}/session``: it replaces the whole session of the tenant."""

    headers: list[AuthNameValuePair] = []
    cookies: list[AuthNameValuePair] = []
    query_parameters: list[AuthNameValuePair] = []
    life_time_in_seconds: str | None = None
    populated_at: str


class AgentContextTenant(CoreModel):
    """A tenant of the context, with its session (``None`` when it has none), never its
    credentials."""

    tenant_id: int
    name: str | None = None
    email: str | None = None
    session: TenantSession | None = None
    request_ids: list[int] = []
