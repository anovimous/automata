package com.automata.loginguide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.automata.host.Host;
import com.automata.host.HostRepository;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class LoginGuideServiceTest {

	@Mock
	LoginGuideRepository guideRepo;

	@Mock
	HostRepository hostRepo;

	@InjectMocks
	LoginGuideService service;

	private static LoginGuideRequest request() {
		return new LoginGuideRequest("https://x.test/login", "POST the form", "https://x.test/me");
	}

	private void saves() {
		when(guideRepo.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
	}

	// ---- put ----

	@Test
	void putCreatesTheGuideOfTheHostWhenItHasNone() {
		Host host = Host.of(7L);
		when(hostRepo.findById(7L)).thenReturn(Optional.of(host));
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.empty());
		saves();

		LoginGuide guide = service.put(7L, request());

		assertSame(host, guide.getHost());
		assertEquals("https://x.test/login", guide.getLoginUrl());
		assertEquals("POST the form", guide.getLoginInstructions());
		assertEquals("https://x.test/me", guide.getSessionCheckUrl());
	}

	@Test
	void putReplacesTheExistingGuideInPlace() {
		LoginGuide existing = LoginGuide.builder().id(3L).host(Host.of(7L)).loginUrl("old").loginInstructions("old")
				.sessionCheckUrl("old").build();
		when(hostRepo.findById(7L)).thenReturn(Optional.of(Host.of(7L)));
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.of(existing));
		saves();

		LoginGuide guide = service.put(7L, request());

		assertSame(existing, guide);
		assertEquals(3L, guide.getId());
		assertEquals("https://x.test/login", guide.getLoginUrl());
	}

	@Test
	void putDoesNotLookAtTheUrls() {
		when(hostRepo.findById(7L)).thenReturn(Optional.of(Host.of(7L)));
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.empty());
		saves();

		LoginGuide guide = service.put(7L, new LoginGuideRequest("not a url", "i", "also not a url"));

		assertEquals("not a url", guide.getLoginUrl());
		assertEquals("also not a url", guide.getSessionCheckUrl());
	}

	@Test
	void putRefusesABlankOrMissingFieldAndNamesIt() {
		IllegalArgumentException url = assertThrows(IllegalArgumentException.class,
				() -> service.put(7L, new LoginGuideRequest(" ", "i", "c")));
		IllegalArgumentException instructions = assertThrows(IllegalArgumentException.class,
				() -> service.put(7L, new LoginGuideRequest("u", null, "c")));
		IllegalArgumentException check = assertThrows(IllegalArgumentException.class,
				() -> service.put(7L, new LoginGuideRequest("u", "i", "")));

		assertEquals("loginUrl must not be blank", url.getMessage());
		assertEquals("loginInstructions must not be blank", instructions.getMessage());
		assertEquals("sessionCheckUrl must not be blank", check.getMessage());
		verify(guideRepo, never()).save(any());
	}

	@Test
	void putAcceptsTheLimitAndRefusesOneMoreCharacterNamingTheField() {
		when(hostRepo.findById(7L)).thenReturn(Optional.of(Host.of(7L)));
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.empty());
		saves();
		String limit = "a".repeat(2000);

		LoginGuide guide = service.put(7L, new LoginGuideRequest(limit, limit, limit));
		assertEquals(2000, guide.getLoginInstructions().length());

		String over = "a".repeat(2001);
		assertTrue(assertThrows(IllegalArgumentException.class, () -> service.put(7L, new LoginGuideRequest(over, "i", "c")))
				.getMessage().startsWith("loginUrl is too long"));
		assertTrue(assertThrows(IllegalArgumentException.class, () -> service.put(7L, new LoginGuideRequest("u", over, "c")))
				.getMessage().startsWith("loginInstructions is too long"));
		assertTrue(assertThrows(IllegalArgumentException.class, () -> service.put(7L, new LoginGuideRequest("u", "i", over)))
				.getMessage().startsWith("sessionCheckUrl is too long"));
	}

	@Test
	void putOnAnUnknownHostIsNotFound() {
		when(hostRepo.findById(9L)).thenReturn(Optional.empty());

		EntityNotFoundException e = assertThrows(EntityNotFoundException.class, () -> service.put(9L, request()));

		assertEquals("Host not found", e.getMessage());
		verify(guideRepo, never()).save(any());
	}

	// ---- get ----

	@Test
	void getReturnsTheGuideOfTheHost() {
		LoginGuide guide = LoginGuide.builder().id(3L).build();
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.of(guide));

		assertSame(guide, service.get(7L));
	}

	@Test
	void getOfAHostWithoutGuideIsNotFound() {
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.empty());

		EntityNotFoundException e = assertThrows(EntityNotFoundException.class, () -> service.get(7L));

		assertEquals("Login guide not found", e.getMessage());
	}

	// ---- delete ----

	@Test
	void deleteRemovesTheGuideOfTheHost() {
		LoginGuide guide = LoginGuide.builder().id(3L).build();
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.of(guide));

		service.delete(7L);

		verify(guideRepo).delete(guide);
	}

	@Test
	void deleteOfAHostWithoutGuideIsNotFound() {
		when(guideRepo.findByHostId(7L)).thenReturn(Optional.empty());

		assertThrows(EntityNotFoundException.class, () -> service.delete(7L));
		verify(guideRepo, never()).delete(any());
	}

}
