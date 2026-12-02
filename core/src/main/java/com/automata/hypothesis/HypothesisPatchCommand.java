package com.automata.hypothesis;

import java.util.Optional;

// The changes of a patch: a field left empty stays as it is, and a nullable one is cleared with its flag.
// The human's patch never carries observation or toolCallsUsed.
public record HypothesisPatchCommand(Optional<String> nextStep, boolean setNextStepNull, Optional<Double> impact,
		boolean setImpactNull, Optional<Double> likelihood, boolean setLikelihoodNull, Optional<Double> novelty,
		boolean setNoveltyNull, Optional<Double> cost, boolean setCostNull, Optional<Integer> toolCallBudget,
		Optional<Integer> toolCallsUsed, Optional<String> observation, boolean setObservationNull) {

	// Whether the patch changes anything but the count of tool calls used
	boolean carriesOnlyToolCallsUsed() {
		return toolCallsUsed.isPresent() && nextStep.isEmpty() && !setNextStepNull && impact.isEmpty() && !setImpactNull
				&& likelihood.isEmpty() && !setLikelihoodNull && novelty.isEmpty() && !setNoveltyNull && cost.isEmpty()
				&& !setCostNull && toolCallBudget.isEmpty() && observation.isEmpty() && !setObservationNull;
	}

}
