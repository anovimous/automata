package com.automata.intel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import com.automata.agentcontext.AgentContext;
import com.automata.host.Host;
import com.automata.intel.common.enums.IntelIssuer;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class IntelServiceTest {

	@Mock
	IntelRepository intelRepo;

	@InjectMocks
	IntelService service;

	AgentContext context = AgentContext.builder().id(1L).host(Host.of(7L)).build();

	private void saves() {
		when(intelRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
	}

	@Test
	void createSavesTheIntelOfTheContextWithItsIssuer() {
		saves();

		Intel intel = service.create(context, "The API reads an X-Tenant header", IntelIssuer.JS_ANALYST);

		assertEquals(context, intel.getAgentContext());
		assertEquals("The API reads an X-Tenant header", intel.getContent());
		assertEquals(IntelIssuer.JS_ANALYST, intel.getIssuer());
	}

	@Test
	void createAcceptsTheLimitOf250CharactersAndTheSameTextTwice() {
		saves();
		String limit = "a".repeat(250);

		assertEquals(250, service.create(context, limit, IntelIssuer.HUNTER).getContent().length());
		service.create(context, limit, IntelIssuer.HUNTER);

		verify(intelRepo, org.mockito.Mockito.times(2)).save(any());
		verify(intelRepo, never()).findById(any());
	}

	@Test
	void createRefusesABlankTooLongOrIssuerlessIntelAndSavesNothing() {
		assertThrows(IllegalArgumentException.class, () -> service.create(context, " ", IntelIssuer.HUNTER));
		assertThrows(IllegalArgumentException.class, () -> service.create(context, null, IntelIssuer.HUNTER));
		IllegalArgumentException tooLong = assertThrows(IllegalArgumentException.class,
				() -> service.create(context, "a".repeat(251), IntelIssuer.HUNTER));
		assertTrue(tooLong.getMessage().startsWith("content is too long"));
		assertThrows(IllegalArgumentException.class, () -> service.create(context, "x", null));
		verify(intelRepo, never()).save(any());
	}

	@Test
	void listReadsTheIntelOfTheContextOnly() {
		Pageable pageable = PageRequest.of(0, 20);
		Intel own = Intel.builder().id(1L).build();
		when(intelRepo.findOfContext(1L, pageable)).thenReturn(new PageImpl<>(List.of(own)));

		assertEquals(List.of(own), service.list(context, pageable).getContent());
	}

	@Test
	void listOfOtherContextsAsksForTheHostOfTheContextAndExcludesTheContext() {
		Pageable pageable = PageRequest.of(0, 20);
		Intel other = Intel.builder().id(2L).build();
		when(intelRepo.findOfOtherContextsOfHost(7L, 1L, pageable)).thenReturn(new PageImpl<>(List.of(other)));

		assertEquals(List.of(other), service.listOfOtherContexts(context, pageable).getContent());
	}

	@Test
	void deleteRemovesTheIntelAndAnUnknownOneIsNotFound() {
		Intel intel = Intel.builder().id(3L).build();
		when(intelRepo.findById(3L)).thenReturn(Optional.of(intel));
		when(intelRepo.findById(9L)).thenReturn(Optional.empty());

		service.delete(3L);

		verify(intelRepo).delete(intel);
		EntityNotFoundException e = assertThrows(EntityNotFoundException.class, () -> service.delete(9L));
		assertEquals("Intel not found", e.getMessage());
	}

}
