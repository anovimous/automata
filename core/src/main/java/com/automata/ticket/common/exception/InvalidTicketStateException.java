package com.automata.ticket.common.exception;

// Thrown when a ticket cannot be moved: only a ticket that is WAITING can be answered, withdrawn or expired
public class InvalidTicketStateException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public InvalidTicketStateException(String message) {
		super(message);
	}

}
