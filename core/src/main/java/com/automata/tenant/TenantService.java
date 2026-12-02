package com.automata.tenant;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.agentcontext.AgentContextRepository;
import com.automata.host.Host;
import com.automata.host.HostRepository;
import com.automata.request.RequestRepository;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class TenantService {

	private final TenantRepository tenantRepo;

	private final HostRepository hostRepo;

	private final RequestRepository requestRepo;

	private final AgentContextRepository agentContextRepo;

	public Tenant getTenantById(Long tenantId) {

		return tenantRepo.findById(tenantId).orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

	}

	@Transactional
	public Tenant createTenant(Tenant tenant, Long hostId) {

		Host host = hostRepo.findById(hostId).orElseThrow(() -> new EntityNotFoundException("Host not found"));

		tenant.setHost(host);

		return tenantRepo.save(tenant);

	}

	@Transactional(readOnly = true)
	public Page<Tenant> getHostTenantsPage(Long hostId, Pageable pageable) {

		Host host = hostRepo.findById(hostId).orElseThrow(() -> new EntityNotFoundException("Host not found"));

		return tenantRepo.findByHost(host, pageable);

	}

	@Transactional
	public Tenant patchTenant(Long tenantId, TenantPatchRequest patchRequest) {

		Tenant tenant = tenantRepo.findById(tenantId)
				.orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

		patchRequest.name().ifPresent(tenant::setName);

		patchRequest.email().ifPresent(tenant::setEmail);

		tenantRepo.save(tenant);

		return tenant;

	}

	// Replaces the credentials as a whole. The password is required; the TOTP seed is optional.
	@Transactional
	public void setCredentials(Long tenantId, TenantCredentials credentials) {

		if (credentials == null || credentials.getPassword() == null || credentials.getPassword().isBlank())
			throw new IllegalArgumentException("password must not be blank");

		Tenant tenant = tenantRepo.findById(tenantId)
				.orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

		tenant.setCredentials(new TenantCredentials(credentials.getPassword(), credentials.getTotpSeed()));

		tenantRepo.save(tenant);

	}

	// Replaces the session as a whole. The core only stores it, whoever writes it gives the two times:
	// populatedAt is required and at least one of the three lists must not be empty.
	@Transactional
	public void setSession(Long tenantId, TenantSession session) {

		if (session == null || session.getPopulatedAt() == null)
			throw new IllegalArgumentException("populatedAt is required");

		List<AuthNameValuePair> headers = orEmpty(session.getHeaders());
		List<AuthNameValuePair> cookies = orEmpty(session.getCookies());
		List<AuthNameValuePair> queryParameters = orEmpty(session.getQueryParameters());

		if (headers.isEmpty() && cookies.isEmpty() && queryParameters.isEmpty())
			throw new IllegalArgumentException(
					"at least one of headers, cookies and queryParameters must not be empty");

		Tenant tenant = tenantRepo.findById(tenantId)
				.orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

		tenant.setSession(new TenantSession(headers, cookies, queryParameters, session.getLifeTimeInSeconds(),
				session.getPopulatedAt()));

		tenantRepo.save(tenant);

	}

	private static List<AuthNameValuePair> orEmpty(List<AuthNameValuePair> pairs) {
		return pairs == null ? new ArrayList<>() : new ArrayList<>(pairs);
	}

	@Transactional
	public void deleteTenant(Long tenantId) {

		Tenant tenant = tenantRepo.findById(tenantId)
				.orElseThrow(() -> new EntityNotFoundException("Tenant not found"));

		if (requestRepo.existsByTenant(tenant))
			throw new IllegalArgumentException("Tenant can't be deleted if it is associated with any request");

		if (agentContextRepo.existsByTenantsId(tenantId))
			throw new IllegalArgumentException("Tenant can't be deleted if it is part of an agent context");

		tenantRepo.delete(tenant);

	}

}
