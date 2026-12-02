package com.automata.hypothesis;

import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.AgentLabel;

// Who changes a hypothesis. Only an agent has a label, which it declares itself.
public record Actor(ActorType type, AgentLabel label) {

	public static Actor agent(AgentLabel label) {
		return new Actor(ActorType.AGENT, label);
	}

	public static Actor human() {
		return new Actor(ActorType.HUMAN, null);
	}

	public static Actor system() {
		return new Actor(ActorType.SYSTEM, null);
	}

}
