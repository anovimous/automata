package com.automata.loginguide;

import lombok.Builder;

@Builder
public record LoginGuideResponse(Long id, Long hostId, String loginUrl, String loginInstructions,
		String sessionCheckUrl) {

}
