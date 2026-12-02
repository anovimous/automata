package com.automata.loginguide;

public abstract class LoginGuideMapper {

	public static LoginGuideResponse toResponse(LoginGuide guide) {

		return LoginGuideResponse.builder().id(guide.getId()).hostId(guide.getHost().getId())
				.loginUrl(guide.getLoginUrl()).loginInstructions(guide.getLoginInstructions())
				.sessionCheckUrl(guide.getSessionCheckUrl()).build();

	}

	public static AgentLoginGuideResponse toAgentResponse(LoginGuide guide) {

		return AgentLoginGuideResponse.builder().loginUrl(guide.getLoginUrl())
				.loginInstructions(guide.getLoginInstructions()).sessionCheckUrl(guide.getSessionCheckUrl()).build();

	}

}
