package com.automata.ticket;

import com.automata.request.Request;
import com.automata.ticket.common.dto.AgentTicketCreationRequest;
import com.automata.ticket.common.dto.TicketResponse;

public abstract class TicketMapper {

	// forHuman: the response carries the id of the context, which an agent never gets
	public static TicketResponse toResponse(Ticket t, boolean forHuman) {

		return TicketResponse.builder().id(t.getId()).contextId(forHuman ? t.getAgentContext().getId() : null)
				.type(t.getType()).status(t.getStatus()).description(t.getDescription()).risk(t.getRisk())
				.method(t.getMethod()).path(t.getPath())
				.requestIds(t.getRequests().stream().map(Request::getId).sorted().toList())
				.tenantId(t.getTenant() == null ? null : t.getTenant().getId())
				.hypothesisId(t.getHypothesis() == null ? null : t.getHypothesis().getId()).answer(t.getAnswer())
				.answerText(t.getAnswerText()).raisedBy(t.getRaisedBy()).creationDate(t.getCreationDate())
				.answeredAt(t.getAnsweredAt()).expiresAt(t.getExpiresAt()).build();

	}

	public static TicketCreateCommand toCommand(AgentTicketCreationRequest r) {
		return new TicketCreateCommand(r.type(), r.description(), r.risk(), r.method(), r.path(), r.requestIds(),
				r.tenantId(), r.hypothesisId());
	}

}
