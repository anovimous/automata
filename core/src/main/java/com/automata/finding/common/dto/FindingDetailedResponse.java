package com.automata.finding.common.dto;

import java.time.Instant;
import java.util.List;

import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;

import lombok.Builder;

@Builder
public record FindingDetailedResponse(Long id, Instant creationDate, List<Long> requestIds, Long hostId,
		List<Long> jobIds, List<Long> caidoRequestIds, Long hypothesisId, Long vulnerabilityId, double severity,
		String severityVector, FindingStatus status, double confidence, String evidence, String impact,
		String aiDescription, List<String> preconditions, List<String> reproductionSteps, String finderReasoning,
		boolean stateChanging, FindingCreator createdBy, HumanVerdict humanVerdict, String humanComment,
		Instant reviewedAt) {

}
