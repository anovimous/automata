package com.automata.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.automata.agentcontext.AgentContext;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.tenant.Tenant;
import com.automata.ticket.common.dto.AgentTicketCreationRequest;
import com.automata.ticket.common.dto.TicketResponse;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;

class TicketMapperTest {

	private static Ticket ticket() {
		return Ticket.builder().id(3L).agentContext(AgentContext.builder().id(9L).build()).hypothesis(Hypothesis.builder().id(5L).build())
				.type(TicketType.APPROVE_ACTION).status(TicketStatus.ANSWERED).description("d").risk("r").method(Method.POST)
				.path("/x/1@INT").requests(Set.of(Request.of(12L), Request.of(10L))).tenant(Tenant.builder().id(4L).build())
				.answer(TicketAnswer.APPROVED_WITH_LIMITS).answerText("only GET").raisedBy("HUNTER")
				.creationDate(Instant.parse("2026-12-01T00:00:00Z")).answeredAt(Instant.parse("2026-12-01T01:00:00Z"))
				.expiresAt(Instant.parse("2026-12-03T00:00:00Z")).build();
	}

	@Test
	void theResponseCarriesEveryFieldAndSortedRequestIds() {
		TicketResponse response = TicketMapper.toResponse(ticket(), false);

		assertEquals(List.of(10L, 12L), response.requestIds());
		assertEquals(4L, response.tenantId());
		assertEquals(5L, response.hypothesisId());
		assertEquals("/x/1@INT", response.path());
		assertEquals(Method.POST, response.method());
		assertEquals(TicketAnswer.APPROVED_WITH_LIMITS, response.answer());
		assertEquals("only GET", response.answerText());
		assertEquals("HUNTER", response.raisedBy());
		assertEquals(Instant.parse("2026-12-03T00:00:00Z"), response.expiresAt());
	}

	@Test
	void theContextIdIsOnlyForTheHuman() {
		assertEquals(9L, TicketMapper.toResponse(ticket(), true).contextId());
		assertNull(TicketMapper.toResponse(ticket(), false).contextId());
	}

	@Test
	void aTicketWithoutLinksHasNullIds() {
		Ticket t = Ticket.builder().id(1L).agentContext(AgentContext.builder().id(9L).build()).type(TicketType.INFRA).build();

		TicketResponse response = TicketMapper.toResponse(t, false);

		assertNull(response.tenantId());
		assertNull(response.hypothesisId());
		assertEquals(List.of(), response.requestIds());
		assertEquals(TicketStatus.WAITING, response.status());
	}

	@Test
	void theCommandCopiesTheRequest() {
		TicketCreateCommand command = TicketMapper.toCommand(new AgentTicketCreationRequest(TicketType.APPROVE_ACTION, "d", "r",
				Method.GET, "/x", null, null, 5L, AgentLabel.HUNTER));

		assertEquals(new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", "r", Method.GET, "/x", null, null, 5L), command);
	}

}
