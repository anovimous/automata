"""The tenant credentials and session tools, called through MCP against a fake core."""

import json
from typing import Any

import respx
from mcp.types import CallToolResult

from helpers import Agent

CTX = "6f1c0a52-0000-4000-8000-000000000001"
CP = f"/api/agent-contexts/uuid/{CTX}"
TOOLS = {"get_tenant_credentials", "set_tenant_session"}
SESSION = {
    "populated_at": "2026-10-20T09:00:00Z",
    "headers": [{"key": "Authorization", "value": "Bearer new"}],
    "cookies": [{"key": "sid", "value": "s2"}],
    "life_time_in_seconds": "2026-10-21T09:00:00Z",
}


def text_of(result: CallToolResult) -> str:
    return result.content[0].text  # type: ignore[union-attr]


async def call(agent: Agent, tool: str, **arguments: Any) -> CallToolResult:
    return await agent.call_tool(tool, {"context_uuid": CTX} | arguments)


async def test_the_two_tools_are_registered_with_the_right_annotations(agent: Agent) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in TOOLS}

    assert set(tools) == TOOLS
    credentials = tools["get_tenant_credentials"].annotations
    session = tools["set_tenant_session"].annotations
    assert credentials is not None and credentials.read_only_hint is True
    assert session is not None
    assert (session.read_only_hint, session.destructive_hint, session.idempotent_hint) == (
        False,
        False,
        True,
    )
    for name, tool in tools.items():
        assert {"context_uuid", "tenant_id"} <= set(tool.input_schema["required"]), name
        assert "ctx" not in tool.input_schema["properties"], name
        assert len(tool.description or "") > 150, name


async def test_set_tenant_session_needs_the_time_it_was_made(agent: Agent) -> None:
    tool = next(t for t in (await agent.list_tools()).tools if t.name == "set_tenant_session")

    assert set(tool.input_schema["required"]) == {"context_uuid", "tenant_id", "populated_at"}


async def test_get_tenant_credentials_returns_the_password_and_the_seed(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Any
) -> None:
    core_api.get(f"{CP}/tenants/4/credentials").respond(
        200, json=load_fixture("tenant_credentials")
    )

    result = await call(agent, "get_tenant_credentials", tenant_id=4)

    assert result.structured_content == {"password": "s3cret", "totpSeed": "JBSWY3DPEHPK3PXP"}


async def test_credentials_of_a_tenant_outside_the_context_or_without_them_get_a_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.get(f"{CP}/tenants/9/credentials").respond(404, text="Tenant not found")

    result = await call(agent, "get_tenant_credentials", tenant_id=9)

    assert result.is_error
    assert "Tenant not found" in text_of(result)
    assert "not a tenant of this context" in text_of(result)
    assert "no credentials until a person sets them" in text_of(result)


async def test_set_tenant_session_puts_the_flat_body_and_confirms(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    put = core_api.put(f"{CP}/tenants/4/session").respond(204)

    result = await call(agent, "set_tenant_session", tenant_id=4, **SESSION)

    assert result.structured_content == {
        "tenantId": 4,
        "sessionSet": True,
        "populatedAt": "2026-10-20T09:00:00Z",
    }
    assert json.loads(put.calls.last.request.content) == {
        "headers": [{"key": "Authorization", "value": "Bearer new"}],
        "cookies": [{"key": "sid", "value": "s2"}],
        "queryParameters": [],
        "lifeTimeInSeconds": "2026-10-21T09:00:00Z",
        "populatedAt": "2026-10-20T09:00:00Z",
    }


async def test_set_tenant_session_without_a_lifetime_leaves_it_out(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    put = core_api.put(f"{CP}/tenants/4/session").respond(204)

    await call(
        agent,
        "set_tenant_session",
        tenant_id=4,
        populated_at="2026-10-20T09:00:00Z",
        query_parameters=[{"key": "token", "value": "t"}],
    )

    sent = json.loads(put.calls.last.request.content)
    assert "lifeTimeInSeconds" not in sent
    assert sent["queryParameters"] == [{"key": "token", "value": "t"}]
    assert sent["headers"] == []


async def test_the_rules_of_the_core_are_shown_for_a_session(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.put(f"{CP}/tenants/4/session").respond(
        400, text="at least one of headers, cookies and queryParameters must not be empty"
    )

    result = await call(
        agent, "set_tenant_session", tenant_id=4, populated_at="2026-10-20T09:00:00Z"
    )

    assert result.is_error
    assert "at least one of headers, cookies and queryParameters" in text_of(result)


async def test_a_session_of_a_tenant_outside_the_context_gets_a_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.put(f"{CP}/tenants/9/session").respond(404, text="Tenant not found")

    result = await call(agent, "set_tenant_session", tenant_id=9, **SESSION)

    assert result.is_error
    assert "not a tenant of this context" in text_of(result)
