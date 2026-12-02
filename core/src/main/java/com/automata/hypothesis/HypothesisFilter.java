package com.automata.hypothesis;

import java.util.Set;

import com.automata.hypothesis.common.enums.Complexity;
import com.automata.hypothesis.common.enums.HypothesisStatus;

public record HypothesisFilter(Long contextId, Long hostId, Set<HypothesisStatus> statuses, Complexity complexity,
		Long vulnerabilityId, Long parentId, Boolean locked) {

}
