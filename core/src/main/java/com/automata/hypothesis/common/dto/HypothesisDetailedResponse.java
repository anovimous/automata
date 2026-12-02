package com.automata.hypothesis.common.dto;

import java.time.Instant;
import java.util.List;

import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.fasterxml.jackson.annotation.JsonInclude;

import lombok.Builder;

// contextId is only given to the human: an agent never sees the id of a context
@Builder
public record HypothesisDetailedResponse(Long id, @JsonInclude(JsonInclude.Include.NON_NULL) Long contextId,
		String thesis, HypothesisStatus status, ParkReason parkReason, Complexity complexity, boolean locked,
		List<Long> requestIds, List<Long> vulnerabilityIds, Long parentId, List<Long> childIds, String nextStep,
		Double impact, Double likelihood, Double novelty, Double cost, int toolCallBudget, int toolCallsUsed,
		String observation, String conclusion, String reason, ActorType creatorType, String creatorLabel,
		Instant creationDate, Instant updatedAt) {

}
