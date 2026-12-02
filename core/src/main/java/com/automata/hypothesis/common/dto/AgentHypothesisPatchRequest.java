package com.automata.hypothesis.common.dto;

import java.util.Optional;

import com.automata.hypothesis.common.enums.AgentLabel;

import jakarta.validation.constraints.NotNull;

// What an agent changes: never the thesis, the links or the parent
public record AgentHypothesisPatchRequest(Optional<String> nextStep, boolean setNextStepNull, Optional<Double> impact,
		boolean setImpactNull, Optional<Double> likelihood, boolean setLikelihoodNull, Optional<Double> novelty,
		boolean setNoveltyNull, Optional<Double> cost, boolean setCostNull, Optional<Integer> toolCallBudget,
		Optional<Integer> toolCallsUsed, Optional<String> observation, boolean setObservationNull,
		@NotNull AgentLabel actor) {

}
