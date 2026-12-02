package com.automata.e2e;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.automata.agentcontext.AgentContextIntelController;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.host.Host;
import com.automata.intel.IntelController;
import com.automata.intel.IntelService;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideService;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;

/**
 * The intel of the contexts through the real routes and the real database: what an agent writes shows in its own
 * list and in the other-contexts list of the other contexts of the same host, never in its own other-contexts
 * list nor on another host, and the human deletes it.
 */
@RequestE2E
@Import({ AgentContextIntelController.class, IntelController.class, IntelService.class, AgentContextService.class,
		TenantService.class, LoginGuideService.class })
class IntelE2ETest extends RequestE2ETestBase {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	AgentContextIntelController agentController;

	@Autowired
	IntelController humanController;

	MockMvc intelMvc;

	AgentContext contextA;

	AgentContext contextB;

	AgentContext contextC;

	@BeforeEach
	void setUpIntel() {
		intelMvc = Mvc.standalone(agentController, humanController).build();
		Host otherHost = fx.host(program, "other.example.com");
		contextA = newContext(host, "a");
		contextB = newContext(host, "b");
		contextC = newContext(otherHost, "c");
		fx.clear();
	}

	private AgentContext newContext(Host of, String name) {
		return fx.persist(AgentContext.builder().host(of).name(name).maxRate(10).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
	}

	private String agent(AgentContext of) {
		return "/api/agent-contexts/uuid/" + of.getUuid() + "/intel";
	}

	private String addAsAgent(AgentContext of, String content) throws Exception {
		String location = intelMvc.perform(post(agent(of)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"content\":\"" + content + "\",\"issuer\":\"JS_ANALYST\"}")).andExpect(status().isCreated())
				.andReturn().getResponse().getHeader("Location");
		flushAndClear();
		return location.substring(location.lastIndexOf('/') + 1);
	}

	@Test
	void anIntelOfOneContextReachesTheOtherContextsOfTheSameHostOnlyThroughTheirOtherContextsRoute() throws Exception {
		String id = addAsAgent(contextA, "the api key is in app.js");

		intelMvc.perform(get(agent(contextA))).andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(id)))
				.andExpect(jsonPath("$.content[0].content").value("the api key is in app.js"))
				.andExpect(jsonPath("$.content[0].issuer").value("JS_ANALYST"));
		intelMvc.perform(get(agent(contextA) + "/other-contexts")).andExpect(jsonPath("$.content.length()").value(0));

		intelMvc.perform(get(agent(contextB))).andExpect(jsonPath("$.content.length()").value(0));
		intelMvc.perform(get(agent(contextB) + "/other-contexts")).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].content").value("the api key is in app.js"))
				.andExpect(jsonPath("$.content[0].contextId").doesNotExist())
				.andExpect(jsonPath("$.content[0].contextUuid").doesNotExist());

		intelMvc.perform(get(agent(contextC))).andExpect(jsonPath("$.content.length()").value(0));
		intelMvc.perform(get(agent(contextC) + "/other-contexts")).andExpect(jsonPath("$.content.length()").value(0));

		// the human reads the same lists by context
		intelMvc.perform(get("/api/intel").param("contextId", contextA.getId().toString()))
				.andExpect(jsonPath("$.content.length()").value(1));
		intelMvc.perform(get("/api/intel/other-contexts").param("contextId", contextB.getId().toString()))
				.andExpect(jsonPath("$.content.length()").value(1));
	}

	@Test
	void theHumanCreatesAnIntelWithTheIssuerHumanAndDeletesItEverywhere() throws Exception {
		String agentId = addAsAgent(contextA, "from the agent");

		String location = intelMvc.perform(post("/api/intel").contentType(MediaType.APPLICATION_JSON)
				.content("{\"contextId\":" + contextA.getId() + ",\"content\":\"from the human\"}")).andExpect(status().isCreated())
				.andReturn().getResponse().getHeader("Location");
		String humanId = location.substring(location.lastIndexOf('/') + 1);
		flushAndClear();

		intelMvc.perform(get(agent(contextA))).andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[?(@.id==" + humanId + ")].issuer").value("HUMAN"));
		intelMvc.perform(get(agent(contextB) + "/other-contexts")).andExpect(jsonPath("$.content.length()").value(2));

		intelMvc.perform(delete("/api/intel/" + agentId)).andExpect(status().isNoContent());
		flushAndClear();

		intelMvc.perform(get(agent(contextA))).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(humanId)));
		intelMvc.perform(get(agent(contextB) + "/other-contexts")).andExpect(jsonPath("$.content.length()").value(1));

		intelMvc.perform(delete("/api/intel/" + humanId)).andExpect(status().isNoContent());
		flushAndClear();
		intelMvc.perform(get(agent(contextA))).andExpect(jsonPath("$.content.length()").value(0));
		intelMvc.perform(get(agent(contextB) + "/other-contexts")).andExpect(jsonPath("$.content.length()").value(0));
		intelMvc.perform(delete("/api/intel/" + humanId)).andExpect(status().isNotFound());
	}

	@Test
	void theAgentCannotWriteTheIssuerHumanAndATooLongContentIsRefused() throws Exception {
		intelMvc.perform(post(agent(contextA)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"content\":\"x\",\"issuer\":\"HUMAN\"}")).andExpect(status().isBadRequest());
		intelMvc.perform(post(agent(contextA)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"content\":\"" + "x".repeat(251) + "\",\"issuer\":\"HUNTER\"}")).andExpect(status().isBadRequest());
	}

}
