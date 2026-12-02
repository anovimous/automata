package com.automata.agentcontext;

import java.net.URI;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.automata.common.dto.response.PageHolderResponse;
import com.automata.intel.Intel;
import com.automata.intel.IntelMapper;
import com.automata.intel.IntelService;
import com.automata.intel.common.dto.AgentIntelCreationRequest;
import com.automata.intel.common.dto.IntelResponse;
import com.automata.intel.common.enums.IntelIssuer;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// The intel operations of the AI agent. The intel of the other contexts of the host comes from a route of its
// own, so it is never mixed with the context's, and its items say nothing about the context they come from.
// Agents only create: nothing updates or deletes an intel, and the issuer HUMAN is for a person.
@RestController
@RequestMapping("/api/agent-contexts/uuid/{uuid}/intel")
@RequiredArgsConstructor
public class AgentContextIntelController {

	private static final int MAX_PAGE_SIZE = 100;

	private final AgentContextService contextService;

	private final IntelService intelService;

	@PostMapping("")
	public ResponseEntity<Void> createIntel(@PathVariable UUID uuid, @Valid @RequestBody AgentIntelCreationRequest request) {

		if (request.issuer() == IntelIssuer.HUMAN)
			throw new IllegalArgumentException("issuer HUMAN is only for the human");

		Intel created = intelService.create(contextService.getContextByUuid(uuid), request.content(), request.issuer());

		return ResponseEntity.created(URI.create(String.format("/api/agent-contexts/uuid/%s/intel/%d", uuid, created.getId())))
				.build();

	}

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<IntelResponse>> getIntel(@PathVariable UUID uuid,
			@PageableDefault(size = 20) Pageable pageable) {

		return ResponseEntity.ok(new PageHolderResponse<>(intelService
				.list(contextService.getContextByUuid(uuid), unsorted(pageable)).map(IntelMapper::toResponse)));

	}

	@GetMapping("/other-contexts")
	public ResponseEntity<PageHolderResponse<IntelResponse>> getIntelOfOtherContexts(@PathVariable UUID uuid,
			@PageableDefault(size = 20) Pageable pageable) {

		return ResponseEntity.ok(new PageHolderResponse<>(intelService
				.listOfOtherContexts(contextService.getContextByUuid(uuid), unsorted(pageable))
				.map(IntelMapper::toResponse)));

	}

	private static Pageable unsorted(Pageable pageable) {
		return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
	}

}
