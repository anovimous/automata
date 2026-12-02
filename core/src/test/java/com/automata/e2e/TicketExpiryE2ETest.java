package com.automata.e2e;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextHypothesisController;
import com.automata.agentcontext.AgentContextItem;
import com.automata.agentcontext.AgentContextService;
import com.automata.agentcontext.AgentContextTicketController;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.agentcontext.common.enums.RepresentativeStrategy;
import com.automata.host.Host;
import com.automata.hypothesis.HypothesisService;
import com.automata.integration.Fixtures;
import com.automata.integration.RepositoryIntegrationTest;
import com.automata.job.service.HttpJobQueryService;
import com.automata.loginguide.LoginGuideService;
import com.automata.program.Program;
import com.automata.request.Request;
import com.automata.request.common.enums.Method;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;
import com.automata.ticket.TicketController;
import com.automata.ticket.TicketExpirer;
import com.automata.ticket.TicketService;
import com.automata.vulnerability.Vulnerability;

/**
 * The expiry of a ticket: the context has a ticket expiry time, so a ticket raised through the real route gets an
 * expiry date; the service expires it with a later clock, and its hypothesis is abandoned. The expirer runs in a
 * transaction of its own, so this test commits its data and truncates it afterwards.
 */
@RepositoryIntegrationTest
@Import({ AgentContextTicketController.class, AgentContextHypothesisController.class, TicketController.class,
		TicketService.class, TicketExpirer.class, HypothesisService.class, AgentContextService.class, TenantService.class,
		LoginGuideService.class })
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicketExpiryE2ETest {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	TestEntityManager em;

	@Autowired
	PlatformTransactionManager txManager;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TicketService ticketService;

	@Autowired
	AgentContextTicketController agentTicketController;

	@Autowired
	AgentContextHypothesisController agentHypothesisController;

	@Autowired
	TicketController humanTicketController;

	MockMvc ticketMvc;

	AgentContext context;

	Long requestId;

	Long vulnerabilityId;

	@BeforeEach
	void setUpExpiry() {
		ticketMvc = Mvc.standalone(agentTicketController, agentHypothesisController, humanTicketController).build();
		new TransactionTemplate(txManager).executeWithoutResult(status -> {
			Fixtures fx = new Fixtures(em);
			Program program = fx.program("Acme");
			Host host = fx.host(program, "api.example.com");
			Request request = fx.request(host, Method.GET, "/api/users/1@INT");
			vulnerabilityId = fx.vulnerability("IDOR", null).getId();
			context = fx.persist(AgentContext.builder().host(host).name("ctx").maxRate(5).defaultJobRate(5)
					.representativeStrategy(RepresentativeStrategy.LATEST).ticketExpiryTime(1).build());
			fx.persist(AgentContextItem.builder().context(context).itemType(AgentContextItemType.REQUEST).request(request).build());
			requestId = request.getId();
		});
	}

	@AfterEach
	void cleanUp() {
		jdbc.execute("TRUNCATE TABLE program, vulnerability CASCADE");
	}

	private String base() {
		return "/api/agent-contexts/uuid/" + context.getUuid();
	}

	private String create(String url, String body) throws Exception {
		String location = ticketMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
		return location.substring(location.lastIndexOf('/') + 1);
	}

	// the application opens a session for each request (open-in-view); the standalone MockMvc does not, so a phase is one transaction
	private void inTx(ThrowingRunnable work) {
		new TransactionTemplate(txManager).executeWithoutResult(status -> {
			try {
				work.run();
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private interface ThrowingRunnable {
		void run() throws Exception;
	}

	@Test
	void aDueTicketIsExpiredAndItsHypothesisIsAbandonedWhileACredentialTicketNeverExpires() throws Exception {
		String[] ids = new String[3];
		inTx(() -> {
			ids[0] = create(base() + "/hypotheses", "{\"thesis\":\"t\",\"requestIds\":[" + requestId + "],\"vulnerabilityIds\":["
					+ vulnerabilityId + "],\"actor\":\"HUNTER\"}");
			ticketMvc.perform(post(base() + "/hypotheses/" + ids[0] + "/status").contentType(MediaType.APPLICATION_JSON)
					.content("{\"status\":\"PARKED\",\"parkReason\":\"WAITING_TICKET\",\"reason\":\"waiting\",\"actor\":\"HUNTER\"}"))
					.andExpect(status().isNoContent());
			ids[1] = create(base() + "/tickets", "{\"type\":\"APPROVE_ACTION\",\"description\":\"d\",\"method\":\"GET\","
					+ "\"path\":\"/api/x\",\"hypothesisId\":" + ids[0] + ",\"actor\":\"HUNTER\"}");
			ids[2] = create(base() + "/tickets", "{\"type\":\"CREDENTIAL\",\"description\":\"need a login\",\"actor\":\"LOGIN_AGENT\"}");
		});
		String hypothesisId = ids[0];
		String expiring = ids[1];
		String credential = ids[2];

		inTx(() -> {
			ticketMvc.perform(get(base() + "/tickets/" + expiring)).andExpect(jsonPath("$.expiresAt").isNotEmpty());
			ticketMvc.perform(get(base() + "/tickets/" + credential)).andExpect(jsonPath("$.expiresAt").isEmpty());
		});

		// nothing is due now
		assertEquals(0, ticketService.expireDueTickets(Instant.now()));
		inTx(() -> ticketMvc.perform(get(base() + "/tickets/" + expiring)).andExpect(jsonPath("$.status").value("WAITING")));

		// two hours later the ticket is due, the credential ticket is not
		assertEquals(1, ticketService.expireDueTickets(Instant.now().plus(2, ChronoUnit.HOURS)));

		inTx(() -> {
			ticketMvc.perform(get(base() + "/tickets/" + expiring)).andExpect(jsonPath("$.status").value("EXPIRED"));
			ticketMvc.perform(get(base() + "/tickets/" + credential)).andExpect(jsonPath("$.status").value("WAITING"));
			ticketMvc.perform(get(base() + "/hypotheses/" + hypothesisId)).andExpect(jsonPath("$.status").value("ABANDONED"));
		});

		// an expired ticket cannot be answered (a refusal marks a surrounding transaction rollback-only, so no transaction here)
		ticketMvc.perform(post("/api/tickets/" + expiring + "/answer").contentType(MediaType.APPLICATION_JSON)
				.content("{\"answer\":\"APPROVED\"}")).andExpect(status().isConflict());
	}

}
