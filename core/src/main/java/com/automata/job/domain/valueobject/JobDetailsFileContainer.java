package com.automata.job.domain.valueobject;

import java.util.List;

import com.automata.job.domain.model.embedded.GenericConfig;
import com.automata.job.domain.model.enums.ResultsVerbosity;
import com.automata.job.domain.model.enums.TargetType;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.Builder;

@Builder
public record JobDetailsFileContainer(Long jobId, String routineKey, Integer rate, ResultsVerbosity verbosity,
		List<WorkerWordlist> wordlists, WorkerAuth auth, TargetType targetType, GenericConfig genericConfig,
		JsonNode customConfig) {
}