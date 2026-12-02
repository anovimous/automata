package com.automata.e2e;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.automata.agentcontext.AgentContextReadController;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideController;
import com.automata.loginguide.LoginGuideService;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;

/**
 * The login guide of a host through the real routes and the real database: the human writes, reads and deletes
 * it, the agent of a context of that host reads it on the scoped route, and after the delete both answer 404.
 */
@RequestE2E
@Import({ LoginGuideController.class, LoginGuideService.class, AgentContextService.class, AgentContextReadController.class,
		TenantService.class })
class LoginGuideE2ETest extends RequestE2ETestBase {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	LoginGuideController guideController;

	@Autowired
	AgentContextReadController readController;

	MockMvc guideMvc;

	AgentContext context;

	@BeforeEach
	void setUpGuide() {
		guideMvc = Mvc.standalone(guideController, readController).build();
		context = AgentContext.builder().host(host).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build();
		fx.persist(context);
		fx.clear();
	}

	private String humanUrl() {
		return "/api/hosts/" + host.getId() + "/login-guide";
	}

	private String agentUrl() {
		return "/api/agent-contexts/uuid/" + context.getUuid() + "/login-guide";
	}

	private static final String GUIDE = "{\"loginUrl\":\"https://app.example.com/login\",\"loginInstructions\":\"post the form\","
			+ "\"sessionCheckUrl\":\"/api/me\"}";

	@Test
	void aGuideIsWrittenReadByBothRoutesReplacedAndDeleted() throws Exception {
		guideMvc.perform(get(humanUrl())).andExpect(status().isNotFound());
		guideMvc.perform(get(agentUrl())).andExpect(status().isNotFound());

		guideMvc.perform(put(humanUrl()).contentType(MediaType.APPLICATION_JSON).content(GUIDE)).andExpect(status().isNoContent());
		flushAndClear();

		guideMvc.perform(get(humanUrl())).andExpect(status().isOk())
				.andExpect(jsonPath("$.loginUrl").value("https://app.example.com/login"))
				.andExpect(jsonPath("$.loginInstructions").value("post the form"))
				.andExpect(jsonPath("$.sessionCheckUrl").value("/api/me"));
		guideMvc.perform(get(agentUrl())).andExpect(status().isOk())
				.andExpect(jsonPath("$.loginUrl").value("https://app.example.com/login"))
				.andExpect(jsonPath("$.sessionCheckUrl").value("/api/me")).andExpect(jsonPath("$.id").doesNotExist());

		guideMvc.perform(put(humanUrl()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"loginUrl\":\"/login2\",\"loginInstructions\":\"other\",\"sessionCheckUrl\":\"/me2\"}"))
				.andExpect(status().isNoContent());
		flushAndClear();
		guideMvc.perform(get(agentUrl())).andExpect(status().isOk()).andExpect(jsonPath("$.loginUrl").value("/login2"));

		guideMvc.perform(delete(humanUrl())).andExpect(status().isNoContent());
		flushAndClear();

		guideMvc.perform(get(humanUrl())).andExpect(status().isNotFound());
		guideMvc.perform(get(agentUrl())).andExpect(status().isNotFound());
		guideMvc.perform(delete(humanUrl())).andExpect(status().isNotFound());
	}

	@Test
	void aBlankFieldAndAnUnknownHostAreRefused() throws Exception {
		guideMvc.perform(put(humanUrl()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"loginUrl\":\"\",\"loginInstructions\":\"x\",\"sessionCheckUrl\":\"/me\"}"))
				.andExpect(status().isBadRequest());
		guideMvc.perform(put("/api/hosts/999999/login-guide").contentType(MediaType.APPLICATION_JSON).content(GUIDE))
				.andExpect(status().isNotFound());
	}

}
