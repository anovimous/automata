package com.automata.intel;

import java.net.URI;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.automata.agentcontext.AgentContextService;
import com.automata.common.dto.response.PageHolderResponse;
import com.automata.intel.common.dto.IntelCreationRequest;
import com.automata.intel.common.dto.IntelResponse;
import com.automata.intel.common.enums.IntelIssuer;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// The intel as a person sees it (the UI): the person writes and deletes, nothing updates
@RestController
@RequestMapping("/api/intel")
@RequiredArgsConstructor
public class IntelController {

	private final IntelService intelService;

	private final AgentContextService contextService;

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<IntelResponse>> getIntel(@RequestParam Long contextId,
			@PageableDefault(size = 20) Pageable pageable) {

		return ResponseEntity.ok(new PageHolderResponse<>(intelService
				.list(contextService.getContext(contextId), unsorted(pageable)).map(IntelMapper::toResponse)));

	}

	@GetMapping("/other-contexts")
	public ResponseEntity<PageHolderResponse<IntelResponse>> getIntelOfOtherContexts(@RequestParam Long contextId,
			@PageableDefault(size = 20) Pageable pageable) {

		return ResponseEntity.ok(new PageHolderResponse<>(intelService
				.listOfOtherContexts(contextService.getContext(contextId), unsorted(pageable))
				.map(IntelMapper::toResponse)));

	}

	@PostMapping("")
	public ResponseEntity<Void> createIntel(@Valid @RequestBody IntelCreationRequest request) {

		Intel created = intelService.create(contextService.getContext(request.contextId()), request.content(),
				IntelIssuer.HUMAN);

		return ResponseEntity.created(URI.create("/api/intel/" + created.getId())).build();

	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteIntel(@PathVariable Long id) {

		intelService.delete(id);

		return ResponseEntity.status(204).build();

	}

	private static Pageable unsorted(Pageable pageable) {
		return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100));
	}

}
