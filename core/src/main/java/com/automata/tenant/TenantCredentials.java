package com.automata.tenant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// What logs the research account of a tenant in. Stored as it is (nothing is encrypted or masked).
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantCredentials {

	private String password;

	private String totpSeed;

}
