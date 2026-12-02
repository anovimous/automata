package com.automata.ticket.common.dto;

import java.time.Instant;
import java.util.List;

import com.automata.request.common.enums.Method;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;
import com.fasterxml.jackson.annotation.JsonInclude;

import lombok.Builder;

// contextId is only given to the human: an agent never sees the id of a context
@Builder
public record TicketResponse(Long id, @JsonInclude(JsonInclude.Include.NON_NULL) Long contextId, TicketType type,
		TicketStatus status, String description, String risk, Method method, String path, List<Long> requestIds,
		Long tenantId, Long hypothesisId, TicketAnswer answer, String answerText, String raisedBy,
		Instant creationDate, Instant answeredAt, Instant expiresAt) {

}
