package com.automata.agentcontext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.automata.GlobalExceptionHandler;
import com.automata.agentcontext.common.dto.ResolvedTarget;
import com.automata.agentcontext.common.enums.AgentContextItemType;
import com.automata.common.dto.BodyMetadata;
import com.automata.common.dto.BodyStorage;
import com.automata.common.dto.RawHttpMessage;
import com.automata.job.domain.model.enums.HttpJobScope;
import com.automata.job.domain.model.enums.JobCreator;
import com.automata.job.domain.model.enums.JobOrigin;
import com.automata.job.domain.model.enums.JobState;
import com.automata.job.domain.valueobject.HttpJobFullDetailsInternalDto;
import com.automata.job.domain.valueobject.JobResultFile;
import com.automata.job.domain.valueobject.RequestJobSummaryInternalDto;
import com.automata.job.service.HttpJobQueryService;
import com.automata.request.RequestService;
import com.automata.routine.common.enums.ResultContentType;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import io.awspring.cloud.s3.S3Resource;
import com.automata.request.common.dto.RequestMetadataResponse;
import com.automata.response.Response;
import com.automata.response.ResponseMetadataDto;
import com.automata.response.ResponseService;
import com.automata.storage.StoredBody;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class AgentContextReadControllerTest {

	private static final UUID UUID_OF_CONTEXT = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final String BASE = "/api/agent-contexts/uuid/" + UUID_OF_CONTEXT;

	@Mock
	private AgentContextService contextService;
	@Mock
	private RequestService requestService;
	@Mock
	private ResponseService responseService;
	@Mock
	private HttpJobQueryService jobQueryService;

	@InjectMocks
	private AgentContextReadController controller;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler())
				.setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver()).build();
	}

	private void requestNotInContext(Long requestId) {
		doThrow(new EntityNotFoundException("Request not found")).when(contextService)
				.requireRequestInContext(UUID_OF_CONTEXT, requestId);
	}

	private Response responseOf(Long id) {
		Response response = new Response();
		response.setId(id);
		return response;
	}

	// resolved-requests

	@Test
	void resolvedRequests_listsTheTargetsOfTheContext() throws Exception {
		when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenReturn(AgentContext.builder().id(1L).build());
		when(contextService.resolveContextTargets(1L)).thenReturn(List.of(ResolvedTarget.builder().requestId(7L)
				.automataJobEligible(true).sourceItemType(AgentContextItemType.REQUEST).build()));

		mvc.perform(get(BASE + "/resolved-requests")).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].requestId").value(7));
	}

	@Test
	void resolvedRequests_unknownContext_is404() throws Exception {
		when(contextService.getContextByUuid(UUID_OF_CONTEXT))
				.thenThrow(new EntityNotFoundException("AgentContext not found"));

		mvc.perform(get(BASE + "/resolved-requests")).andExpect(status().isNotFound());
	}

	// requests listing

	@Test
	void requests_listsTheReadableRequestsOfTheContext() throws Exception {
		org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(0, 20);
		when(contextService.getContextRequests(UUID_OF_CONTEXT, null, pageable))
				.thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(
						com.automata.agentcontext.common.dto.ContextRequestSummary.builder().requestId(7L)
								.method(com.automata.request.common.enums.Method.GET).computatedPath("/a")
								.equalitySetId(30L).resolvedTarget(false).automataJobEligible(true).build()),
						pageable, 1));

		mvc.perform(get(BASE + "/requests")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].requestId").value(7))
				.andExpect(jsonPath("$.content[0].equalitySetId").value(30))
				.andExpect(jsonPath("$.content[0].resolvedTarget").value(false))
				.andExpect(jsonPath("$.totalElements").value(1));
	}

	@Test
	void requests_passesTheEqualitySetFilter() throws Exception {
		org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(0, 20);
		when(contextService.getContextRequests(UUID_OF_CONTEXT, 30L, pageable))
				.thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(), pageable, 0));

		mvc.perform(get(BASE + "/requests").param("equalitySetId", "30")).andExpect(status().isOk());

		verify(contextService).getContextRequests(UUID_OF_CONTEXT, 30L, pageable);
	}

	@Test
	void requests_capsThePageSizeAt100() throws Exception {
		org.springframework.data.domain.Pageable capped = org.springframework.data.domain.PageRequest.of(2, 100);
		when(contextService.getContextRequests(UUID_OF_CONTEXT, null, capped))
				.thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(), capped, 0));

		mvc.perform(get(BASE + "/requests").param("page", "2").param("size", "500")).andExpect(status().isOk());

		verify(contextService).getContextRequests(UUID_OF_CONTEXT, null, capped);
	}

	@Test
	void requests_setOutsideTheContext_is404() throws Exception {
		when(contextService.getContextRequests(any(), eq(31L), any()))
				.thenThrow(new EntityNotFoundException("Equality set not found"));

		mvc.perform(get(BASE + "/requests").param("equalitySetId", "31")).andExpect(status().isNotFound());
	}

	// request routes

	@Test
	void requestMetadata_inContext_isServed() throws Exception {
		when(requestService.getRequestMetadata(7L)).thenReturn(RequestMetadataResponse.builder().requestId(7L)
				.body(new BodyMetadata(BodyStorage.NONE, null, null, 0)).build());

		mvc.perform(get(BASE + "/requests/7/metadata")).andExpect(status().isOk())
				.andExpect(jsonPath("$.requestId").value(7));
	}

	@Test
	void requestMetadata_outsideTheContext_is404_andReadsNothing() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/metadata")).andExpect(status().isNotFound());

		verifyNoInteractions(requestService);
	}

	@Test
	void rawRequest_inContext_carriesTheResponseId() throws Exception {
		when(requestService.getRawRequest(7L)).thenReturn(new RawHttpMessage("aA==", "Yg==", false));
		when(responseService.getResponseOfRequest(7L)).thenReturn(responseOf(8L));

		mvc.perform(get(BASE + "/requests/7/raw")).andExpect(status().isOk())
				.andExpect(jsonPath("$.rawHeadBase64").value("aA==")).andExpect(jsonPath("$.responseId").value(8));
	}

	@Test
	void rawRequest_withoutAResponse_hasNoResponseId() throws Exception {
		when(requestService.getRawRequest(7L)).thenReturn(new RawHttpMessage("aA==", null, true));
		when(responseService.getResponseOfRequest(7L)).thenReturn(null);

		mvc.perform(get(BASE + "/requests/7/raw")).andExpect(status().isOk())
				.andExpect(jsonPath("$.responseId").doesNotExist());
	}

	@Test
	void rawRequest_outsideTheContext_is404_andReadsNothing() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/raw")).andExpect(status().isNotFound());

		verifyNoInteractions(requestService, responseService);
	}

	@Test
	void requestBody_inContext_isStreamed() throws Exception {
		byte[] body = { 1, 2, 3 };
		when(requestService.getRequestBody(7L))
				.thenReturn(new StoredBody(new ByteArrayInputStream(body), "image/png", 3));

		mvc.perform(get(BASE + "/requests/7/body/stream")).andExpect(status().isOk())
				.andExpect(header().string("Content-Type", "image/png")).andExpect(content().bytes(body));
	}

	@Test
	void requestBody_outsideTheContext_is404_andReadsNothing() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/body/stream")).andExpect(status().isNotFound());

		verifyNoInteractions(requestService);
	}

	// response routes

	@Test
	void responseMetadata_isReadThroughTheRequest() throws Exception {
		when(responseService.getResponseOfRequest(7L)).thenReturn(responseOf(8L));
		when(responseService.getResponseMetadata(8L)).thenReturn(ResponseMetadataDto.builder().responseId(8L)
				.requestId(7L).statusCode(200).body(new BodyMetadata(BodyStorage.NONE, null, null, 0)).build());

		mvc.perform(get(BASE + "/requests/7/response/metadata")).andExpect(status().isOk())
				.andExpect(jsonPath("$.responseId").value(8)).andExpect(jsonPath("$.statusCode").value(200));
	}

	@Test
	void responseMetadata_ofARequestOutsideTheContext_is404_andReadsNothing() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/response/metadata")).andExpect(status().isNotFound());

		verifyNoInteractions(responseService);
	}

	@Test
	void responseMetadata_requestWithoutAResponse_is404() throws Exception {
		when(responseService.getResponseOfRequest(7L)).thenReturn(null);

		mvc.perform(get(BASE + "/requests/7/response/metadata")).andExpect(status().isNotFound());

		verify(responseService, never()).getResponseMetadata(any());
	}

	@Test
	void rawResponse_isReadThroughTheRequest() throws Exception {
		when(responseService.getResponseOfRequest(7L)).thenReturn(responseOf(8L));
		when(responseService.getRawResponse(8L)).thenReturn(new RawHttpMessage("aA==", null, true));

		mvc.perform(get(BASE + "/requests/7/response/raw")).andExpect(status().isOk())
				.andExpect(jsonPath("$.rawHeadBase64").value("aA=="))
				.andExpect(jsonPath("$.rawBodyBase64").doesNotExist())
				.andExpect(jsonPath("$.bodyStoredAsFile").value(true));
	}

	@Test
	void rawResponse_ofARequestOutsideTheContext_is404_andReadsNothing() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/response/raw")).andExpect(status().isNotFound());

		verifyNoInteractions(responseService);
	}

	@Test
	void rawResponse_requestWithoutAResponse_is404() throws Exception {
		when(responseService.getResponseOfRequest(7L)).thenReturn(null);

		mvc.perform(get(BASE + "/requests/7/response/raw")).andExpect(status().isNotFound());
	}

	@Test
	void responseBody_isStreamedThroughTheRequest() throws Exception {
		byte[] body = "alert(1)".getBytes();
		when(responseService.getResponseOfRequest(7L)).thenReturn(responseOf(8L));
		when(responseService.getResponseBody(8L))
				.thenReturn(new StoredBody(new ByteArrayInputStream(body), "text/javascript", body.length));

		mvc.perform(get(BASE + "/requests/7/response/body/stream")).andExpect(status().isOk())
				.andExpect(header().string("Content-Type", "text/javascript")).andExpect(content().bytes(body));
	}

	@Test
	void responseBody_ofARequestOutsideTheContext_is404_andReadsNothing() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/response/body/stream")).andExpect(status().isNotFound());

		verifyNoInteractions(responseService);
	}

	@Test
	void responseBody_requestWithoutAResponse_is404() throws Exception {
		when(responseService.getResponseOfRequest(7L)).thenReturn(null);

		mvc.perform(get(BASE + "/requests/7/response/body/stream")).andExpect(status().isNotFound());
	}

	// tenants

	@Test
	void tenants_listsTheTenantsWithTheirRequestsAndSessionAndNeverTheCredentials() throws Exception {
		when(contextService.getContextTenants(UUID_OF_CONTEXT)).thenReturn(List.of(
				com.automata.agentcontext.common.dto.AgentContextTenantResponse.builder().tenantId(4L).name("alice")
						.email("a@a.com")
						.session(com.automata.tenant.TenantSession.builder()
								.headers(List.of(new com.automata.tenant.AuthNameValuePair("Authorization", "Bearer a")))
								.populatedAt(java.time.Instant.parse("2026-10-20T09:00:00Z")).build())
						.requestIds(List.of(10L, 12L)).build()));

		mvc.perform(get(BASE + "/tenants")).andExpect(status().isOk()).andExpect(jsonPath("$[0].tenantId").value(4))
				.andExpect(jsonPath("$[0].name").value("alice"))
				.andExpect(jsonPath("$[0].session.headers[0].key").value("Authorization"))
				.andExpect(jsonPath("$[0].authData").doesNotExist())
				.andExpect(jsonPath("$[0].credentials").doesNotExist())
				.andExpect(jsonPath("$[0].requestIds[1]").value(12));
	}

	@Test
	void tenantCredentials_areTheOnesOfThatTenant() throws Exception {
		when(contextService.getContextTenantCredentials(UUID_OF_CONTEXT, 4L))
				.thenReturn(new com.automata.tenant.TenantCredentials("secret", "seed"));

		mvc.perform(get(BASE + "/tenants/4/credentials")).andExpect(status().isOk())
				.andExpect(jsonPath("$.password").value("secret")).andExpect(jsonPath("$.totpSeed").value("seed"));
	}

	@Test
	void tenantCredentials_ofATenantOutsideTheContextOrWithoutThem_is404() throws Exception {
		when(contextService.getContextTenantCredentials(UUID_OF_CONTEXT, 9L))
				.thenThrow(new EntityNotFoundException("Tenant not found"));
		when(contextService.getContextTenantCredentials(UUID_OF_CONTEXT, 5L))
				.thenThrow(new EntityNotFoundException("Credentials not found"));

		mvc.perform(get(BASE + "/tenants/9/credentials")).andExpect(status().isNotFound());
		mvc.perform(get(BASE + "/tenants/5/credentials")).andExpect(status().isNotFound())
				.andExpect(content().string("Credentials not found"));
	}

	@Test
	void putTenantSession_replacesTheSessionOfATenantOfTheContext() throws Exception {
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(BASE + "/tenants/4/session")
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.content("{\"cookies\":[{\"key\":\"s\",\"value\":\"v\"}],\"populatedAt\":\"2026-10-20T09:00:00Z\"}"))
				.andExpect(status().isNoContent());

		org.mockito.ArgumentCaptor<com.automata.tenant.TenantSession> session = org.mockito.ArgumentCaptor
				.forClass(com.automata.tenant.TenantSession.class);
		verify(contextService).setContextTenantSession(eq(UUID_OF_CONTEXT), eq(4L), session.capture());
		org.junit.jupiter.api.Assertions.assertEquals("s", session.getValue().getCookies().get(0).getKey());
		org.junit.jupiter.api.Assertions.assertTrue(session.getValue().getHeaders().isEmpty());
	}

	@Test
	void putTenantSession_withoutPopulatedAt_is400_andReachesNothing() throws Exception {
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(BASE + "/tenants/4/session")
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());

		verify(contextService, never()).setContextTenantSession(any(), any(), any());
	}

	@Test
	void putTenantSession_ofATenantOutsideTheContext_is404() throws Exception {
		doThrow(new EntityNotFoundException("Tenant not found")).when(contextService)
				.setContextTenantSession(eq(UUID_OF_CONTEXT), eq(9L), any());

		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(BASE + "/tenants/9/session")
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.content("{\"populatedAt\":\"2026-10-20T09:00:00Z\"}")).andExpect(status().isNotFound());
	}

	@Test
	void tenants_unknownContext_is404() throws Exception {
		when(contextService.getContextTenants(UUID_OF_CONTEXT))
				.thenThrow(new EntityNotFoundException("AgentContext not found"));

		mvc.perform(get(BASE + "/tenants")).andExpect(status().isNotFound());
	}

	// login guide

	@Test
	void loginGuide_isTheThreeFieldsOfTheGuideOfTheContextsHostWithoutIds() throws Exception {
		when(contextService.getContextLoginGuide(UUID_OF_CONTEXT))
				.thenReturn(com.automata.loginguide.LoginGuide.builder().id(3L).host(com.automata.host.Host.of(8L))
						.loginUrl("https://x.test/login").loginInstructions("POST the form")
						.sessionCheckUrl("https://x.test/me").build());

		mvc.perform(get(BASE + "/login-guide")).andExpect(status().isOk())
				.andExpect(jsonPath("$.loginUrl").value("https://x.test/login"))
				.andExpect(jsonPath("$.loginInstructions").value("POST the form"))
				.andExpect(jsonPath("$.sessionCheckUrl").value("https://x.test/me"))
				.andExpect(jsonPath("$.id").doesNotExist()).andExpect(jsonPath("$.hostId").doesNotExist());
	}

	@Test
	void loginGuide_ofAHostWithoutGuide_is404() throws Exception {
		when(contextService.getContextLoginGuide(UUID_OF_CONTEXT))
				.thenThrow(new EntityNotFoundException("Login guide not found"));

		mvc.perform(get(BASE + "/login-guide")).andExpect(status().isNotFound());
	}

	// host

	@Test
	void host_isTheHostOfTheContext() throws Exception {
		com.automata.host.Host host = com.automata.host.Host.of(3L);
		host.setHost("api.example.com");
		host.setDescription("main api");
		host.setTechnologies(List.of("nginx", "spring"));
		host.setNotes("rate limited");
		com.automata.program.Program program = new com.automata.program.Program();
		program.setId(2L);
		host.setProgram(program);
		when(contextService.getContextHost(UUID_OF_CONTEXT)).thenReturn(host);

		mvc.perform(get(BASE + "/host")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(3))
				.andExpect(jsonPath("$.host").value("api.example.com"))
				.andExpect(jsonPath("$.programId").value(2)).andExpect(jsonPath("$.description").value("main api"))
				.andExpect(jsonPath("$.technologies[1]").value("spring"))
				.andExpect(jsonPath("$.notes").value("rate limited"));
	}

	// request jobs

	@Test
	void requestJobs_listsTheJobsWithTheirOriginOnly() throws Exception {
		when(jobQueryService.getJobsOfRequest(eq(UUID_OF_CONTEXT), eq(7L), any(), any()))
				.thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(new RequestJobSummaryInternalDto(4L,
						java.time.Instant.EPOCH, HttpJobScope.NARROW, JobState.FINISHED, 1, 10, "fuzz", true,
						true, false, JobOrigin.OTHER_CONTEXT, null))));

		mvc.perform(get(BASE + "/requests/7/jobs")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(4))
				.andExpect(jsonPath("$.content[0].origin").value("OTHER_CONTEXT"))
				.andExpect(content().string(not(containsString("agentContext"))));
		verify(contextService).requireRequestInContext(UUID_OF_CONTEXT, 7L);
	}

	@Test
	void requestJobs_requestNotInContext_is404() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/jobs")).andExpect(status().isNotFound());
		verifyNoInteractions(jobQueryService);
	}

	@Test
	void requestJob_isReadWithItsCustomConfigAndOriginButNotTheContext() throws Exception {
		UUID owner = UUID.randomUUID();
		when(jobQueryService.getJobFullDetails(4L)).thenReturn(new HttpJobFullDetailsInternalDto(4L,
				HttpJobScope.NARROW, JobState.FINISHED, null, null, 1, 10, null, null,
				JsonNodeFactory.instance.objectNode().put("flags", "-x"), 1L, "program", 7L, "fuzz", null, null, null,
				null, null, null, JobCreator.AI, true, owner, null));

		mvc.perform(get(BASE + "/requests/7/jobs/4")).andExpect(status().isOk())
				.andExpect(jsonPath("$.jobId").value(4)).andExpect(jsonPath("$.origin").value("OTHER_CONTEXT"))
				.andExpect(jsonPath("$.customConfig.flags").value("-x"))
				.andExpect(content().string(not(containsString(owner.toString()))));
		verify(jobQueryService).getJobOfRequest(7L, 4L);
	}

	@Test
	void requestJob_jobThatDidNotTargetTheRequest_is404() throws Exception {
		when(jobQueryService.getJobOfRequest(7L, 4L)).thenThrow(new EntityNotFoundException("Job not found"));

		mvc.perform(get(BASE + "/requests/7/jobs/4")).andExpect(status().isNotFound());
		verify(jobQueryService, never()).getJobFullDetails(any());
	}

	@Test
	void requestJob_requestNotInContext_is404() throws Exception {
		requestNotInContext(7L);

		mvc.perform(get(BASE + "/requests/7/jobs/4")).andExpect(status().isNotFound());
		verifyNoInteractions(jobQueryService);
	}

	@Test
	void requestJobResult_streamsTheResult() throws Exception {
		S3Resource resource = mock(S3Resource.class);
		when(resource.getInputStream()).thenReturn(new ByteArrayInputStream("{}".getBytes()));
		when(resource.contentLength()).thenReturn(2L);
		when(jobQueryService.getJobResult(4L)).thenReturn(new JobResultFile(resource, ResultContentType.JSON));

		var result = mvc.perform(get(BASE + "/requests/7/jobs/4/result")).andExpect(request().asyncStarted())
				.andReturn();
		mvc.perform(asyncDispatch(result)).andExpect(status().isOk()).andExpect(content().string("{}"));
		verify(jobQueryService).getJobOfRequest(7L, 4L);
	}

	@Test
	void requestJobResult_jobThatDidNotTargetTheRequest_is404() throws Exception {
		when(jobQueryService.getJobOfRequest(7L, 4L)).thenThrow(new EntityNotFoundException("Job not found"));

		mvc.perform(get(BASE + "/requests/7/jobs/4/result")).andExpect(status().isNotFound());
		verify(jobQueryService, never()).getJobResult(any());
	}

	@Test
	void host_unknownContext_is404() throws Exception {
		when(contextService.getContextHost(UUID_OF_CONTEXT))
				.thenThrow(new EntityNotFoundException("AgentContext not found"));

		mvc.perform(get(BASE + "/host")).andExpect(status().isNotFound());
	}

}
