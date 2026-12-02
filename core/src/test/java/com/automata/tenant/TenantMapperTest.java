package com.automata.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

import com.automata.host.Host;
import com.automata.tenant.TenantDetailedResponseDto;
import com.automata.tenant.common.dto.TenantSummaryResponseDto;

class TenantMapperTest {

	private static Tenant tenant() {
		return Tenant.builder().id(3L).creationDate(LocalDate.of(2026, 3, 4)).name("alice").email("a@x.test")
				.host(Host.of(8L)).build();
	}

	@Test
	void detailedResponseCarriesTheHostId() {
		TenantDetailedResponseDto response = TenantMapper.toDetailedResponse(tenant());

		assertEquals(3L, response.id());
		assertEquals("alice", response.name());
		assertEquals("a@x.test", response.email());
		assertEquals(8L, response.hostId());
		assertEquals(LocalDate.of(2026, 3, 4), response.creationDate());
	}

	@Test
	void summaryResponseHasNoEmailOrHost() {
		TenantSummaryResponseDto response = TenantMapper.toSummaryResponse(tenant());

		assertEquals(new TenantSummaryResponseDto(3L, LocalDate.of(2026, 3, 4), "alice"), response);
	}

	@Test
	void toTenantTakesNameAndEmailButNotTheHost() {
		Tenant tenant = TenantMapper.toTenant(new TenantCreationRequest("bob", "b@x.test", 8L));

		assertEquals("bob", tenant.getName());
		assertEquals("b@x.test", tenant.getEmail());
		assertNull(tenant.getHost());
		assertNull(tenant.getId());
	}

	@Test
	void summaryPageMapsEveryTenant() {
		var page = TenantMapper.toSummaryResponse(new PageImpl<>(List.of(tenant(), tenant())));

		assertEquals(2, page.getContent().size());
	}

	@Test
	void detailedResponseCarriesTheCredentialsAndTheSessionAsTheyAre() {
		Tenant tenant = tenant();
		tenant.setCredentials(new TenantCredentials("secret", "seed"));
		tenant.setSession(TenantSession.builder().headers(List.of(new AuthNameValuePair("a", "b"))).build());

		TenantDetailedResponseDto response = TenantMapper.toDetailedResponse(tenant);

		assertEquals("secret", response.credentials().getPassword());
		assertEquals("seed", response.credentials().getTotpSeed());
		assertEquals("a", response.session().getHeaders().get(0).getKey());
	}

	@Test
	void detailedResponseOfATenantWithoutThemHasNull() {
		TenantDetailedResponseDto response = TenantMapper.toDetailedResponse(tenant());

		assertNull(response.credentials());
		assertNull(response.session());
	}

	@Test
	void toSessionTakesTheRequestWithNullListsAsEmptyOnes() {
		java.time.Instant populated = java.time.Instant.parse("2026-10-20T09:00:00Z");

		TenantSession session = TenantMapper.toSession(new TenantSessionRequest(null,
				List.of(new AuthNameValuePair("s", "v")), null, null, populated));

		assertEquals(List.of(), session.getHeaders());
		assertEquals(1, session.getCookies().size());
		assertEquals(List.of(), session.getQueryParameters());
		assertNull(session.getLifeTimeInSeconds());
		assertEquals(populated, session.getPopulatedAt());
	}

	@Test
	void summaryResponseNeverCarriesTheCredentialsOrTheSession() {
		assertEquals(java.util.List.of("id", "creationDate", "name"), java.util.Arrays
				.stream(TenantSummaryResponseDto.class.getRecordComponents()).map(c -> c.getName()).toList());
	}
}
