package com.cinema.management.admin;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.admin.account.AccountService;
import com.cinema.management.admin.report.RevenueReportService;
import com.cinema.management.admin.staff.StaffManagementService;
import com.cinema.management.common.CinemaDtos.AccountStatusRequest;
import com.cinema.management.common.CinemaDtos.StaffRequest;
import com.cinema.management.common.CinemaDtos.StaffUpdateRequest;
import com.cinema.management.user.AppUser;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

	private final AccountService accountService;
	private final StaffManagementService staffManagementService;
	private final RevenueReportService revenueReportService;

	public AdminController(
			AccountService accountService,
			StaffManagementService staffManagementService,
			RevenueReportService revenueReportService) {
		this.accountService = accountService;
		this.staffManagementService = staffManagementService;
		this.revenueReportService = revenueReportService;
	}

	@GetMapping("/users")
	public List<Map<String, Object>> users(
			@RequestParam(required = false) String query,
			@RequestParam(required = false) String role,
			@RequestParam(required = false) String status) {
		return accountService.users(query, role, status);
	}

	@GetMapping("/customers")
	public List<Map<String, Object>> customers(
			@RequestParam(required = false) String query,
			@RequestParam(required = false) String status) {
		return accountService.customers(query, status);
	}

	@GetMapping("/staff")
	public List<Map<String, Object>> staff(
			@RequestParam(required = false) String query,
			@RequestParam(required = false) String status) {
		return accountService.staff(query, status);
	}

	@PostMapping("/staff")
	public ResponseEntity<Map<String, Object>> createStaff(@Valid @RequestBody StaffRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(staffManagementService.createStaff(request));
	}

	@DeleteMapping("/staff/{userId}")
	public ResponseEntity<Void> deleteStaff(@PathVariable long userId) {
		staffManagementService.deleteStaff(userId);
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/staff/{userId}")
	public Map<String, Object> updateStaff(
			@PathVariable long userId,
			@Valid @RequestBody StaffUpdateRequest request) {
		return staffManagementService.updateStaff(userId, request);
	}

	@PatchMapping("/users/{userId}/status")
	public Map<String, Object> updateStatus(
			@AuthenticationPrincipal AppUser actor,
			@PathVariable long userId,
			@Valid @RequestBody AccountStatusRequest request) {
		return accountService.updateAccountStatus(actor.getId(), userId, request);
	}

	@GetMapping("/reports/revenue")
	public Map<String, Object> revenueReport(
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return revenueReportService.revenueReport(from, to);
	}
}
