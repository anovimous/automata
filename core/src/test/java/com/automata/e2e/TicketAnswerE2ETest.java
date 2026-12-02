package com.automata.e2e;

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
import com.automata.agentcontext.AgentContextHypothesisController;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.AgentContextTicketController;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.hypothesis.HypothesisService;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideService;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;
import com.automata.ticket.TicketController;
import com.automata.ticket.TicketExpirer;
import com.automata.ticket.TicketService;
import com.automata.vulnerability.Vulnerability;

/**
 * A ticket through the real routes and the real database: an agent parks a hypothesis for a ticket and raises an
 * approval with a pattern, the human lists the waiting tickets and answers with limits, the hypothesis is open
 * again and the agent finds the answered ticket with its filters. (The expiry commits its data and has its own
 * test: {@link TicketExpiryE2ETest}.)
 */
@RequestE2E
@Import({ AgentContextTicketController.class, AgentContextHypothesisController.class, TicketController.class,
		TicketService.class, TicketExpirer.class, HypothesisService.class, AgentContextService.class, TenantService.class,
		LoginGuideService.class })
class TicketAnswerE2ETest extends RequestE2ETestBase {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	AgentContextTicketController agentTicketController;

	@Autowired
	AgentContextHypothesisController agentHypothesisController;

	@Autowired
	TicketController humanTicketController;

	MockMvc ticketMvc;

	AgentContext context;

	AgentContext otherContext;

	Request request;

	Vulnerability vulnerability;

	@BeforeEach
	void setUpTickets() {
		ticketMvc = Mvc.standalone(agentTicketController, agentHypothesisController, humanTicketController).build();
		request = fx.request(host, Method.GET, "/api/users/1@INT");
		vulnerability = fx.vulnerability("IDOR", null);
		context = newContext("one");
		otherContext = newContext("two");
		fx.clear();
	}

	private AgentContext newContext(String name) {
		AgentContext created = fx.persist(AgentContext.builder().host(host).name(name).maxRate(10).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build());
		fx.persist(AgentContextItem.builder().context(created).itemType(AgentContextItemType.REQUEST).request(request).build());
		return created;
	}

	private String base(AgentContext of) {
		return "/api/agent-contexts/uuid/" + of.getUuid();
	}

	private String create(String url, String body) throws Exception {
		String location = ticketMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
		flushAndClear();
		return location.substring(location.lastIndexOf('/') + 1);
	}

	private void send(String url, String body, int expected) throws Exception {
		ticketMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().is(expected));
		flushAndClear();
	}

	@Test
	void anApprovalIsRaisedAnsweredWithLimitsAndTheParkedHypothesisOpensAgain() throws Exception {
		String hypothesisId = create(base(context) + "/hypotheses", "{\"thesis\":\"t\",\"requestIds\":[" + request.getId()
				+ "],\"vulnerabilityIds\":[" + vulnerability.getId() + "],\"actor\":\"HUNTER\"}");
		send(base(context) + "/hypotheses/" + hypothesisId + "/status",
				"{\"status\":\"PARKED\",\"parkReason\":\"WAITING_TICKET\",\"reason\":\"needs approval\",\"actor\":\"HUNTER\"}", 204);
		String ticketId = create(base(context) + "/tickets", "{\"type\":\"APPROVE_ACTION\",\"description\":\"delete an invoice\","
				+ "\"risk\":\"data loss\",\"method\":\"DELETE\",\"path\":\"/api/v2/invoices/4@INT\",\"hypothesisId\":" + hypothesisId
				+ ",\"actor\":\"HUNTER\"}");

		// the human lists the waiting tickets and reads the pattern
		ticketMvc.perform(get("/api/tickets").param("status", "WAITING").param("contextId", context.getId().toString()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(Long.parseLong(ticketId)))
				.andExpect(jsonPath("$.content[0].method").value("DELETE"))
				.andExpect(jsonPath("$.content[0].path").value("/api/v2/invoices/4@INT"))
				.andExpect(jsonPath("$.content[0].contextId").value(context.getId()));

		// an answer that does not fit the type is refused, the right one is accepted
		send("/api/tickets/" + ticketId + "/answer", "{\"answer\":\"APPROVED_WITH_LIMITS\"}", 400);
		send("/api/tickets/" + ticketId + "/answer", "{\"answer\":\"DONE\"}", 400);
		send("/api/tickets/" + ticketId + "/answer", "{\"answer\":\"APPROVED_WITH_LIMITS\",\"answerText\":\"only invoice 4\"}", 204);
		send("/api/tickets/" + ticketId + "/answer", "{\"answer\":\"APPROVED\"}", 409);
		send("/api/tickets/" + ticketId + "/withdraw", "", 409);

		ticketMvc.perform(get(base(context) + "/hypotheses/" + hypothesisId)).andExpect(jsonPath("$.status").value("OPEN"))
				.andExpect(jsonPath("$.parkReason").doesNotExist());
		ticketMvc.perform(get("/api/tickets").param("status", "WAITING")).andExpect(jsonPath("$.content.length()").value(0));

		// the agent finds the answered ticket with its filters, and never sees a context id
		ticketMvc.perform(get(base(context) + "/tickets").param("type", "APPROVE_ACTION").param("status", "ANSWERED")
				.param("answer", "APPROVED,APPROVED_WITH_LIMITS")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1)).andExpect(jsonPath("$.content[0].answer").value("APPROVED_WITH_LIMITS"))
				.andExpect(jsonPath("$.content[0].answerText").value("only invoice 4"))
				.andExpect(jsonPath("$.content[0].raisedBy").value("HUNTER"))
				.andExpect(jsonPath("$.content[0].contextId").doesNotExist());
		ticketMvc.perform(get(base(context) + "/tickets").param("answer", "REJECTED"))
				.andExpect(jsonPath("$.content.length()").value(0));
		ticketMvc.perform(get(base(context) + "/tickets/" + ticketId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ANSWERED"));

		// another context cannot reach it
		ticketMvc.perform(get(base(otherContext) + "/tickets/" + ticketId)).andExpect(status().isNotFound());
		ticketMvc.perform(get(base(otherContext) + "/tickets")).andExpect(jsonPath("$.content.length()").value(0));
	}

	@Test
	void aWithdrawnTicketFreesTheParkedHypothesisAndAFieldOfAnotherTypeIsRefused() throws Exception {
		String hypothesisId = create(base(context) + "/hypotheses", "{\"thesis\":\"t\",\"requestIds\":[" + request.getId()
				+ "],\"vulnerabilityIds\":[" + vulnerability.getId() + "],\"actor\":\"HUNTER\"}");
		send(base(context) + "/hypotheses/" + hypothesisId + "/status",
				"{\"status\":\"PARKED\",\"parkReason\":\"WAITING_TICKET\",\"reason\":\"needs a person\",\"actor\":\"HUNTER\"}", 204);
		send(base(context) + "/tickets", "{\"type\":\"QUESTION\",\"description\":\"q\",\"method\":\"GET\",\"actor\":\"HUNTER\"}", 400);
		String ticketId = create(base(context) + "/tickets",
				"{\"type\":\"QUESTION\",\"description\":\"which account?\",\"hypothesisId\":" + hypothesisId + ",\"actor\":\"HUNTER\"}");

		send(base(context) + "/tickets/" + ticketId + "/withdraw", "{\"actor\":\"HUNTER\"}", 204);

		ticketMvc.perform(get(base(context) + "/tickets/" + ticketId)).andExpect(jsonPath("$.status").value("WITHDRAWN"));
		ticketMvc.perform(get(base(context) + "/hypotheses/" + hypothesisId)).andExpect(jsonPath("$.status").value("OPEN"));
	}

}
