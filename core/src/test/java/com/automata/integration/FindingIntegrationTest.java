package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.finding.Finding;
import com.automata.finding.FindingRepository;
import com.automata.finding.FindingService;
import com.automata.finding.FindingUtils;
import com.automata.finding.common.dto.FindingCreationRequest;
import com.automata.finding.common.dto.FindingFilter;
import com.automata.finding.common.dto.FindingPatchRequest;
import com.automata.finding.common.dto.FindingReviewRequest;
import com.automata.finding.common.enums.FindingCreator;
import com.automata.finding.common.enums.FindingStatus;
import com.automata.finding.common.enums.HumanVerdict;
import com.automata.host.Host;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisCreateCommand;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.job.domain.model.enums.JobState;
import com.automata.program.Program;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.request.equalityset.RequestEqualitySet;
import com.automata.routine.Routine;
import com.automata.routine.common.enums.Duration;
import com.automata.vulnerability.Vulnerability;

import jakarta.persistence.EntityNotFoundException;

@RepositoryIntegrationTest
@Import({ FindingService.class, HypothesisService.class, com.automata.agentcontext.AgentContextService.class,
		com.automata.tenant.TenantService.class, com.automata.loginguide.LoginGuideService.class })
class FindingIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	FindingService service;

	@Autowired
	FindingRepository findingRepo;

	@Autowired
	HypothesisService hypothesisService;

	Fixtures fx;

	Program program;

	Host host;

	Request request;

	Request second;

	Vulnerability vulnerability;

	@BeforeEach
	void setUp() {
		fx = new Fixtures(em);
		program = fx.program("Acme");
		host = fx.host(program, "api.example.com");
		request = fx.request(host, Method.GET, "/a");
		second = fx.request(host, Method.GET, "/b");
		vulnerability = fx.vulnerability("IDOR", null);
	}

	private FindingCreationRequest creation(Set<Long> requestIds, Set<Long> jobIds, double severity, FindingCreator by) {
		return new FindingCreationRequest(requestIds, jobIds, List.of(77L, 78L), null, host.getId(), vulnerability.getId(), severity,
				"CVSS:4.0/AV:N", FindingStatus.SUGGESTED, 5.0, "evidence", "impact", List.of("logged in"), List.of("step 1", "step 2"),
				"reasoning", true, by, "description");
	}

	private Finding create(Set<Long> requestIds, double severity) {
		Finding f = service.createFinding(creation(requestIds, null, severity, FindingCreator.USER));
		em.flush();
		return f;
	}

	private AgentContext context(Host forHost) {
		return fx.persist(AgentContext.builder().host(forHost).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
	}

	private static FindingPatchRequest patch(Optional<FindingStatus> status, List<Long> requestIds, List<Long> jobIds, List<String> steps) {
		return new FindingPatchRequest(Optional.empty(), status, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
				false, Optional.empty(), false, Optional.empty(), false, Optional.empty(), Optional.empty(), false, requestIds, jobIds,
				null, null, steps);
	}

	@Test
	void aFindingWithTwoRequestsAndAJobRoundTripsWithItsListsAndJsonColumns() {
		Routine routine = fx.routine("fuzz");
		NarrowHttpJob job = fx.narrowJob(routine, host, JobState.FINISHED, 1, Duration.SHORT, 1);
		Finding created = service.createFinding(creation(Set.of(request.getId(), second.getId()), Set.of(job.getId()), 7.5, FindingCreator.USER));
		em.flush();
		fx.clear();

		Finding loaded = service.getFinding(created.getId());

		assertEquals(2, loaded.getRequests().size());
		assertEquals(Set.of(job.getId()), Set.of(loaded.getJobs().iterator().next().getId()));
		assertEquals(host.getId(), loaded.getHost().getId());
		assertEquals(List.of(77L, 78L), loaded.getCaidoRequestIds());
		assertEquals(List.of("logged in"), loaded.getPreconditions());
		assertEquals(List.of("step 1", "step 2"), loaded.getReproductionSteps());
		assertEquals("CVSS:4.0/AV:N", loaded.getSeverityVector());
		assertEquals("reasoning", loaded.getFinderReasoning());
		assertTrue(loaded.isStateChanging());
		assertNotNull(loaded.getCreationDate());
		assertNull(loaded.getAgentContext());
	}

	@Test
	void aFindingWithNoRequestPersists() {
		Finding created = create(Set.of(), 3.0);
		fx.clear();

		assertTrue(service.getFinding(created.getId()).getRequests().isEmpty());
	}

	@Test
	void impactAndReproductionStepsAreNotNullInTheDatabase() {
		Finding created = create(Set.of(), 3.0);
		em.clear();

		assertThrows(Exception.class, () -> {
			em.getEntityManager().createNativeQuery("UPDATE finding SET impact = NULL WHERE id = " + created.getId()).executeUpdate();
			em.flush();
		});
		em.clear();
		assertThrows(Exception.class, () -> {
			em.getEntityManager().createNativeQuery("UPDATE finding SET reproduction_steps = NULL WHERE id = " + created.getId())
					.executeUpdate();
			em.flush();
		});
	}

	@Test
	void everyFilterWorksOnRealDataAndALinkedFindingIsNeverDuplicated() {
		Routine routine = fx.routine("fuzz");
		NarrowHttpJob job = fx.narrowJob(routine, host, JobState.FINISHED, 1, Duration.SHORT, 1);
		Finding both = service.createFinding(creation(Set.of(request.getId(), second.getId()), Set.of(job.getId()), 9.0, FindingCreator.AI));
		Finding onlyFirst = create(Set.of(request.getId()), 6.0);
		Finding none = create(Set.of(), 2.0);
		service.reviewFinding(both.getId(), new FindingReviewRequest(HumanVerdict.TRUE_POSITIVE, "ok"));
		em.flush();
		fx.clear();

		Function<FindingFilter, List<Long>> ids = filter -> service
				.getFindings(filter, PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "id"))).map(Finding::getId).getContent();

		assertEquals(List.of(both.getId(), onlyFirst.getId()),
				ids.apply(new FindingFilter(null, request.getId(), null, null, null, null, null, null, null)));
		assertEquals(List.of(both.getId()), ids.apply(new FindingFilter(null, second.getId(), null, null, null, null, null, null, null)));
		assertEquals(List.of(both.getId()), ids.apply(new FindingFilter(null, null, job.getId(), null, null, null, null, null, null)));
		assertEquals(3, ids.apply(new FindingFilter(host.getId(), null, null, null, null, null, null, null, null)).size());
		assertEquals(3, ids.apply(new FindingFilter(null, null, null, null, vulnerability.getId(), null, null, null, null)).size());
		assertEquals(List.of(both.getId()), ids.apply(new FindingFilter(null, null, null, null, null, null, HumanVerdict.TRUE_POSITIVE, null, null)));
		assertEquals(List.of(both.getId()), ids.apply(new FindingFilter(null, null, null, null, null, null, null, FindingCreator.AI, null)));
		// minSeverity is "at least": the number itself counts
		assertEquals(List.of(both.getId(), onlyFirst.getId()), ids.apply(new FindingFilter(null, null, null, null, null, null, null, null, 6.0)));
		assertEquals(List.of(both.getId()), ids.apply(new FindingFilter(null, null, null, null, null, null, null, null, 6.1)));
		assertEquals(List.of(none.getId()), ids.apply(new FindingFilter(null, null, null, null, null, FindingStatus.SUGGESTED, null, null, 2.0)).stream()
				.filter(id -> id.equals(none.getId())).toList());
	}

	@Test
	void theHypothesisFilterAndTheLinkOfAPersonsFindingFollowTheHostRule() {
		AgentContext context = context(host);
		fx.persist(com.automata.agentcontext.AgentContextItem.builder().context(context)
				.itemType(com.automata.agentcontext.common.enums.AgentContextItemType.REQUEST).request(request).build());
		em.flush();
		em.refresh(context);
		Hypothesis hypothesis = hypothesisService.create(context, new HypothesisCreateCommand("t", List.of(request.getId()),
				List.of(vulnerability.getId()), null, null, null, null, null, null, null), Actor.agent(AgentLabel.HUNTER));
		em.flush();
		FindingCreationRequest linked = new FindingCreationRequest(Set.of(), Set.of(), null, hypothesis.getId(), host.getId(),
				vulnerability.getId(), 5, null, FindingStatus.SUGGESTED, 5, "e", "i", null, List.of("s"), null, false, FindingCreator.USER, null);
		Finding finding = service.createFinding(linked);
		create(Set.of(), 1.0);
		em.flush();

		List<Long> ids = service.getFindings(new FindingFilter(null, null, null, hypothesis.getId(), null, null, null, null, null),
				PageRequest.of(0, 10)).map(Finding::getId).getContent();

		assertEquals(List.of(finding.getId()), ids);

		Host otherHost = fx.host(program, "www.example.com");
		FindingCreationRequest wrongHost = new FindingCreationRequest(Set.of(), Set.of(), null, hypothesis.getId(), otherHost.getId(),
				vulnerability.getId(), 5, null, FindingStatus.SUGGESTED, 5, "e", "i", null, List.of("s"), null, false, FindingCreator.USER, null);
		assertThrows(IllegalArgumentException.class, () -> service.createFinding(wrongHost));
	}

	@Test
	void visibleInContextCoversDirectRequestsSetMembersAndRequestlessFindingsOfTheHostWithoutDuplicates() {
		Request inSet = fx.request(host, Method.GET, "/set-member");
		RequestEqualitySet set = fx.equalitySet(host, false, inSet);
		Request outside = fx.request(host, Method.GET, "/outside");
		Host otherHost = fx.host(program, "www.example.com");
		Finding direct = create(Set.of(request.getId(), second.getId()), 5.0);
		Finding viaSet = create(Set.of(inSet.getId()), 5.0);
		Finding outsideOnly = create(Set.of(outside.getId()), 5.0);
		Finding requestlessOfHost = create(Set.of(), 5.0);
		Finding requestlessOtherHost = service.createFinding(new FindingCreationRequest(Set.of(), Set.of(), null, null, otherHost.getId(),
				vulnerability.getId(), 5, null, FindingStatus.SUGGESTED, 5, "e", "i", null, List.of("s"), null, false, FindingCreator.USER, null));
		Finding mixed = create(Set.of(outside.getId(), inSet.getId()), 5.0);
		em.flush();
		fx.clear();

		List<Long> visible = findingRepo.findAll(
				FindingUtils.visibleInContext(List.of(request.getId(), second.getId()), List.of(set.getId()), host.getId()),
				PageRequest.of(0, 20, Sort.by("id"))).map(Finding::getId).getContent();

		assertEquals(List.of(direct.getId(), viaSet.getId(), requestlessOfHost.getId(), mixed.getId()), visible);
		assertTrue(!visible.contains(outsideOnly.getId()));
		assertTrue(!visible.contains(requestlessOtherHost.getId()));
	}

	@Test
	void aContextWithNoItemsSeesOnlyTheRequestlessFindingsOfItsHost() {
		Finding withRequest = create(Set.of(request.getId()), 5.0);
		Finding requestless = create(Set.of(), 5.0);
		fx.clear();

		List<Long> visible = findingRepo.findAll(FindingUtils.visibleInContext(List.of(), List.of(), host.getId()), PageRequest.of(0, 20))
				.map(Finding::getId).getContent();

		assertEquals(List.of(requestless.getId()), visible);
		assertTrue(!visible.contains(withRequest.getId()));
	}

	@Test
	void aPatchReplacesTheListsAndTheStatusChangesWithoutAVerdict() {
		Finding created = create(Set.of(request.getId(), second.getId()), 5.0);
		fx.clear();

		service.patchFinding(created.getId(), patch(Optional.of(FindingStatus.CONFIRMED), List.of(second.getId()), List.of(), List.of("only step")));
		em.flush();
		fx.clear();

		Finding loaded = service.getFinding(created.getId());
		assertEquals(FindingStatus.CONFIRMED, loaded.getStatus());
		assertEquals(Set.of(second.getId()), Set.of(loaded.getRequests().iterator().next().getId()));
		assertEquals(1, loaded.getRequests().size());
		assertEquals(List.of("only step"), loaded.getReproductionSteps());
		assertEquals(List.of("logged in"), loaded.getPreconditions());
		assertNull(loaded.getHumanVerdict());
	}

	@Test
	void theVerdictNeverChangesTheStatusAndTheOtherWayRound() {
		Finding created = create(Set.of(request.getId()), 5.0);
		service.patchFinding(created.getId(), patch(Optional.of(FindingStatus.CONFIRMED), null, null, null));
		em.flush();
		fx.clear();

		service.reviewFinding(created.getId(), new FindingReviewRequest(HumanVerdict.FALSE_POSITIVE, "not real"));
		em.flush();
		fx.clear();
		Finding afterVerdict = service.getFinding(created.getId());
		assertEquals(FindingStatus.CONFIRMED, afterVerdict.getStatus());
		assertEquals(HumanVerdict.FALSE_POSITIVE, afterVerdict.getHumanVerdict());
		assertNotNull(afterVerdict.getReviewedAt());

		service.patchFinding(created.getId(), patch(Optional.of(FindingStatus.SUGGESTED), null, null, null));
		em.flush();
		fx.clear();
		Finding afterPatch = service.getFinding(created.getId());
		assertEquals(FindingStatus.SUGGESTED, afterPatch.getStatus());
		assertEquals(HumanVerdict.FALSE_POSITIVE, afterPatch.getHumanVerdict());
	}

	@Test
	void deleteRemovesTheFindingAndItsLinkRowsButNotTheRequests() {
		Finding created = create(Set.of(request.getId(), second.getId()), 5.0);
		fx.clear();

		service.deleteFinding(created.getId());
		em.flush();
		fx.clear();

		assertThrows(EntityNotFoundException.class, () -> service.getFinding(created.getId()));
		assertNotNull(em.find(Request.class, request.getId()));
		assertEquals(0L, ((Number) em.getEntityManager().createNativeQuery("SELECT COUNT(*) FROM finding_requests").getSingleResult()).longValue());
	}

}
