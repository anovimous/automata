package com.automata.tenant;

import jakarta.validation.constraints.NotBlank;

public record TenantCredentialsRequest(@NotBlank String password, String totpSeed) {

}
