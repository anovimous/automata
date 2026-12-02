"""The ticket tools, called through MCP against a fake core."""

import json
from collections.abc import Callable
from typing import Any

import respx
from mcp.types import CallToolResult

from helpers import Agent

CTX = "6f1c0a52-0000-4000-8000-000000000001"
CP = f"/api/agent-contexts/uuid/{CTX}"
TOOLS = {"create_ticket", "list_tickets", "get_ticket", "withdraw_ticket"}


def text_of(result: CallToolResult) -> str:
    return result.content[0].text  # type: ignore[union-attr]


async def call(agent: Agent, tool: str, **arguments: Any) -> CallToolResult:
    return await agent.call_tool(tool, {"context_uuid": CTX} | arguments)


async def test_the_four_ticket_tools_are_registered_with_the_right_annotations(
    agent: Agent,
) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in TOOLS}

    assert set(tools) == TOOLS
    flags = {
        name: (a.read_only_hint, a.destructive_hint, a.idempotent_hint)
        for name, tool in tools.items()
        if (a := tool.annotations)
    }
    assert flags == {
        "create_ticket": (False, False, False),
        "list_tickets": (True, None, None),
        "get_ticket": (True, None, None),
        "withdraw_ticket": (False, False, True),
    }
    for name, tool in tools.items():
        assert "context_uuid" in tool.input_schema["required"], name
        assert "ctx" not in tool.input_schema["properties"], name
        assert len(tool.description or "") > 100, name


async def test_there_is_no_tool_that_answers_a_ticket(agent: Agent) -> None:
    names = {t.name for t in (await agent.list_tools()).tools}

    assert not [name for name in names if "answer_ticket" in name or "approve" in name]


async def test_the_writes_need_the_actor_and_create_needs_a_type_and_a_description(
    agent: Agent,
) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in TOOLS}

    assert set(tools["create_ticket"].input_schema["required"]) == {
        "context_uuid",
        "type",
        "description",
        "actor",
    }
    assert "actor" in tools["withdraw_ticket"].input_schema["required"]
    assert set(tools["create_ticket"].input_schema["properties"]["type"]["enum"]) == {
        "APPROVE_ACTION",
        "SCOPE_EXPANSION",
        "CREDENTIAL",
        "QUESTION",
        "INFRA",
    }


async def test_create_ticket_posts_the_body_and_returns_the_id(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    post = core_api.post(f"{CP}/tickets").respond(201, headers={"Location": f"{CP}/tickets/8"})
    fixture = load_fixture("ticket_creation")

    result = await call(
        agent,
        "create_ticket",
        type="APPROVE_ACTION",
        description=fixture["description"],
        risk=fixture["risk"],
        method="DELETE",
        path=fixture["path"],
        hypothesis_id=5,
        actor="HUNTER",
    )

    data = result.structured_content or {}
    assert data["ticketId"] == 8
    assert "get_ticket" in data["next_step"]
    assert json.loads(post.calls.last.request.content) == fixture


async def test_create_ticket_for_scope_expansion_sends_the_request_ids(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    post = core_api.post(f"{CP}/tickets").respond(201, headers={"Location": f"{CP}/tickets/9"})

    await call(
        agent,
        "create_ticket",
        type="SCOPE_EXPANSION",
        description="Found endpoints in the JS",
        request_ids=[30, 31],
        actor="JS_ANALYST",
    )

    assert json.loads(post.calls.last.request.content) == {
        "type": "SCOPE_EXPANSION",
        "description": "Found endpoints in the JS",
        "requestIds": [30, 31],
        "actor": "JS_ANALYST",
    }


async def test_create_ticket_with_a_bad_type_or_actor_is_refused_before_the_core(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    assert (
        await call(agent, "create_ticket", type="LUNCH", description="d", actor="HUNTER")
    ).is_error
    assert (
        await call(agent, "create_ticket", type="INFRA", description="d", actor="HUMAN")
    ).is_error

    assert not [c for c in core_api.calls if c.request.url.path.endswith("/tickets")]


async def test_the_rules_of_the_core_and_a_hint_are_shown_on_create(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/tickets").respond(
        400, text="path is required for an APPROVE_ACTION ticket"
    )
    bad = await call(
        agent, "create_ticket", type="APPROVE_ACTION", description="d", method="GET", actor="HUNTER"
    )
    core_api.post(f"{CP}/tickets").respond(404, text="Tenant not found")
    missing = await call(
        agent,
        "create_ticket",
        type="CREDENTIAL",
        description="d",
        tenant_id=99,
        actor="LOGIN_AGENT",
    )

    assert bad.is_error
    assert "path is required for an APPROVE_ACTION ticket" in text_of(bad)
    assert missing.is_error
    assert "Tenant not found" in text_of(missing)
    assert "not one of this context" in text_of(missing)


async def test_list_tickets_sends_the_filters_as_comma_lists_and_pages_the_answer(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    route = core_api.get(f"{CP}/tickets").respond(
        200, json=load_fixture("ticket_page") | {"page": 1, "last": False}
    )

    result = await call(
        agent,
        "list_tickets",
        status=["ANSWERED"],
        type="APPROVE_ACTION",
        hypothesis_id=5,
        answer=["APPROVED", "APPROVED_WITH_LIMITS"],
        size=5,
    )

    data = result.structured_content or {}
    assert [t["id"] for t in data["tickets"]] == [8, 9]
    assert data["nextPage"] == 2
    assert data["tickets"][0]["answerText"] == "only tenant B's invoices"
    assert dict(route.calls.last.request.url.params) == {
        "status": "ANSWERED",
        "type": "APPROVE_ACTION",
        "hypothesisId": "5",
        "answer": "APPROVED,APPROVED_WITH_LIMITS",
        "page": "0",
        "size": "5",
    }


async def test_list_tickets_refuses_a_value_the_core_does_not_have(agent: Agent) -> None:
    assert (await call(agent, "list_tickets", status=["DONE"])).is_error
    assert (await call(agent, "list_tickets", answer=["MAYBE"])).is_error
    assert (await call(agent, "list_tickets", type="LUNCH")).is_error


async def test_get_ticket_returns_it_and_another_contexts_is_not_found(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    core_api.get(f"{CP}/tickets/8").respond(200, json=load_fixture("ticket_detailed"))
    core_api.get(f"{CP}/tickets/9").respond(404, text="Ticket not found")

    data = (await call(agent, "get_ticket", ticket_id=8)).structured_content or {}
    missing = await call(agent, "get_ticket", ticket_id=9)

    assert data["answer"] == "APPROVED_WITH_LIMITS"
    assert data["path"] == "/api/v2/invoices/4@INT"
    assert "contextId" not in data
    assert missing.is_error
    assert "not a ticket of this context" in text_of(missing)


async def test_withdraw_ticket_posts_the_actor_and_confirms(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    post = core_api.post(f"{CP}/tickets/8/withdraw").respond(204)

    result = await call(agent, "withdraw_ticket", ticket_id=8, actor="CLASS_AGENT")

    assert result.structured_content == {"ticketId": 8, "withdrawn": True}
    assert json.loads(post.calls.last.request.content) == {"actor": "CLASS_AGENT"}


async def test_withdrawing_a_ticket_that_is_not_waiting_shows_the_message_and_a_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/tickets/8/withdraw").respond(409, text="The ticket cannot be withdrawn")

    result = await call(agent, "withdraw_ticket", ticket_id=8, actor="HUNTER")

    assert result.is_error
    assert "The ticket cannot be withdrawn" in text_of(result)
    assert "still WAITING" in text_of(result)
