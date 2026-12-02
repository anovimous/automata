"""The hypothesis tools, called through MCP against a fake core."""

import json
from collections.abc import Callable
from typing import Any

import pytest
import respx
from mcp.types import CallToolResult

from helpers import Agent

CTX = "6f1c0a52-0000-4000-8000-000000000001"
CP = f"/api/agent-contexts/uuid/{CTX}"
TOOLS = {
    "create_hypothesis",
    "list_hypotheses",
    "get_hypothesis",
    "list_hypothesis_events",
    "update_hypothesis",
    "claim_hypothesis",
    "release_hypothesis",
    "conclude_hypothesis",
    "park_hypothesis",
    "kill_hypothesis",
}
WRITES = TOOLS - {"list_hypotheses", "get_hypothesis", "list_hypothesis_events"}
MOVES = {
    "claim_hypothesis": ("IN_TEST", {}),
    "release_hypothesis": ("OPEN", {}),
    "conclude_hypothesis": ("CONCLUDED", {"reason": "reproduced", "conclusion": "BOLA confirmed"}),
    "park_hypothesis": ("PARKED", {"park_reason": "WAITING_TICKET", "reason": "needs approval"}),
    "kill_hypothesis": ("KILLED", {"reason": "the id is checked"}),
}


def text_of(result: CallToolResult) -> str:
    return result.content[0].text  # type: ignore[union-attr]


async def call(agent: Agent, tool: str, **arguments: Any) -> CallToolResult:
    return await agent.call_tool(tool, {"context_uuid": CTX} | arguments)


# ---------------------------------------------------------------------------- the tool list


async def test_the_ten_hypothesis_tools_are_registered_with_the_right_annotations(
    agent: Agent,
) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in TOOLS}

    assert set(tools) == TOOLS
    for name, tool in tools.items():
        annotations = tool.annotations
        assert annotations is not None
        assert annotations.read_only_hint is (name not in WRITES), name
        assert annotations.destructive_hint is not True, name
        expected = None if name not in WRITES else name != "create_hypothesis"
        assert annotations.idempotent_hint is expected, name
        assert "context_uuid" in tool.input_schema["required"], name
        assert "ctx" not in tool.input_schema["properties"], name
        assert len(tool.description or "") > 150, name


async def test_every_write_tool_requires_the_actor_as_a_choice_of_labels(agent: Agent) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in WRITES}

    for name, tool in tools.items():
        assert "actor" in tool.input_schema["required"], name
        schema = json.dumps(tool.input_schema["properties"]["actor"])
        assert "STRATEGIST" in schema and "LOGIN_AGENT" in schema, name
        assert "HUMAN" not in tool.input_schema["properties"]["actor"].get("enum", []), name


async def test_the_descriptions_say_what_the_core_enforces(agent: Agent) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools if t.name in TOOLS}

    assert "can never change" in (tools["create_hypothesis"].description or "")
    assert "EXTREME" in (tools["create_hypothesis"].description or "")
    assert "locked" in (tools["update_hypothesis"].description or "")
    assert "only a person can reopen" in (tools["kill_hypothesis"].description or "")
    assert "WAITING_TICKET" in (tools["park_hypothesis"].description or "")


# ---------------------------------------------------------------------------- create


async def test_create_hypothesis_posts_the_body_and_returns_the_id(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    post = core_api.post(f"{CP}/hypotheses").respond(
        201, headers={"Location": f"{CP}/hypotheses/9"}
    )

    result = await call(
        agent,
        "create_hypothesis",
        thesis="Invoice ids are not checked",
        request_ids=[7],
        vulnerability_ids=[12],
        actor="HUNTER",
        impact=0.8,
        tool_call_budget=150,
    )

    data = result.structured_content or {}
    assert data["hypothesisId"] == 9
    assert "claim_hypothesis" in data["next_step"]
    assert json.loads(post.calls.last.request.content) == {
        "thesis": "Invoice ids are not checked",
        "requestIds": [7],
        "vulnerabilityIds": [12],
        "impact": 0.8,
        "toolCallBudget": 150,
        "actor": "HUNTER",
    }


async def test_create_hypothesis_without_the_actor_or_with_a_wrong_one_is_refused(
    agent: Agent,
) -> None:
    base = {"thesis": "t", "request_ids": [7], "vulnerability_ids": [12]}

    missing = await call(agent, "create_hypothesis", **base)
    wrong = await call(agent, "create_hypothesis", **base, actor="HUMAN")

    assert missing.is_error
    assert wrong.is_error


async def test_a_hypothesis_on_an_unreadable_request_gets_a_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/hypotheses").respond(404, text="Request not found")

    result = await call(
        agent,
        "create_hypothesis",
        thesis="t",
        request_ids=[99],
        vulnerability_ids=[12],
        actor="HUNTER",
    )

    assert result.is_error
    assert "Request not found" in text_of(result)
    assert "not readable in this context" in text_of(result)


async def test_the_rules_of_the_core_are_shown_on_create(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/hypotheses").respond(400, text="at least one request is required")

    result = await call(
        agent,
        "create_hypothesis",
        thesis="t",
        request_ids=[],
        vulnerability_ids=[12],
        actor="HUNTER",
    )

    assert result.is_error
    assert "at least one request is required" in text_of(result)


# ---------------------------------------------------------------------------- reads


async def test_list_hypotheses_sends_the_filters_and_pages_the_answer(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    route = core_api.get(f"{CP}/hypotheses").respond(
        200, json=load_fixture("hypothesis_summary_page") | {"last": False}
    )

    result = await call(
        agent,
        "list_hypotheses",
        status=["OPEN", "PARKED"],
        complexity="COMPLEX",
        vulnerability_id=12,
        parent_id=5,
        locked=True,
        size=5,
    )

    data = result.structured_content or {}
    assert [h["id"] for h in data["hypotheses"]] == [5, 6]
    assert data["nextPage"] == 1
    assert dict(route.calls.last.request.url.params) == {
        "status": "OPEN,PARKED",
        "complexity": "COMPLEX",
        "vulnerabilityId": "12",
        "parent": "5",
        "locked": "true",
        "page": "0",
        "size": "5",
    }


@pytest.mark.parametrize("bad", [{"status": ["DONE"]}, {"complexity": "HARD"}])
async def test_list_hypotheses_refuses_a_value_the_core_does_not_have(
    agent: Agent, bad: dict[str, Any]
) -> None:
    assert (await call(agent, "list_hypotheses", **bad)).is_error


async def test_get_hypothesis_returns_it_in_full(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    core_api.get(f"{CP}/hypotheses/5").respond(200, json=load_fixture("hypothesis_detailed"))

    data = (await call(agent, "get_hypothesis", hypothesis_id=5)).structured_content or {}

    assert data["childIds"] == [6]
    assert data["observation"] == "Tenant B got 200 on invoice 4"
    assert "conclusion" not in data


async def test_a_hypothesis_of_another_context_answers_not_found_with_a_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.get(f"{CP}/hypotheses/9").respond(404, text="Hypothesis not found")
    core_api.get(f"{CP}/hypotheses/9/events").respond(404, text="Hypothesis not found")

    for tool in ("get_hypothesis", "list_hypothesis_events"):
        result = await call(agent, tool, hypothesis_id=9)
        assert result.is_error, tool
        assert "not a hypothesis of this context" in text_of(result), tool


async def test_list_hypothesis_events_returns_the_history(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    core_api.get(f"{CP}/hypotheses/5/events").respond(
        200, json=load_fixture("hypothesis_events_page")
    )

    data = (await call(agent, "list_hypothesis_events", hypothesis_id=5)).structured_content or {}

    assert [e["kind"] for e in data["events"]] == ["STATUS_CHANGED", "CREATED"]
    assert data["events"][0]["actorLabel"] == "HUNTER"
    assert "nextPage" not in data


# ---------------------------------------------------------------------------- update


async def test_update_hypothesis_sends_only_the_given_fields_and_reads_it_back(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    patch = core_api.patch(f"{CP}/hypotheses/5").respond(204)
    core_api.get(f"{CP}/hypotheses/5").respond(200, json=load_fixture("hypothesis_detailed"))

    result = await call(
        agent,
        "update_hypothesis",
        hypothesis_id=5,
        actor="HUNTER",
        observation="seen",
        tool_calls_used=7,
    )

    assert json.loads(patch.calls.last.request.content) == {
        "observation": "seen",
        "toolCallsUsed": 7,
        "actor": "HUNTER",
    }
    assert (result.structured_content or {})["id"] == 5


async def test_update_hypothesis_without_a_field_is_refused_before_the_core(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    result = await call(agent, "update_hypothesis", hypothesis_id=5, actor="HUNTER")

    assert result.is_error
    assert "at least one field" in text_of(result)
    assert not [c for c in core_api.calls if "/hypotheses" in c.request.url.path]


async def test_update_of_a_locked_hypothesis_shows_the_core_message_and_a_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.patch(f"{CP}/hypotheses/5").respond(409, text="The hypothesis is locked")

    result = await call(agent, "update_hypothesis", hypothesis_id=5, actor="HUNTER", next_step="x")

    assert result.is_error
    assert "The hypothesis is locked" in text_of(result)
    assert "except `tool_calls_used`" in text_of(result)


async def test_the_update_succeeds_even_if_the_read_back_fails(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.patch(f"{CP}/hypotheses/5").respond(204)
    core_api.get(f"{CP}/hypotheses/5").respond(500, text="boom")

    result = await call(agent, "update_hypothesis", hypothesis_id=5, actor="HUNTER", next_step="x")

    assert not result.is_error
    assert (result.structured_content or {})["updated"] is True


# ---------------------------------------------------------------------------- moves


@pytest.mark.parametrize("tool", sorted(MOVES))
async def test_each_move_tool_calls_the_one_status_route_with_its_status(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any], tool: str
) -> None:
    status, extra = MOVES[tool]
    post = core_api.post(f"{CP}/hypotheses/5/status").respond(204)
    core_api.get(f"{CP}/hypotheses/5").respond(200, json=load_fixture("hypothesis_detailed"))

    result = await call(agent, tool, hypothesis_id=5, actor="CLASS_AGENT", **extra)

    assert not result.is_error, text_of(result)
    sent = json.loads(post.calls.last.request.content)
    assert sent["status"] == status
    assert sent["actor"] == "CLASS_AGENT"
    expected_extra = {
        "park_reason": "parkReason",
        "conclusion": "conclusion",
        "reason": "reason",
    }
    for argument, value in extra.items():
        assert sent[expected_extra[argument]] == value
    assert (result.structured_content or {})["id"] == 5


async def test_claim_sends_no_reason_unless_given(
    agent: Agent, core_api: respx.MockRouter, load_fixture: Callable[[str], Any]
) -> None:
    post = core_api.post(f"{CP}/hypotheses/5/status").respond(204)
    core_api.get(f"{CP}/hypotheses/5").respond(200, json=load_fixture("hypothesis_detailed"))

    await call(agent, "claim_hypothesis", hypothesis_id=5, actor="HUNTER")

    assert json.loads(post.calls.last.request.content) == {"status": "IN_TEST", "actor": "HUNTER"}


async def test_park_and_kill_and_conclude_need_their_reason_in_the_schema(agent: Agent) -> None:
    tools = {t.name: t for t in (await agent.list_tools()).tools}

    assert "reason" in tools["park_hypothesis"].input_schema["required"]
    assert "park_reason" in tools["park_hypothesis"].input_schema["required"]
    assert "reason" in tools["kill_hypothesis"].input_schema["required"]
    assert "reason" in tools["conclude_hypothesis"].input_schema["required"]
    assert "reason" not in tools["claim_hypothesis"].input_schema["required"]


async def test_park_refuses_an_unknown_park_reason(agent: Agent) -> None:
    result = await call(
        agent,
        "park_hypothesis",
        hypothesis_id=5,
        actor="HUNTER",
        park_reason="BORED",
        reason="r",
    )

    assert result.is_error


async def test_a_refused_move_shows_the_core_message_and_the_hint(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/hypotheses/5/status").respond(
        409, text="Cannot move a hypothesis from OPEN to CONCLUDED (agent)"
    )

    result = await call(
        agent, "conclude_hypothesis", hypothesis_id=5, actor="HUNTER", reason="done"
    )

    assert result.is_error
    assert "Cannot move a hypothesis from OPEN to CONCLUDED (agent)" in text_of(result)
    assert "not allowed from the hypothesis's current status" in text_of(result)


async def test_a_move_on_a_hypothesis_of_another_context_is_not_found(
    agent: Agent, core_api: respx.MockRouter
) -> None:
    core_api.post(f"{CP}/hypotheses/9/status").respond(404, text="Hypothesis not found")

    result = await call(agent, "claim_hypothesis", hypothesis_id=9, actor="HUNTER")

    assert result.is_error
    assert "not a hypothesis of this context" in text_of(result)
