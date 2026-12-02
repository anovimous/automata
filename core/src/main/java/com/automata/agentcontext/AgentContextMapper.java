package com.automata.agentcontext;

import java.util.List;
import java.util.UUID;

import com.automata.agentcontext.common.dto.AgentContextDetailedResponse;
import com.automata.agentcontext.common.dto.AgentFindingDetailedResponse;
import com.automata.agentcontext.common.dto.AgentFindingSummaryResponse;
import com.automata.agentcontext.common.dto.AgentContextItemResponse;
import com.automata.agentcontext.common.dto.AgentContextSummaryResponse;
import com.automata.agentcontext.common.dto.AgentContextTenantResponse;
import com.automata.finding.Finding;
import com.automata.finding.FindingMapper;
import com.automata.finding.common.enums.FindingOrigin;
import com.automata.routine.Routine;
import com.automata.tenant.Tenant;

public abstract class AgentContextMapper {

	public static AgentContextDetailedResponse toDetailedResponse(AgentContext context) {
		return AgentContextDetailedResponse.builder().id(context.getId()).uuid(context.getUuid())
				.name(context.getName()).description(context.getDescription()).hostId(context.getHost().getId())
				.defaultAutoApproval(context.isDefaultAutoApproval())
				.representativeStrategy(context.getRepresentativeStrategy())
				.allowedRoutineIds(context.getAllowedRoutines().stream().map(Routine::getId).toList())
				.tenantIds(context.getTenants().stream().map(Tenant::getId).toList())
				.defaultDuration(context.getDefaultDuration()).defaultVerbosity(context.getDefaultVerbosity())
				.defaultPriority(context.getDefaultPriority()).maxRate(context.getMaxRate())
				.defaultJobRate(context.getDefaultJobRate()).ticketExpiryTime(context.getTicketExpiryTime())
				.creationDate(context.getCreationDate()).items(context.getItems().stream()
						.map(AgentContextMapper::toItemResponse).toList())
				.build();
	}

	public static AgentContextSummaryResponse toSummaryResponse(AgentContext context) {
		return AgentContextSummaryResponse.builder().id(context.getId()).uuid(context.getUuid())
				.name(context.getName()).hostId(context.getHost().getId())
				.representativeStrategy(context.getRepresentativeStrategy())
				.itemCount(context.getItems().size()).creationDate(context.getCreationDate()).build();
	}

	public static AgentContextItemResponse toItemResponse(AgentContextItem item) {
		return AgentContextItemResponse.builder().id(item.getId()).itemType(item.getItemType())
				.requestId(item.getRequest() != null ? item.getRequest().getId() : null)
				.equalitySetId(item.getEqualitySet() != null ? item.getEqualitySet().getId() : null).build();
	}

	public static AgentContextTenantResponse toTenantResponse(Tenant tenant, List<Long> requestIds) {
		return AgentContextTenantResponse.builder().tenantId(tenant.getId()).name(tenant.getName())
				.email(tenant.getEmail())
				.session(tenant.getSession())
				.requestIds(requestIds).build();
	}

	public static AgentFindingSummaryResponse toAgentFindingSummary(Finding finding, UUID contextUuid) {
		return AgentFindingSummaryResponse.builder().id(finding.getId()).requestIds(FindingMapper.requestIdsOf(finding))
				.hostId(finding.getHost().getId()).hypothesisId(FindingMapper.hypothesisIdOf(finding))
				.vulnerabilityId(finding.getVulnerability().getId()).severity(finding.getSeverity())
				.status(finding.getStatus()).confidence(finding.getConfidence()).createdBy(finding.getCreatedBy())
				.origin(originOf(finding, contextUuid)).humanVerdict(finding.getHumanVerdict())
				.creationDate(finding.getCreationDate()).build();
	}

	public static AgentFindingDetailedResponse toAgentFindingDetail(Finding finding, UUID contextUuid) {
		return AgentFindingDetailedResponse.builder().id(finding.getId()).creationDate(finding.getCreationDate())
				.requestIds(FindingMapper.requestIdsOf(finding)).hostId(finding.getHost().getId())
				.jobIds(FindingMapper.jobIdsOf(finding)).caidoRequestIds(finding.getCaidoRequestIds())
				.hypothesisId(FindingMapper.hypothesisIdOf(finding)).vulnerabilityId(finding.getVulnerability().getId())
				.severity(finding.getSeverity()).severityVector(finding.getSeverityVector())
				.status(finding.getStatus()).confidence(finding.getConfidence()).evidence(finding.getEvidence())
				.impact(finding.getImpact()).aiDescription(finding.getAiDescription())
				.preconditions(finding.getPreconditions()).reproductionSteps(finding.getReproductionSteps())
				.finderReasoning(finding.getFinderReasoning()).stateChanging(finding.isStateChanging())
				.createdBy(finding.getCreatedBy()).origin(originOf(finding, contextUuid))
				.humanVerdict(finding.getHumanVerdict()).humanComment(finding.getHumanComment())
				.reviewedAt(finding.getReviewedAt()).build();
	}

	private static FindingOrigin originOf(Finding finding, UUID contextUuid) {
		UUID findingContextUuid = finding.getAgentContext() == null ? null : finding.getAgentContext().getUuid();
		return FindingOrigin.of(finding.getCreatedBy(), findingContextUuid, contextUuid);
	}

	public static List<AgentContextItemResponse> toItemResponses(List<AgentContextItem> items) {
		return items.stream().map(AgentContextMapper::toItemResponse).toList();
	}

}
