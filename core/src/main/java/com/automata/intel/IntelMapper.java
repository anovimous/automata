package com.automata.intel;

import com.automata.intel.common.dto.IntelResponse;

public abstract class IntelMapper {

	public static IntelResponse toResponse(Intel intel) {
		return IntelResponse.builder().id(intel.getId()).content(intel.getContent()).issuer(intel.getIssuer())
				.creationDate(intel.getCreationDate()).build();
	}

}
