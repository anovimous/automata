package com.automata.agentcontext;

import java.util.Collection;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.agentcontext.common.dto.AiFindingCreationRequest;
import com.automata.finding.Finding;
import com.automata.finding.FindingService;
import com.automata.finding.FindingUtils;
import com.automata.finding.common.dto.FindingCreationRequest;
import com.automata.finding.common.dto.FindingFilter;
import com.automata.finding.common.dto.FindingPatchRequest;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.finding.common.exception.InvalidFindingStateException;
import com.automata.job.service.HttpJobQueryService;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

// The finding operations of the AI agent. A finding is visible when its request is readable in the
// context (see AgentContextService.isRequestInContext), any other finding answers as if it did not
// exist. Only the findings created by the agent of the context, and not yet reviewed, can be edited.
@Service
@RequiredArgsConstructor
public class AgentContextFindingService {

	private final AgentContextService contextService;

	private final FindingService findingService;

	private final HttpJobQueryService jobQueryService;

	@Transactional
	public Finding createFinding(UUID contextUuid, AiFindingCreationRequest request) {

		this.requireFields(request);

		AgentContext context = contextService.getContextByUuid(contextUuid);

		if (!request.hostId().equals(context.getHost().getId()))
			throw new IllegalArgumentException("hostId must be the host of the context");

		this.requireRequestsReadable(context, request.requestIds());
		this.requireJobsOfContext(contextUuid, request.jobIds());

		FindingCreationRequest creation = new FindingCreationRequest(request.requestIds(), request.jobIds(),
				request.caidoRequestIds(), request.hypothesisId(), request.hostId(), request.vulnerabilityId(),
				request.severity(), request.severityVector(), request.status(), request.confidence(),
				request.evidence(), request.impact(), request.preconditions(), request.reproductionSteps(),
				request.finderReasoning(), Boolean.TRUE.equals(request.stateChanging()), FindingCreator.AI,
				request.aiDescription());

		return findingService.createFinding(creation, context);

	}

	@Transactional(readOnly = true)
	public Page<Finding> getFindings(UUID contextUuid, FindingFilter filter, Pageable pageable) {

		AgentContext context = contextService.getContextByUuid(contextUuid);

		Specification<Finding> spec = FindingUtils.buildSpecification(filter)
				.and(FindingUtils.visibleInContext(contextService.getRequestItemIds(context),
						contextService.getEqualitySetItemIds(context), context.getHost().getId()));

		return findingService.getFindings(spec, pageable);

	}

	// Visible when any request of the finding is readable in the context, or when it has no request and is on the
	// context's host; anything else answers as if it did not exist
	@Transactional(readOnly = true)
	public Finding getFinding(UUID contextUuid, Long findingId) {

		Finding finding = findingService.getFinding(findingId);

		AgentContext context = contextService.getContextByUuid(contextUuid);

		boolean visible = finding.getRequests().isEmpty()
				? finding.getHost().getId().equals(context.getHost().getId())
				: finding.getRequests().stream().anyMatch(r -> contextService.isRequestInContext(context, r.getId()));

		if (!visible)
			throw new EntityNotFoundException("Finding not found");

		return finding;

	}

	@Transactional
	public void patchFinding(UUID contextUuid, Long findingId, FindingPatchRequest patch) {

		Finding finding = this.getFinding(contextUuid, findingId);

		boolean ownFinding = finding.getCreatedBy() == FindingCreator.AI && finding.getAgentContext() != null
				&& finding.getAgentContext().getUuid().equals(contextUuid);

		if (!ownFinding)
			throw new InvalidFindingStateException("Only a finding created by the agent of this context can be edited");

		if (finding.getHumanVerdict() != null)
			throw new InvalidFindingStateException("A finding reviewed by a human cannot be edited");

		// what the patch links is checked like at creation
		if (patch.requestIds() != null)
			this.requireRequestsReadable(contextService.getContextByUuid(contextUuid), patch.requestIds());
		if (patch.jobIds() != null)
			this.requireJobsOfContext(contextUuid, patch.jobIds());

		findingService.patchFinding(finding, patch);

	}

	private void requireRequestsReadable(AgentContext context, Collection<Long> requestIds) {

		if (requestIds != null)
			for (Long requestId : requestIds)
				if (!contextService.isRequestInContext(context, requestId))
					throw new EntityNotFoundException("Request not found");

	}

	// An AI job of this context is enough: it need not have targeted one of the requests of the finding
	private void requireJobsOfContext(UUID contextUuid, Collection<Long> jobIds) {

		if (jobIds != null)
			for (Long jobId : jobIds)
				jobQueryService.getJobOfContext(contextUuid, jobId);

	}

	void requireFields(AiFindingCreationRequest request) {

		if (request.hostId() == null)
			throw new IllegalArgumentException("hostId is required");
		if (request.vulnerabilityId() == null)
			throw new IllegalArgumentException("vulnerabilityId is required");
		if (request.severity() == null)
			throw new IllegalArgumentException("severity is required");
		if (request.confidence() == null)
			throw new IllegalArgumentException("confidence is required");
		if (request.status() == null)
			throw new IllegalArgumentException("status is required");
		if (request.evidence() == null || request.evidence().isBlank())
			throw new IllegalArgumentException("evidence is required");
		if (request.impact() == null || request.impact().isBlank())
			throw new IllegalArgumentException("impact is required");
		if (request.reproductionSteps() == null || request.reproductionSteps().isEmpty())
			throw new IllegalArgumentException("reproductionSteps is required: at least one step");

	}

}
