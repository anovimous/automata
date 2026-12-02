package com.automata.agentcontext.common.dto;

import java.time.Instant;
import java.util.List;

import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingOrigin;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;

import lombok.Builder;

// A finding as the agent of a context sees it: it carries an origin and never the id of a context
@Builder
public record AgentFindingDetailedResponse(Long id, Instant creationDate, List<Long> requestIds, Long hostId,
		List<Long> jobIds, List<Long> caidoRequestIds, Long hypothesisId, Long vulnerabilityId, double severity,
		String severityVector, FindingStatus status, double confidence, String evidence, String impact,
		String aiDescription, List<String> preconditions, List<String> reproductionSteps, String finderReasoning,
		boolean stateChanging, FindingCreator createdBy, FindingOrigin origin, HumanVerdict humanVerdict,
		String humanComment, Instant reviewedAt) {

}
