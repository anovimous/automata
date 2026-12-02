package com.automata.hypothesis;

import com.automata.hypothesis.common.enums.HypothesisStatus;
import com.automata.hypothesis.common.enums.ParkReason;

public record HypothesisStatusCommand(HypothesisStatus status, ParkReason parkReason, String conclusion, String reason) {

}
