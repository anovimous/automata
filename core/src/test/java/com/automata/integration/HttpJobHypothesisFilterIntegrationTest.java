package com.automata.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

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
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.job.api.dto.HttpJobFilter;
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.job.domain.model.enums.JobCreator;
import com.automata.job.domain.model.enums.JobState;
import com.automata.job.domain.valueobject.HttpJobFullDetailsInternalDto;
import com.automata.job.repository.HttpJobRepository;
import com.automata.job.utils.HttpJobUtils;
import com.automata.program.Program;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.routine.Routine;
import com.automata.routine.common.enums.Duration;
import com.automata.vulnerability.Vulnerability;

/**
 * The hypothesis link of a job and the two job filters (hypothesisId, awaitingAiResult) on a real database: the foreign key, the left join
 * of the details query and the specification.
 */
@RepositoryIntegrationTest
@Import({ HypothesisService.class, AgentContextService.class, com.automata.tenant.TenantService.class,
		com.automata.loginguide.LoginGuideService.class })
class HttpJobHypothesisFilterIntegrationTest {

	@Autowired
	TestEntityManager em;

	@Autowired
	HypothesisService hypothesisService;

	@Autowired
	HttpJobRepository jobRepo;

	Fixtures fx;

	Host host;

	Routine routine;

	AgentContext context;

	Hypothesis hypothesis;

	Hypothesis otherHypothesis;

	@BeforeEach
	void setUp() {
		fx = new Fixtures(em);
		Program program = fx.program("Acme");
		host = fx.host(program, "api.example.com");
		routine = fx.routine("fuzz");
		Request request = fx.request(host, Method.GET, "/api/users/1@INT");
		Vulnerability idor = fx.vulnerability("IDOR", null);
		context = fx.persist(AgentContext.builder().host(host).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
		fx.persist(AgentContextItem.builder().context(context).itemType(AgentContextItemType.REQUEST).request(request).build());
		em.flush();
		fx.clear();
		context = em.find(AgentContext.class, context.getId());
		host = em.find(Host.class, host.getId());
		routine = em.find(Routine.class, routine.getId());
		hypothesis = hypothesisService.create(context, new HypothesisCreateCommand("one", List.of(request.getId()),
				List.of(idor.getId()), null, null, null, null, null, null, null), Actor.agent(AgentLabel.HUNTER));
		otherHypothesis = hypothesisService.create(context, new HypothesisCreateCommand("two", List.of(request.getId()),
				List.of(idor.getId()), null, null, null, null, null, null, null), Actor.agent(AgentLabel.HUNTER));
		em.flush();
	}

	private NarrowHttpJob job(JobState state, JobCreator createdBy, Hypothesis linked, String aiResult) {
		NarrowHttpJob job = fx.narrowJob(routine, host, state, 5, Duration.SHORT, 1);
		job.setCreatedBy(createdBy);
		job.setHypothesis(linked);
		job.setAiResult(aiResult);
		if (createdBy == JobCreator.AI)
			job.setAgentContext(context);
		em.persist(job);
		em.flush();
		return job;
	}

	private List<Long> ids(HttpJobFilter filter) {
		fx.clear();
		return jobRepo.findAll(HttpJobUtils.buildSpecification(filter), PageRequest.of(0, 50)).map(j -> j.getId()).getContent()
				.stream().sorted().toList();
	}

	private HttpJobFilter filter(Long hostId, Long hypothesisId, Boolean awaiting) {
		return new HttpJobFilter(null, hostId, null, null, null, null, null, null, hypothesisId, awaiting);
	}

	@Test
	void theHypothesisLinkIsStoredAndFiltered() {
		NarrowHttpJob a = job(JobState.RUNNING, JobCreator.AI, hypothesis, null);
		NarrowHttpJob b = job(JobState.RUNNING, JobCreator.AI, otherHypothesis, null);
		NarrowHttpJob none = job(JobState.RUNNING, JobCreator.AI, null, null);

		assertEquals(List.of(a.getId()), ids(filter(null, hypothesis.getId(), null)));
		assertEquals(List.of(b.getId()), ids(filter(null, otherHypothesis.getId(), null)));
		assertEquals(List.of(a.getId(), b.getId(), none.getId()), ids(filter(null, null, null)));
		assertEquals(List.of(a.getId()), ids(filter(host.getId(), hypothesis.getId(), null)));
	}

	@Test
	void awaitingAiResultSelectsTheTerminalAiJobsWithoutAResult() {
		NarrowHttpJob finished = job(JobState.FINISHED, JobCreator.AI, null, null);
		NarrowHttpJob failed = job(JobState.FAILED, JobCreator.AI, null, null);
		NarrowHttpJob selfTerminated = job(JobState.SELFTERMINATED, JobCreator.AI, null, null);
		NarrowHttpJob canceled = job(JobState.CANCELED, JobCreator.AI, null, null);
		NarrowHttpJob lostContact = job(JobState.LOSTCONTACT, JobCreator.AI, null, null);
		job(JobState.RUNNING, JobCreator.AI, null, null);
		job(JobState.DRAFT, JobCreator.AI, null, null);
		job(JobState.FINISHED, JobCreator.AI, null, "already read");
		job(JobState.FINISHED, JobCreator.USER, null, null);

		List<Long> expected = List.of(finished.getId(), failed.getId(), selfTerminated.getId(), canceled.getId(),
				lostContact.getId()).stream().sorted().toList();
		assertEquals(expected, ids(filter(null, null, true)));
		assertEquals(expected, ids(filter(host.getId(), null, true)));
	}

	@Test
	void awaitingAiResultFalseAddsNoFilterAndCombinesWithTheOtherFilters() {
		NarrowHttpJob mine = job(JobState.FINISHED, JobCreator.AI, hypothesis, null);
		job(JobState.FINISHED, JobCreator.AI, otherHypothesis, null);
		job(JobState.FINISHED, JobCreator.AI, hypothesis, "done");

		assertEquals(3, ids(filter(null, null, false)).size());
		assertEquals(List.of(mine.getId()), ids(filter(null, hypothesis.getId(), true)));
		assertEquals(List.of(mine.getId()), ids(new HttpJobFilter(null, null, null, null, Set.of(JobState.FINISHED),
				JobCreator.AI, context.getId(), null, hypothesis.getId(), true)));
		assertEquals(List.of(), ids(new HttpJobFilter(null, null, null, null, Set.of(JobState.FAILED), JobCreator.AI,
				context.getId(), null, hypothesis.getId(), true)));
	}

	@Test
	void theFullDetailsCarryTheHypothesisAndStillFindAJobWithoutOne() {
		NarrowHttpJob linked = job(JobState.RUNNING, JobCreator.AI, hypothesis, null);
		NarrowHttpJob unlinked = job(JobState.RUNNING, JobCreator.USER, null, null);
		fx.clear();

		HttpJobFullDetailsInternalDto withHypothesis = jobRepo.findFullDetailsByJobId(linked.getId()).orElseThrow();
		HttpJobFullDetailsInternalDto withoutHypothesis = jobRepo.findFullDetailsByJobId(unlinked.getId()).orElseThrow();

		assertEquals(hypothesis.getId(), withHypothesis.hypothesisId());
		assertNull(withoutHypothesis.hypothesisId());
	}

}
