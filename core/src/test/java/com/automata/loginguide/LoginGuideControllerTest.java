package com.automata.loginguide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.host.Host;
import com.automata.testsupport.Mvc;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class LoginGuideControllerTest {

	private static final String URL = "/api/hosts/7/login-guide";

	private static final String BODY = "{\"loginUrl\":\"https://x.test/login\",\"loginInstructions\":\"POST the form\","
			+ "\"sessionCheckUrl\":\"https://x.test/me\"}";

	@Mock
	LoginGuideService guideService;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new LoginGuideController(guideService)).build();
	}

	@Test
	void getReturnsTheGuideWithItsHostId() throws Exception {
		when(guideService.get(7L)).thenReturn(LoginGuide.builder().id(3L).host(Host.of(7L)).loginUrl("u")
				.loginInstructions("i").sessionCheckUrl("c").build());

		mvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(3))
				.andExpect(jsonPath("$.hostId").value(7)).andExpect(jsonPath("$.loginUrl").value("u"))
				.andExpect(jsonPath("$.loginInstructions").value("i")).andExpect(jsonPath("$.sessionCheckUrl").value("c"));
	}

	@Test
	void getOfAHostWithoutGuideAnswers404() throws Exception {
		when(guideService.get(7L)).thenThrow(new EntityNotFoundException("Login guide not found"));

		mvc.perform(get(URL)).andExpect(status().isNotFound()).andExpect(content().string("Login guide not found"));
	}

	@Test
	void putAnswers204AndPassesTheThreeFields() throws Exception {
		mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isNoContent());

		ArgumentCaptor<LoginGuideRequest> request = ArgumentCaptor.forClass(LoginGuideRequest.class);
		verify(guideService).put(eq(7L), request.capture());
		assertEquals(new LoginGuideRequest("https://x.test/login", "POST the form", "https://x.test/me"), request.getValue());
	}

	@Test
	void putWithMissingOrBlankFieldsAnswers400ListingThemAndReachesNothing() throws Exception {
		String message = mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"loginUrl\":\" \"}"))
				.andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();

		assertEquals("loginInstructions must not be blank; loginUrl must not be blank; sessionCheckUrl must not be blank", message);
		verifyNoInteractions(guideService);
	}

	@Test
	void putOfATooLongFieldRefusedByTheServiceAnswers400() throws Exception {
		doThrow(new IllegalArgumentException("loginInstructions is too long, the limit is 2000 characters")).when(guideService)
				.put(eq(7L), any());

		mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isBadRequest())
				.andExpect(content().string("loginInstructions is too long, the limit is 2000 characters"));
	}

	@Test
	void putOnAnUnknownHostAnswers404() throws Exception {
		doThrow(new EntityNotFoundException("Host not found")).when(guideService).put(eq(7L), any());

		mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isNotFound());
	}

	@Test
	void deleteAnswers204() throws Exception {
		mvc.perform(delete(URL)).andExpect(status().isNoContent());

		verify(guideService).delete(7L);
	}

	@Test
	void deleteOfAHostWithoutGuideAnswers404() throws Exception {
		doThrow(new EntityNotFoundException("Login guide not found")).when(guideService).delete(7L);

		mvc.perform(delete(URL)).andExpect(status().isNotFound());
	}

}
