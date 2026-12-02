package com.automata.tenant;

import java.net.URI;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.automata.common.dto.response.PageHolderResponse;
import com.automata.tenant.common.dto.TenantSummaryResponseDto;

import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tenants")
@RequiredArgsConstructor
public class TenantController {

	private final TenantService tenantService;

	// Tenant specific endpoints ->:

	@GetMapping("/{tenantId}")
	public ResponseEntity<TenantDetailedResponseDto> getTenant(@PathVariable Long tenantId) {

		Tenant tenant = tenantService.getTenantById(tenantId);

		TenantDetailedResponseDto tenantResponse = TenantMapper.toDetailedResponse(tenant);

		return ResponseEntity.ok(tenantResponse);

	}

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<TenantSummaryResponseDto>> getTenants(@RequestParam Long hostId,
			@PageableDefault(size = 10, sort = { "creationDate" }, direction = Sort.Direction.DESC) Pageable pageable) {

		Page<Tenant> tenants = tenantService.getHostTenantsPage(hostId, pageable);

		Page<TenantSummaryResponseDto> tenantResponses = TenantMapper.toSummaryResponse(tenants);

		return ResponseEntity.ok(new PageHolderResponse<>(tenantResponses));

	}

	@PostMapping("")
	public ResponseEntity<Void> createTenant(@Valid @RequestBody TenantCreationRequest request) {

		Tenant toBeCreatedTenant = TenantMapper.toTenant(request);

		Long hostId = request.hostId();

		Tenant createdTenant = tenantService.createTenant(toBeCreatedTenant, hostId);

		return ResponseEntity.status(201).location(URI.create(String.format("/api/tenants/%d", createdTenant.getId())))
				.build();

	}

	@PatchMapping("/{tenantId}")
	public ResponseEntity<Void> patchTenant(@PathVariable Long tenantId, @RequestBody TenantPatchRequest patchRequest) {

		tenantService.patchTenant(tenantId, patchRequest);

		return ResponseEntity.status(204).build();
	}

	@DeleteMapping("/{tenantId}")
	public ResponseEntity<Void> deleteTenant(@PathVariable Long tenantId) {

		tenantService.deleteTenant(tenantId);

		return ResponseEntity.status(204).build();

	}

	// Tenant credentials and session endpoints ->:

	@PutMapping("/{tenantId}/credentials")
	public ResponseEntity<Void> putCredentials(@PathVariable Long tenantId,
			@Valid @RequestBody TenantCredentialsRequest request) {

		tenantService.setCredentials(tenantId, new TenantCredentials(request.password(), request.totpSeed()));

		return ResponseEntity.status(204).build();

	}

	@PutMapping("/{tenantId}/session")
	public ResponseEntity<Void> putSession(@PathVariable Long tenantId,
			@Valid @RequestBody TenantSessionRequest request) {

		tenantService.setSession(tenantId, TenantMapper.toSession(request));

		return ResponseEntity.status(204).build();

	}

}
