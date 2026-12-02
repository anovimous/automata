package com.automata.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.automata.hypothesis.Actor;
import com.automata.testsupport.Mvc;
import com.automata.ticket.common.enums.TicketAnswer;
import com.automata.ticket.common.enums.TicketType;
import com.automata.ticket.common.exception.InvalidTicketStateException;

import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
class TicketControllerTest {

	@Mock
	TicketService ticketService;

	MockMvc mvc;

	AgentContext context = AgentContext.builder().id(9L).build();

	@BeforeEach
	void setUp() {
		mvc = Mvc.standalone(new TicketController(ticketService)).build();
	}

	private Ticket ticket(long id) {
		return Ticket.builder().id(id).agentContext(context).type(TicketType.APPROVE_ACTION).description("d").raisedBy("HUNTER").build();
	}

	@Test
	void listShowsTheContextIdAndPassesTheFilters() throws Exception {
		when(ticketService.list(any(), any())).thenReturn(new PageImpl<>(List.of(ticket(5))));

		mvc.perform(get("/api/tickets").param("contextId", "9").param("status", "WAITING").param("type", "QUESTION")
				.param("hypothesisId", "3")).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].contextId").value(9));
	}

	@Test
	void getShowsTheTicketAndAnUnknownOneAnswers404() throws Exception {
		when(ticketService.get(5L)).thenReturn(ticket(5));
		when(ticketService.get(6L)).thenThrow(new EntityNotFoundException("Ticket not found"));

		mvc.perform(get("/api/tickets/5")).andExpect(status().isOk()).andExpect(jsonPath("$.contextId").value(9));
		mvc.perform(get("/api/tickets/6")).andExpect(status().isNotFound());
	}

	@Test
	void answerAnswers204AndPassesTheChoiceAndTheText() throws Exception {
		mvc.perform(post("/api/tickets/5/answer").contentType(MediaType.APPLICATION_JSON)
				.content("{\"answer\":\"APPROVED_WITH_LIMITS\",\"answerText\":\"only GET\"}")).andExpect(status().isNoContent());
		mvc.perform(post("/api/tickets/6/answer").contentType(MediaType.APPLICATION_JSON).content("{\"answerText\":\"use B\"}"))
				.andExpect(status().isNoContent());

		verify(ticketService).answer(5L, TicketAnswer.APPROVED_WITH_LIMITS, "only GET");
		verify(ticketService).answer(6L, null, "use B");
	}

	@Test
	void answerRefusedByTheServiceAnswers400Or409() throws Exception {
		when(ticketService.answer(eq(5L), any(), any())).thenThrow(new IllegalArgumentException("bad choice"));
		when(ticketService.answer(eq(6L), any(), any())).thenThrow(new InvalidTicketStateException("already answered"));

		mvc.perform(post("/api/tickets/5/answer").contentType(MediaType.APPLICATION_JSON).content("{\"answer\":\"DONE\"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/tickets/6/answer").contentType(MediaType.APPLICATION_JSON).content("{\"answer\":\"DONE\"}"))
				.andExpect(status().isConflict());
	}

	@Test
	void withdrawAnswers204AsHumanAndAConflictWhenNotWaiting() throws Exception {
		mvc.perform(post("/api/tickets/5/withdraw")).andExpect(status().isNoContent());
		verify(ticketService).withdraw(5L, Actor.human());

		when(ticketService.withdraw(eq(6L), any())).thenThrow(new InvalidTicketStateException("expired"));
		mvc.perform(post("/api/tickets/6/withdraw")).andExpect(status().isConflict());
	}

	@Test
	void theHumanDoesNotCreateTickets() {
		for (var method : TicketController.class.getDeclaredMethods())
			assertEquals(false, method.getName().toLowerCase().contains("create"), method.getName());
	}

}
