package com.automata.hypothesis;

import java.util.List;
import java.util.Optional;

import com.automata.hypothesis.common.dto.AgentHypothesisCreationRequest;
import com.automata.hypothesis.common.dto.AgentHypothesisPatchRequest;
import com.automata.hypothesis.common.dto.AgentHypothesisStatusRequest;
import com.automata.hypothesis.common.dto.HypothesisCreationRequest;
import com.automata.hypothesis.common.dto.HypothesisDetailedResponse;
import com.automata.hypothesis.common.dto.HypothesisEventResponse;
import com.automata.hypothesis.common.dto.HypothesisPatchRequest;
import com.automata.hypothesis.common.dto.HypothesisStatusRequest;
import com.automata.hypothesis.common.dto.HypothesisSummaryResponse;
import com.automata.request.Request;
import com.automata.vulnerability.Vulnerability;

public abstract class HypothesisMapper {

	// forHuman: the response carries the id of the context, which an agent never gets
	public static HypothesisSummaryResponse toSummaryResponse(Hypothesis h, boolean forHuman) {

		return HypothesisSummaryResponse.builder().id(h.getId())
				.contextId(forHuman ? h.getAgentContext().getId() : null).thesis(h.getThesis()).status(h.getStatus())
				.parkReason(h.getParkReason()).complexity(h.getComplexity()).locked(h.isLocked())
				.requestIds(h.getRequests().stream().map(Request::getId).sorted().toList())
				.vulnerabilityIds(h.getVulnerabilities().stream().map(Vulnerability::getId).sorted().toList())
				.parentId(h.getParent() == null ? null : h.getParent().getId()).nextStep(h.getNextStep())
				.impact(h.getImpact()).likelihood(h.getLikelihood()).novelty(h.getNovelty()).cost(h.getCost())
				.toolCallBudget(h.getToolCallBudget()).toolCallsUsed(h.getToolCallsUsed())
				.creationDate(h.getCreationDate()).updatedAt(h.getUpdatedAt()).build();

	}

	public static HypothesisDetailedResponse toDetailedResponse(Hypothesis h, List<Long> childIds, boolean forHuman) {

		return HypothesisDetailedResponse.builder().id(h.getId()).contextId(forHuman ? h.getAgentContext().getId() : null)
				.thesis(h.getThesis()).status(h.getStatus()).parkReason(h.getParkReason()).complexity(h.getComplexity())
				.locked(h.isLocked()).requestIds(h.getRequests().stream().map(Request::getId).sorted().toList())
				.vulnerabilityIds(h.getVulnerabilities().stream().map(Vulnerability::getId).sorted().toList())
				.parentId(h.getParent() == null ? null : h.getParent().getId()).childIds(childIds)
				.nextStep(h.getNextStep()).impact(h.getImpact()).likelihood(h.getLikelihood()).novelty(h.getNovelty())
				.cost(h.getCost()).toolCallBudget(h.getToolCallBudget()).toolCallsUsed(h.getToolCallsUsed())
				.observation(h.getObservation()).conclusion(h.getConclusion()).reason(h.getReason())
				.creatorType(h.getCreatorType()).creatorLabel(h.getCreatorLabel()).creationDate(h.getCreationDate())
				.updatedAt(h.getUpdatedAt()).build();

	}

	public static HypothesisEventResponse toEventResponse(HypothesisEvent e) {

		return HypothesisEventResponse.builder().id(e.getId()).createdAt(e.getCreatedAt()).actorType(e.getActorType())
				.actorLabel(e.getActorLabel()).kind(e.getKind()).fromValue(e.getFromValue()).toValue(e.getToValue())
				.parkReason(e.getParkReason()).reason(e.getReason()).build();

	}

	public static HypothesisCreateCommand toCommand(AgentHypothesisCreationRequest r) {
		return new HypothesisCreateCommand(r.thesis(), r.requestIds(), r.vulnerabilityIds(), r.parentId(), r.nextStep(),
				r.impact(), r.likelihood(), r.novelty(), r.cost(), r.toolCallBudget());
	}

	public static HypothesisCreateCommand toCommand(HypothesisCreationRequest r) {
		return new HypothesisCreateCommand(r.thesis(), r.requestIds(), r.vulnerabilityIds(), r.parentId(), r.nextStep(),
				r.impact(), r.likelihood(), r.novelty(), r.cost(), r.toolCallBudget());
	}

	public static HypothesisPatchCommand toCommand(AgentHypothesisPatchRequest r) {
		return new HypothesisPatchCommand(orEmpty(r.nextStep()), r.setNextStepNull(), orEmpty(r.impact()),
				r.setImpactNull(), orEmpty(r.likelihood()), r.setLikelihoodNull(), orEmpty(r.novelty()),
				r.setNoveltyNull(), orEmpty(r.cost()), r.setCostNull(), orEmpty(r.toolCallBudget()),
				orEmpty(r.toolCallsUsed()), orEmpty(r.observation()), r.setObservationNull());
	}

	public static HypothesisPatchCommand toCommand(HypothesisPatchRequest r) {
		return new HypothesisPatchCommand(orEmpty(r.nextStep()), r.setNextStepNull(), orEmpty(r.impact()),
				r.setImpactNull(), orEmpty(r.likelihood()), r.setLikelihoodNull(), orEmpty(r.novelty()),
				r.setNoveltyNull(), orEmpty(r.cost()), r.setCostNull(), orEmpty(r.toolCallBudget()), Optional.empty(),
				Optional.empty(), false);
	}

	public static HypothesisStatusCommand toCommand(AgentHypothesisStatusRequest r) {
		return new HypothesisStatusCommand(r.status(), r.parkReason(), r.conclusion(), r.reason());
	}

	public static HypothesisStatusCommand toCommand(HypothesisStatusRequest r) {
		return new HypothesisStatusCommand(r.status(), r.parkReason(), r.conclusion(), r.reason());
	}

	// a body that did not mention the field may leave the Optional null
	private static <T> Optional<T> orEmpty(Optional<T> value) {
		return value == null ? Optional.empty() : value;
	}

}
