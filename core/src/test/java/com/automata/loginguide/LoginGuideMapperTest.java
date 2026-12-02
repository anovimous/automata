package com.automata.loginguide;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.automata.host.Host;

class LoginGuideMapperTest {

	private static LoginGuide guide() {
		return LoginGuide.builder().id(3L).host(Host.of(7L)).loginUrl("u").loginInstructions("i").sessionCheckUrl("c")
				.build();
	}

	@Test
	void theHumanResponseCarriesTheIdsAndTheThreeFields() {
		LoginGuideResponse response = LoginGuideMapper.toResponse(guide());

		assertEquals(new LoginGuideResponse(3L, 7L, "u", "i", "c"), response);
	}

	@Test
	void theAgentResponseHasTheThreeFieldsAndNoIds() {
		AgentLoginGuideResponse response = LoginGuideMapper.toAgentResponse(guide());

		assertEquals(new AgentLoginGuideResponse("u", "i", "c"), response);
		assertEquals(List.of("loginUrl", "loginInstructions", "sessionCheckUrl"),
				Arrays.stream(AgentLoginGuideResponse.class.getRecordComponents()).map(c -> c.getName()).toList());
	}

}
