package com.automata.tenant;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;

import com.automata.tenant.common.dto.TenantSummaryResponseDto;

public abstract class TenantMapper {

	public static TenantDetailedResponseDto toDetailedResponse(Tenant tenant) {

		return TenantDetailedResponseDto.builder().id(tenant.getId()).creationDate(tenant.getCreationDate())
				.name(tenant.getName()).email(tenant.getEmail()).hostId(tenant.getHost().getId()).credentials(tenant.getCredentials())
				.session(tenant.getSession()).build();

	}

	public static TenantSummaryResponseDto toSummaryResponse(Tenant tenant) {

		return TenantSummaryResponseDto.builder().id(tenant.getId()).creationDate(tenant.getCreationDate())
				.name(tenant.getName()).build();

	}

	public static Tenant toTenant(TenantCreationRequest request) {

		return Tenant.builder().name(request.name()).email(request.email()).build();

	}

	// The lists of the request that were not sent are empty
	public static TenantSession toSession(TenantSessionRequest request) {

		return TenantSession.builder().headers(orEmpty(request.headers())).cookies(orEmpty(request.cookies()))
				.queryParameters(orEmpty(request.queryParameters())).lifeTimeInSeconds(request.lifeTimeInSeconds())
				.populatedAt(request.populatedAt()).build();

	}

	private static List<AuthNameValuePair> orEmpty(List<AuthNameValuePair> pairs) {
		return pairs == null ? new ArrayList<>() : new ArrayList<>(pairs);
	}

	public static Page<TenantSummaryResponseDto> toSummaryResponse(Page<Tenant> tenants) {
		return tenants.map(TenantMapper::toSummaryResponse);
	}

}
