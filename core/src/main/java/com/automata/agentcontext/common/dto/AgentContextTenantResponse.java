package com.automata.agentcontext.common.dto;

import java.util.List;

import com.automata.tenant.TenantSession;

import lombok.Builder;

// A tenant of the context with its session (null when it has none) and the requests of the context
// that belong to it. The credentials are never part of it.
@Builder
public record AgentContextTenantResponse(Long tenantId, String name, String email, TenantSession session,
		List<Long> requestIds) {

}
