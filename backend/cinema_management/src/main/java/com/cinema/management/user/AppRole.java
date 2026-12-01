package com.cinema.management.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "roles")
public class AppRole {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "role_code", nullable = false, unique = true, length = 30)
	private String roleCode;

	@Column(name = "role_name", nullable = false, length = 80)
	private String roleName;

	protected AppRole() {
	}

	public AppRole(String roleCode, String roleName) {
		this.roleCode = roleCode;
		this.roleName = roleName;
	}

	public String getRoleCode() {
		return roleCode;
	}
}
