package com.automata.hypothesis;

import java.net.URI;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.automata.agentcontext.AgentContextService;
import com.automata.common.dto.response.PageHolderResponse;
import com.automata.hypothesis.common.dto.HypothesisCreationRequest;
import com.automata.hypothesis.common.dto.HypothesisDetailedResponse;
import com.automata.hypothesis.common.dto.HypothesisEventResponse;
import com.automata.hypothesis.common.dto.HypothesisPatchRequest;
import com.automata.hypothesis.common.dto.HypothesisStatusRequest;
import com.automata.hypothesis.common.dto.HypothesisSummaryResponse;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisStatus;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// The hypotheses as a person sees and changes them (the UI). There is no delete.
@RestController
@RequestMapping("/api/hypotheses")
@RequiredArgsConstructor
public class HypothesisController {

	private final HypothesisService hypothesisService;

	private final AgentContextService contextService;

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<HypothesisSummaryResponse>> getHypotheses(
			@RequestParam(required = false) Long contextId, @RequestParam(required = false) Long hostId,
			@RequestParam(required = false) Set<HypothesisStatus> status,
			@RequestParam(required = false) Complexity complexity,
			@RequestParam(required = false) Long vulnerabilityId, @RequestParam(required = false) Long parent,
			@RequestParam(required = false) Boolean locked,
			@PageableDefault(size = 20, sort = { "creationDate", "id" }, direction = Sort.Direction.DESC) Pageable pageable) {

		HypothesisFilter filter = new HypothesisFilter(contextId, hostId, status, complexity, vulnerabilityId, parent,
				locked);

		return ResponseEntity.ok(new PageHolderResponse<>(hypothesisService
				.list(HypothesisUtils.buildSpecification(filter), pageable)
				.map(hypothesis -> HypothesisMapper.toSummaryResponse(hypothesis, true))));

	}

	@GetMapping("/{id}")
	public ResponseEntity<HypothesisDetailedResponse> getHypothesis(@PathVariable Long id) {

		return ResponseEntity.ok(HypothesisMapper.toDetailedResponse(hypothesisService.get(id),
				hypothesisService.getChildIds(id), true));

	}

	@GetMapping("/{id}/events")
	public ResponseEntity<PageHolderResponse<HypothesisEventResponse>> getEvents(@PathVariable Long id,
			@PageableDefault(size = 20, sort = { "createdAt", "id" }, direction = Sort.Direction.DESC) Pageable pageable) {

		hypothesisService.get(id);

		return ResponseEntity.ok(new PageHolderResponse<>(
				hypothesisService.listEvents(id, pageable).map(HypothesisMapper::toEventResponse)));

	}

	@PostMapping("")
	public ResponseEntity<Void> createHypothesis(@Valid @RequestBody HypothesisCreationRequest request) {

		Hypothesis created = hypothesisService.create(contextService.getContext(request.contextId()),
				HypothesisMapper.toCommand(request), Actor.human());

		return ResponseEntity.created(URI.create("/api/hypotheses/" + created.getId())).build();

	}

	@PatchMapping("/{id}")
	public ResponseEntity<Void> patchHypothesis(@PathVariable Long id, @RequestBody HypothesisPatchRequest request) {

		hypothesisService.patch(id, HypothesisMapper.toCommand(request), Actor.human());

		return ResponseEntity.status(204).build();

	}

	@PostMapping("/{id}/lock")
	public ResponseEntity<Void> lockHypothesis(@PathVariable Long id) {

		hypothesisService.lock(id, Actor.human());

		return ResponseEntity.status(204).build();

	}

	@PostMapping("/{id}/unlock")
	public ResponseEntity<Void> unlockHypothesis(@PathVariable Long id) {

		hypothesisService.unlock(id, Actor.human());

		return ResponseEntity.status(204).build();

	}

	@PostMapping("/{id}/status")
	public ResponseEntity<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody HypothesisStatusRequest request) {

		hypothesisService.changeStatus(id, HypothesisMapper.toCommand(request), Actor.human());

		return ResponseEntity.status(204).build();

	}

}
