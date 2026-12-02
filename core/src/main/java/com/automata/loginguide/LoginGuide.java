package com.automata.loginguide;

import com.automata.host.Host;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// How to log in to a host: where, how, and which URL tells whether a session has expired. The tenants
// of the host share it. A host may have none, and the guide can be deleted.
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginGuide {

	// the lengths of the columns (see the Flyway migrations); longer values are refused before the database
	public static final int MAX_LOGIN_URL_LENGTH = 2000;

	public static final int MAX_LOGIN_INSTRUCTIONS_LENGTH = 2000;

	public static final int MAX_SESSION_CHECK_URL_LENGTH = 2000;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(optional = false)
	@JoinColumn(nullable = false, unique = true)
	private Host host;

	@Column(nullable = false, length = MAX_LOGIN_URL_LENGTH)
	private String loginUrl;

	@Column(nullable = false, length = MAX_LOGIN_INSTRUCTIONS_LENGTH)
	private String loginInstructions;

	@Column(nullable = false, length = MAX_SESSION_CHECK_URL_LENGTH)
	private String sessionCheckUrl;

}
