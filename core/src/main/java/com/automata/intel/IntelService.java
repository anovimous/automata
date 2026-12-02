package com.automata.intel;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.agentcontext.AgentContext;
import com.automata.intel.common.enums.IntelIssuer;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class IntelService {

	private final IntelRepository intelRepo;

	// No duplicate check: the same text can be recorded twice
	@Transactional
	public Intel create(AgentContext context, String content, IntelIssuer issuer) {

		if (content == null || content.isBlank())
			throw new IllegalArgumentException("content must not be blank");

		if (content.length() > Intel.MAX_CONTENT_LENGTH)
			throw new IllegalArgumentException(
					"content is too long, the limit is " + Intel.MAX_CONTENT_LENGTH + " characters");

		if (issuer == null)
			throw new IllegalArgumentException("issuer is required");

		return intelRepo.save(Intel.builder().agentContext(context).content(content).issuer(issuer).build());

	}

	@Transactional(readOnly = true)
	public Page<Intel> list(AgentContext context, Pageable pageable) {
		return intelRepo.findOfContext(context.getId(), pageable);
	}

	@Transactional(readOnly = true)
	public Page<Intel> listOfOtherContexts(AgentContext context, Pageable pageable) {
		return intelRepo.findOfOtherContextsOfHost(context.getHost().getId(), context.getId(), pageable);
	}

	@Transactional
	public void delete(Long id) {

		Intel intel = intelRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Intel not found"));

		intelRepo.delete(intel);

	}

}
