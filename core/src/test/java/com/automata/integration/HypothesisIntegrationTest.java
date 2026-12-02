package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import com.automata.hypothesis.HypothesisEvent;
import com.automata.hypothesis.HypothesisEventRepository;
import com.automata.hypothesis.HypothesisFilter;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisStatusCommand;
import com.automata.hypothesis.HypothesisUtils;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;
import com.automata.program.Program;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.vulnerability.Vulnerability;

@RepositoryIntegrationTest
@Import({ HypothesisService.class, AgentContextService.class, com.automata.tenant.TenantService.class,
		com.automata.loginguide.LoginGuideService.class })
class HypothesisIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	HypothesisService service;

	@Autowired
	HypothesisRepository repo;

	@Autowired
	HypothesisEventRepository eventRepo;

	Fixtures fx;

	Host host;

	AgentContext context;

	Request request;

	Request second;

	Vulnerability idor;

	Vulnerability sqli;

	@BeforeEach
	void setUp() {
		fx = new Fixtures(em);
		Program program = fx.program("Acme");
		host = fx.host(program, "api.example.com");
		request = fx.request(host, Method.GET, "/api/users/1@INT");
		second = fx.request(host, Method.POST, "/api/orders");
		idor = fx.vulnerability("IDOR", null);
		sqli = fx.vulnerability("SQLi", null);
		context = newContext(host);
		AgentContextItem item = AgentContextItem.builder().context(context).itemType(AgentContextItemType.REQUEST).request(request)
				.build();
		fx.persist(item);
		AgentContextItem item2 = AgentContextItem.builder().context(context).itemType(AgentContextItemType.REQUEST).request(second)
				.build();
		fx.persist(item2);
		em.flush();
		fx.clear();
		context = em.find(AgentContext.class, context.getId());
	}

	private AgentContext newContext(Host forHost) {
		return fx.persist(AgentContext.builder().host(forHost).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
	}

	private Hypothesis create(List<Long> requests, List<Long> vulns) {
		Hypothesis h = service.create(context, new HypothesisCreateCommand("thesis", requests, vulns, null, "next", 0.5, null,
				null, null, null), Actor.agent(AgentLabel.HUNTER));
		em.flush();
		return h;
	}

	@Test
	void aHypothesisWithItsLinksAndEventsRoundTrips() {
		Hypothesis created = create(List.of(request.getId(), second.getId()), List.of(idor.getId()));
		fx.clear();

		Hypothesis loaded = service.get(created.getId());

		assertEquals(Complexity.COMPLEX, loaded.getComplexity());
		assertEquals(2, loaded.getRequests().size());
		assertEquals(1, loaded.getVulnerabilities().size());
		assertEquals(HypothesisStatus.OPEN, loaded.getStatus());
		assertEquals(200, loaded.getToolCallBudget());
		assertEquals(0.5, loaded.getImpact());
		assertEquals("HUNTER", loaded.getCreatorLabel());
		assertTrue(loaded.getCreationDate() != null && loaded.getUpdatedAt() != null);
		List<HypothesisEvent> events = eventRepo.findByHypothesisId(created.getId(), PageRequest.of(0, 10)).getContent();
		assertEquals(List.of(HypothesisEventKind.CREATED), events.stream().map(HypothesisEvent::getKind).toList());
	}

	@Test
	void parentChildAndTheChildIdsWork() {
		Hypothesis parent = create(List.of(request.getId()), List.of(idor.getId()));
		Hypothesis child = service.create(context, new HypothesisCreateCommand("child", List.of(request.getId()),
				List.of(idor.getId(), sqli.getId()), parent.getId(), null, null, null, null, null, null), Actor.human());
		em.flush();
		fx.clear();

		assertEquals(List.of(child.getId()), service.getChildIds(parent.getId()));
		assertEquals(parent.getId(), service.get(child.getId()).getParent().getId());
		assertEquals(Complexity.EXTREME, service.get(child.getId()).getComplexity());
	}

	@Test
	void aParentOfAnotherContextIsNotFound() {
		AgentContext other = newContext(host);
		fx.persist(AgentContextItem.builder().context(other).itemType(AgentContextItemType.REQUEST).request(request).build());
		em.flush();
		em.refresh(other);
		Hypothesis foreign = service.create(context, new HypothesisCreateCommand("x", List.of(request.getId()), List.of(idor.getId()),
				null, null, null, null, null, null, null), Actor.human());
		em.flush();

		jakarta.persistence.EntityNotFoundException e = assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> service.create(other,
				new HypothesisCreateCommand("y", List.of(request.getId()), List.of(idor.getId()), foreign.getId(), null, null, null,
						null, null, null), Actor.human()));
		assertEquals("Hypothesis not found", e.getMessage());
	}

	@Test
	void theStatusLifeWritesTheEventsAndKeepsTheFields() {
		Hypothesis h = create(List.of(request.getId()), List.of(idor.getId()));
		Long id = h.getId();

		service.changeStatus(id, new HypothesisStatusCommand(HypothesisStatus.IN_TEST, null, null, null),
				Actor.agent(AgentLabel.HUNTER));
		service.changeStatus(id, new HypothesisStatusCommand(HypothesisStatus.PARKED, ParkReason.WAITING_TICKET, null, "needs approval"),
				Actor.agent(AgentLabel.HUNTER));
		em.flush();
		fx.clear();
		assertEquals(ParkReason.WAITING_TICKET, service.get(id).getParkReason());

		service.changeStatus(id, new HypothesisStatusCommand(HypothesisStatus.OPEN, null, null, "ticket answered"), Actor.system());
		service.lock(id, Actor.human());
		em.flush();
		fx.clear();

		Hypothesis loaded = service.get(id);
		assertEquals(HypothesisStatus.OPEN, loaded.getStatus());
		assertEquals(null, loaded.getParkReason());
		assertTrue(loaded.isLocked());
		List<HypothesisEvent> events = eventRepo
				.findByHypothesisId(id, PageRequest.of(0, 20, Sort.by("createdAt", "id"))).getContent();
		assertEquals(List.of(HypothesisEventKind.CREATED, HypothesisEventKind.STATUS_CHANGED, HypothesisEventKind.STATUS_CHANGED,
				HypothesisEventKind.STATUS_CHANGED, HypothesisEventKind.LOCKED), events.stream().map(HypothesisEvent::getKind).toList());
		assertEquals(ParkReason.WAITING_TICKET, events.get(2).getParkReason());
		assertEquals(null, events.get(3).getParkReason());
	}

	@Test
	void theCheckConstraintsRejectBadValues() {
		Hypothesis h = create(List.of(request.getId()), List.of(idor.getId()));
		em.clear();

		for (String update : List.of("impact = 1.5", "tool_call_budget = 0", "tool_calls_used = -1", "status = 'DONE'",
				"complexity = 'HARD'", "park_reason = 'BORED'")) {
			assertThrows(Exception.class, () -> {
				em.getEntityManager().createNativeQuery("UPDATE hypothesis SET " + update + " WHERE id = " + h.getId())
						.executeUpdate();
				em.flush();
			}, update);
			em.clear();
		}
	}

	@Test
	void findByIdForUpdateReturnsTheRowAndOfAnUnknownIdNothing() {
		Hypothesis h = create(List.of(request.getId()), List.of(idor.getId()));

		assertEquals(h.getId(), repo.findByIdForUpdate(h.getId()).orElseThrow().getId());
		assertTrue(repo.findByIdForUpdate(-1L).isEmpty());
	}

	@Test
	void theSpecificationFiltersOnRealData() {
		Hypothesis a = create(List.of(request.getId()), List.of(idor.getId()));
		Hypothesis b = create(List.of(request.getId(), second.getId()), List.of(sqli.getId()));
		service.lock(b.getId(), Actor.human());
		service.changeStatus(a.getId(), new HypothesisStatusCommand(HypothesisStatus.IN_TEST, null, null, null), Actor.human());
		AgentContext otherContext = newContext(host);
		em.flush();
		fx.clear();

		PageRequest all = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id"));
		java.util.function.Function<HypothesisFilter, List<Long>> ids = filter -> repo
				.findAll(HypothesisUtils.buildSpecification(filter), all).map(Hypothesis::getId).getContent();

		assertEquals(List.of(b.getId(), a.getId()), ids.apply(new HypothesisFilter(context.getId(), null, null, null, null, null, null)));
		assertEquals(List.of(), ids.apply(new HypothesisFilter(otherContext.getId(), null, null, null, null, null, null)));
		assertEquals(List.of(a.getId(), b.getId()).size(), ids.apply(new HypothesisFilter(null, host.getId(), null, null, null, null, null)).size());
		assertEquals(List.of(a.getId()), ids.apply(new HypothesisFilter(null, null, Set.of(HypothesisStatus.IN_TEST), null, null, null, null)));
		assertEquals(List.of(b.getId()), ids.apply(new HypothesisFilter(null, null, null, Complexity.COMPLEX, null, null, null)));
		assertEquals(List.of(b.getId()), ids.apply(new HypothesisFilter(null, null, null, null, sqli.getId(), null, null)));
		assertEquals(List.of(b.getId()), ids.apply(new HypothesisFilter(null, null, null, null, null, null, true)));
		assertEquals(List.of(a.getId()), ids.apply(new HypothesisFilter(null, null, null, null, null, null, false)));
		assertEquals(List.of(), ids.apply(new HypothesisFilter(null, null, null, null, null, a.getId(), null)));
	}

	@Test
	void aVulnerabilityFilterNeverDuplicatesAHypothesisWithSeveralClasses() {
		Hypothesis both = service.create(context, new HypothesisCreateCommand("t", List.of(request.getId()),
				List.of(idor.getId(), sqli.getId()), null, null, null, null, null, null, null), Actor.human());
		em.flush();
		fx.clear();

		assertEquals(1, repo.findAll(HypothesisUtils.buildSpecification(
				new HypothesisFilter(null, null, null, null, idor.getId(), null, null)), PageRequest.of(0, 10)).getTotalElements());
		assertEquals(both.getId(), repo.findAll(HypothesisUtils.buildSpecification(
				new HypothesisFilter(null, null, null, null, sqli.getId(), null, null)), PageRequest.of(0, 10)).getContent().get(0).getId());
	}

	@Test
	void countByContextAndTheDeleteGuardNameTheHypotheses() {
		create(List.of(request.getId()), List.of(idor.getId()));
		fx.clear();

		assertEquals(1, repo.countByAgentContextId(context.getId()));
	}

}
