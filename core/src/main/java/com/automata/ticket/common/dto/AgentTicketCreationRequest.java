package com.automata.ticket.common.dto;

import java.util.List;

import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.request.common.enums.Method;
import com.automata.ticket.common.enums.TicketType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

// The fields of the other types than the one asked are refused by the service (400)
public record AgentTicketCreationRequest(@NotNull TicketType type, @NotBlank String description, String risk,
		Method method, String path, List<Long> requestIds, Long tenantId, Long hypothesisId,
		@NotNull AgentLabel actor) {

}
