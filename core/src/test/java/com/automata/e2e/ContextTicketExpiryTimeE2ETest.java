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

import com.automata.agentcontext.AgentContextController;
import com.automata.agentcontext.AgentContextService;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideService;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;

/** The ticket expiry time of a context through the real routes and the real database: set at creation, read by id and UUID, cleared by a patch. */
@RequestE2E
@Import({ AgentContextController.class, AgentContextService.class, TenantService.class, LoginGuideService.class })
class ContextTicketExpiryTimeE2ETest extends RequestE2ETestBase {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	AgentContextController contextController;

	MockMvc contextMvc;

	@BeforeEach
	void setUpContexts() {
		contextMvc = Mvc.standalone(contextController).build();
	}

	private String createContext(String extra) throws Exception {
		String body = "{\"name\":\"ctx\",\"hostId\":" + host.getId() + ",\"representativeStrategy\":\"LATEST\",\"maxRate\":10,"
				+ "\"defaultJobRate\":5" + extra + "}";
		String location = contextMvc.perform(post("/api/agent-contexts").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andExpect(header().exists("Location")).andReturn().getResponse()
				.getHeader("Location");
		return location.substring(location.lastIndexOf('/') + 1);
	}

	@Test
	void theTimeIsSetAtCreationReadByIdAndUuidThenClearedByAPatch() throws Exception {
		String id = createContext(",\"ticketExpiryTime\":48");
		flushAndClear();

		String uuid = contextMvc.perform(get("/api/agent-contexts/" + id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketExpiryTime").value(48)).andReturn().getResponse().getContentAsString();
		uuid = om.readTree(uuid).get("uuid").asText();
		contextMvc.perform(get("/api/agent-contexts/uuid/" + uuid)).andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketExpiryTime").value(48));

		contextMvc.perform(patch("/api/agent-contexts/" + id).contentType(MediaType.APPLICATION_JSON)
				.content("{\"setTicketExpiryTimeNull\":true}")).andExpect(status().isNoContent());
		flushAndClear();

		contextMvc.perform(get("/api/agent-contexts/" + id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketExpiryTime").isEmpty());
		contextMvc.perform(get("/api/agent-contexts/uuid/" + uuid)).andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketExpiryTime").isEmpty());

		contextMvc.perform(patch("/api/agent-contexts/" + id).contentType(MediaType.APPLICATION_JSON)
				.content("{\"ticketExpiryTime\":12}")).andExpect(status().isNoContent());
		flushAndClear();
		contextMvc.perform(get("/api/agent-contexts/" + id)).andExpect(jsonPath("$.ticketExpiryTime").value(12));
	}

	@Test
	void aContextCreatedWithoutTheTimeNeverExpiresItsTickets() throws Exception {
		String id = createContext("");
		flushAndClear();

		contextMvc.perform(get("/api/agent-contexts/" + id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.ticketExpiryTime").isEmpty());
	}

}
