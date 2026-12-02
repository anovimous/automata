package com.automata.hypothesis;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextService;
import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.hypothesis.common.exception.InvalidHypothesisStateException;
import com.automata.hypothesis.policy.HypothesisStateTransitions;
import com.automata.request.Request;
import com.automata.request.RequestRepository;
import com.automata.vulnerability.Vulnerability;
import com.automata.vulnerability.VulnerabilityRepository;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

/**
 * The hypotheses of the agent contexts. Every method that changes a hypothesis loads it with a row lock inside its
 * transaction, so the tickets (which move a hypothesis too) can serialize with it.
 */
@Service
@RequiredArgsConstructor
public class HypothesisService {

	private final HypothesisRepository hypothesisRepo;

	private final HypothesisEventRepository eventRepo;

	private final RequestRepository requestRepo;

	private final VulnerabilityRepository vulnerabilityRepo;

	private final AgentContextService contextService;

	// ---- reads

	@Transactional(readOnly = true)
	public Hypothesis get(Long id) {
		return hypothesisRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Hypothesis not found"));
	}

	// A hypothesis of another context answers as if it did not exist
	@Transactional(readOnly = true)
	public Hypothesis getOfContext(AgentContext context, Long id) {
		return hypothesisRepo.findByIdAndAgentContextId(id, context.getId())
				.orElseThrow(() -> new EntityNotFoundException("Hypothesis not found"));
	}

	@Transactional(readOnly = true)
	public Page<Hypothesis> list(Specification<Hypothesis> specification, Pageable pageable) {
		return hypothesisRepo.findAll(specification, pageable);
	}

	@Transactional(readOnly = true)
	public Page<HypothesisEvent> listEvents(Long hypothesisId, Pageable pageable) {
		return eventRepo.findByHypothesisId(hypothesisId, pageable);
	}

	@Transactional(readOnly = true)
	public List<Long> getChildIds(Long id) {
		return hypothesisRepo.findChildIds(id);
	}

	// ---- create

	@Transactional
	public Hypothesis create(AgentContext context, HypothesisCreateCommand cmd, Actor actor) {

		requireLabelOfAgent(actor);

		requireText("thesis", cmd.thesis(), Hypothesis.MAX_THESIS_LENGTH);
		requireMaxLength("nextStep", cmd.nextStep(), Hypothesis.MAX_NEXT_STEP_LENGTH);
		requireScore("impact", cmd.impact());
		requireScore("likelihood", cmd.likelihood());
		requireScore("novelty", cmd.novelty());
		requireScore("cost", cmd.cost());
		if (cmd.toolCallBudget() != null)
			requireBudget(cmd.toolCallBudget());

		if (cmd.requestIds() == null || cmd.requestIds().isEmpty())
			throw new IllegalArgumentException("at least one request is required");
		if (cmd.vulnerabilityIds() == null || cmd.vulnerabilityIds().isEmpty())
			throw new IllegalArgumentException("at least one vulnerability is required");

		Set<Long> requestIds = new LinkedHashSet<>(cmd.requestIds());
		for (Long requestId : requestIds)
			if (!contextService.isRequestInContext(context, requestId))
				throw new EntityNotFoundException("Request not found");
		List<Request> requests = requestRepo.findAllById(requestIds);
		if (requests.size() != requestIds.size())
			throw new EntityNotFoundException("Request not found");

		Set<Long> vulnerabilityIds = new LinkedHashSet<>(cmd.vulnerabilityIds());
		List<Vulnerability> vulnerabilities = vulnerabilityRepo.findAllById(vulnerabilityIds);
		Set<Long> missing = new TreeSet<>(vulnerabilityIds);
		vulnerabilities.forEach(vulnerability -> missing.remove(vulnerability.getId()));
		if (!missing.isEmpty())
			throw new EntityNotFoundException("Vulnerability not found: " + missing);

		Hypothesis parent = null;
		if (cmd.parentId() != null)
			parent = hypothesisRepo.findByIdAndAgentContextId(cmd.parentId(), context.getId())
					.orElseThrow(() -> new EntityNotFoundException("Hypothesis not found"));

		Hypothesis hypothesis = Hypothesis.builder().agentContext(context).thesis(cmd.thesis())
				.requests(new HashSet<>(requests)).vulnerabilities(new HashSet<>(vulnerabilities))
				.complexity(Hypothesis.complexityOf(requests.size(), vulnerabilities.size())).parent(parent)
				.nextStep(cmd.nextStep()).impact(cmd.impact()).likelihood(cmd.likelihood()).novelty(cmd.novelty())
				.cost(cmd.cost()).build();
		if (cmd.toolCallBudget() != null)
			hypothesis.setToolCallBudget(cmd.toolCallBudget());
		hypothesis.setCreator(actor.type(), actor.label());

		hypothesis = hypothesisRepo.save(hypothesis);

		recordEvent(hypothesis, actor, HypothesisEventKind.CREATED, null, HypothesisStatus.OPEN.name(), null, null);

		return hypothesis;

	}

	// ---- patch

	@Transactional
	public Hypothesis patch(Long id, HypothesisPatchCommand patch, Actor actor) {

		requireLabelOfAgent(actor);

		Hypothesis hypothesis = lock(id);

		// An agent changes nothing of a locked hypothesis, except the count of tool calls used, alone
		if (actor.type() == ActorType.AGENT && hypothesis.isLocked() && !patch.carriesOnlyToolCallsUsed())
			throw new InvalidHypothesisStateException(
					"The hypothesis is locked: only a human can change it (an agent can only update toolCallsUsed)");

		if (actor.type() != ActorType.AGENT && (patch.observation().isPresent() || patch.setObservationNull()
				|| patch.toolCallsUsed().isPresent()))
			throw new IllegalArgumentException("observation and toolCallsUsed are only written by an agent");

		patch.nextStep().ifPresent(value -> requireMaxLength("nextStep", value, Hypothesis.MAX_NEXT_STEP_LENGTH));
		patch.observation().ifPresent(value -> requireMaxLength("observation", value, Hypothesis.MAX_OBSERVATION_LENGTH));
		patch.impact().ifPresent(value -> requireScore("impact", value));
		patch.likelihood().ifPresent(value -> requireScore("likelihood", value));
		patch.novelty().ifPresent(value -> requireScore("novelty", value));
		patch.cost().ifPresent(value -> requireScore("cost", value));
		patch.toolCallBudget().ifPresent(HypothesisService::requireBudget);
		patch.toolCallsUsed().ifPresent(value -> {
			if (value < 0)
				throw new IllegalArgumentException("toolCallsUsed must be at least 0");
		});

		String oldNextStep = hypothesis.getNextStep();
		if (patch.setNextStepNull())
			hypothesis.setNextStep(null);
		else
			patch.nextStep().ifPresent(hypothesis::setNextStep);
		if (!java.util.Objects.equals(oldNextStep, hypothesis.getNextStep()))
			recordEvent(hypothesis, actor, HypothesisEventKind.NEXT_STEP_CHANGED, oldNextStep, hypothesis.getNextStep(),
					null, null);

		if (patch.setImpactNull())
			hypothesis.setImpact(null);
		else
			patch.impact().ifPresent(hypothesis::setImpact);
		if (patch.setLikelihoodNull())
			hypothesis.setLikelihood(null);
		else
			patch.likelihood().ifPresent(hypothesis::setLikelihood);
		if (patch.setNoveltyNull())
			hypothesis.setNovelty(null);
		else
			patch.novelty().ifPresent(hypothesis::setNovelty);
		if (patch.setCostNull())
			hypothesis.setCost(null);
		else
			patch.cost().ifPresent(hypothesis::setCost);

		int oldBudget = hypothesis.getToolCallBudget();
		patch.toolCallBudget().ifPresent(hypothesis::setToolCallBudget);
		if (oldBudget != hypothesis.getToolCallBudget())
			recordEvent(hypothesis, actor, HypothesisEventKind.BUDGET_CHANGED, String.valueOf(oldBudget),
					String.valueOf(hypothesis.getToolCallBudget()), null, null);

		patch.toolCallsUsed().ifPresent(hypothesis::setToolCallsUsed);

		if (patch.setObservationNull())
			hypothesis.setObservation(null);
		else
			patch.observation().ifPresent(hypothesis::setObservation);

		return hypothesisRepo.save(hypothesis);

	}

	// ---- status

	@Transactional
	public Hypothesis changeStatus(Long id, HypothesisStatusCommand cmd, Actor actor) {

		requireLabelOfAgent(actor);

		Hypothesis hypothesis = lock(id);

		if (actor.type() == ActorType.AGENT && hypothesis.isLocked())
			throw new InvalidHypothesisStateException("The hypothesis is locked: only a human can change it");

		if (cmd.status() == null)
			throw new IllegalArgumentException("status is required");

		HypothesisStatus from = hypothesis.getStatus();
		HypothesisStatus to = cmd.status();

		if (!HypothesisStateTransitions.isAllowed(from, to, actor.type(), hypothesis.getParkReason()))
			throw new InvalidHypothesisStateException("Cannot move a hypothesis from " + from + " to " + to + " ("
					+ actor.type().name().toLowerCase() + ")");

		if (to == HypothesisStatus.PARKED && cmd.parkReason() == null)
			throw new IllegalArgumentException("parkReason is required when the status is PARKED");
		if (to != HypothesisStatus.PARKED && cmd.parkReason() != null)
			throw new IllegalArgumentException("parkReason is only for the status PARKED");
		if (to != HypothesisStatus.CONCLUDED && cmd.conclusion() != null)
			throw new IllegalArgumentException("conclusion is only for the status CONCLUDED");

		boolean claimOrRelease = (from == HypothesisStatus.OPEN && to == HypothesisStatus.IN_TEST)
				|| (from == HypothesisStatus.IN_TEST && to == HypothesisStatus.OPEN);
		if (!claimOrRelease)
			requireText("reason", cmd.reason(), Hypothesis.MAX_REASON_LENGTH);
		else
			requireMaxLength("reason", cmd.reason(), Hypothesis.MAX_REASON_LENGTH);
		requireMaxLength("conclusion", cmd.conclusion(), Hypothesis.MAX_CONCLUSION_LENGTH);

		hypothesis.setStatus(to);
		// the park reason lives only while parked; the conclusion and the last reason stay
		hypothesis.setParkReason(to == HypothesisStatus.PARKED ? cmd.parkReason() : null);
		if (cmd.conclusion() != null)
			hypothesis.setConclusion(cmd.conclusion());
		if (cmd.reason() != null && !cmd.reason().isBlank())
			hypothesis.setReason(cmd.reason());

		hypothesis = hypothesisRepo.save(hypothesis);

		recordEvent(hypothesis, actor, HypothesisEventKind.STATUS_CHANGED, from.name(), to.name(), cmd.reason(),
				to == HypothesisStatus.PARKED ? cmd.parkReason() : null);

		return hypothesis;

	}

	// ---- lock

	// Only the human locks: the controller of the human routes is the only caller
	@Transactional
	public Hypothesis lock(Long id, Actor actor) {
		return setLocked(id, true, actor);
	}

	@Transactional
	public Hypothesis unlock(Long id, Actor actor) {
		return setLocked(id, false, actor);
	}

	private Hypothesis setLocked(Long id, boolean locked, Actor actor) {

		if (actor.type() != ActorType.HUMAN)
			throw new InvalidHypothesisStateException("Only a human locks or unlocks a hypothesis");

		Hypothesis hypothesis = lock(id);

		// a call that changes nothing writes no event
		if (hypothesis.isLocked() == locked)
			return hypothesis;

		hypothesis.setLocked(locked);
		hypothesis = hypothesisRepo.save(hypothesis);
		recordEvent(hypothesis, actor, locked ? HypothesisEventKind.LOCKED : HypothesisEventKind.UNLOCKED, null, null,
				null, null);

		return hypothesis;

	}

	// ---- helpers

	private Hypothesis lock(Long id) {
		return hypothesisRepo.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Hypothesis not found"));
	}

	private void recordEvent(Hypothesis hypothesis, Actor actor, HypothesisEventKind kind, String from, String to,
			String reason, ParkReason parkReason) {

		eventRepo.save(HypothesisEvent.builder().hypothesis(hypothesis).actorType(actor.type())
				.actorLabel(actor.label() == null ? null : actor.label().name()).kind(kind).fromValue(from).toValue(to)
				.reason(reason).parkReason(parkReason).build());

	}

	private static void requireLabelOfAgent(Actor actor) {
		if (actor == null || actor.type() == null)
			throw new IllegalArgumentException("actor is required");
		if (actor.type() == ActorType.AGENT && actor.label() == null)
			throw new IllegalArgumentException("actor is required");
	}

	private static void requireText(String name, String value, int maxLength) {
		if (value == null || value.isBlank())
			throw new IllegalArgumentException(name + " must not be blank");
		requireMaxLength(name, value, maxLength);
	}

	private static void requireMaxLength(String name, String value, int maxLength) {
		if (value != null && value.length() > maxLength)
			throw new IllegalArgumentException(name + " is too long, the limit is " + maxLength + " characters");
	}

	private static void requireScore(String name, Double value) {
		if (value != null && (value.isNaN() || value < 0.0 || value > 1.0))
			throw new IllegalArgumentException(name + " must be between 0.0 and 1.0");
	}

	private static void requireBudget(int budget) {
		if (budget < 1)
			throw new IllegalArgumentException("toolCallBudget must be at least 1");
	}

}
