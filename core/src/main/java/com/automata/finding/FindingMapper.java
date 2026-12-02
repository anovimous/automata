package com.automata.finding;

import java.util.List;

import com.automata.finding.common.dto.FindingDetailedResponse;
import com.automata.finding.common.dto.FindingSummaryResponse;
import com.automata.job.domain.model.HttpJob;
import com.automata.request.Request;

public abstract class FindingMapper {

	public static List<Long> requestIdsOf(Finding finding) {
		return finding.getRequests().stream().map(Request::getId).sorted().toList();
	}

	public static List<Long> jobIdsOf(Finding finding) {
		return finding.getJobs().stream().map(HttpJob::getId).sorted().toList();
	}

	public static Long hypothesisIdOf(Finding finding) {
		return finding.getHypothesis() == null ? null : finding.getHypothesis().getId();
	}

	public static FindingDetailedResponse toDetailedResponse(Finding finding) {
		return FindingDetailedResponse.builder().id(finding.getId()).creationDate(finding.getCreationDate())
				.requestIds(requestIdsOf(finding)).hostId(finding.getHost().getId()).jobIds(jobIdsOf(finding))
				.caidoRequestIds(finding.getCaidoRequestIds()).hypothesisId(hypothesisIdOf(finding))
				.vulnerabilityId(finding.getVulnerability().getId()).severity(finding.getSeverity())
				.severityVector(finding.getSeverityVector()).status(finding.getStatus())
				.confidence(finding.getConfidence()).evidence(finding.getEvidence()).impact(finding.getImpact())
				.aiDescription(finding.getAiDescription()).preconditions(finding.getPreconditions())
				.reproductionSteps(finding.getReproductionSteps()).finderReasoning(finding.getFinderReasoning())
				.stateChanging(finding.isStateChanging()).createdBy(finding.getCreatedBy())
				.humanVerdict(finding.getHumanVerdict()).humanComment(finding.getHumanComment())
				.reviewedAt(finding.getReviewedAt()).build();
	}

	public static FindingSummaryResponse toSummaryResponse(Finding finding) {
		return FindingSummaryResponse.builder().id(finding.getId()).requestIds(requestIdsOf(finding))
				.hostId(finding.getHost().getId()).hypothesisId(hypothesisIdOf(finding))
				.vulnerabilityId(finding.getVulnerability().getId()).severity(finding.getSeverity())
				.status(finding.getStatus()).confidence(finding.getConfidence()).createdBy(finding.getCreatedBy())
				.humanVerdict(finding.getHumanVerdict()).creationDate(finding.getCreationDate()).build();
	}

}
