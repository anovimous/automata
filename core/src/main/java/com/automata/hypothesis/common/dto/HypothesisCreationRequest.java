package com.automata.hypothesis.common.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

// The human creates a hypothesis in the context of contextId
public record HypothesisCreationRequest(@NotNull Long contextId, @NotBlank String thesis,
		@NotEmpty List<Long> requestIds, @NotEmpty List<Long> vulnerabilityIds, Long parentId, String nextStep,
		Double impact, Double likelihood, Double novelty, Double cost, Integer toolCallBudget) {

}
