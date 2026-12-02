package com.automata.hypothesis.common.exception;

// Thrown when a hypothesis cannot be changed the way asked: the move is not in the transition table for the
// caller, or the hypothesis is locked and the caller is an agent
public class InvalidHypothesisStateException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public InvalidHypothesisStateException(String message) {
		super(message);
	}

}
