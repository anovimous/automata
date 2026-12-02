package com.automata.ticket;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisStatusCommand;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.ticket.common.enums.TicketStatus;

import lombok.RequiredArgsConstructor;

// Expires one ticket in a transaction of its own, so that one failing ticket does not roll back the others
@Component
@RequiredArgsConstructor
public class TicketExpirer {

	private static final Set<HypothesisStatus> ABANDONABLE = EnumSet.of(HypothesisStatus.OPEN, HypothesisStatus.IN_TEST,
			HypothesisStatus.PARKED);

	private final TicketRepository ticketRepo;

	private final HypothesisRepository hypothesisRepo;

	private final HypothesisService hypothesisService;

	/**
	 * Locks the hypothesis and then the ticket, re-reads the ticket and skips it when it is no longer waiting or
	 * not yet due. An expired ticket abandons its hypothesis if it is still live, even when it is locked and even
	 * when other tickets of it are still waiting.
	 *
	 * @return whether the ticket was expired
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean expire(Long ticketId, Instant now) {

		Hypothesis hypothesis = ticketRepo.findHypothesisIdOfTicket(ticketId).flatMap(hypothesisRepo::findByIdForUpdate)
				.orElse(null);

		Ticket ticket = ticketRepo.findByIdForUpdate(ticketId).orElse(null);

		if (ticket == null || ticket.getStatus() != TicketStatus.WAITING || ticket.getExpiresAt() == null
				|| ticket.getExpiresAt().isAfter(now))
			return false;

		ticket.setStatus(TicketStatus.EXPIRED);
		ticketRepo.save(ticket);

		if (hypothesis != null && ABANDONABLE.contains(hypothesis.getStatus()))
			hypothesisService.changeStatus(hypothesis.getId(),
					new HypothesisStatusCommand(HypothesisStatus.ABANDONED, null, null, "ticket expired"), Actor.system());

		return true;

	}

}
