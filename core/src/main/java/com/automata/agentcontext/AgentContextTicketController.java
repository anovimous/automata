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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.automata.common.dto.response.PageHolderResponse;
import com.automata.hypothesis.Actor;
import com.automata.ticket.Ticket;
import com.automata.ticket.TicketFilter;
import com.automata.ticket.TicketMapper;
import com.automata.ticket.TicketService;
import com.automata.ticket.TicketUtils;
import com.automata.ticket.common.dto.AgentTicketCreationRequest;
import com.automata.ticket.common.dto.AgentTicketWithdrawRequest;
import com.automata.ticket.common.dto.TicketResponse;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// The ticket operations of the AI agent: it raises, reads and withdraws, and never answers. A ticket of another
// context answers 404 and no answer carries the id of a context.
@RestController
@RequestMapping("/api/agent-contexts/uuid/{uuid}/tickets")
@RequiredArgsConstructor
public class AgentContextTicketController {

	private static final int MAX_PAGE_SIZE = 100;

	private final AgentContextService contextService;

	private final TicketService ticketService;

	@PostMapping("")
	public ResponseEntity<Void> createTicket(@PathVariable UUID uuid, @Valid @RequestBody AgentTicketCreationRequest request) {

		Ticket created = ticketService.create(contextService.getContextByUuid(uuid), TicketMapper.toCommand(request),
				request.actor());

		return ResponseEntity.created(URI.create(String.format("/api/agent-contexts/uuid/%s/tickets/%d", uuid, created.getId())))
				.build();

	}

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<TicketResponse>> getTickets(@PathVariable UUID uuid,
			@RequestParam(required = false) Set<TicketStatus> status, @RequestParam(required = false) TicketType type,
			@RequestParam(required = false) Long hypothesisId, @RequestParam(required = false) Set<TicketAnswer> answer,
			@PageableDefault(size = 20, sort = { "creationDate", "id" }, direction = Sort.Direction.DESC) Pageable pageable) {

		Long contextId = contextService.getContextByUuid(uuid).getId();

		Pageable capped = pageable.getPageSize() > MAX_PAGE_SIZE
				? PageRequest.of(pageable.getPageNumber(), MAX_PAGE_SIZE, pageable.getSort())
				: pageable;

		TicketFilter filter = new TicketFilter(contextId, status, type, hypothesisId, answer);

		return ResponseEntity.ok(new PageHolderResponse<>(ticketService
				.list(TicketUtils.buildSpecification(filter), capped).map(ticket -> TicketMapper.toResponse(ticket, false))));

	}

	@GetMapping("/{id}")
	public ResponseEntity<TicketResponse> getTicket(@PathVariable UUID uuid, @PathVariable Long id) {

		return ResponseEntity.ok(TicketMapper
				.toResponse(ticketService.getOfContext(contextService.getContextByUuid(uuid), id), false));

	}

	@PostMapping("/{id}/withdraw")
	public ResponseEntity<Void> withdrawTicket(@PathVariable UUID uuid, @PathVariable Long id,
			@Valid @RequestBody AgentTicketWithdrawRequest request) {

		ticketService.getOfContext(contextService.getContextByUuid(uuid), id);

		ticketService.withdraw(id, Actor.agent(request.actor()));

		return ResponseEntity.status(204).build();

	}

}
