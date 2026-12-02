package com.automata.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

@ExtendWith(MockitoExtension.class)
class TicketSchedulerTest {

	@Mock
	TicketService ticketService;

	@InjectMocks
	TicketScheduler scheduler;

	@Test
	void runsEveryTenMinutes() throws NoSuchMethodException {
		Scheduled scheduled = TicketScheduler.class.getMethod("expireTickets").getAnnotation(Scheduled.class);

		assertEquals(600000, scheduled.fixedDelay());
	}

	@Test
	void callsTheServiceWithTheCurrentTime() {
		Instant before = Instant.now();

		scheduler.expireTickets();

		org.mockito.ArgumentCaptor<Instant> now = org.mockito.ArgumentCaptor.forClass(Instant.class);
		verify(ticketService).expireDueTickets(now.capture());
		assertEquals(true, !now.getValue().isBefore(before) && !now.getValue().isAfter(Instant.now()));
	}

	@Test
	void aFailureIsSwallowedSoTheNextRunHappens() {
		doThrow(new IllegalStateException("db down")).when(ticketService).expireDueTickets(any());

		scheduler.expireTickets();

		verify(ticketService).expireDueTickets(any());
	}

}
