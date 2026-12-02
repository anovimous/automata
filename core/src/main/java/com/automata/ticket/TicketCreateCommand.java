package com.automata.ticket;

import java.util.Collection;

import com.automata.request.common.enums.Method;
import com.automata.ticket.common.enums.TicketType;

public record TicketCreateCommand(TicketType type, String description, String risk, Method method, String path,
		Collection<Long> requestIds, Long tenantId, Long hypothesisId) {

}
