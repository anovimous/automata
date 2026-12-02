package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.host.Host;
import com.automata.intel.Intel;
import com.automata.intel.IntelRepository;
import com.automata.intel.IntelService;
import com.automata.intel.common.enums.IntelIssuer;
import com.automata.program.Program;

@RepositoryIntegrationTest
@Import(IntelService.class)
class IntelIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	IntelService service;

	@Autowired
	IntelRepository repo;

	Fixtures fx;

	Host host;

	AgentContext a;

	AgentContext b;

	AgentContext c;

	@BeforeEach
	void setUp() {
		fx = new Fixtures(em);
		Program program = fx.program("Acme");
		host = fx.host(program, "api.example.com");
		Host otherHost = fx.host(program, "www.example.com");
		a = context(host);
		b = context(host);
		c = context(otherHost);
	}

	private AgentContext context(Host forHost) {
		return fx.persist(AgentContext.builder().host(forHost).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
	}

	private Intel add(AgentContext context, String content, IntelIssuer issuer) {
		Intel intel = service.create(context, content, issuer);
		em.flush();
		return intel;
	}

	@Test
	void anIntelRoundTripsWithItsIssuerAndCreationDate() {
		Intel created = add(a, "reads X-Tenant", IntelIssuer.JS_ANALYST);
		fx.clear();

		Intel loaded = repo.findById(created.getId()).orElseThrow();

		assertEquals("reads X-Tenant", loaded.getContent());
		assertEquals(IntelIssuer.JS_ANALYST, loaded.getIssuer());
		assertTrue(loaded.getCreationDate() != null);
		assertEquals(a.getId(), loaded.getAgentContext().getId());
	}

	@Test
	void contentOf250CharactersFitsAndTheDatabaseRefusesMore() {
		add(a, "x".repeat(250), IntelIssuer.HUNTER);

		Intel tooLong = Intel.builder().agentContext(em.find(AgentContext.class, a.getId())).content("x".repeat(251))
				.issuer(IntelIssuer.HUNTER).build();
		assertThrows(RuntimeException.class, () -> repo.saveAndFlush(tooLong));
	}

	@Test
	void theIssuerCheckRejectsAnUnknownValue() {
		Intel intel = add(a, "x", IntelIssuer.HUNTER);
		em.clear();

		assertThrows(Exception.class, () -> {
			em.getEntityManager().createNativeQuery("UPDATE intel SET issuer = 'STRATEGIST' WHERE id = " + intel.getId()).executeUpdate();
			em.flush();
		});
	}

	@Test
	void theOwnListIsNewestFirstWithTheIdAsTieBreakAndIgnoresACallersSort() {
		Intel first = add(a, "first", IntelIssuer.HUNTER);
		Intel second = add(a, "second", IntelIssuer.HUNTER);
		add(b, "of b", IntelIssuer.HUNTER);
		fx.clear();

		List<Long> ids = repo.findOfContext(a.getId(), PageRequest.of(0, 10)).map(Intel::getId).getContent();
		List<Long> sortedAsked = repo.findOfContext(a.getId(), PageRequest.of(0, 10, Sort.by("content"))).map(Intel::getId).getContent();

		assertEquals(List.of(second.getId(), first.getId()), ids);
		assertEquals(2, sortedAsked.size());
	}

	@Test
	void otherContextsOfTheSameHostExcludeTheContextItselfAndOtherHosts() {
		Intel own = add(a, "own", IntelIssuer.HUNTER);
		Intel ofB = add(b, "of b", IntelIssuer.CLASS_AGENT);
		Intel ofC = add(c, "other host", IntelIssuer.HUNTER);
		fx.clear();

		List<Long> forA = repo.findOfOtherContextsOfHost(host.getId(), a.getId(), PageRequest.of(0, 10)).map(Intel::getId).getContent();
		List<Long> forB = repo.findOfOtherContextsOfHost(host.getId(), b.getId(), PageRequest.of(0, 10)).map(Intel::getId).getContent();
		List<Long> forC = repo.findOfOtherContextsOfHost(c.getHost().getId(), c.getId(), PageRequest.of(0, 10)).map(Intel::getId).getContent();

		assertEquals(List.of(ofB.getId()), forA);
		assertEquals(List.of(own.getId()), forB);
		assertEquals(List.of(), forC);
		assertTrue(!forA.contains(ofC.getId()));
	}

	@Test
	void deleteRemovesTheIntelAndCountByContextCountsOnlyItsOwn() {
		Intel intel = add(a, "to delete", IntelIssuer.HUMAN);
		add(a, "kept", IntelIssuer.HUNTER);
		add(b, "b", IntelIssuer.HUNTER);
		fx.clear();

		assertEquals(2, repo.countByAgentContextId(a.getId()));

		service.delete(intel.getId());
		em.flush();
		fx.clear();

		assertEquals(1, repo.countByAgentContextId(a.getId()));
		assertTrue(repo.findById(intel.getId()).isEmpty());
	}

	@Test
	void theSameTextCanBeRecordedTwice() {
		add(a, "same", IntelIssuer.HUNTER);
		add(a, "same", IntelIssuer.HUNTER);

		assertEquals(2, repo.countByAgentContextId(a.getId()));
	}

}
