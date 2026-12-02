package com.automata.intel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextService;
import com.automata.intel.common.enums.IntelIssuer;
import com.automata.testsupport.Mvc;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class IntelControllerTest {

	@Mock
	IntelService intelService;

	@Mock
	AgentContextService contextService;

	MockMvc mvc;

	AgentContext context = AgentContext.builder().id(9L).build();

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new IntelController(intelService, contextService)).build();
	}

	private Intel intel(long id, IntelIssuer issuer) {
		return Intel.builder().id(id).agentContext(context).content("fact").issuer(issuer).build();
	}

	@Test
	void theListsNeedTheContextId() throws Exception {
		mvc.perform(get("/api/intel")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/intel/other-contexts")).andExpect(status().isBadRequest());

		verifyNoInteractions(intelService);
	}

	@Test
	void listReturnsTheContextsIntelAndOtherContextsHaveTheirOwnRoute() throws Exception {
		when(contextService.getContext(9L)).thenReturn(context);
		when(intelService.list(eq(context), any())).thenReturn(new PageImpl<>(List.of(intel(1, IntelIssuer.HUMAN))));
		when(intelService.listOfOtherContexts(eq(context), any())).thenReturn(new PageImpl<>(List.of(intel(2, IntelIssuer.HUNTER))));

		mvc.perform(get("/api/intel").param("contextId", "9")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].issuer").value("HUMAN"));
		mvc.perform(get("/api/intel/other-contexts").param("contextId", "9")).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].id").value(2));
	}

	@Test
	void createByTheHumanSetsTheIssuerToHumanWhateverTheBodySays() throws Exception {
		when(contextService.getContext(9L)).thenReturn(context);
		when(intelService.create(eq(context), eq("fact"), eq(IntelIssuer.HUMAN))).thenReturn(intel(5, IntelIssuer.HUMAN));

		mvc.perform(post("/api/intel").contentType(MediaType.APPLICATION_JSON)
				.content("{\"contextId\":9,\"content\":\"fact\",\"issuer\":\"HUNTER\"}")).andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/intel/5"));

		verify(intelService).create(context, "fact", IntelIssuer.HUMAN);
	}

	@Test
	void createWithoutContextOrWithBadContentAnswers400() throws Exception {
		for (String body : List.of("{\"content\":\"x\"}", "{\"contextId\":9}", "{\"contextId\":9,\"content\":\" \"}",
				"{\"contextId\":9,\"content\":\"" + "a".repeat(251) + "\"}"))
			mvc.perform(post("/api/intel").contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest());

		verifyNoInteractions(intelService);
	}

	@Test
	void createInAnUnknownContextAnswers404() throws Exception {
		when(contextService.getContext(9L)).thenThrow(new EntityNotFoundException("AgentContext not found"));

		mvc.perform(post("/api/intel").contentType(MediaType.APPLICATION_JSON).content("{\"contextId\":9,\"content\":\"x\"}"))
				.andExpect(status().isNotFound());
	}

	@Test
	void deleteAnswers204AndAnUnknownIdAnswers404() throws Exception {
		mvc.perform(delete("/api/intel/5")).andExpect(status().isNoContent());
		verify(intelService).delete(5L);

		doThrow(new EntityNotFoundException("Intel not found")).when(intelService).delete(9L);
		mvc.perform(delete("/api/intel/9")).andExpect(status().isNotFound());
	}

	@Test
	void thereIsNoUpdateRoute() {
		for (var method : IntelController.class.getDeclaredMethods())
			assertEquals(false, method.getName().toLowerCase().contains("patch") || method.getName().toLowerCase().contains("update"));
	}

}
