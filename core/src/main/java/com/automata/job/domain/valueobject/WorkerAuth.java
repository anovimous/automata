package com.automata.job.domain.valueobject;

import java.time.Instant;

// The auth of the details file the worker reads. Its shape is part of the worker contract.
public record WorkerAuth(WorkerAuthData data, Instant lifeTimeInSeconds, Instant populatedAt) {

}
