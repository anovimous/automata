package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

import com.automata.host.Host;
import com.automata.loginguide.LoginGuide;
import com.automata.loginguide.LoginGuideRepository;
import com.automata.loginguide.LoginGuideRequest;
import com.automata.loginguide.LoginGuideService;
import com.automata.program.Program;

import jakarta.persistence.EntityNotFoundException;

@RepositoryIntegrationTest
@Import(LoginGuideService.class)
class LoginGuideIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	LoginGuideRepository guideRepo;

	@Autowired
	LoginGuideService service;

	Fixtures fx;

	Host host;

	@BeforeEach
	void setUp() {
		fx = new Fixtures(em);
		Program program = fx.program("Acme");
		host = fx.host(program, "api.example.com");
	}

	private LoginGuideRequest request(String instructions) {
		return new LoginGuideRequest("https://api.example.com/login", instructions, "https://api.example.com/me");
	}

	@Test
	void aGuideRoundTripsAndIsFoundByTheHost() {
		service.put(host.getId(), request("POST the form"));
		em.flush();
		fx.clear();

		LoginGuide loaded = service.get(host.getId());

		assertEquals(host.getId(), loaded.getHost().getId());
		assertEquals("https://api.example.com/login", loaded.getLoginUrl());
		assertEquals("POST the form", loaded.getLoginInstructions());
		assertEquals("https://api.example.com/me", loaded.getSessionCheckUrl());
	}

	@Test
	void putAgainReplacesTheGuideOfTheHostAndKeepsOneRow() {
		service.put(host.getId(), request("first"));
		em.flush();
		fx.clear();

		service.put(host.getId(), request("second"));
		em.flush();
		fx.clear();

		assertEquals(1, guideRepo.count());
		assertEquals("second", service.get(host.getId()).getLoginInstructions());
	}

	@Test
	void aSecondGuideForTheSameHostViolatesTheUniqueConstraint() {
		service.put(host.getId(), request("first"));
		em.flush();
		LoginGuide second = LoginGuide.builder().host(em.find(Host.class, host.getId())).loginUrl("u").loginInstructions("i")
				.sessionCheckUrl("c").build();

		assertThrows(Exception.class, () -> {
			guideRepo.saveAndFlush(second);
		});
	}

	@Test
	void columnsHoldTheLimitOf2000Characters() {
		String limit = "a".repeat(2000);
		service.put(host.getId(), new LoginGuideRequest(limit, limit, limit));
		em.flush();
		fx.clear();

		LoginGuide loaded = service.get(host.getId());
		assertEquals(2000, loaded.getLoginUrl().length());
		assertEquals(2000, loaded.getLoginInstructions().length());
		assertEquals(2000, loaded.getSessionCheckUrl().length());
	}

	@Test
	void theDatabaseRefusesALongerValueThanTheColumn() {
		LoginGuide guide = LoginGuide.builder().host(em.find(Host.class, host.getId())).loginUrl("u")
				.loginInstructions("a".repeat(2001)).sessionCheckUrl("c").build();

		assertThrows(RuntimeException.class, () -> guideRepo.saveAndFlush(guide));
	}

	@Test
	void deleteRemovesTheGuideAndAHostMayHaveNone() {
		service.put(host.getId(), request("x"));
		em.flush();
		fx.clear();

		service.delete(host.getId());
		em.flush();
		fx.clear();

		assertTrue(guideRepo.findByHostId(host.getId()).isEmpty());
		assertThrows(EntityNotFoundException.class, () -> service.get(host.getId()));
	}

	@Test
	void theGuidesOfTwoHostsAreIndependent() {
		Host other = fx.host(host.getProgram(), "www.example.com");
		service.put(host.getId(), request("one"));
		service.put(other.getId(), request("two"));
		em.flush();
		fx.clear();

		service.delete(host.getId());
		em.flush();
		fx.clear();

		assertEquals("two", service.get(other.getId()).getLoginInstructions());
	}

}
