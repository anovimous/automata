package com.automata.ticket.common.dto;

import com.automata.hypothesis.common.enums.AgentLabel;

import jakarta.validation.constraints.NotNull;

public record AgentTicketWithdrawRequest(@NotNull AgentLabel actor) {

}
