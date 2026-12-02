package com.automata.intel.common.dto;

import com.automata.intel.common.enums.IntelIssuer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AgentIntelCreationRequest(@NotBlank @Size(max = 250) String content, @NotNull IntelIssuer issuer) {

}
