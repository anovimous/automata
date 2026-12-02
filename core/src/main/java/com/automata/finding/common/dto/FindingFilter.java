package com.automata.finding.common.dto;

import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;

// minSeverity: severity at least that number, the number itself counts
public record FindingFilter(Long hostId, Long requestId, Long jobId, Long hypothesisId, Long vulnerabilityId,
		FindingStatus status, HumanVerdict humanVerdict, FindingCreator createdBy, Double minSeverity) {

}
