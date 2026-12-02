package com.automata.intel.common.dto;

import java.time.Instant;

import com.automata.intel.common.enums.IntelIssuer;

import lombok.Builder;

// Never carries the context: the route an intel comes from says whether it is the context's own
@Builder
public record IntelResponse(Long id, String content, IntelIssuer issuer, Instant creationDate) {

}
