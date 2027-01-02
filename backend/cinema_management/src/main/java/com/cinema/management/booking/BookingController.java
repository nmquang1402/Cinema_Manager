package com.cinema.management.booking;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.booking.counter.CounterSaleService;
import com.cinema.management.booking.customer.CustomerBookingService;
import com.cinema.management.booking.payment.BookingPaymentService;
import com.cinema.management.booking.shift.ShiftService;
import com.cinema.management.booking.ticket.TicketService;
import com.cinema.management.common.CinemaDtos.BookingRequest;
import com.cinema.management.common.CinemaDtos.CheckInRequest;
import com.cinema.management.common.CinemaDtos.CounterSaleRequest;
import com.cinema.management.common.CinemaDtos.PaymentRequest;
import com.cinema.management.common.CinemaDtos.ShiftRequest;
import com.cinema.management.common.CinemaDtos.SimulatePaymentRequest;
import com.cinema.management.user.AppUser;

import jakarta.validation.Valid;

@RestController
public class BookingController {

	private final CustomerBookingService customerBookingService;
	private final BookingPaymentService bookingPaymentService;
	private final CounterSaleService counterSaleService;
	private final TicketService ticketService;
	private final ShiftService shiftService;

	public BookingController(
			CustomerBookingService customerBookingService,
			BookingPaymentService bookingPaymentService,
			CounterSaleService counterSaleService,
			TicketService ticketService,
			ShiftService shiftService) {
		this.customerBookingService = customerBookingService;
		this.bookingPaymentService = bookingPaymentService;
		this.counterSaleService = counterSaleService;
		this.ticketService = ticketService;
		this.shiftService = shiftService;
	}

	@PostMapping("/api/customer/bookings")
	public ResponseEntity<Map<String, Object>> createBooking(
			@AuthenticationPrincipal AppUser user,
			@Valid @RequestBody BookingRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(customerBookingService.createBooking(user.getId(), request));
	}

	@GetMapping("/api/customer/bookings")
	public List<Map<String, Object>> bookings(@AuthenticationPrincipal AppUser user) {
		return customerBookingService.bookings(user.getId());
	}

	@GetMapping("/api/customer/tickets")
	public List<Map<String, Object>> tickets(@AuthenticationPrincipal AppUser user) {
		return customerBookingService.tickets(user.getId());
	}

	@GetMapping("/api/customer/bookings/{bookingId}")
	public Map<String, Object> booking(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long bookingId) {
		return customerBookingService.booking(user.getId(), bookingId);
	}

	@DeleteMapping("/api/customer/bookings/{bookingId}")
	public ResponseEntity<Void> cancelBooking(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long bookingId) {
		customerBookingService.cancelBooking(user.getId(), bookingId);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/api/customer/bookings/{bookingId}/payments")
	public ResponseEntity<Map<String, Object>> createPayment(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long bookingId,
			@Valid @RequestBody PaymentRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(bookingPaymentService.createBookingPayment(user.getId(), bookingId, request.provider()));
	}

	@GetMapping("/api/customer/payments/{paymentId}")
	public Map<String, Object> paymentStatus(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long paymentId) {
		return bookingPaymentService.paymentStatus(user.getId(), paymentId);
	}

	@PostMapping("/api/customer/payments/{paymentId}/simulate")
	public Map<String, Object> simulatePayment(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long paymentId,
			@Valid @RequestBody SimulatePaymentRequest request) {
		return bookingPaymentService.simulatePayment(user.getId(), paymentId, request.success());
	}

	@PostMapping("/api/staff/sales")
	public ResponseEntity<Map<String, Object>> createCounterSale(
			@AuthenticationPrincipal AppUser user,
			@Valid @RequestBody CounterSaleRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(counterSaleService.createCounterSale(user.getId(), request));
	}

	@PostMapping("/api/staff/sales/{bookingId}/payments")
	public ResponseEntity<Map<String, Object>> createCounterSalePayment(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long bookingId,
			@Valid @RequestBody PaymentRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(bookingPaymentService.createCounterSalePayment(user.getId(), bookingId, request.provider()));
	}

	@GetMapping("/api/staff/sales/{bookingId}/payments/{paymentId}")
	public Map<String, Object> counterSalePaymentStatus(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long bookingId,
			@PathVariable long paymentId) {
		return bookingPaymentService.counterSalePaymentStatus(user.getId(), bookingId, paymentId);
	}

	@PostMapping("/api/staff/sales/{bookingId}/cash-confirmation")
	public Map<String, Object> confirmCounterSaleCash(
			@AuthenticationPrincipal AppUser user,
			@PathVariable long bookingId) {
		return counterSaleService.confirmCounterSaleCash(user.getId(), bookingId);
	}

	@GetMapping("/api/staff/tickets/search")
	public List<Map<String, Object>> searchTickets(
			@AuthenticationPrincipal AppUser user,
			@RequestParam String query) {
		return ticketService.searchTickets(user.getId(), query);
	}

	@PostMapping("/api/staff/check-ins")
	public Map<String, Object> checkIn(
			@AuthenticationPrincipal AppUser user,
			@Valid @RequestBody CheckInRequest request) {
		return ticketService.checkIn(user.getId(), request.ticketCode());
	}

	@GetMapping("/api/staff/cinemas")
	public List<Map<String, Object>> activeCinemas() {
		return shiftService.activeCinemas();
	}

	@GetMapping("/api/staff/shifts/current")
	public Map<String, Object> currentShift(@AuthenticationPrincipal AppUser user) {
		return shiftService.currentShift(user.getId());
	}

	@PostMapping("/api/staff/shifts/start")
	public Map<String, Object> startShift(
			@AuthenticationPrincipal AppUser user,
			@Valid @RequestBody ShiftRequest request) {
		return shiftService.startShift(user.getId(), request.cinemaId());
	}

	@PostMapping("/api/staff/shifts/end")
	public Map<String, Object> endShift(@AuthenticationPrincipal AppUser user) {
		return shiftService.endShift(user.getId());
	}
}
