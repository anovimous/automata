package com.automata.tenant;

import java.time.LocalDate;

import lombok.Builder;

// The tenant with its credentials and session, nothing masked (null when not set)
@Builder
public record TenantDetailedResponseDto(Long id, LocalDate creationDate, String name, String email, Long hostId,
		TenantCredentials credentials, TenantSession session) {

}
