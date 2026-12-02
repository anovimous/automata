package com.automata.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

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
import com.automata.job.domain.model.NarrowHttpJob;
import com.automata.job.domain.model.embedded.HttpJobGenericDetails;
import com.automata.job.domain.model.embedded.TargetSelector;
import com.automata.job.domain.model.enums.HttpJobScope;
import com.automata.job.domain.model.enums.SelectorType;
import com.automata.job.domain.valueobject.JobDetailsFileContainer;
import com.automata.job.service.HttpJobQueryService;
import com.automata.job.service.JobDetailsService;
import com.automata.routine.Routine;
import com.automata.tenant.Tenant;
import com.automata.tenant.TenantController;
import com.automata.tenant.TenantService;
import com.automata.testsupport.Mvc;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * The credentials and the session of a tenant through the real routes and the real database: the human writes
 * and reads them, the agent of a context reads the session (never the credentials, which have a route of their
 * own) and writes a session, and the job details file the worker reads carries the same session in the shape of
 * the worker contract.
 */
@RequestE2E
@Import({ TenantController.class, TenantService.class, AgentContextService.class, AgentContextReadController.class,
		com.automata.loginguide.LoginGuideService.class,
		JobDetailsService.class })
class TenantSessionE2ETest extends RequestE2ETestBase {

	@MockitoBean
	HttpJobQueryService jobQueryService;

	@Autowired
	TenantController tenantController;

	@Autowired
	AgentContextReadController readController;

	@Autowired
	JobDetailsService detailsService;

	MockMvc tenantMvc;

	Tenant tenant;

	AgentContext context;

	@BeforeEach
	void setUpTenantSession() {
		tenantMvc = Mvc.standalone(tenantController, readController).build();
		tenant = fx.tenant(host, "alice");
		context = AgentContext.builder().host(host).name("ctx").maxRate(5).defaultJobRate(5)
				.representativeStrategy(RepresentativeStrategy.LATEST).build();
		context.getTenants().add(tenant);
		fx.persist(context);
		fx.clear();
	}

	private String contextBase() {
		return "/api/agent-contexts/uuid/" + context.getUuid();
	}

	private void putSession(String url, String body) throws Exception {
		tenantMvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
	}

	@Test
	void theHumanWritesBothAndReadsThemBackWhileTheListShowsNeither() throws Exception {
		putSession("/api/tenants/" + tenant.getId() + "/credentials", "{\"password\":\"secret\",\"totpSeed\":\"seed\"}");
		putSession("/api/tenants/" + tenant.getId() + "/session",
				"{\"headers\":[{\"key\":\"Authorization\",\"value\":\"Bearer a\"}],\"lifeTimeInSeconds\":\"2026-10-20T10:00:00Z\","
						+ "\"populatedAt\":\"2026-10-20T09:00:00Z\"}");
		em.flush();
		fx.clear();

		tenantMvc.perform(get("/api/tenants/" + tenant.getId())).andExpect(status().isOk())
				.andExpect(jsonPath("$.credentials.password").value("secret"))
				.andExpect(jsonPath("$.credentials.totpSeed").value("seed"))
				.andExpect(jsonPath("$.session.headers[0].value").value("Bearer a"))
				.andExpect(jsonPath("$.session.cookies").isEmpty());
		tenantMvc.perform(get("/api/tenants").param("hostId", host.getId().toString())).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].credentials").doesNotExist())
				.andExpect(jsonPath("$.content[0].session").doesNotExist());
	}

	@Test
	void theAgentReadsTheSessionInTheTenantsListAndTheCredentialsOnTheirOwnRoute() throws Exception {
		putSession("/api/tenants/" + tenant.getId() + "/credentials", "{\"password\":\"secret\"}");
		putSession("/api/tenants/" + tenant.getId() + "/session",
				"{\"cookies\":[{\"key\":\"s\",\"value\":\"v\"}],\"populatedAt\":\"2026-10-20T09:00:00Z\"}");
		em.flush();
		fx.clear();

		String tenants = tenantMvc.perform(get(contextBase() + "/tenants")).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].tenantId").value(tenant.getId().intValue()))
				.andExpect(jsonPath("$[0].session.cookies[0].key").value("s")).andExpect(jsonPath("$[0].credentials").doesNotExist())
				.andReturn().getResponse().getContentAsString();
		assertEquals(false, tenants.contains("secret"));

		tenantMvc.perform(get(contextBase() + "/tenants/" + tenant.getId() + "/credentials")).andExpect(status().isOk())
				.andExpect(jsonPath("$.password").value("secret"));
	}

	@Test
	void theAgentWritesTheSessionOfATenantOfItsContextAndTheHumanSeesIt() throws Exception {
		putSession(contextBase() + "/tenants/" + tenant.getId() + "/session",
				"{\"queryParameters\":[{\"key\":\"token\",\"value\":\"t1\"}],\"lifeTimeInSeconds\":\"2026-10-20T10:00:00Z\","
						+ "\"populatedAt\":\"2026-10-20T09:00:00Z\"}");
		em.flush();
		fx.clear();

		tenantMvc.perform(get("/api/tenants/" + tenant.getId())).andExpect(jsonPath("$.session.queryParameters[0].value").value("t1"));
	}

	@Test
	void aTenantOutsideTheContextAnswers404OnBothAgentRoutes() throws Exception {
		Tenant other = fx.tenant(host, "bob");
		fx.clear();

		tenantMvc.perform(get(contextBase() + "/tenants/" + other.getId() + "/credentials")).andExpect(status().isNotFound());
		tenantMvc.perform(put(contextBase() + "/tenants/" + other.getId() + "/session").contentType(MediaType.APPLICATION_JSON)
				.content("{\"cookies\":[{\"key\":\"s\",\"value\":\"v\"}],\"populatedAt\":\"2026-10-20T09:00:00Z\"}"))
				.andExpect(status().isNotFound());
	}

	@Test
	void theCredentialsOfATenantWithoutThemAnswer404() throws Exception {
		tenantMvc.perform(get(contextBase() + "/tenants/" + tenant.getId() + "/credentials")).andExpect(status().isNotFound());
	}

	@Test
	void theDetailsFileCarriesTheSessionInTheShapeOfTheWorkerContract() throws Exception {
		putSession("/api/tenants/" + tenant.getId() + "/session",
				"{\"headers\":[{\"key\":\"Authorization\",\"value\":\"Bearer token\"}],\"cookies\":[{\"key\":\"session\",\"value\":\"abc\"}],"
						+ "\"lifeTimeInSeconds\":\"2026-10-20T10:00:00Z\",\"populatedAt\":\"2026-10-20T09:00:00Z\"}");
		em.flush();
		fx.clear();

		Routine routine = fx.routine("fuzz");
		NarrowHttpJob job = new NarrowHttpJob();
		job.setRoutine(routine);
		job.setGenericDetails(HttpJobGenericDetails.builder().httpJobScope(HttpJobScope.NARROW)
				.targetSelector(new TargetSelector(SelectorType.SINGLE_REQUEST, null)).rate(5).build());
		job.setTenant(em.find(Tenant.class, tenant.getId()));

		JobDetailsFileContainer container = detailsService.createJobDetailsContainer(job);
		JsonNode written = om.copy().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).valueToTree(container).get("auth");

		JsonNode expected = om.readTree(Files.readString(Path.of("src/test/resources/contract/details-file.json"))).get("auth");
		// the contract sample has the same two times and the same lists, except an empty query parameter list
		assertEquals(expected.get("lifeTimeInSeconds"), written.get("lifeTimeInSeconds"));
		assertEquals(expected.get("populatedAt"), written.get("populatedAt"));
		assertEquals(expected.get("data"), written.get("data"));
		assertEquals(Instant.parse("2026-10-20T09:00:00Z"), Instant.parse(written.get("populatedAt").asText()));
	}

}
