package com.automata.intel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.automata.agentcontext.AgentContext;
import com.automata.intel.common.dto.IntelResponse;
import com.automata.intel.common.enums.IntelIssuer;

class IntelMapperTest {

	@Test
	void theResponseHasTheFourFieldsAndNothingThatIdentifiesTheContext() {
		Instant now = Instant.parse("2026-12-01T10:00:00Z");
		Intel intel = Intel.builder().id(4L).agentContext(AgentContext.builder().id(9L).build()).content("c")
				.issuer(IntelIssuer.CLASS_AGENT).creationDate(now).build();

		IntelResponse response = IntelMapper.toResponse(intel);

		assertEquals(new IntelResponse(4L, "c", IntelIssuer.CLASS_AGENT, now), response);
		assertEquals(List.of("id", "content", "issuer", "creationDate"),
				Arrays.stream(IntelResponse.class.getRecordComponents()).map(c -> c.getName()).toList());
	}

	@Test
	void theIssuerValuesAreTheDecidedOnes() {
		assertEquals(List.of("JS_ANALYST", "TRAFFIC_EXTENDER", "REQUEST_COMPONENTS_EXTENDER", "HUNTER", "CLASS_AGENT",
				"LOGIN_AGENT", "HUMAN"), Arrays.stream(IntelIssuer.values()).map(Enum::name).toList());
	}

}
