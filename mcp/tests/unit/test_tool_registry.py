"""The tools of the server against the list of the plan (section 17.A)."""

import pytest
import respx
from mcp import Client

from automata_mcp.config import Settings
from automata_mcp.server import create_server
from helpers import ALL_TOOLS

# The tools that exist so far: each phase that adds tools adds their names here.
IMPLEMENTED: frozenset[str] = frozenset(
    {
        # phase 3: context tools
        "get_context_briefing",
        "get_context",
        "get_host",
        "list_targets",
        "list_tenants",
        # tenant credentials and session
        "get_tenant_credentials",
        "get_login_guide",
        # tickets
        "create_ticket",
        "list_tickets",
        "get_ticket",
        "withdraw_ticket",
        # intel
        "add_intel",
        "list_intel",
        "list_other_contexts_intel",
        # hypotheses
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
        "set_tenant_session",
        # phase 3: reference tools
        "list_routines",
        "get_routine",
        "list_vulnerabilities",
        "get_vulnerability",
        "list_wordlists",
        "get_wordlist",
        # phase 4: request and response tools
        "list_context_requests",
        "get_request",
        "get_request_raw",
        "get_request_body",
        "get_response",
        "get_response_raw",
        "get_response_body",
        # phase 5: job tools
        "create_job",
        "list_jobs",
        "get_job",
        "list_request_jobs",
        "get_request_job",
        "get_request_job_result",
        "get_job_result",
        "wait_for_jobs",
        "queue_job",
        "retry_job_preparation",
        "set_job_ai_result",
        "cancel_job",
        # phase 6: finding tools
        "create_finding",
        "get_finding",
        "list_findings",
        "update_finding",
        # phase 6: ingestion and export tools
        "add_request",
        "export_body_property_names",
        # phase 6: wordlist creation
        "create_wordlist",
    }
)


def test_the_plan_has_57_tools() -> None:
    assert len(ALL_TOOLS) == 57


def test_implemented_tools_are_tools_of_the_plan() -> None:
    assert IMPLEMENTED <= ALL_TOOLS


def test_every_tool_of_the_plan_is_implemented() -> None:
    assert IMPLEMENTED == ALL_TOOLS


async def test_the_server_registers_exactly_the_implemented_tools() -> None:
    settings = Settings(_env_file=None, core_url="http://core.test:8080", get_retries=0)  # type: ignore[call-arg]
    with respx.mock(base_url="http://core.test:8080", assert_all_called=False) as router:
        router.get("/api/routines").respond(
            200,
            json={
                "content": [],
                "page": 0,
                "size": 1,
                "totalElements": 0,
                "totalPages": 0,
                "last": True,
            },
        )
        async with Client(create_server(settings)) as client:
            registered = {tool.name for tool in (await client.list_tools()).tools}

    assert registered == IMPLEMENTED


@pytest.mark.parametrize("name", sorted(ALL_TOOLS))
def test_tool_names_are_snake_case_verbs(name: str) -> None:
    assert name == name.lower()
    assert " " not in name
    assert name.split("_")[0] in {
        "get",
        "list",
        "create",
        "update",
        "queue",
        "retry",
        "set",
        "cancel",
        "wait",
        "export",
        "add",
        "claim",
        "release",
        "conclude",
        "park",
        "withdraw",
        "kill",
    }
