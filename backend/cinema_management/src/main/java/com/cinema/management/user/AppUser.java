package com.cinema.management.user;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class AppUser implements UserDetails {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 190)
	private String email;

	@Column(nullable = false, length = 100)
	private String fullName;

	@Column(length = 20, unique = true)
	private String phone;

	@Column(nullable = false)
	private String password;

	@Column(nullable = false, length = 20)
	private String status = "ACTIVE";

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@ManyToMany(fetch = FetchType.EAGER)
	@JoinTable(
			name = "user_roles",
			joinColumns = @JoinColumn(name = "user_id"),
			inverseJoinColumns = @JoinColumn(name = "role_id"))
	private Set<AppRole> roles = new HashSet<>();

	protected AppUser() {
	}

	public AppUser(String email, String fullName, String password) {
		this(email, fullName, null, password);
	}

	public AppUser(String email, String fullName, String phone, String password) {
		this.email = email;
		this.fullName = fullName;
		this.phone = phone;
		this.password = password;
	}

	public void addRole(AppRole role) {
		roles.add(role);
	}

	@PrePersist
	void setCreatedAt() {
		createdAt = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public String getEmail() {
		return email;
	}

	public String getFullName() {
		return fullName;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public String getPhone() {
		return phone;
	}

	public Set<String> getRoleCodes() {
		return roles.stream().map(AppRole::getRoleCode).collect(Collectors.toUnmodifiableSet());
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return roles.stream()
				.map(AppRole::getRoleCode)
				.map(roleCode -> new SimpleGrantedAuthority("ROLE_" + roleCode))
				.toList();
	}

	@Override
	public String getPassword() {
		return password;
	}

	@Override
	public String getUsername() {
		return email;
	}

	@Override
	public boolean isEnabled() {
		return "ACTIVE".equals(status);
	}
}
