package com.automata.job.domain.valueobject;

import java.util.List;

import com.automata.tenant.AuthNameValuePair;

public record WorkerAuthData(List<AuthNameValuePair> headers, List<AuthNameValuePair> cookies,
		List<AuthNameValuePair> queryParameters) {

	// The session of a tenant in the nested shape of the contract (lists are never null)
	public static WorkerAuth of(com.automata.tenant.TenantSession session) {
		return new WorkerAuth(new WorkerAuthData(orEmpty(session.getHeaders()), orEmpty(session.getCookies()),
				orEmpty(session.getQueryParameters())), session.getLifeTimeInSeconds(), session.getPopulatedAt());
	}

	private static List<AuthNameValuePair> orEmpty(List<AuthNameValuePair> pairs) {
		return pairs == null ? List.of() : pairs;
	}

}
