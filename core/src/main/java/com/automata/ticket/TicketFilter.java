package com.automata.ticket;

import java.util.Set;

import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;

public record TicketFilter(Long contextId, Set<TicketStatus> statuses, TicketType type, Long hypothesisId,
		Set<TicketAnswer> answers) {

}
