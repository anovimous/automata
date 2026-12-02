package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.host.Host;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisCreateCommand;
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
import com.automata.ticket.TicketFilter;
import com.automata.ticket.TicketRepository;
import com.automata.ticket.TicketService;
import com.automata.ticket.TicketUtils;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;
import com.automata.vulnerability.Vulnerability;

@RepositoryIntegrationTest
@Import({ TicketService.class, TicketExpirer.class, HypothesisService.class, AgentContextService.class,
		com.automata.tenant.TenantService.class, com.automata.loginguide.LoginGuideService.class })
class TicketIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	TicketService service;

	@Autowired
	TicketRepository repo;

	@Autowired
	HypothesisService hypothesisService;

	Fixtures fx;

	Host host;

	AgentContext context;

	Request request;

	Vulnerability idor;

	@BeforeEach
	void setUp() {
		fx = new Fixtures(em);
		Program program = fx.program("Acme");
		host = fx.host(program, "api.example.com");
		request = fx.request(host, Method.GET, "/api/users/1@INT");
		idor = fx.vulnerability("IDOR", null);
		context = fx.persist(AgentContext.builder().host(host).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).ticketExpiryTime(1).build());
		fx.persist(AgentContextItem.builder().context(context).itemType(AgentContextItemType.REQUEST).request(request).build());
		em.flush();
		fx.clear();
		context = em.find(AgentContext.class, context.getId());
	}

	private Ticket question(Long hypothesisId) {
		Ticket t = service.create(context, new TicketCreateCommand(TicketType.QUESTION, "which tenant?", null, null, null, null, null, hypothesisId),
				AgentLabel.HUNTER);
		em.flush();
		return t;
	}

	private Hypothesis parkedForTicket() {
		Hypothesis h = hypothesisService.create(context, new HypothesisCreateCommand("t", List.of(request.getId()), List.of(idor.getId()), null,
				null, null, null, null, null, null), Actor.agent(AgentLabel.HUNTER));
		hypothesisService.changeStatus(h.getId(), new HypothesisStatusCommand(HypothesisStatus.PARKED, ParkReason.WAITING_TICKET, null, "needs approval"),
				Actor.agent(AgentLabel.HUNTER));
		em.flush();
		return h;
	}

	@Test
	void aTicketWithItsRequestsRoundTripsAndKeepsItsPattern() {
		Ticket approve = service.create(context, new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", "r", Method.DELETE,
				"/api/users/4@INT/sessions/2@GUID", null, null, null), AgentLabel.CLASS_AGENT);
		Ticket scope = service.create(context, new TicketCreateCommand(TicketType.SCOPE_EXPANSION, "d", null, null, null,
				List.of(request.getId()), null, null), AgentLabel.TRAFFIC_EXTENDER);
		em.flush();
		fx.clear();

		Ticket a = service.get(approve.getId());
		Ticket s = service.get(scope.getId());

		assertEquals(Method.DELETE, a.getMethod());
		assertEquals("/api/users/4@INT/sessions/2@GUID", a.getPath());
		assertEquals("CLASS_AGENT", a.getRaisedBy());
		assertEquals(TicketStatus.WAITING, a.getStatus());
		assertNotNull(a.getExpiresAt());
		assertEquals(Set.of(request.getId()), Set.of(s.getRequests().iterator().next().getId()));
	}

	@Test
	void theCheckConstraintsRejectBadValuesAndThePathColumnHolds500Characters() {
		Ticket t = service.create(context, new TicketCreateCommand(TicketType.APPROVE_ACTION, "d", null, Method.GET, "/" + "a".repeat(499), null,
				null, null), AgentLabel.HUNTER);
		em.flush();
		em.clear();

		for (String update : List.of("status = 'DONE'", "type = 'LUNCH'", "answer = 'MAYBE'", "method = 'TRACE'")) {
			assertThrows(Exception.class, () -> {
				em.getEntityManager().createNativeQuery("UPDATE ticket SET " + update + " WHERE id = " + t.getId()).executeUpdate();
				em.flush();
			}, update);
			em.clear();
		}
	}

	@Test
	void theDueQueryFindsOnlyWaitingTicketsWhoseTimeHasPassedOldestFirst() {
		Ticket due1 = question(null);
		Ticket due2 = question(null);
		Ticket later = question(null);
		Ticket neverExpires = service.create(context, new TicketCreateCommand(TicketType.INFRA, "d", null, null, null, null, null, null),
				AgentLabel.HUNTER);
		Ticket answered = question(null);
		Instant now = Instant.now();
		due1.setExpiresAt(now.minusSeconds(60));
		due2.setExpiresAt(now.minusSeconds(30));
		later.setExpiresAt(now.plusSeconds(3600));
		answered.setExpiresAt(now.minusSeconds(10));
		em.flush();
		service.answer(answered.getId(), null, "done");
		em.flush();
		fx.clear();

		List<Long> ids = repo.findDueIds(TicketStatus.WAITING, now, PageRequest.of(0, 10));

		assertEquals(List.of(due1.getId(), due2.getId()), ids);
		assertTrue(!ids.contains(neverExpires.getId()));
		assertEquals(1, repo.findDueIds(TicketStatus.WAITING, now, PageRequest.of(0, 1)).size());
	}

	@Test
	void answeringTheLastWaitingTicketOpensTheParkedHypothesisAndNotBeforeThat() {
		Hypothesis h = parkedForTicket();
		Ticket first = question(h.getId());
		Ticket second = question(h.getId());
		fx.clear();

		service.answer(first.getId(), null, "ok");
		em.flush();
		fx.clear();
		assertEquals(HypothesisStatus.PARKED, hypothesisService.get(h.getId()).getStatus());

		service.withdraw(second.getId(), Actor.human());
		em.flush();
		fx.clear();

		Hypothesis loaded = hypothesisService.get(h.getId());
		assertEquals(HypothesisStatus.OPEN, loaded.getStatus());
		assertEquals(null, loaded.getParkReason());
		assertEquals(TicketAnswer.class, TicketAnswer.APPROVED.getDeclaringClass());
	}

	@Test
	void theFilterSpecificationWorksOnRealData() {
		Hypothesis h = parkedForTicket();
		Ticket q = question(h.getId());
		Ticket infra = service.create(context, new TicketCreateCommand(TicketType.INFRA, "d", null, null, null, null, null, null), AgentLabel.HUNTER);
		em.flush();
		service.answer(infra.getId(), TicketAnswer.IGNORED, null);
		em.flush();
		fx.clear();

		PageRequest page = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));
		java.util.function.Function<TicketFilter, List<Long>> ids = f -> repo.findAll(TicketUtils.buildSpecification(f), page)
				.map(Ticket::getId).getContent();

		assertEquals(List.of(infra.getId(), q.getId()), ids.apply(new TicketFilter(context.getId(), null, null, null, null)));
		assertEquals(List.of(q.getId()), ids.apply(new TicketFilter(null, Set.of(TicketStatus.WAITING), null, null, null)));
		assertEquals(List.of(infra.getId()), ids.apply(new TicketFilter(null, null, TicketType.INFRA, null, null)));
		assertEquals(List.of(q.getId()), ids.apply(new TicketFilter(null, null, null, h.getId(), null)));
		assertEquals(List.of(infra.getId()), ids.apply(new TicketFilter(null, null, null, null, Set.of(TicketAnswer.IGNORED, TicketAnswer.DONE))));
		assertEquals(2, repo.countByAgentContextId(context.getId()));
		assertEquals(1, repo.countByHypothesisIdAndStatus(h.getId(), TicketStatus.WAITING));
	}

}
