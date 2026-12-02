package com.automata.hypothesis.common.dto;

import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;

import jakarta.validation.constraints.NotNull;

public record HypothesisStatusRequest(@NotNull HypothesisStatus status, ParkReason parkReason, String conclusion,
		String reason) {

}
