package com.automata.hypothesis.common.dto;

import java.util.List;

import com.automata.hypothesis.common.enums.AgentLabel;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record AgentHypothesisCreationRequest(@NotBlank String thesis, @NotEmpty List<Long> requestIds,
		@NotEmpty List<Long> vulnerabilityIds, Long parentId, String nextStep, Double impact, Double likelihood,
		Double novelty, Double cost, Integer toolCallBudget, @NotNull AgentLabel actor) {

}
