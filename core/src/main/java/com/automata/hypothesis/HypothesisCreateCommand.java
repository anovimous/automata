package com.automata.hypothesis;

import java.util.Collection;

public record HypothesisCreateCommand(String thesis, Collection<Long> requestIds, Collection<Long> vulnerabilityIds,
		Long parentId, String nextStep, Double impact, Double likelihood, Double novelty, Double cost,
		Integer toolCallBudget) {

}
