package com.automata.hypothesis.common.dto;

import java.time.Instant;

import com.automata.hypothesis.common.enums.ActorType;
import com.automata.hypothesis.common.enums.HypothesisEventKind;
import com.automata.hypothesis.common.enums.ParkReason;

import lombok.Builder;

@Builder
public record HypothesisEventResponse(Long id, Instant createdAt, ActorType actorType, String actorLabel,
		HypothesisEventKind kind, String fromValue, String toValue, ParkReason parkReason, String reason) {

}
