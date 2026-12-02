package com.automata.e2e;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextHypothesisController;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.hypothesis.HypothesisController;
import com.automata.hypothesis.HypothesisService;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideService;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;
import com.automata.vulnerability.Vulnerability;

/**
 * A full life of a hypothesis through the real routes and the real database: an agent creates, claims, patches and
 * parks it, the human reads, unparks and locks it, the lock stops the agent except for the tool call count, the
 * human unlocks, the agent concludes it, the human reopens it; the history lists every step and a second context
 * cannot reach it.
 */
@RequestE2E
@Import({ AgentContextHypothesisController.class, HypothesisController.class, HypothesisService.class,
		AgentContextService.class, TenantService.class, LoginGuideService.class })
class HypothesisLifeE2ETest extends RequestE2ETestBase {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	AgentContextHypothesisController agentController;

	@Autowired
	HypothesisController humanController;

	MockMvc hypothesisMvc;

	AgentContext context;

	AgentContext otherContext;

	Request request;

	Vulnerability vulnerability;

	@BeforeEach
	void setUpHypotheses() {
		hypothesisMvc = Mvc.standalone(agentController, humanController).build();
		request = fx.request(host, Method.GET, "/api/users/1@INT");
		vulnerability = fx.vulnerability("IDOR", null);
		context = newContext("one");
		otherContext = newContext("two");
		fx.clear();
	}

	private AgentContext newContext(String name) {
		AgentContext created = AgentContext.builder().host(host).name(name).maxRate(10).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build();
		fx.persist(created);
		fx.persist(AgentContextItem.builder().context(created).itemType(AgentContextItemType.REQUEST).request(request).build());
		return created;
	}

	private String agent(AgentContext of) {
		return "/api/agent-contexts/uuid/" + of.getUuid() + "/hypotheses";
	}

	private void postAgent(String url, String body, int expected) throws Exception {
		hypothesisMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().is(expected));
		flushAndClear();
	}

	private void patchAgent(String url, String body, int expected) throws Exception {
		hypothesisMvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().is(expected));
		flushAndClear();
	}

	@Test
	void aHypothesisLivesFromCreationToReopeningWithItsWholeHistory() throws Exception {
		String create = "{\"thesis\":\"the id is not checked\",\"requestIds\":[" + request.getId() + "],\"vulnerabilityIds\":["
				+ vulnerability.getId() + "],\"actor\":\"HUNTER\"}";
		String location = hypothesisMvc.perform(post(agent(context)).contentType(MediaType.APPLICATION_JSON).content(create))
				.andExpect(status().isCreated()).andExpect(header().exists("Location")).andReturn().getResponse()
				.getHeader("Location");
		String id = location.substring(location.lastIndexOf('/') + 1);
		flushAndClear();
		String agentUrl = agent(context) + "/" + id;
		String humanUrl = "/api/hypotheses/" + id;

		hypothesisMvc.perform(get(agentUrl)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"))
				.andExpect(jsonPath("$.complexity").value("SIMPLE")).andExpect(jsonPath("$.locked").value(false))
				.andExpect(jsonPath("$.contextId").doesNotExist());

		// the agent claims it, writes its observation and the tool calls it used, changes the next step and the budget
		postAgent(agentUrl + "/status", "{\"status\":\"IN_TEST\",\"actor\":\"HUNTER\"}", 204);
		patchAgent(agentUrl, "{\"observation\":\"the id is read from the path\",\"toolCallsUsed\":7,\"actor\":\"HUNTER\"}", 204);
		patchAgent(agentUrl, "{\"nextStep\":\"try the id 2\",\"actor\":\"HUNTER\"}", 204);
		patchAgent(agentUrl, "{\"toolCallBudget\":300,\"actor\":\"HUNTER\"}", 204);
		hypothesisMvc.perform(get(agentUrl)).andExpect(jsonPath("$.status").value("IN_TEST"))
				.andExpect(jsonPath("$.observation").value("the id is read from the path"))
				.andExpect(jsonPath("$.toolCallsUsed").value(7)).andExpect(jsonPath("$.nextStep").value("try the id 2"))
				.andExpect(jsonPath("$.toolCallBudget").value(300));

		// it parks it waiting for a ticket; the human sees it with the context id
		postAgent(agentUrl + "/status", "{\"status\":\"PARKED\",\"parkReason\":\"WAITING_TICKET\",\"reason\":\"needs an approval\",\"actor\":\"HUNTER\"}", 204);
		hypothesisMvc.perform(get(humanUrl)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARKED"))
				.andExpect(jsonPath("$.parkReason").value("WAITING_TICKET")).andExpect(jsonPath("$.contextId").value(context.getId()));
		hypothesisMvc.perform(get("/api/hypotheses").param("contextId", context.getId().toString()).param("status", "PARKED"))
				.andExpect(jsonPath("$.content.length()").value(1));

		// the human unparks it and locks it
		postAgent(humanUrl + "/status", "{\"status\":\"OPEN\",\"reason\":\"approved by phone\"}", 204);
		hypothesisMvc.perform(get(humanUrl)).andExpect(jsonPath("$.status").value("OPEN")).andExpect(jsonPath("$.parkReason").doesNotExist());
		postAgent(humanUrl + "/lock", "", 204);
		hypothesisMvc.perform(get(agentUrl)).andExpect(jsonPath("$.locked").value(true));

		// a locked hypothesis refuses the agent, except a patch that only carries the tool calls used
		postAgent(agentUrl + "/status", "{\"status\":\"IN_TEST\",\"actor\":\"HUNTER\"}", 409);
		patchAgent(agentUrl, "{\"observation\":\"changed\",\"actor\":\"HUNTER\"}", 409);
		patchAgent(agentUrl, "{\"toolCallsUsed\":9,\"actor\":\"HUNTER\"}", 204);
		hypothesisMvc.perform(get(agentUrl)).andExpect(jsonPath("$.toolCallsUsed").value(9))
				.andExpect(jsonPath("$.observation").value("the id is read from the path"));

		// the human unlocks it, the agent claims and concludes it, the human reopens it
		postAgent(humanUrl + "/unlock", "", 204);
		postAgent(agentUrl + "/status", "{\"status\":\"IN_TEST\",\"actor\":\"HUNTER\"}", 204);
		postAgent(agentUrl + "/status",
				"{\"status\":\"CONCLUDED\",\"conclusion\":\"not exploitable\",\"reason\":\"checked server side\",\"actor\":\"HUNTER\"}", 204);
		hypothesisMvc.perform(get(agentUrl)).andExpect(jsonPath("$.status").value("CONCLUDED"))
				.andExpect(jsonPath("$.conclusion").value("not exploitable"));
		postAgent(agentUrl + "/status", "{\"status\":\"OPEN\",\"reason\":\"again\",\"actor\":\"HUNTER\"}", 409);
		postAgent(humanUrl + "/status", "{\"status\":\"OPEN\",\"reason\":\"a new lead\"}", 204);
		hypothesisMvc.perform(get(agentUrl)).andExpect(jsonPath("$.status").value("OPEN"));

		// the history lists every step, oldest first
		hypothesisMvc.perform(get(agentUrl + "/events").param("sort", "id,asc").param("size", "50")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(11))
				.andExpect(jsonPath("$.content[0].kind").value("CREATED"))
				.andExpect(jsonPath("$.content[1].kind").value("STATUS_CHANGED"))
				.andExpect(jsonPath("$.content[2].kind").value("NEXT_STEP_CHANGED"))
				.andExpect(jsonPath("$.content[3].kind").value("BUDGET_CHANGED"))
				.andExpect(jsonPath("$.content[4].kind").value("STATUS_CHANGED"))
				.andExpect(jsonPath("$.content[4].parkReason").value("WAITING_TICKET"))
				.andExpect(jsonPath("$.content[5].kind").value("STATUS_CHANGED"))
				.andExpect(jsonPath("$.content[5].actorType").value("HUMAN"))
				.andExpect(jsonPath("$.content[6].kind").value("LOCKED"))
				.andExpect(jsonPath("$.content[7].kind").value("UNLOCKED"))
				.andExpect(jsonPath("$.content[10].toValue").value("OPEN"));
		hypothesisMvc.perform(get("/api/hypotheses/" + id + "/events")).andExpect(jsonPath("$.content.length()").value(11));
	}

	@Test
	void aSecondContextCannotReachTheHypothesis() throws Exception {
		String create = "{\"thesis\":\"t\",\"requestIds\":[" + request.getId() + "],\"vulnerabilityIds\":[" + vulnerability.getId()
				+ "],\"actor\":\"HUNTER\"}";
		String location = hypothesisMvc.perform(post(agent(context)).contentType(MediaType.APPLICATION_JSON).content(create))
				.andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
		String id = location.substring(location.lastIndexOf('/') + 1);
		flushAndClear();
		String foreign = agent(otherContext) + "/" + id;

		hypothesisMvc.perform(get(foreign)).andExpect(status().isNotFound());
		hypothesisMvc.perform(get(foreign + "/events")).andExpect(status().isNotFound());
		patchAgent(foreign, "{\"observation\":\"x\",\"actor\":\"HUNTER\"}", 404);
		postAgent(foreign + "/status", "{\"status\":\"IN_TEST\",\"actor\":\"HUNTER\"}", 404);
		hypothesisMvc.perform(get(agent(otherContext))).andExpect(jsonPath("$.content.length()").value(0));
		hypothesisMvc.perform(get(agent(context))).andExpect(jsonPath("$.content.length()").value(1));
	}

}
