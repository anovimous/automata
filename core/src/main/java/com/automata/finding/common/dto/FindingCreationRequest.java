package com.automata.finding.common.dto;

import java.util.List;
import java.util.Set;

import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

// The requests and the jobs are optional (a finding may have none); the host is given, never derived
public record FindingCreationRequest(Set<Long> requestIds, Set<Long> jobIds, List<Long> caidoRequestIds,
		Long hypothesisId, @NotNull Long hostId, @NotNull Long vulnerabilityId, double severity,
		String severityVector, @NotNull FindingStatus status, double confidence, @NotBlank String evidence,
		@NotBlank String impact, List<String> preconditions, @NotEmpty List<String> reproductionSteps,
		String finderReasoning, boolean stateChanging, @NotNull FindingCreator createdBy, String aiDescription) {

}
