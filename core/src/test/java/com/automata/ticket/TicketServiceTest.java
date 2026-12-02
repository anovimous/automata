package com.automata.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import com.automata.agentcontext.AgentContext;
import com.automata.host.Host;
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
import com.automata.request.common.enums.Method;
import com.automata.tenant.Tenant;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;
import com.automata.ticket.common.exception.InvalidTicketStateException;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

	@Mock
	TicketRepository ticketRepo;
	@Mock
	HypothesisRepository hypothesisRepo;
	@Mock
	HypothesisService hypothesisService;
	@Mock
	RequestRepository requestRepo;
	@Mock
	TicketExpirer expirer;

	@InjectMocks
	TicketService service;

	Host host = Host.of(7L);

	Tenant tenant = Tenant.builder().id(4L).host(host).build();

	AgentContext context = AgentContext.builder().id(1L).host(host).tenants(new ArrayList<>(List.of(tenant))).build();

	static final AgentLabel HUNTER = AgentLabel.HUNTER;

	@BeforeEach
	void saves() {
		org.mockito.Mockito.lenient().when(ticketRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
	}

	private static TicketCreateCommand command(TicketType type) {
		return new TicketCreateCommand(type, "why", null, null, null, null, null, null);
	}

	private static TicketCreateCommand approve(String path) {
		return new TicketCreateCommand(TicketType.APPROVE_ACTION, "why", "risky", Method.POST, path, null, null, null);
	}

	private Request request(long id, Host of) {
		Request r = Request.of(id);
		r.setHost(of);
		return r;
	}

	// ---- create

	@Test
	void createApproveActionStoresThePatternAndStartsWaitingWithTheLabel() {
		Ticket t = service.create(context, approve("/api/v2/invoices/4@INT"), HUNTER);

		assertEquals(TicketStatus.WAITING, t.getStatus());
		assertEquals(Method.POST, t.getMethod());
		assertEquals("/api/v2/invoices/4@INT", t.getPath());
		assertEquals("risky", t.getRisk());
		assertEquals("HUNTER", t.getRaisedBy());
		assertEquals(context, t.getAgentContext());
		assertNull(t.getExpiresAt());
	}

	@Test
	void createApproveActionRefusesABadPatternOrForeignFields() {
		for (String path : new String[] { null, " ", "api/x", "/a?b=1", "/a#f", "/" + "a".repeat(500) })
			assertThrows(IllegalArgumentException.class, () -> service.create(context, approve(path), HUNTER), String.valueOf(path));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", null, null, "/x", null, null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", null, Method.GET, "/x", List.of(1L), null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", null, Method.GET, "/x", null, 4L, null), HUNTER));
		verify(ticketRepo, never()).save(any());
	}

	@Test
	void createScopeExpansionNeedsRequestsOfTheContextsHost() {
		when(requestRepo.findAllById(any())).thenReturn(List.of(request(10, host), request(11, host)));

		Ticket t = service.create(context,
				new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", null, null, null, List.of(10L, 11L, 10L), null, null),
				AgentLabel.TRAFFIC_EXTENDER);

		assertEquals(2, t.getRequests().size());
		assertEquals("TRAFFIC_EXTENDER", t.getRaisedBy());
	}

	@Test
	void createScopeExpansionRefusesNoRequestsAnUnknownOneAndAnotherHost() {
		assertThrows(IllegalArgumentException.class,
				() -> service.create(context, command(TicketType.SCOPE_EXPANSION), HUNTER));

		when(requestRepo.findAllById(any())).thenReturn(List.of(request(10, host)));
		EntityNotFoundException missing = assertThrows(EntityNotFoundException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", null, null, null, List.of(10L, 12L, 11L), null, null), HUNTER));
		assertEquals("Request not found: [11, 12]", missing.getMessage());

		when(requestRepo.findAllById(any())).thenReturn(List.of(request(10, Host.of(99L))));
		IllegalArgumentException other = assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", null, null, null, List.of(10L), null, null), HUNTER));
		assertEquals("Request does not belong to the context's host", other.getMessage());
	}

	@Test
	void createScopeExpansionRefusesTheFieldsOfOtherTypes() {
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", "risk", null, null, List.of(10L), null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", null, Method.GET, "/x", List.of(10L), null, null), HUNTER));
	}

	@Test
	void createCredentialMayNameATenantOfTheContextAndOnlyThat() {
		Ticket with = service.create(context,
				new TicketCreateCommand(TicketType.CREDENTIAL, "d", null, null, null, null, 4L, null), AgentLabel.LOGIN_AGENT);
		Ticket without = service.create(context, command(TicketType.CREDENTIAL), AgentLabel.LOGIN_AGENT);

		assertEquals(tenant, with.getTenant());
		assertNull(without.getTenant());
		assertThrows(EntityNotFoundException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.CREDENTIAL, "d", null, null, null, null, 9L, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.CREDENTIAL, "d", "r", null, null, null, null, null), HUNTER));
	}

	@Test
	void createQuestionAndInfraNeedOnlyADescription() {
		assertEquals(TicketType.QUESTION, service.create(context, command(TicketType.QUESTION), HUNTER).getType());
		assertEquals(TicketType.INFRA, service.create(context, command(TicketType.INFRA), HUNTER).getType());
		for (TicketType type : List.of(TicketType.QUESTION, TicketType.INFRA)) {
			assertThrows(IllegalArgumentException.class, () -> service.create(context,
					new TicketCreateCommand(type, "d", null, null, null, null, 4L, null), HUNTER));
			assertThrows(IllegalArgumentException.class, () -> service.create(context,
					new TicketCreateCommand(type, "d", null, null, null, List.of(1L), null, null), HUNTER));
			assertThrows(IllegalArgumentException.class, () -> service.create(context,
					new TicketCreateCommand(type, "d", "risk", null, null, null, null, null), HUNTER));
		}
	}

	@Test
	void createRefusesAMissingLabelTypeOrDescriptionAndLongTexts() {
		assertThrows(IllegalArgumentException.class, () -> service.create(context, command(TicketType.QUESTION), null));
		assertThrows(IllegalArgumentException.class, () -> service.create(context, command(null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.QUESTION, " ", null, null, null, null, null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.QUESTION, "d".repeat(2001), null, null, null, null, null, null), HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context,
				new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", "r".repeat(1001), Method.GET, "/x", null, null, null), HUNTER));
		service.create(context, new TicketCreateCommand(TicketType.QUESTION, "d".repeat(2000), null, null, null, null, null, null), HUNTER);
	}

	@Test
	void createWithAHypothesisLocksItsRowAndNeedsItToBeOfTheContext() {
		Hypothesis own = Hypothesis.builder().id(5L).agentContext(context).build();
		when(hypothesisRepo.findByIdForUpdate(5L)).thenReturn(Optional.of(own));
		when(hypothesisRepo.findByIdForUpdate(6L))
				.thenReturn(Optional.of(Hypothesis.builder().id(6L).agentContext(AgentContext.builder().id(2L).build()).build()));
		when(hypothesisRepo.findByIdForUpdate(7L)).thenReturn(Optional.empty());

		Ticket t = service.create(context, new TicketCreateCommand(TicketType.QUESTION, "d", null, null, null, null, null, 5L), HUNTER);

		assertEquals(own, t.getHypothesis());
		verify(hypothesisRepo).findByIdForUpdate(5L);
		for (long foreign : new long[] { 6L, 7L })
			assertThrows(EntityNotFoundException.class, () -> service.create(context,
					new TicketCreateCommand(TicketType.QUESTION, "d", null, null, null, null, null, foreign), HUNTER));
	}

	@Test
	void expiresAtComesFromTheContextForTheTypesThatExpireAndNeverForInfraAndCredential() {
		context.setTicketExpiryTime(48);
		Instant before = Instant.now();

		for (TicketType type : List.of(TicketType.APPROVE_ACTION, TicketType.QUESTION)) {
			Ticket t = service.create(context, type == TicketType.APPROVE_ACTION ? approve("/x") : command(type), HUNTER);
			assertTrue(!t.getExpiresAt().isBefore(before.plus(Duration.ofHours(48)))
					&& !t.getExpiresAt().isAfter(Instant.now().plus(Duration.ofHours(48))), type.name());
		}
		when(requestRepo.findAllById(any())).thenReturn(List.of(request(10, host)));
		assertTrue(service.create(context,
				new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", null, null, null, List.of(10L), null, null), HUNTER)
				.getExpiresAt() != null);
		assertNull(service.create(context, command(TicketType.INFRA), HUNTER).getExpiresAt());
		assertNull(service.create(context, command(TicketType.CREDENTIAL), HUNTER).getExpiresAt());
	}

	@Test
	void aContextWithoutAnExpiryGivesTicketsWithoutOne() {
		assertNull(service.create(context, command(TicketType.QUESTION), HUNTER).getExpiresAt());
	}

	// ---- answer

	private Ticket waiting(TicketType type, Hypothesis hypothesis) {
		Ticket t = Ticket.builder().id(3L).type(type).status(TicketStatus.WAITING).hypothesis(hypothesis).agentContext(context)
				.build();
		when(ticketRepo.findHypothesisIdOfTicket(3L)).thenReturn(Optional.ofNullable(hypothesis == null ? null : hypothesis.getId()));
		when(ticketRepo.findByIdForUpdate(3L)).thenReturn(Optional.of(t));
		if (hypothesis != null)
			when(hypothesisRepo.findByIdForUpdate(hypothesis.getId())).thenReturn(Optional.of(hypothesis));
		return t;
	}

	@Test
	void answerAcceptsEachTypesChoicesAndStoresThemWithTheTime() {
		Object[][] valid = { { TicketType.APPROVE_ACTION, TicketAnswer.APPROVED }, { TicketType.APPROVE_ACTION, TicketAnswer.REJECTED },
				{ TicketType.SCOPE_EXPANSION, TicketAnswer.APPROVED }, { TicketType.SCOPE_EXPANSION, TicketAnswer.REJECTED },
				{ TicketType.CREDENTIAL, TicketAnswer.DONE }, { TicketType.CREDENTIAL, TicketAnswer.TENANT_RETIRED },
				{ TicketType.INFRA, TicketAnswer.DONE }, { TicketType.INFRA, TicketAnswer.IGNORED } };
		for (Object[] row : valid) {
			Ticket t = waiting((TicketType) row[0], null);

			service.answer(3L, (TicketAnswer) row[1], "note");

			assertEquals(TicketStatus.ANSWERED, t.getStatus(), row[0] + " " + row[1]);
			assertEquals(row[1], t.getAnswer());
			assertEquals("note", t.getAnswerText());
			assertTrue(t.getAnsweredAt() != null);
		}
	}

	@Test
	void answerRefusesAChoiceOfAnotherType() {
		Object[][] invalid = { { TicketType.APPROVE_ACTION, TicketAnswer.DONE }, { TicketType.SCOPE_EXPANSION, TicketAnswer.APPROVED_WITH_LIMITS },
				{ TicketType.CREDENTIAL, TicketAnswer.APPROVED }, { TicketType.INFRA, TicketAnswer.TENANT_RETIRED },
				{ TicketType.APPROVE_ACTION, null }, { TicketType.INFRA, null } };
		for (Object[] row : invalid) {
			Ticket t = waiting((TicketType) row[0], null);

			assertThrows(IllegalArgumentException.class, () -> service.answer(3L, (TicketAnswer) row[1], "n"), row[0] + " " + row[1]);
			assertEquals(TicketStatus.WAITING, t.getStatus());
		}
	}

	@Test
	void approveWithLimitsNeedsTheLimitsText() {
		Ticket t = waiting(TicketType.APPROVE_ACTION, null);

		assertThrows(IllegalArgumentException.class, () -> service.answer(3L, TicketAnswer.APPROVED_WITH_LIMITS, " "));
		assertThrows(IllegalArgumentException.class, () -> service.answer(3L, TicketAnswer.APPROVED_WITH_LIMITS, null));
		service.answer(3L, TicketAnswer.APPROVED_WITH_LIMITS, "only GET");

		assertEquals(TicketAnswer.APPROVED_WITH_LIMITS, t.getAnswer());
	}

	@Test
	void aQuestionIsAnsweredWithATextAndNoChoice() {
		Ticket t = waiting(TicketType.QUESTION, null);

		assertThrows(IllegalArgumentException.class, () -> service.answer(3L, null, " "));
		assertThrows(IllegalArgumentException.class, () -> service.answer(3L, TicketAnswer.DONE, "text"));
		assertThrows(IllegalArgumentException.class, () -> service.answer(3L, null, "a".repeat(2001)));
		service.answer(3L, null, "use tenant B");

		assertNull(t.getAnswer());
		assertEquals("use tenant B", t.getAnswerText());
		assertEquals(TicketStatus.ANSWERED, t.getStatus());
	}

	@Test
	void aTicketThatIsNotWaitingCannotBeAnsweredOrWithdrawnAgain() {
		for (TicketStatus status : List.of(TicketStatus.ANSWERED, TicketStatus.EXPIRED, TicketStatus.WITHDRAWN)) {
			Ticket t = waiting(TicketType.INFRA, null);
			t.setStatus(status);

			assertThrows(InvalidTicketStateException.class, () -> service.answer(3L, TicketAnswer.DONE, null), status.name());
			assertThrows(InvalidTicketStateException.class, () -> service.withdraw(3L, Actor.human()), status.name());
			assertEquals(status, t.getStatus());
		}
	}

	@Test
	void answerOfAnUnknownTicketIsNotFound() {
		when(ticketRepo.findHypothesisIdOfTicket(9L)).thenReturn(Optional.empty());
		when(ticketRepo.findByIdForUpdate(9L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.answer(9L, TicketAnswer.DONE, null));
	}

	@Test
	void theHypothesisIsLockedBeforeTheTicket() {
		Hypothesis h = Hypothesis.builder().id(5L).status(HypothesisStatus.OPEN).build();
		waiting(TicketType.INFRA, h);
		org.mockito.InOrder order = org.mockito.Mockito.inOrder(hypothesisRepo, ticketRepo);

		service.answer(3L, TicketAnswer.DONE, null);

		order.verify(hypothesisRepo).findByIdForUpdate(5L);
		order.verify(ticketRepo).findByIdForUpdate(3L);
	}

	// ---- the effect on the hypothesis

	private Hypothesis parked(ParkReason reason) {
		return Hypothesis.builder().id(5L).status(HypothesisStatus.PARKED).parkReason(reason).locked(true).build();
	}

	@Test
	void answeringTheLastWaitingTicketOpensAHypothesisParkedForATicketEvenWhenLocked() {
		Hypothesis h = parked(ParkReason.WAITING_TICKET);
		waiting(TicketType.APPROVE_ACTION, h);
		when(ticketRepo.countByHypothesisIdAndStatus(5L, TicketStatus.WAITING)).thenReturn(0L);

		service.answer(3L, TicketAnswer.APPROVED, null);

		verify(hypothesisService).changeStatus(5L, new HypothesisStatusCommand(HypothesisStatus.OPEN, null, null, "ticket answered"),
				Actor.system());
	}

	@Test
	void withdrawingTheLastWaitingTicketDoesTheSameWithItsOwnReason() {
		Hypothesis h = parked(ParkReason.WAITING_TICKET);
		waiting(TicketType.QUESTION, h);
		when(ticketRepo.countByHypothesisIdAndStatus(5L, TicketStatus.WAITING)).thenReturn(0L);

		Ticket t = service.withdraw(3L, Actor.agent(HUNTER));

		assertEquals(TicketStatus.WITHDRAWN, t.getStatus());
		verify(hypothesisService).changeStatus(5L, new HypothesisStatusCommand(HypothesisStatus.OPEN, null, null, "ticket withdrawn"),
				Actor.system());
	}

	@Test
	void theHypothesisStaysParkedWhileAnotherTicketWaitsOrForAnotherParkReasonOrStatus() {
		Hypothesis h = parked(ParkReason.WAITING_TICKET);
		waiting(TicketType.INFRA, h);
		when(ticketRepo.countByHypothesisIdAndStatus(5L, TicketStatus.WAITING)).thenReturn(1L);
		service.answer(3L, TicketAnswer.DONE, null);

		Hypothesis other = parked(ParkReason.HUMAN);
		waiting(TicketType.INFRA, other);
		service.answer(3L, TicketAnswer.DONE, null);

		Hypothesis open = Hypothesis.builder().id(5L).status(HypothesisStatus.OPEN).build();
		waiting(TicketType.INFRA, open);
		service.answer(3L, TicketAnswer.DONE, null);

		verify(hypothesisService, never()).changeStatus(any(), any(), any());
	}

	@Test
	void aTicketWithoutAHypothesisTouchesNoHypothesis() {
		waiting(TicketType.INFRA, null);

		service.answer(3L, TicketAnswer.IGNORED, null);

		verify(hypothesisService, never()).changeStatus(any(), any(), any());
		verify(hypothesisRepo, never()).findByIdForUpdate(any());
	}

	@Test
	void rejectingATicketDoesNotAbandonTheHypothesis() {
		Hypothesis h = parked(ParkReason.WAITING_TICKET);
		waiting(TicketType.APPROVE_ACTION, h);
		when(ticketRepo.countByHypothesisIdAndStatus(5L, TicketStatus.WAITING)).thenReturn(0L);

		service.answer(3L, TicketAnswer.REJECTED, null);

		ArgumentCaptor<HypothesisStatusCommand> command = ArgumentCaptor.forClass(HypothesisStatusCommand.class);
		verify(hypothesisService).changeStatus(eq(5L), command.capture(), eq(Actor.system()));
		assertEquals(HypothesisStatus.OPEN, command.getValue().status());
	}

	// ---- withdraw

	@Test
	void withdrawNeedsALabelForAnAgentButNotForTheHuman() {
		waiting(TicketType.QUESTION, null);

		assertThrows(IllegalArgumentException.class, () -> service.withdraw(3L, new Actor(com.automata.hypothesis.common.enums.ActorType.AGENT, null)));
		assertThrows(IllegalArgumentException.class, () -> service.withdraw(3L, null));
		assertEquals(TicketStatus.WITHDRAWN, service.withdraw(3L, Actor.human()).getStatus());
	}

	// ---- expiry batch

	@Test
	void expireDueTicketsExpiresEachInItsOwnCallAndOneFailureDoesNotStopTheRest() {
		Instant now = Instant.now();
		when(ticketRepo.findDueIds(eq(TicketStatus.WAITING), eq(now), any(Pageable.class))).thenReturn(List.of(1L, 2L, 3L));
		when(expirer.expire(1L, now)).thenReturn(true);
		when(expirer.expire(2L, now)).thenThrow(new IllegalStateException("boom"));
		when(expirer.expire(3L, now)).thenReturn(false);

		assertEquals(1, service.expireDueTickets(now));

		verify(expirer, times(3)).expire(any(), eq(now));
	}

	@Test
	void expireDueTicketsAsksForABoundedBatchOfWaitingTickets() {
		Instant now = Instant.now();
		when(ticketRepo.findDueIds(any(), any(), any())).thenReturn(List.of());

		assertEquals(0, service.expireDueTickets(now));

		ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
		verify(ticketRepo).findDueIds(eq(TicketStatus.WAITING), eq(now), page.capture());
		assertEquals(TicketService.EXPIRY_BATCH, page.getValue().getPageSize());
	}

	// ---- reads

	@Test
	void getOfContextIsNotFoundForAnotherContext() {
		when(ticketRepo.findByIdAndAgentContextId(3L, 1L)).thenReturn(Optional.empty());
		Ticket t = Ticket.builder().id(4L).build();
		when(ticketRepo.findByIdAndAgentContextId(4L, 1L)).thenReturn(Optional.of(t));

		assertThrows(EntityNotFoundException.class, () -> service.getOfContext(context, 3L));
		assertEquals(t, service.getOfContext(context, 4L));
		when(ticketRepo.findById(9L)).thenReturn(Optional.empty());
		assertThrows(EntityNotFoundException.class, () -> service.get(9L));
	}

}
