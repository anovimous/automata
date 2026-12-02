package com.automata.loginguide;

import lombok.Builder;

// The guide as the agent sees it: no ids
@Builder
public record AgentLoginGuideResponse(String loginUrl, String loginInstructions, String sessionCheckUrl) {

}
