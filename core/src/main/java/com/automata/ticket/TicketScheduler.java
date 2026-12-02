package com.automata.ticket;

import java.time.Instant;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class TicketScheduler {

	// every 10 minutes
	public static final long EXPIRY_CHECK_DELAY_MILLIS = 600000;

	private final TicketService ticketService;

	@Scheduled(fixedDelay = EXPIRY_CHECK_DELAY_MILLIS)
	public void expireTickets() {

		try {
			ticketService.expireDueTickets(Instant.now());
		} catch (RuntimeException e) {
			// the next run finds the tickets again
			log.warn("Expiring the tickets failed", e);
		}

	}

}
