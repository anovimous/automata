package com.automata.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.host.Host;
import com.automata.testsupport.Mvc;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class TenantControllerTest {

	@Mock
	TenantService tenantService;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new TenantController(tenantService)).build();
	}

	private static Tenant tenant(long id) {
		return Tenant.builder().id(id).name("alice").email("a@x.test").creationDate(LocalDate.of(2026, 1, 1)).host(Host.of(7L))
				.build();
	}

	@Test
	void getReturnsTheTenantWithItsHostId() throws Exception {
		when(tenantService.getTenantById(2L)).thenReturn(tenant(2));

		mvc.perform(get("/api/tenants/2")).andExpect(status().isOk()).andExpect(jsonPath("$.hostId").value(7))
				.andExpect(jsonPath("$.email").value("a@x.test"));
	}

	@Test
	void getOfUnknownTenantAnswers404() throws Exception {
		when(tenantService.getTenantById(9L)).thenThrow(new EntityNotFoundException("Tenant not found"));

		mvc.perform(get("/api/tenants/9")).andExpect(status().isNotFound());
	}

	@Test
	void listNeedsTheHostId() throws Exception {
		when(tenantService.getHostTenantsPage(eq(7L), any())).thenReturn(new PageImpl<>(List.of(tenant(1))));

		mvc.perform(get("/api/tenants").param("hostId", "7")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].name").value("alice"));
	}

	@Test
	void createAnswers201WithLocationAndPassesTheHostId() throws Exception {
		when(tenantService.createTenant(any(), eq(7L))).thenReturn(tenant(5));

		mvc.perform(post("/api/tenants").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"alice\",\"email\":\"a@x.test\",\"hostId\":7}")).andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/tenants/5"));

		ArgumentCaptor<Tenant> created = ArgumentCaptor.forClass(Tenant.class);
		verify(tenantService).createTenant(created.capture(), eq(7L));
		assertEquals("alice", created.getValue().getName());
	}

	@Test
	void createOnUnknownHostAnswers404() throws Exception {
		when(tenantService.createTenant(any(), eq(9L))).thenThrow(new EntityNotFoundException("Host not found"));

		mvc.perform(post("/api/tenants").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"alice\",\"email\":\"a@x.test\",\"hostId\":9}")).andExpect(status().isNotFound());
	}

	@Test
	void patchWithOnlyANameLeavesTheEmailEmpty() throws Exception {
		mvc.perform(patch("/api/tenants/2").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"alicia\"}"))
				.andExpect(status().isNoContent());

		ArgumentCaptor<TenantPatchRequest> request = ArgumentCaptor.forClass(TenantPatchRequest.class);
		verify(tenantService).patchTenant(eq(2L), request.capture());
		assertEquals("alicia", request.getValue().name().orElseThrow());
		assertTrue(request.getValue().email().isEmpty());
	}

	@Test
	void patchWithAnEmptyBodyIsAccepted() throws Exception {
		mvc.perform(patch("/api/tenants/2").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isNoContent());

		ArgumentCaptor<TenantPatchRequest> request = ArgumentCaptor.forClass(TenantPatchRequest.class);
		verify(tenantService).patchTenant(eq(2L), request.capture());
		assertTrue(request.getValue().name().isEmpty());
	}

	@Test
	void deleteAnswers204() throws Exception {
		mvc.perform(delete("/api/tenants/2")).andExpect(status().isNoContent());

		verify(tenantService).deleteTenant(2L);
	}

	@Test
	void deleteOfATenantInUseAnswers400() throws Exception {
		org.mockito.Mockito.doThrow(new IllegalArgumentException("Tenant can't be deleted if it is associated with any request"))
				.when(tenantService).deleteTenant(2L);

		mvc.perform(delete("/api/tenants/2")).andExpect(status().isBadRequest());
	}

	// ---- credentials and session ----

	@Test
	void getCarriesTheCredentialsAndTheSessionAndTheListNeitherOfThem() throws Exception {
		Tenant tenant = tenant(2);
		tenant.setCredentials(new TenantCredentials("secret", "seed"));
		tenant.setSession(TenantSession.builder().headers(List.of(new AuthNameValuePair("Authorization", "Bearer a")))
				.populatedAt(Instant.parse("2026-10-20T09:00:00Z")).build());
		when(tenantService.getTenantById(2L)).thenReturn(tenant);
		when(tenantService.getHostTenantsPage(eq(7L), any())).thenReturn(new PageImpl<>(List.of(tenant)));

		mvc.perform(get("/api/tenants/2")).andExpect(status().isOk())
				.andExpect(jsonPath("$.credentials.password").value("secret"))
				.andExpect(jsonPath("$.credentials.totpSeed").value("seed"))
				.andExpect(jsonPath("$.session.headers[0].value").value("Bearer a"))
				.andExpect(jsonPath("$.session.populatedAt").exists());

		mvc.perform(get("/api/tenants").param("hostId", "7")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].credentials").doesNotExist())
				.andExpect(jsonPath("$.content[0].session").doesNotExist());
	}

	@Test
	void getOfATenantWithoutThemShowsNull() throws Exception {
		when(tenantService.getTenantById(2L)).thenReturn(tenant(2));

		mvc.perform(get("/api/tenants/2")).andExpect(jsonPath("$.credentials").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.session").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void putCredentialsAnswers204AndPassesThem() throws Exception {
		mvc.perform(put("/api/tenants/2/credentials").contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"secret\",\"totpSeed\":\"seed\"}")).andExpect(status().isNoContent());

		ArgumentCaptor<TenantCredentials> credentials = ArgumentCaptor.forClass(TenantCredentials.class);
		verify(tenantService).setCredentials(eq(2L), credentials.capture());
		assertEquals("secret", credentials.getValue().getPassword());
		assertEquals("seed", credentials.getValue().getTotpSeed());
	}

	@Test
	void putCredentialsWithABlankPasswordAnswers400() throws Exception {
		mvc.perform(put("/api/tenants/2/credentials").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\" \"}"))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(tenantService);
	}

	@Test
	void putCredentialsOfAnUnknownTenantAnswers404() throws Exception {
		org.mockito.Mockito.doThrow(new EntityNotFoundException("Tenant not found")).when(tenantService)
				.setCredentials(eq(9L), any());

		mvc.perform(put("/api/tenants/9/credentials").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"p\"}"))
				.andExpect(status().isNotFound());
	}

	@Test
	void putSessionAnswers204AndPassesItWithTheTimesAsGiven() throws Exception {
		mvc.perform(put("/api/tenants/2/session").contentType(MediaType.APPLICATION_JSON).content(
				"{\"headers\":[{\"key\":\"Authorization\",\"value\":\"Bearer a\"}],\"lifeTimeInSeconds\":\"2026-10-20T10:00:00Z\","
						+ "\"populatedAt\":\"2026-10-20T09:00:00Z\"}"))
				.andExpect(status().isNoContent());

		ArgumentCaptor<TenantSession> session = ArgumentCaptor.forClass(TenantSession.class);
		verify(tenantService).setSession(eq(2L), session.capture());
		assertEquals("Authorization", session.getValue().getHeaders().get(0).getKey());
		assertTrue(session.getValue().getCookies().isEmpty());
		assertEquals(Instant.parse("2026-10-20T10:00:00Z"), session.getValue().getLifeTimeInSeconds());
		assertEquals(Instant.parse("2026-10-20T09:00:00Z"), session.getValue().getPopulatedAt());
	}

	@Test
	void putSessionWithoutPopulatedAtAnswers400() throws Exception {
		mvc.perform(put("/api/tenants/2/session").contentType(MediaType.APPLICATION_JSON)
				.content("{\"headers\":[{\"key\":\"a\",\"value\":\"b\"}]}")).andExpect(status().isBadRequest());

		verifyNoInteractions(tenantService);
	}

	@Test
	void putSessionRefusedByTheServiceAnswers400() throws Exception {
		org.mockito.Mockito.doThrow(new IllegalArgumentException("at least one of headers, cookies and queryParameters must not be empty"))
				.when(tenantService).setSession(eq(2L), any());

		mvc.perform(put("/api/tenants/2/session").contentType(MediaType.APPLICATION_JSON)
				.content("{\"populatedAt\":\"2026-10-20T09:00:00Z\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void putSessionOfAnUnknownTenantAnswers404() throws Exception {
		org.mockito.Mockito.doThrow(new EntityNotFoundException("Tenant not found")).when(tenantService).setSession(eq(9L), any());

		mvc.perform(put("/api/tenants/9/session").contentType(MediaType.APPLICATION_JSON)
				.content("{\"populatedAt\":\"2026-10-20T09:00:00Z\"}")).andExpect(status().isNotFound());
	}

	// A standalone MockMvc answers an unmapped URL with an exception (the application answers 404), so the
	// proof that the old routes are gone is that no handler method of the controller maps them
	@Test
	void theOldAuthenticationRoutesAreGone() {
		for (java.lang.reflect.Method method : TenantController.class.getDeclaredMethods()) {
			String mappings = java.util.Arrays.toString(java.util.Arrays.stream(method.getAnnotations()).map(Object::toString).toArray());
			assertTrue(!mappings.contains("authentication"), method.getName() + " still maps an authentication route");
		}
	}

}
