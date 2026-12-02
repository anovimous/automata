package com.automata.intel.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// The human creates an intel in a context; the core sets the issuer to HUMAN
public record IntelCreationRequest(@NotNull Long contextId, @NotBlank @Size(max = 250) String content) {

}
