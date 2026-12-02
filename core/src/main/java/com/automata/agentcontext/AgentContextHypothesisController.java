package com.automata.agentcontext;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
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

import com.automata.common.dto.response.PageHolderResponse;
import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisFilter;
import com.automata.hypothesis.HypothesisMapper;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisUtils;
import com.automata.hypothesis.common.dto.AgentHypothesisCreationRequest;
import com.automata.hypothesis.common.dto.AgentHypothesisPatchRequest;
import com.automata.hypothesis.common.dto.AgentHypothesisStatusRequest;
import com.automata.hypothesis.common.dto.HypothesisDetailedResponse;
import com.automata.hypothesis.common.dto.HypothesisEventResponse;
import com.automata.hypothesis.common.dto.HypothesisSummaryResponse;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisStatus;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// The hypothesis operations of the AI agent. They only reach the hypotheses of the context in the path: a
// hypothesis of another context answers 404, like one that does not exist. No answer carries the id of a context.
@RestController
@RequestMapping("/api/agent-contexts/uuid/{uuid}/hypotheses")
@RequiredArgsConstructor
public class AgentContextHypothesisController {

	private static final int MAX_PAGE_SIZE = 100;

	private final AgentContextService contextService;

	private final HypothesisService hypothesisService;

	@PostMapping("")
	public ResponseEntity<Void> createHypothesis(@PathVariable UUID uuid,
			@Valid @RequestBody AgentHypothesisCreationRequest request) {

		Hypothesis created = hypothesisService.create(contextService.getContextByUuid(uuid),
				HypothesisMapper.toCommand(request), Actor.agent(request.actor()));

		return ResponseEntity.created(URI.create(String.format("/api/agent-contexts/uuid/%s/hypotheses/%d", uuid,
				created.getId()))).build();

	}

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<HypothesisSummaryResponse>> getHypotheses(@PathVariable UUID uuid,
			@RequestParam(required = false) Set<HypothesisStatus> status,
			@RequestParam(required = false) Complexity complexity,
			@RequestParam(required = false) Long vulnerabilityId, @RequestParam(required = false) Long parent,
			@RequestParam(required = false) Boolean locked,
			@PageableDefault(size = 20, sort = { "creationDate", "id" }, direction = Sort.Direction.DESC) Pageable pageable) {

		Long contextId = contextService.getContextByUuid(uuid).getId();

		HypothesisFilter filter = new HypothesisFilter(contextId, null, status, complexity, vulnerabilityId, parent,
				locked);

		return ResponseEntity.ok(new PageHolderResponse<>(hypothesisService
				.list(HypothesisUtils.buildSpecification(filter), capped(pageable))
				.map(hypothesis -> HypothesisMapper.toSummaryResponse(hypothesis, false))));

	}

	@GetMapping("/{id}")
	public ResponseEntity<HypothesisDetailedResponse> getHypothesis(@PathVariable UUID uuid, @PathVariable Long id) {

		Hypothesis hypothesis = hypothesisService.getOfContext(contextService.getContextByUuid(uuid), id);

		return ResponseEntity.ok(HypothesisMapper.toDetailedResponse(hypothesis, hypothesisService.getChildIds(id), false));

	}

	@GetMapping("/{id}/events")
	public ResponseEntity<PageHolderResponse<HypothesisEventResponse>> getEvents(@PathVariable UUID uuid,
			@PathVariable Long id,
			@PageableDefault(size = 20, sort = { "createdAt", "id" }, direction = Sort.Direction.DESC) Pageable pageable) {

		hypothesisService.getOfContext(contextService.getContextByUuid(uuid), id);

		return ResponseEntity.ok(new PageHolderResponse<>(
				hypothesisService.listEvents(id, capped(pageable)).map(HypothesisMapper::toEventResponse)));

	}

	@PatchMapping("/{id}")
	public ResponseEntity<Void> patchHypothesis(@PathVariable UUID uuid, @PathVariable Long id,
			@Valid @RequestBody AgentHypothesisPatchRequest request) {

		hypothesisService.getOfContext(contextService.getContextByUuid(uuid), id);

		hypothesisService.patch(id, HypothesisMapper.toCommand(request), Actor.agent(request.actor()));

		return ResponseEntity.status(204).build();

	}

	@PostMapping("/{id}/status")
	public ResponseEntity<Void> changeStatus(@PathVariable UUID uuid, @PathVariable Long id,
			@Valid @RequestBody AgentHypothesisStatusRequest request) {

		hypothesisService.getOfContext(contextService.getContextByUuid(uuid), id);

		hypothesisService.changeStatus(id, HypothesisMapper.toCommand(request), Actor.agent(request.actor()));

		return ResponseEntity.status(204).build();

	}

	private static Pageable capped(Pageable pageable) {
		return pageable.getPageSize() > MAX_PAGE_SIZE
				? PageRequest.of(pageable.getPageNumber(), MAX_PAGE_SIZE, pageable.getSort())
				: pageable;
	}

}
