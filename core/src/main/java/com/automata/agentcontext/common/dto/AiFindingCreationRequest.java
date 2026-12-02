package com.automata.agentcontext.common.dto;

import java.util.List;
import java.util.Set;

import com.automata.finding.common.enums.FindingStatus;

// The body the agent sends to create a finding. The creator and the context come from the route. The host must
// be the context's host. The service checks every required field and its message names it.
public record AiFindingCreationRequest(Long hostId, Long vulnerabilityId, Double severity, FindingStatus status,
		Double confidence, String evidence, String impact, List<String> reproductionSteps, Set<Long> requestIds,
		Set<Long> jobIds, List<Long> caidoRequestIds, Long hypothesisId, String severityVector,
		List<String> preconditions, String aiDescription, String finderReasoning, Boolean stateChanging) {

}
