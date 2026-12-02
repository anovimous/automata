package com.automata.tenant;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// What the jobs of a tenant send to the host once it is logged in. The writer of the session gives the
// two times and the core only stores them: it never acts on an expired session. lifeTimeInSeconds is
// an instant, despite its name (the worker contract names it so).
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantSession {

	@Builder.Default
	private List<AuthNameValuePair> headers = new ArrayList<>();

	@Builder.Default
	private List<AuthNameValuePair> cookies = new ArrayList<>();

	@Builder.Default
	private List<AuthNameValuePair> queryParameters = new ArrayList<>();

	private Instant lifeTimeInSeconds;

	private Instant populatedAt;

}
