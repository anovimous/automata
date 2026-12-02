package com.automata.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextJobController;
import com.automata.agentcontext.AgentContextReadController;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisCreateCommand;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.job.api.HttpJobController;
import com.automata.job.domain.model.HttpJob;
import com.automata.job.domain.model.enums.JobState;
import com.automata.job.repository.HttpJobRepository;
import com.automata.job.service.CustomConfigValidator;
import com.automata.job.service.HttpJobCreationService;
import com.automata.job.service.HttpJobQueryService;
import com.automata.job.service.HttpJobStateService;
import com.automata.job.service.JobConfigFileAsyncService;
import com.automata.job.service.JobTargetConfigService;
import com.automata.job.service.TargetSelectionService;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.routine.Routine;
import com.automata.job.infra.S3Service;
import com.automata.testsupport.Mvc;
import com.automata.vulnerability.Vulnerability;

/**
 * The hypothesis of an AI job and the two job filters through the real routes and the real database: an agent
 * creates a job for a hypothesis, lists its jobs by hypothesis, waits for the result, writes the result, and the
 * request history of another context shows the job without the hypothesis.
 */
@RequestE2E
@Import({ AgentContextJobController.class, AgentContextReadController.class, HttpJobController.class,
		HttpJobCreationService.class, HttpJobQueryService.class, HttpJobStateService.class, TargetSelectionService.class,
		JobTargetConfigService.class, HypothesisService.class, AgentContextService.class,
		com.automata.tenant.TenantService.class, com.automata.loginguide.LoginGuideService.class })
class JobHypothesisE2ETest extends RequestE2ETestBase {

	@MockitoBean
	JobConfigFileAsyncService configFileService;

	@MockitoBean
	CustomConfigValidator customConfigValidator;

	@MockitoBean
	S3Service s3;

	@Autowired
	AgentContextJobController agentJobController;

	@Autowired
	AgentContextReadController readController;

	@Autowired
	HttpJobController userJobController;

	@Autowired
	HypothesisService hypothesisService;

	@Autowired
	HttpJobStateService stateService;

	@Autowired
	HttpJobRepository jobRepo;

	MockMvc jobMvc;

	AgentContext context;

	AgentContext otherContext;

	Request request;

	Routine routine;

	Hypothesis hypothesis;

	@BeforeEach
	void setUpJobs() {
		jobMvc = Mvc.standalone(agentJobController, readController, userJobController).build();
		routine = fx.routine("fuzz");
		request = fx.request(host, Method.GET, "/api/users/1@INT");
		Vulnerability idor = fx.vulnerability("IDOR", null);
		context = newContext("one");
		otherContext = newContext("two");
		em.flush();
		fx.clear();
		context = em.find(AgentContext.class, context.getId());
		hypothesis = hypothesisService.create(context, new HypothesisCreateCommand("thesis", List.of(request.getId()),
				List.of(idor.getId()), null, null, null, null, null, null, null), Actor.agent(AgentLabel.HUNTER));
		em.flush();
		fx.clear();
	}

	private AgentContext newContext(String name) {
		AgentContext created = AgentContext.builder().host(host).name(name).maxRate(100).defaultJobRate(10)
				.defaultDuration(com.automata.routine.common.enums.Duration.SHORT)
				.allowedRoutines(new java.util.ArrayList<>(List.of(routine)))
				.representativeStrategy(RepresentativeStrategy.LATEST).build();
		fx.persist(created);
		fx.persist(AgentContextItem.builder().context(created).itemType(AgentContextItemType.REQUEST).request(request)
				.build());
		return created;
	}

	private String base(AgentContext of) {
		return "/api/agent-contexts/uuid/" + of.getUuid();
	}

	private String createJob(AgentContext of, Long hypothesisId) throws Exception {
		String body = "{\"requestId\":" + request.getId() + ",\"aiDescription\":\"checks the id\",\"routineId\":"
				+ routine.getId() + ",\"wordlistsIds\":[]" + (hypothesisId == null ? "" : ",\"hypothesisId\":" + hypothesisId)
				+ "}";
		String location = jobMvc.perform(post(base(of) + "/jobs").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andExpect(header().exists("Location")).andReturn().getResponse()
				.getHeader("Location");
		return location.substring(location.lastIndexOf('/') + 1);
	}

	@Test
	void anAgentTestsAHypothesisWithAJobAndFindsItsResultsAgain() throws Exception {
		String jobId = createJob(context, hypothesis.getId());
		em.flush();
		fx.clear();

		jobMvc.perform(get(base(context) + "/jobs").param("hypothesisId", hypothesis.getId().toString()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(jobId)))
				.andExpect(jsonPath("$.content[0].hypothesisId").value(hypothesis.getId()));
		jobMvc.perform(get(base(context) + "/jobs/" + jobId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.hypothesisId").value(hypothesis.getId()));
		jobMvc.perform(get(base(context) + "/jobs").param("hypothesisId", "999999")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));

		// a running job is not waiting for a result; a finished one without a result is
		HttpJob job = jobRepo.findById(Long.parseLong(jobId)).orElseThrow();
		job.getGenericDetails().setCurrentState(JobState.RUNNING);
		jobRepo.saveAndFlush(job);
		jobMvc.perform(get(base(context) + "/jobs").param("awaitingAiResult", "true")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));

		stateService.updateCurrentJobState(job.getId(), JobState.FINISHED, null, null);
		em.flush();
		fx.clear();
		jobMvc.perform(get(base(context) + "/jobs").param("awaitingAiResult", "true")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(jobId)));

		jobMvc.perform(post(base(context) + "/jobs/" + jobId + "/ai-result").contentType(MediaType.APPLICATION_JSON)
				.content("{\"aiResult\":\"nothing found\"}")).andExpect(status().isNoContent());
		em.flush();
		fx.clear();

		jobMvc.perform(get(base(context) + "/jobs").param("awaitingAiResult", "true")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));
		jobMvc.perform(get("/api/jobs/http").param("hypothesisId", hypothesis.getId().toString())).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].hypothesisId").value(hypothesis.getId()));
	}

	@Test
	void theUserListFiltersAwaitingAiResultToAiJobsOnly() throws Exception {
		String jobId = createJob(context, null);
		em.flush();
		fx.clear();
		HttpJob job = jobRepo.findById(Long.parseLong(jobId)).orElseThrow();
		job.getGenericDetails().setCurrentState(JobState.FINISHED);
		jobRepo.saveAndFlush(job);
		fx.clear();

		jobMvc.perform(get("/api/jobs/http").param("awaitingAiResult", "true")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1));
		jobMvc.perform(get("/api/jobs/http").param("awaitingAiResult", "true").param("hypothesisId", "999999"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
	}

	@Test
	void aHypothesisOfAnotherContextIsRefusedWith404AndNoJobIsCreated() throws Exception {
		String body = "{\"requestId\":" + request.getId() + ",\"aiDescription\":\"checks the id\",\"routineId\":"
				+ routine.getId() + ",\"wordlistsIds\":[],\"hypothesisId\":" + hypothesis.getId() + "}";

		jobMvc.perform(post(base(otherContext) + "/jobs").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isNotFound());

		assertEquals(0, jobRepo.count());
	}

	@Test
	void anotherContextSeesTheJobInTheRequestHistoryWithoutTheHypothesis() throws Exception {
		String jobId = createJob(context, hypothesis.getId());
		em.flush();
		fx.clear();

		jobMvc.perform(get(base(context) + "/requests/" + request.getId() + "/jobs")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].origin").value("THIS_CONTEXT"))
				.andExpect(jsonPath("$.content[0].hypothesisId").value(hypothesis.getId()));
		jobMvc.perform(get(base(otherContext) + "/requests/" + request.getId() + "/jobs")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(jobId)))
				.andExpect(jsonPath("$.content[0].origin").value("OTHER_CONTEXT"))
				.andExpect(jsonPath("$.content[0].hypothesisId").doesNotExist());
		jobMvc.perform(get(base(otherContext) + "/requests/" + request.getId() + "/jobs/" + jobId))
				.andExpect(status().isOk()).andExpect(jsonPath("$.origin").value("OTHER_CONTEXT"))
				.andExpect(jsonPath("$.hypothesisId").doesNotExist());
		jobMvc.perform(get(base(context) + "/requests/" + request.getId() + "/jobs/" + jobId))
				.andExpect(status().isOk()).andExpect(jsonPath("$.hypothesisId").value(hypothesis.getId()));
	}

}
