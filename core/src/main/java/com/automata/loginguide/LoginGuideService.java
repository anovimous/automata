package com.automata.loginguide;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.automata.host.Host;
import com.automata.host.HostRepository;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class LoginGuideService {

	private final LoginGuideRepository guideRepo;

	private final HostRepository hostRepo;

	@Transactional(readOnly = true)
	public LoginGuide get(Long hostId) {

		return guideRepo.findByHostId(hostId).orElseThrow(() -> new EntityNotFoundException("Login guide not found"));

	}

	// Creates the guide of the host, or replaces the one it has. The core does not look at the URLs.
	@Transactional
	public LoginGuide put(Long hostId, LoginGuideRequest request) {

		requireText("loginUrl", request.loginUrl(), LoginGuide.MAX_LOGIN_URL_LENGTH);
		requireText("loginInstructions", request.loginInstructions(), LoginGuide.MAX_LOGIN_INSTRUCTIONS_LENGTH);
		requireText("sessionCheckUrl", request.sessionCheckUrl(), LoginGuide.MAX_SESSION_CHECK_URL_LENGTH);

		Host host = hostRepo.findById(hostId).orElseThrow(() -> new EntityNotFoundException("Host not found"));

		LoginGuide guide = guideRepo.findByHostId(hostId).orElseGet(() -> LoginGuide.builder().host(host).build());

		guide.setLoginUrl(request.loginUrl());
		guide.setLoginInstructions(request.loginInstructions());
		guide.setSessionCheckUrl(request.sessionCheckUrl());

		return guideRepo.save(guide);

	}

	@Transactional
	public void delete(Long hostId) {

		guideRepo.delete(this.get(hostId));

	}

	private static void requireText(String name, String value, int maxLength) {

		if (value == null || value.isBlank())
			throw new IllegalArgumentException(name + " must not be blank");

		if (value.length() > maxLength)
			throw new IllegalArgumentException(name + " is too long, the limit is " + maxLength + " characters");

	}

}
