package com.automata.ticket;

import java.util.Set;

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
import com.automata.ticket.common.dto.TicketAnswerRequest;
import com.automata.ticket.common.dto.TicketResponse;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketStatus;
import com.automata.ticket.common.enums.TicketType;

import lombok.RequiredArgsConstructor;

// The tickets as a person sees them: the person answers and withdraws, and does not create
@RestController
@RequestMapping("/api/tickets")
@RequiredArgsConstructor
public class TicketController {

	private final TicketService ticketService;

	@GetMapping("")
	public ResponseEntity<PageHolderResponse<TicketResponse>> getTickets(@RequestParam(required = false) Long contextId,
			@RequestParam(required = false) Set<TicketStatus> status, @RequestParam(required = false) TicketType type,
			@RequestParam(required = false) Long hypothesisId, @RequestParam(required = false) Set<TicketAnswer> answer,
			@PageableDefault(size = 20, sort = { "creationDate", "id" }, direction = Sort.Direction.DESC) Pageable pageable) {

		TicketFilter filter = new TicketFilter(contextId, status, type, hypothesisId, answer);

		return ResponseEntity.ok(new PageHolderResponse<>(ticketService
				.list(TicketUtils.buildSpecification(filter), pageable).map(ticket -> TicketMapper.toResponse(ticket, true))));

	}

	@GetMapping("/{id}")
	public ResponseEntity<TicketResponse> getTicket(@PathVariable Long id) {

		return ResponseEntity.ok(TicketMapper.toResponse(ticketService.get(id), true));

	}

	@PostMapping("/{id}/answer")
	public ResponseEntity<Void> answerTicket(@PathVariable Long id, @RequestBody TicketAnswerRequest request) {

		ticketService.answer(id, request.answer(), request.answerText());

		return ResponseEntity.status(204).build();

	}

	@PostMapping("/{id}/withdraw")
	public ResponseEntity<Void> withdrawTicket(@PathVariable Long id) {

		ticketService.withdraw(id, Actor.human());

		return ResponseEntity.status(204).build();

	}

}
