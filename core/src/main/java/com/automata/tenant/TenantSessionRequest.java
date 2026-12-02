package com.automata.tenant;

import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.NotNull;

public record TenantSessionRequest(List<AuthNameValuePair> headers, List<AuthNameValuePair> cookies,
		List<AuthNameValuePair> queryParameters, Instant lifeTimeInSeconds, @NotNull Instant populatedAt) {

}
