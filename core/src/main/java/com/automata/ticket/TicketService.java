package com.automata.ticket;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.agentcontext.AgentContext;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisStatusCommand;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.request.Request;
import com.automata.request.RequestRepository;
import com.automata.tenant.Tenant;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;
import com.automata.ticket.common.exception.InvalidTicketStateException;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * The tickets. Creating one, answering, withdrawing and expiring one lock the row of its hypothesis first (and
 * then the ticket), so they are serialized with every status change of the hypothesis.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TicketService {

	public static final int EXPIRY_BATCH = 100;

	// the answers each type accepts; a QUESTION has no choice
	private static final Map<TicketType, Set<TicketAnswer>> ANSWERS = Map.of(TicketType.APPROVE_ACTION,
			EnumSet.of(TicketAnswer.APPROVED, TicketAnswer.APPROVED_WITH_LIMITS, TicketAnswer.REJECTED),
			TicketType.SCOPE_EXPANSION, EnumSet.of(TicketAnswer.APPROVED, TicketAnswer.REJECTED), TicketType.CREDENTIAL,
			EnumSet.of(TicketAnswer.DONE, TicketAnswer.TENANT_RETIRED), TicketType.INFRA,
			EnumSet.of(TicketAnswer.DONE, TicketAnswer.IGNORED), TicketType.QUESTION, EnumSet.noneOf(TicketAnswer.class));

	// the types whose ticket can expire; INFRA and CREDENTIAL tickets never do
	private static final Set<TicketType> EXPIRING = EnumSet.of(TicketType.APPROVE_ACTION, TicketType.SCOPE_EXPANSION,
			TicketType.QUESTION);

	private final TicketRepository ticketRepo;

	private final HypothesisRepository hypothesisRepo;

	private final HypothesisService hypothesisService;

	private final RequestRepository requestRepo;

	private final TicketExpirer expirer;

	// ---- reads

	@Transactional(readOnly = true)
	public Ticket get(Long id) {
		return ticketRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Ticket not found"));
	}

	// A ticket of another context answers as if it did not exist
	@Transactional(readOnly = true)
	public Ticket getOfContext(AgentContext context, Long id) {
		return ticketRepo.findByIdAndAgentContextId(id, context.getId())
				.orElseThrow(() -> new EntityNotFoundException("Ticket not found"));
	}

	@Transactional(readOnly = true)
	public Page<Ticket> list(Specification<Ticket> specification, Pageable pageable) {
		return ticketRepo.findAll(specification, pageable);
	}

	// ---- create

	@Transactional
	public Ticket create(AgentContext context, TicketCreateCommand cmd, AgentLabel label) {

		if (label == null)
			throw new IllegalArgumentException("actor is required");
		if (cmd.type() == null)
			throw new IllegalArgumentException("type is required");

		requireText("description", cmd.description(), Ticket.MAX_DESCRIPTION_LENGTH);
		requireMax("risk", cmd.risk(), Ticket.MAX_RISK_LENGTH);

		Set<Request> requests = Set.of();
		Tenant tenant = null;

		switch (cmd.type()) {
		case APPROVE_ACTION -> {
			requireAbsent("requestIds", cmd.requestIds() == null || cmd.requestIds().isEmpty(), cmd.type());
			requireAbsent("tenantId", cmd.tenantId() == null, cmd.type());
			if (cmd.method() == null)
				throw new IllegalArgumentException("method is required for an APPROVE_ACTION ticket");
			requirePath(cmd.path());
		}
		case SCOPE_EXPANSION -> {
			requireAbsent("method", cmd.method() == null, cmd.type());
			requireAbsent("path", cmd.path() == null, cmd.type());
			requireAbsent("risk", cmd.risk() == null, cmd.type());
			requireAbsent("tenantId", cmd.tenantId() == null, cmd.type());
			requests = resolveRequestsOfHost(context, cmd.requestIds());
		}
		case CREDENTIAL -> {
			requireAbsent("method", cmd.method() == null, cmd.type());
			requireAbsent("path", cmd.path() == null, cmd.type());
			requireAbsent("risk", cmd.risk() == null, cmd.type());
			requireAbsent("requestIds", cmd.requestIds() == null || cmd.requestIds().isEmpty(), cmd.type());
			if (cmd.tenantId() != null)
				tenant = context.getTenants().stream().filter(t -> t.getId().equals(cmd.tenantId())).findFirst()
						.orElseThrow(() -> new EntityNotFoundException("Tenant not found"));
		}
		default -> {
			requireAbsent("method", cmd.method() == null, cmd.type());
			requireAbsent("path", cmd.path() == null, cmd.type());
			requireAbsent("risk", cmd.risk() == null, cmd.type());
			requireAbsent("requestIds", cmd.requestIds() == null || cmd.requestIds().isEmpty(), cmd.type());
			requireAbsent("tenantId", cmd.tenantId() == null, cmd.type());
		}
		}

		// The hypothesis row is locked before the ticket is saved: the race rule
		Hypothesis hypothesis = null;
		if (cmd.hypothesisId() != null) {
			hypothesis = hypothesisRepo.findByIdForUpdate(cmd.hypothesisId())
					.filter(h -> h.getAgentContext().getId().equals(context.getId()))
					.orElseThrow(() -> new EntityNotFoundException("Hypothesis not found"));
		}

		Instant expiresAt = null;
		if (EXPIRING.contains(cmd.type()) && context.getTicketExpiryTime() != null)
			expiresAt = Instant.now().plus(Duration.ofHours(context.getTicketExpiryTime()));

		return ticketRepo.save(Ticket.builder().agentContext(context).hypothesis(hypothesis).type(cmd.type())
				.description(cmd.description()).risk(cmd.risk()).method(cmd.method()).path(cmd.path())
				.requests(new java.util.HashSet<>(requests)).tenant(tenant).raisedBy(label.name()).expiresAt(expiresAt)
				.build());

	}

	// ---- answer (only the human)

	@Transactional
	public Ticket answer(Long id, TicketAnswer answer, String answerText) {

		Ticket ticket = lockTicket(id);

		requireWaiting(ticket, "answered");

		Set<TicketAnswer> accepted = ANSWERS.get(ticket.getType());
		if (ticket.getType() == TicketType.QUESTION) {
			if (answer != null)
				throw new IllegalArgumentException("A QUESTION is answered with a text and no choice");
			requireText("answerText", answerText, Ticket.MAX_ANSWER_TEXT_LENGTH);
		} else {
			if (answer == null || !accepted.contains(answer))
				throw new IllegalArgumentException(
						"A " + ticket.getType() + " ticket is answered with one of " + accepted + ", not " + answer);
			requireMax("answerText", answerText, Ticket.MAX_ANSWER_TEXT_LENGTH);
			if (answer == TicketAnswer.APPROVED_WITH_LIMITS)
				requireText("answerText", answerText, Ticket.MAX_ANSWER_TEXT_LENGTH);
		}

		ticket.setAnswer(answer);
		ticket.setAnswerText(answerText);
		ticket.setAnsweredAt(Instant.now());
		ticket.setStatus(TicketStatus.ANSWERED);
		ticketRepo.save(ticket);

		releaseHypothesisIfNoWaiting(ticket, "ticket answered");

		return ticket;

	}

	// ---- withdraw (an agent of the context, or the human)

	@Transactional
	public Ticket withdraw(Long id, Actor actor) {

		if (actor == null || (actor.type() == com.automata.hypothesis.common.enums.ActorType.AGENT && actor.label() == null))
			throw new IllegalArgumentException("actor is required");

		Ticket ticket = lockTicket(id);

		requireWaiting(ticket, "withdrawn");

		ticket.setStatus(TicketStatus.WITHDRAWN);
		ticketRepo.save(ticket);

		releaseHypothesisIfNoWaiting(ticket, "ticket withdrawn");

		return ticket;

	}

	// ---- expiry (the system)

	/** Expires the waiting tickets whose time has passed, each in a transaction of its own. Returns how many. */
	public int expireDueTickets(Instant now) {

		List<Long> ids = ticketRepo.findDueIds(TicketStatus.WAITING, now, PageRequest.of(0, EXPIRY_BATCH));

		int expired = 0;
		for (Long id : ids)
			try {
				if (expirer.expire(id, now))
					expired++;
			} catch (RuntimeException e) {
				// one ticket failing does not stop the others, the next run finds it again
				log.warn("Expiring the ticket {} failed", id, e);
			}

		return expired;

	}

	// ---- helpers

	// Locks the hypothesis of the ticket (if any) and then the ticket, always in that order
	private Ticket lockTicket(Long id) {

		ticketRepo.findHypothesisIdOfTicket(id).flatMap(hypothesisRepo::findByIdForUpdate);

		return ticketRepo.findByIdForUpdate(id).orElseThrow(() -> new EntityNotFoundException("Ticket not found"));

	}

	// When no ticket of the hypothesis is left waiting, a hypothesis parked for a ticket opens again (the system
	// moves even a locked one). The hypothesis row is already locked by lockTicket.
	private void releaseHypothesisIfNoWaiting(Ticket ticket, String reason) {

		Hypothesis hypothesis = ticket.getHypothesis();
		if (hypothesis == null)
			return;

		if (hypothesis.getStatus() != HypothesisStatus.PARKED || hypothesis.getParkReason() != ParkReason.WAITING_TICKET)
			return;

		if (ticketRepo.countByHypothesisIdAndStatus(hypothesis.getId(), TicketStatus.WAITING) > 0)
			return;

		hypothesisService.changeStatus(hypothesis.getId(),
				new HypothesisStatusCommand(HypothesisStatus.OPEN, null, null, reason), Actor.system());

	}

	private static void requireWaiting(Ticket ticket, String action) {
		if (ticket.getStatus() != TicketStatus.WAITING)
			throw new InvalidTicketStateException(
					"The ticket cannot be " + action + ": it is " + ticket.getStatus() + ", only a WAITING ticket can be");
	}

	private Set<Request> resolveRequestsOfHost(AgentContext context, Collection<Long> requestIds) {

		if (requestIds == null || requestIds.isEmpty())
			throw new IllegalArgumentException("at least one request is required for a SCOPE_EXPANSION ticket");

		Set<Long> ids = new LinkedHashSet<>(requestIds);
		List<Request> requests = requestRepo.findAllById(ids);

		Set<Long> missing = new TreeSet<>(ids);
		requests.forEach(request -> missing.remove(request.getId()));
		if (!missing.isEmpty())
			throw new EntityNotFoundException("Request not found: " + missing);

		for (Request request : requests)
			if (!request.getHost().getId().equals(context.getHost().getId()))
				throw new IllegalArgumentException("Request does not belong to the context's host");

		return new LinkedHashSet<>(requests);

	}

	private static void requireAbsent(String field, boolean absent, TicketType type) {
		if (!absent)
			throw new IllegalArgumentException(field + " is not a field of a " + type + " ticket");
	}

	private static void requirePath(String path) {
		if (path == null || path.isBlank())
			throw new IllegalArgumentException("path is required for an APPROVE_ACTION ticket");
		if (!path.startsWith("/") || path.contains("?") || path.contains("#"))
			throw new IllegalArgumentException("path must start with / and have no query or fragment");
		requireMax("path", path, Ticket.MAX_PATH_LENGTH);
	}

	private static void requireText(String name, String value, int maxLength) {
		if (value == null || value.isBlank())
			throw new IllegalArgumentException(name + " must not be blank");
		requireMax(name, value, maxLength);
	}

	private static void requireMax(String name, String value, int maxLength) {
		if (value != null && value.length() > maxLength)
			throw new IllegalArgumentException(name + " is too long, the limit is " + maxLength + " characters");
	}

}
