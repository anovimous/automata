package com.automata.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.automata.hypothesis.Actor;
import com.automata.hypothesis.Hypothesis;
import com.automata.hypothesis.HypothesisRepository;
import com.automata.hypothesis.HypothesisService;
import com.automata.hypothesis.HypothesisStatusCommand;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.ticket.common.enums.TicketStatus;

@ExtendWith(MockitoExtension.class)
class TicketExpirerTest {

	@Mock
	TicketRepository ticketRepo;
	@Mock
	HypothesisRepository hypothesisRepo;
	@Mock
	HypothesisService hypothesisService;

	@InjectMocks
	TicketExpirer expirer;

	Instant now = Instant.parse("2026-12-02T10:00:00Z");

	private Ticket due(Hypothesis hypothesis) {
		Ticket t = Ticket.builder().id(3L).status(TicketStatus.WAITING).expiresAt(now.minusSeconds(1)).hypothesis(hypothesis).build();
		when(ticketRepo.findHypothesisIdOfTicket(3L)).thenReturn(Optional.ofNullable(hypothesis == null ? null : hypothesis.getId()));
		when(ticketRepo.findByIdForUpdate(3L)).thenReturn(Optional.of(t));
		if (hypothesis != null)
			when(hypothesisRepo.findByIdForUpdate(hypothesis.getId())).thenReturn(Optional.of(hypothesis));
		return t;
	}

	@Test
	void runsInATransactionOfItsOwn() throws NoSuchMethodException {
		Transactional transactional = TicketExpirer.class.getMethod("expire", Long.class, Instant.class).getAnnotation(Transactional.class);

		assertEquals(Propagation.REQUIRES_NEW, transactional.propagation());
	}

	@Test
	void anExpiredTicketAbandonsALiveHypothesisEvenWhenLocked() {
		for (HypothesisStatus status : new HypothesisStatus[] { HypothesisStatus.OPEN, HypothesisStatus.IN_TEST, HypothesisStatus.PARKED }) {
			Hypothesis h = Hypothesis.builder().id(5L).status(status).locked(true).build();
			Ticket t = due(h);

			assertTrue(expirer.expire(3L, now), status.name());

			assertEquals(TicketStatus.EXPIRED, t.getStatus());
			verify(hypothesisService, org.mockito.Mockito.atLeastOnce()).changeStatus(5L,
					new HypothesisStatusCommand(HypothesisStatus.ABANDONED, null, null, "ticket expired"), Actor.system());
			org.mockito.Mockito.clearInvocations(hypothesisService);
		}
	}

	@Test
	void aFinishedHypothesisIsLeftAlone() {
		for (HypothesisStatus status : new HypothesisStatus[] { HypothesisStatus.ABANDONED, HypothesisStatus.KILLED, HypothesisStatus.CONCLUDED }) {
			Ticket t = due(Hypothesis.builder().id(5L).status(status).build());

			assertTrue(expirer.expire(3L, now));

			assertEquals(TicketStatus.EXPIRED, t.getStatus());
		}
		verify(hypothesisService, never()).changeStatus(any(), any(), any());
	}

	@Test
	void aTicketWithoutAHypothesisJustExpires() {
		Ticket t = due(null);

		assertTrue(expirer.expire(3L, now));

		assertEquals(TicketStatus.EXPIRED, t.getStatus());
		verify(hypothesisService, never()).changeStatus(any(), any(), any());
	}

	@Test
	void aTicketNoLongerWaitingOrNotDueOrWithoutExpiryOrUnknownIsSkipped() {
		Ticket answered = due(null);
		answered.setStatus(TicketStatus.ANSWERED);
		assertFalse(expirer.expire(3L, now));

		Ticket later = due(null);
		later.setExpiresAt(now.plusSeconds(5));
		assertFalse(expirer.expire(3L, now));
		assertEquals(TicketStatus.WAITING, later.getStatus());

		Ticket never = due(null);
		never.setExpiresAt(null);
		assertFalse(expirer.expire(3L, now));

		when(ticketRepo.findHypothesisIdOfTicket(9L)).thenReturn(Optional.empty());
		when(ticketRepo.findByIdForUpdate(9L)).thenReturn(Optional.empty());
		assertFalse(expirer.expire(9L, now));
		verify(ticketRepo, never()).save(any());
	}

	@Test
	void otherWaitingTicketsOfTheHypothesisDoNotStopItsAbandonment() {
		Hypothesis h = Hypothesis.builder().id(5L).status(HypothesisStatus.PARKED).build();
		due(h);

		assertTrue(expirer.expire(3L, now));

		verify(ticketRepo, never()).countByHypothesisIdAndStatus(any(), any());
		verify(hypothesisService).changeStatus(5L, new HypothesisStatusCommand(HypothesisStatus.ABANDONED, null, null, "ticket expired"),
				Actor.system());
	}

}
