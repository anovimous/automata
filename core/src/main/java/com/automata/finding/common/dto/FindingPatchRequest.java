package com.automata.finding.common.dto;

import java.util.List;
import java.util.Optional;

import com.automata.finding.common.enums.FindingStatus;

// A field left out stays as it is; a nullable scalar is cleared with its flag; a list that is sent replaces the
// whole list (null means unchanged). The host never changes. The verdict has its own route.
public record FindingPatchRequest(Optional<Double> severity, Optional<FindingStatus> status,
		Optional<Double> confidence, Optional<String> evidence, Optional<String> impact,
		Optional<String> severityVector, boolean setSeverityVectorNull, Optional<String> aiDescription,
		boolean setAiDescriptionNull, Optional<String> finderReasoning, boolean setFinderReasoningNull,
		Optional<Boolean> stateChanging, Optional<Long> hypothesisId, boolean setHypothesisNull,
		List<Long> requestIds, List<Long> jobIds, List<Long> caidoRequestIds, List<String> preconditions,
		List<String> reproductionSteps) {

}
