package com.automata.agentcontext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.intel.Intel;
import com.automata.intel.IntelService;
import com.automata.intel.common.enums.IntelIssuer;
import com.automata.testsupport.Mvc;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class AgentContextIntelControllerTest {

	private static final UUID UUID_OF_CONTEXT = UUID.fromString("11111111-1111-1111-1111-111111111111");

	private static final String BASE = "/api/agent-contexts/uuid/" + UUID_OF_CONTEXT + "/intel";

	@Mock
	AgentContextService contextService;

	@Mock
	IntelService intelService;

	MockMvc mvc;

	AgentContext context = AgentContext.builder().id(1L).uuid(UUID_OF_CONTEXT).build();

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new AgentContextIntelController(contextService, intelService)).build();
		org.mockito.Mockito.lenient().when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenReturn(context);
	}

	private Intel intel(long id) {
		return Intel.builder().id(id).agentContext(context).content("a fact").issuer(IntelIssuer.HUNTER).build();
	}

	@Test
	void createAnswers201WithLocationAndPassesTheIssuer() throws Exception {
		when(intelService.create(eq(context), eq("a fact"), eq(IntelIssuer.JS_ANALYST))).thenReturn(intel(5));

		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"a fact\",\"issuer\":\"JS_ANALYST\"}"))
				.andExpect(status().isCreated()).andExpect(header().string("Location", BASE + "/5"));
	}

	@Test
	void createRefusesTheIssuerHumanWith400AndSavesNothing() throws Exception {
		mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"x\",\"issuer\":\"HUMAN\"}"))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(intelService);
	}

	@Test
	void createWithoutContentOrIssuerOrWithTooLongContentAnswers400() throws Exception {
		for (String body : List.of("{\"issuer\":\"HUNTER\"}", "{\"content\":\" \",\"issuer\":\"HUNTER\"}", "{\"content\":\"x\"}",
				"{\"content\":\"" + "a".repeat(251) + "\",\"issuer\":\"HUNTER\"}", "{\"content\":\"x\",\"issuer\":\"STRATEGIST\"}"))
			mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());

		verifyNoInteractions(intelService);
	}

	@Test
	void listReturnsTheItemsWithoutAnyContextIdentity() throws Exception {
		when(intelService.list(eq(context), any())).thenReturn(new PageImpl<>(List.of(intel(5))));

		mvc.perform(get(BASE)).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].content").value("a fact"))
				.andExpect(jsonPath("$.content[0].issuer").value("HUNTER")).andExpect(jsonPath("$.content[0].contextId").doesNotExist())
				.andExpect(jsonPath("$.content[0].agentContext").doesNotExist());
	}

	@Test
	void otherContextsComeFromTheirOwnRouteAndAreNotMixedWithTheOwn() throws Exception {
		when(intelService.listOfOtherContexts(eq(context), any())).thenReturn(new PageImpl<>(List.of(intel(8))));

		mvc.perform(get(BASE + "/other-contexts")).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].id").value(8))
				.andExpect(jsonPath("$.content[0].contextId").doesNotExist());

		verify(intelService).listOfOtherContexts(eq(context), any());
		verify(intelService, org.mockito.Mockito.never()).list(any(), any());
	}

	@Test
	void thePageSizeDefaultsTo20IsCappedAt100AndACallersSortIsIgnored() throws Exception {
		when(intelService.list(eq(context), any())).thenReturn(new PageImpl<>(List.of()));

		mvc.perform(get(BASE)).andExpect(status().isOk());
		mvc.perform(get(BASE).param("size", "500").param("sort", "content,asc")).andExpect(status().isOk());

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(intelService, org.mockito.Mockito.times(2)).list(eq(context), pageable.capture());
		assertEquals(20, pageable.getAllValues().get(0).getPageSize());
		assertEquals(100, pageable.getAllValues().get(1).getPageSize());
		assertEquals(false, pageable.getAllValues().get(1).getSort().isSorted());
	}

	@Test
	void anUnknownContextAnswers404() throws Exception {
		when(contextService.getContextByUuid(UUID_OF_CONTEXT)).thenThrow(new EntityNotFoundException("AgentContext not found"));

		mvc.perform(get(BASE)).andExpect(status().isNotFound());
		mvc.perform(get(BASE + "/other-contexts")).andExpect(status().isNotFound());
	}

	// A standalone MockMvc answers an unmapped URL with an exception (the application answers 404), so the proof
	// is that the controller maps nothing but a create and two reads
	@Test
	void agentsHaveNoUpdateAndNoDelete() {
		for (var method : AgentContextIntelController.class.getDeclaredMethods()) {
			boolean mapped = method.isAnnotationPresent(org.springframework.web.bind.annotation.PostMapping.class)
					|| method.isAnnotationPresent(org.springframework.web.bind.annotation.GetMapping.class);
			boolean other = method.isAnnotationPresent(org.springframework.web.bind.annotation.PatchMapping.class)
					|| method.isAnnotationPresent(org.springframework.web.bind.annotation.PutMapping.class)
					|| method.isAnnotationPresent(org.springframework.web.bind.annotation.DeleteMapping.class);
			assertEquals(false, other, method.getName());
			assertEquals(false, mapped && !(method.getName().equals("createIntel") || method.getName().startsWith("getIntel")),
					method.getName());
		}
	}

}
