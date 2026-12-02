package com.automata.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextFindingController;
import com.automata.agentcontext.AgentContextFindingService;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.finding.FindingController;
import com.automata.finding.FindingService;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisCreateCommand;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.common.enums.AgentLabel;
import com.automata.job.domain.model.enums.JobCreator;
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.job.domain.model.enums.JobState;
import com.automata.job.infra.S3Service;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideService;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.request.equalityset.RequestEqualitySet;
import com.automata.routine.Routine;
import com.automata.routine.common.enums.Duration;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;
import com.automata.vulnerability.Vulnerability;

/**
 * A finding through the real routes and the real database: an agent reports one with two requests (one only
 * reachable through an equality set), a job of its context, a hypothesis and Caido ids; another context of the
 * same host only sees a finding without requests; the human filters, confirms and reviews it, and the verdict and
 * the status stay independent; the agent can no longer patch it after the verdict.
 */
@RequestE2E
@Import({ AgentContextFindingController.class, AgentContextFindingService.class, FindingController.class,
		FindingService.class, HttpJobQueryService.class, HypothesisService.class, AgentContextService.class,
		TenantService.class, LoginGuideService.class })
class FindingE2ETest extends RequestE2ETestBase {

	@MockitoBean
	S3Service s3;

	@Autowired
	AgentContextFindingController agentController;

	@Autowired
	FindingController humanController;

	@Autowired
	HypothesisService hypothesisService;

	MockMvc findingMvc;

	AgentContext contextA;

	AgentContext contextB;

	Request direct;

	Request inSet;

	Request unrelated;

	Vulnerability vulnerability;

	NarrowHttpJob job;

	Hypothesis hypothesis;

	@BeforeEach
	void setUpFindings() {
		findingMvc = Mvc.standalone(agentController, humanController).build();
		direct = fx.request(host, Method.GET, "/api/users/1@INT");
		inSet = fx.request(host, Method.GET, "/api/orders/1@INT");
		Request sibling = fx.request(host, Method.GET, "/api/orders/2@INT");
		unrelated = fx.request(host, Method.GET, "/api/other");
		vulnerability = fx.vulnerability("IDOR", null);
		RequestEqualitySet set = fx.equalitySet(host, false, inSet, sibling);
		contextA = newContext("a");
		fx.persist(AgentContextItem.builder().context(contextA).itemType(AgentContextItemType.REQUEST).request(direct).build());
		fx.persist(AgentContextItem.builder().context(contextA).itemType(AgentContextItemType.EQUALITY_SET).equalitySet(set).build());
		contextB = newContext("b");
		fx.persist(AgentContextItem.builder().context(contextB).itemType(AgentContextItemType.REQUEST).request(unrelated).build());
		Routine routine = fx.routine("fuzz");
		job = fx.narrowJob(routine, host, JobState.FINISHED, 5, Duration.SHORT, 1);
		job.setCreatedBy(JobCreator.AI);
		job.setAgentContext(contextA);
		fx.persist(job);
		fx.clear();
		hypothesis = hypothesisService.create(em.find(AgentContext.class, contextA.getId()), new HypothesisCreateCommand("thesis",
				List.of(direct.getId()), List.of(vulnerability.getId()), null, null, null, null, null, null, null),
				Actor.agent(AgentLabel.HUNTER));
		fx.clear();
	}

	private AgentContext newContext(String name) {
		return fx.persist(AgentContext.builder().host(host).name(name).maxRate(10).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
	}

	private String base(AgentContext of) {
		return "/api/agent-contexts/uuid/" + of.getUuid() + "/findings";
	}

	private String body(String requestIds, double severity, String extra) {
		return "{\"hostId\":" + host.getId() + ",\"vulnerabilityId\":" + vulnerability.getId() + ",\"severity\":" + severity
				+ ",\"confidence\":8,\"status\":\"SUGGESTED\",\"evidence\":\"the id of another user answers 200\","
				+ "\"impact\":\"read any order\",\"reproductionSteps\":[\"log in\",\"change the id\"],\"requestIds\":" + requestIds
				+ extra + "}";
	}

	private String createFinding(AgentContext of, String body) throws Exception {
		String location = findingMvc.perform(post(base(of)).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
		flushAndClear();
		return location.substring(location.lastIndexOf('/') + 1);
	}

	private void send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String body, int expected)
			throws Exception {
		findingMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().is(expected));
		flushAndClear();
	}

	@Test
	void aFindingOfOneContextIsOnlyVisibleToAnotherThroughItsRequestsOrTheHostWhenItHasNone() throws Exception {
		String severe = createFinding(contextA, body("[" + direct.getId() + "," + inSet.getId() + "]", 8.5,
				",\"jobIds\":[" + job.getId() + "],\"hypothesisId\":" + hypothesis.getId() + ",\"caidoRequestIds\":[11,12]"));
		String hostLevel = createFinding(contextA, body("[]", 3.0, ""));

		findingMvc.perform(get(base(contextA) + "/" + severe)).andExpect(status().isOk())
				.andExpect(jsonPath("$.requestIds.length()").value(2)).andExpect(jsonPath("$.jobIds[0]").value(job.getId()))
				.andExpect(jsonPath("$.hypothesisId").value(hypothesis.getId()))
				.andExpect(jsonPath("$.caidoRequestIds[1]").value(12)).andExpect(jsonPath("$.createdBy").value("AI"))
				.andExpect(jsonPath("$.origin").value("THIS_CONTEXT")).andExpect(jsonPath("$.reproductionSteps[1]").value("change the id"));
		findingMvc.perform(get(base(contextA))).andExpect(jsonPath("$.content.length()").value(2));
		findingMvc.perform(get(base(contextA)).param("minSeverity", "5")).andExpect(jsonPath("$.content.length()").value(1));

		// the other context of the host cannot read the finding with requests, and sees the one without
		findingMvc.perform(get(base(contextB) + "/" + severe)).andExpect(status().isNotFound());
		findingMvc.perform(get(base(contextB) + "/" + hostLevel)).andExpect(status().isOk())
				.andExpect(jsonPath("$.origin").value("OTHER_CONTEXT"));
		findingMvc.perform(get(base(contextB))).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(hostLevel)));

		// the agent of a context cannot link what it cannot read
		send(post(base(contextB)), body("[" + direct.getId() + "]", 5.0, ""), 404);
		send(post(base(contextB)), body("[]", 5.0, ",\"jobIds\":[" + job.getId() + "]"), 404);
		findingMvc.perform(get("/api/findings").param("minSeverity", "8")).andExpect(jsonPath("$.content.length()").value(1));
		findingMvc.perform(get("/api/findings").param("requestId", inSet.getId().toString()))
				.andExpect(jsonPath("$.content.length()").value(1));
		findingMvc.perform(get("/api/findings").param("hypothesisId", hypothesis.getId().toString()))
				.andExpect(jsonPath("$.content.length()").value(1));
		findingMvc.perform(get("/api/findings").param("jobId", job.getId().toString()))
				.andExpect(jsonPath("$.content.length()").value(1));
	}

	@Test
	void theVerdictAndTheStatusAreIndependentAndAReviewedFindingCannotBePatchedByTheAgent() throws Exception {
		String first = createFinding(contextA, body("[" + direct.getId() + "]", 7.0, ""));
		String second = createFinding(contextA, body("[" + direct.getId() + "]", 6.0, ""));

		// the agent edits its own finding while nobody reviewed it
		send(patch(base(contextA) + "/" + first), "{\"evidence\":\"more evidence\"}", 204);
		findingMvc.perform(get(base(contextA) + "/" + first)).andExpect(jsonPath("$.evidence").value("more evidence"));

		// confirmed, then false positive: the status stays confirmed
		send(patch("/api/findings/" + first), "{\"status\":\"CONFIRMED\"}", 204);
		send(post("/api/findings/" + first + "/review"), "{\"verdict\":\"FALSE_POSITIVE\",\"comment\":\"a test account\"}", 204);
		findingMvc.perform(get("/api/findings/" + first)).andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.humanVerdict").value("FALSE_POSITIVE")).andExpect(jsonPath("$.humanComment").value("a test account"))
				.andExpect(jsonPath("$.reviewedAt").isNotEmpty());

		// a verdict first, then the status: the verdict stays
		send(post("/api/findings/" + second + "/review"), "{\"verdict\":\"TRUE_POSITIVE\"}", 204);
		findingMvc.perform(get("/api/findings/" + second)).andExpect(jsonPath("$.status").value("SUGGESTED"));
		send(patch("/api/findings/" + second), "{\"status\":\"CONFIRMED\"}", 204);
		findingMvc.perform(get("/api/findings/" + second)).andExpect(jsonPath("$.status").value("CONFIRMED"))
				.andExpect(jsonPath("$.humanVerdict").value("TRUE_POSITIVE"));

		// the human can still patch after the verdict, the agent cannot
		send(patch("/api/findings/" + second), "{\"impact\":\"worse than thought\"}", 204);
		findingMvc.perform(get("/api/findings/" + second)).andExpect(jsonPath("$.impact").value("worse than thought"));
		send(patch(base(contextA) + "/" + second), "{\"evidence\":\"changed\"}", 409);

		findingMvc.perform(get("/api/findings").param("humanVerdict", "FALSE_POSITIVE").param("status", "CONFIRMED"))
				.andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.content[0].id").value(Long.parseLong(first)));
		assertEquals(2, em.getEntityManager().createQuery("select count(f) from Finding f", Long.class).getSingleResult());
	}

	@Test
	void aMissingRequiredFieldIsRefusedWith400() throws Exception {
		findingMvc.perform(post(base(contextA)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"hostId\":" + host.getId() + ",\"vulnerabilityId\":" + vulnerability.getId()
						+ ",\"severity\":5,\"confidence\":5,\"status\":\"SUGGESTED\",\"evidence\":\"e\",\"impact\":\"i\"}"))
				.andExpect(status().isBadRequest());
	}

}
