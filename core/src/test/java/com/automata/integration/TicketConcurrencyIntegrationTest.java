package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.host.Host;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisCreateCommand;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisStatusCommand;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.program.Program;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.ticket.Ticket;
import com.automata.ticket.TicketCreateCommand;
import com.automata.ticket.TicketExpirer;
import com.automata.ticket.TicketRepository;
import com.automata.ticket.TicketService;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;
import com.automata.vulnerability.Vulnerability;

/**
 * These tests commit their data (the transactions of the code under test must see it, and they run in several
 * threads), so every test truncates what it created. Everything the other tests of the suite use is rolled back.
 */
@RepositoryIntegrationTest
@Import({ TicketService.class, TicketExpirer.class, HypothesisService.class, AgentContextService.class,
		com.automata.tenant.TenantService.class, com.automata.loginguide.LoginGuideService.class })
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicketConcurrencyIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	PlatformTransactionManager txManager;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TicketService service;

	@Autowired
	AgentContextService contextService;

	@Autowired
	TicketRepository ticketRepo;

	@Autowired
	HypothesisService hypothesisService;

	@Autowired
	HypothesisRepository hypothesisRepo;

	Long contextId;

	Long requestId;

	Long vulnerabilityId;

	@BeforeEach
	void setUp() {
		new TransactionTemplate(txManager).executeWithoutResult(status -> {
			Fixtures fx = new Fixtures(em);
			Program program = fx.program("Acme");
			Host host = fx.host(program, "api.example.com");
			Request request = fx.request(host, Method.GET, "/api/users/1@INT");
			Vulnerability idor = fx.vulnerability("IDOR", null);
			AgentContext context = fx.persist(AgentContext.builder().host(host).name("ctx").maxRate(5).defaultJobRate(5)
					.representativeStrategy(RepresentativeStrategy.LATEST).ticketExpiryTime(1).build());
			fx.persist(AgentContextItem.builder().context(context).itemType(AgentContextItemType.REQUEST).request(request).build());
			contextId = context.getId();
			requestId = request.getId();
			vulnerabilityId = idor.getId();
		});
	}

	@AfterEach
	void cleanUp() {
		jdbc.execute("TRUNCATE TABLE program, vulnerability CASCADE");
	}

	private <T> T inTx(java.util.function.Supplier<T> work) {
		return new TransactionTemplate(txManager).execute(status -> work.get());
	}

	private Long parkedHypothesisWithOneWaitingTicket() {
		return inTx(() -> {
			AgentContext context = em.find(AgentContext.class, contextId);
			Hypothesis h = hypothesisService.create(context, new HypothesisCreateCommand("t", List.of(requestId), List.of(vulnerabilityId),
					null, null, null, null, null, null, null), Actor.agent(AgentLabel.HUNTER));
			hypothesisService.changeStatus(h.getId(), new HypothesisStatusCommand(HypothesisStatus.PARKED, ParkReason.WAITING_TICKET, null, "wait"),
					Actor.agent(AgentLabel.HUNTER));
			return h.getId();
		});
	}

	private Long newTicket(Long hypothesisId) {
		return inTx(() -> service.create(em.find(AgentContext.class, contextId),
				new TicketCreateCommand(TicketType.QUESTION, "q", null, null, null, null, null, hypothesisId), AgentLabel.HUNTER).getId());
	}

	@Test
	void expiringDueTicketsCommitsEachAndAbandonsALockedHypothesisEvenWithOtherWaitingTickets() {
		Long hypothesisId = parkedHypothesisWithOneWaitingTicket();
		inTx(() -> hypothesisService.lock(hypothesisId, Actor.human()));
		Long expiring = newTicket(hypothesisId);
		Long other = newTicket(hypothesisId);
		Long withoutHypothesis = newTicket(null);
		inTx(() -> {
			ticketRepo.findById(expiring).orElseThrow().setExpiresAt(Instant.now().minusSeconds(5));
			ticketRepo.findById(other).orElseThrow().setExpiresAt(Instant.now().plusSeconds(5000));
			ticketRepo.findById(withoutHypothesis).orElseThrow().setExpiresAt(Instant.now().minusSeconds(1));
			return null;
		});

		int expired = service.expireDueTickets(Instant.now());

		assertEquals(2, expired);
		assertEquals(TicketStatus.EXPIRED, inTx(() -> ticketRepo.findById(expiring).orElseThrow().getStatus()));
		assertEquals(TicketStatus.EXPIRED, inTx(() -> ticketRepo.findById(withoutHypothesis).orElseThrow().getStatus()));
		assertEquals(TicketStatus.WAITING, inTx(() -> ticketRepo.findById(other).orElseThrow().getStatus()));
		assertEquals(HypothesisStatus.ABANDONED, inTx(() -> hypothesisRepo.findById(hypothesisId).orElseThrow().getStatus()));
		assertEquals(0, service.expireDueTickets(Instant.now()));
	}

	// Answering the last waiting ticket (which opens the hypothesis) races a new ticket for the same hypothesis.
	// Both lock the hypothesis row first, so whatever the order the state is consistent: the hypothesis is never
	// left parked for a ticket with no waiting ticket, and it is never opened while the first ticket is waiting.
	@Test
	void answeringTheLastTicketAndCreatingAnotherNeverLeaveAnInconsistentHypothesis() throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			int openedFirst = 0;
			int stayedParked = 0;
			for (int i = 0; i < 25; i++) {
				Long hypothesisId = parkedHypothesisWithOneWaitingTicket();
				Long first = newTicket(hypothesisId);
				CountDownLatch go = new CountDownLatch(1);

				Future<?> answering = pool.submit(() -> {
					go.await();
					service.answer(first, null, "ok");
					return null;
				});
				Future<Long> creating = pool.submit(() -> {
					go.await();
					return service.create(contextService.getContext(contextId), new TicketCreateCommand(TicketType.QUESTION, "again", null,
							null, null, null, null, hypothesisId), AgentLabel.HUNTER).getId();
				});
				go.countDown();
				answering.get(30, TimeUnit.SECONDS);
				Long created = creating.get(30, TimeUnit.SECONDS);

				Hypothesis loaded = inTx(() -> hypothesisRepo.findById(hypothesisId).orElseThrow());
				long waiting = ticketRepo.countByHypothesisIdAndStatus(hypothesisId, TicketStatus.WAITING);
				assertEquals(TicketStatus.WAITING, inTx(() -> ticketRepo.findById(created).orElseThrow().getStatus()));
				assertEquals(1, waiting, "only the new ticket waits");
				if (loaded.getStatus() == HypothesisStatus.PARKED) {
					// the new ticket came first: the hypothesis stays parked with a waiting ticket
					assertEquals(ParkReason.WAITING_TICKET, loaded.getParkReason());
					stayedParked++;
				} else {
					// the answer came first: the hypothesis opened, then the ticket was created
					assertEquals(HypothesisStatus.OPEN, loaded.getStatus());
					assertEquals(null, loaded.getParkReason());
					openedFirst++;
				}
			}
			assertTrue(openedFirst + stayedParked == 25);
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void twoAnswersToTheSameTicketLetOnlyOneThrough() throws Exception {
		Long hypothesisId = parkedHypothesisWithOneWaitingTicket();
		Long ticket = newTicket(hypothesisId);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch go = new CountDownLatch(1);
		try {
			List<Future<Boolean>> answers = List.of(pool.submit(() -> attempt(go, ticket)), pool.submit(() -> attempt(go, ticket)));
			go.countDown();

			long succeeded = 0;
			for (Future<Boolean> answer : answers)
				if (answer.get(30, TimeUnit.SECONDS))
					succeeded++;

			assertEquals(1, succeeded);
			assertEquals(TicketStatus.ANSWERED, inTx(() -> ticketRepo.findById(ticket).orElseThrow().getStatus()));
			assertEquals(HypothesisStatus.OPEN, inTx(() -> hypothesisRepo.findById(hypothesisId).orElseThrow().getStatus()));
		} finally {
			pool.shutdownNow();
		}
	}

	private boolean attempt(CountDownLatch go, Long ticket) throws InterruptedException {
		go.await();
		try {
			service.answer(ticket, null, "ok");
			return true;
		} catch (com.automata.ticket.common.exception.InvalidTicketStateException e) {
			return false;
		}
	}

}
