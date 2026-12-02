package com.automata.hypothesis.common.dto;

import java.util.Optional;

// What the human changes: never the observation, the count of tool calls used, the thesis, the links or the parent
public record HypothesisPatchRequest(Optional<String> nextStep, boolean setNextStepNull, Optional<Double> impact,
		boolean setImpactNull, Optional<Double> likelihood, boolean setLikelihoodNull, Optional<Double> novelty,
		boolean setNoveltyNull, Optional<Double> cost, boolean setCostNull, Optional<Integer> toolCallBudget) {

}
