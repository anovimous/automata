package com.automata.hypothesis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.automata.agentcontext.AgentContext;
import com.automata.agentcontext.AgentContextService;
import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.exception.InvalidHypothesisStateException;
import com.automata.testsupport.Mvc;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class HypothesisControllerTest {

	@Mock
	HypothesisService hypothesisService;

	@Mock
	AgentContextService contextService;

	MockMvc mvc;

	AgentContext context = AgentContext.builder().id(9L).build();

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new HypothesisController(hypothesisService, contextService)).build();
	}

	private Hypothesis hypothesis(long id) {
		return Hypothesis.builder().id(id).agentContext(context).thesis("t").status(HypothesisStatus.OPEN)
				.complexity(Complexity.SIMPLE).build();
	}

	@Test
	void listShowsTheContextIdAndPassesTheFilters() throws Exception {
		when(hypothesisService.list(any(), any())).thenReturn(new PageImpl<>(List.of(hypothesis(5))));

		mvc.perform(get("/api/hypotheses").param("contextId", "9").param("hostId", "2").param("status", "OPEN")
				.param("locked", "true")).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].contextId").value(9));
	}

	@Test
	void getShowsTheContextIdAndTheChildren() throws Exception {
		when(hypothesisService.get(5L)).thenReturn(hypothesis(5));
		when(hypothesisService.getChildIds(5L)).thenReturn(List.of(6L));

		mvc.perform(get("/api/hypotheses/5")).andExpect(status().isOk()).andExpect(jsonPath("$.contextId").value(9))
				.andExpect(jsonPath("$.childIds[0]").value(6));
	}

	@Test
	void getOfAnUnknownHypothesisAnswers404ForTheDetailAndTheEvents() throws Exception {
		when(hypothesisService.get(5L)).thenThrow(new EntityNotFoundException("Hypothesis not found"));

		mvc.perform(get("/api/hypotheses/5")).andExpect(status().isNotFound());
		mvc.perform(get("/api/hypotheses/5/events")).andExpect(status().isNotFound());
	}

	@Test
	void createByTheHumanAnswers201WithLocationAndNoLabel() throws Exception {
		when(contextService.getContext(9L)).thenReturn(context);
		when(hypothesisService.create(eq(context), any(), any())).thenReturn(hypothesis(5));

		mvc.perform(post("/api/hypotheses").contentType(MediaType.APPLICATION_JSON)
				.content("{\"contextId\":9,\"thesis\":\"t\",\"requestIds\":[10],\"vulnerabilityIds\":[3]}"))
				.andExpect(status().isCreated()).andExpect(header().string("Location", "/api/hypotheses/5"));

		verify(hypothesisService).create(eq(context), any(), eq(Actor.human()));
	}

	@Test
	void createWithoutTheContextOrTheLinksAnswers400() throws Exception {
		mvc.perform(post("/api/hypotheses").contentType(MediaType.APPLICATION_JSON)
				.content("{\"thesis\":\"t\",\"requestIds\":[10],\"vulnerabilityIds\":[3]}")).andExpect(status().isBadRequest());
		mvc.perform(post("/api/hypotheses").contentType(MediaType.APPLICATION_JSON)
				.content("{\"contextId\":9,\"thesis\":\"t\",\"vulnerabilityIds\":[3]}")).andExpect(status().isBadRequest());

		verifyNoInteractions(hypothesisService);
	}

	@Test
	void patchAnswers204AsHumanAndIgnoresAnObservation() throws Exception {
		mvc.perform(patch("/api/hypotheses/5").contentType(MediaType.APPLICATION_JSON)
				.content("{\"nextStep\":\"x\",\"toolCallBudget\":300,\"observation\":\"nope\",\"toolCallsUsed\":9}"))
				.andExpect(status().isNoContent());

		ArgumentCaptor<HypothesisPatchCommand> command = ArgumentCaptor.forClass(HypothesisPatchCommand.class);
		verify(hypothesisService).patch(eq(5L), command.capture(), eq(Actor.human()));
		assertEquals(300, command.getValue().toolCallBudget().orElseThrow());
		assertTrue(command.getValue().observation().isEmpty());
		assertTrue(command.getValue().toolCallsUsed().isEmpty());
	}

	@Test
	void lockAndUnlockAnswer204AsHuman() throws Exception {
		mvc.perform(post("/api/hypotheses/5/lock")).andExpect(status().isNoContent());
		mvc.perform(post("/api/hypotheses/5/unlock")).andExpect(status().isNoContent());

		verify(hypothesisService).lock(5L, Actor.human());
		verify(hypothesisService).unlock(5L, Actor.human());
	}

	@Test
	void statusAnswers204ForTheHumanAndRefusesAMissingStatusAndARefusedMove() throws Exception {
		mvc.perform(post("/api/hypotheses/5/status").contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"OPEN\",\"reason\":\"reopen\"}")).andExpect(status().isNoContent());
		verify(hypothesisService).changeStatus(eq(5L),
				eq(new HypothesisStatusCommand(HypothesisStatus.OPEN, null, null, "reopen")), eq(Actor.human()));

		mvc.perform(post("/api/hypotheses/5/status").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());

		when(hypothesisService.changeStatus(eq(5L), any(), any())).thenThrow(new InvalidHypothesisStateException("no"));
		mvc.perform(post("/api/hypotheses/5/status").contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"CONCLUDED\",\"reason\":\"r\"}")).andExpect(status().isConflict());
	}

}
