"""The intel tools, called through MCP against a fake core."""

import json
from collections.abc import Callable
from typing import Any

import respx
from mcp.types import CallToolResult

from helpers import Agent

CTX = "6f1c0a52-0000-4000-8000-000000000001"
CP = f"/api/agent-contexts/uuid/{CTX}"
TOOLS = {"add_intel", "list_intel", "list_other_contexts_intel"}


def text_of(result: CallToolResult) -> str:
    return result.content[0].text  # type: ignore[union-attr]


async def call(agent: Agent, tool: str, **arguments: Any) -> CallToolResult:
    return await agent.call_tool(tool, {"context_uuid": CTX} | arguments)


async def test_the_three_intel_tools_are_registered_with_the_right_annotations(
    agent: Agent,
) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in TOOLS}

    assert set(tools) == TOOLS
    assert tools["add_intel"].annotations is not None
    assert tools["add_intel"].annotations.read_only_hint is False
    assert tools["add_intel"].annotations.destructive_hint is False
    for name in ("list_intel", "list_other_contexts_intel"):
        annotations = tools[name].annotations
        assert annotations is not None and annotations.read_only_hint is True, name
    for name, tool in tools.items():
        assert "context_uuid" in tool.input_schema["required"], name
        assert "ctx" not in tool.input_schema["properties"], name
        assert len(tool.description or "") > 150, name


async def test_add_intel_cannot_be_written_as_a_human_at_the_schema_level(agent: Agent) -> None:
    tool = next(t for t in (await agent.list_tools()).tools if t.name == "add_intel")

    issuers = tool.input_schema["properties"]["issuer"]["enum"]
    assert "HUMAN" not in issuers
    assert "STRATEGIST" not in issuers
    assert set(issuers) == {
        "JS_ANALYST",
        "TRAFFIC_EXTENDER",
        "REQUEST_COMPONENTS_EXTENDER",
        "HUNTER",
        "CLASS_AGENT",
        "LOGIN_AGENT",
    }
    assert set(tool.input_schema["required"]) == {"context_uuid", "content", "issuer"}


async def test_add_intel_posts_the_body_and_returns_the_id(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    post = core_api.post(f"{CP}/intel").respond(201, headers={"Location": f"{CP}/intel/9"})

    result = await call(agent, "add_intel", content="The API reads X-Tenant", issuer="HUNTER")

    assert result.structured_content == {"intelId": 9}
    assert json.loads(post.calls.last.request.content) == {
        "content": "The API reads X-Tenant",
        "issuer": "HUNTER",
    }


async def test_add_intel_with_a_human_or_unknown_issuer_is_refused_before_the_core(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    for issuer in ("HUMAN", "STRATEGIST"):
        assert (await call(agent, "add_intel", content="x", issuer=issuer)).is_error

    assert not [c for c in core_api.calls if c.request.url.path.endswith("/intel")]


async def test_the_core_message_is_shown_for_a_too_long_content(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/intel").respond(400, text="content size must be between 0 and 250")

    result = await call(agent, "add_intel", content="a" * 251, issuer="HUNTER")

    assert result.is_error
    assert "content size must be between 0 and 250" in text_of(result)


async def test_list_intel_returns_the_page_under_intel(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    route = core_api.get(f"{CP}/intel").respond(
        200, json=load_fixture("intel_page") | {"page": 1, "last": False}
    )

    data = (await call(agent, "list_intel", page=1, size=5)).structured_content or {}

    assert [item["id"] for item in data["intel"]] == [4, 3]
    assert data["nextPage"] == 2
    assert dict(route.calls.last.request.url.params) == {"page": "1", "size": "5"}


async def test_list_other_contexts_intel_uses_its_own_route_and_shows_no_context(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    other = core_api.get(f"{CP}/intel/other-contexts").respond(200, json=load_fixture("intel_page"))
    own = core_api.get(f"{CP}/intel").respond(200, json=load_fixture("intel_page"))

    data = (await call(agent, "list_other_contexts_intel")).structured_content or {}

    assert other.called
    assert not own.called
    assert "nextPage" not in data
    assert all("contextId" not in item and "context" not in item for item in data["intel"])
