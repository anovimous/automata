package com.automata.ticket.common.dto;

import com.automata.ticket.common.enums.TicketAnswer;

// The choice and the text; a QUESTION has a text and no choice
public record TicketAnswerRequest(TicketAnswer answer, String answerText) {

}
