package com.cinema.management.cinema;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.cinema.management.common.CinemaDtos.AuditoriumRequest;
import com.cinema.management.common.CinemaDtos.AuditoriumUpdateRequest;
import com.cinema.management.common.CinemaDtos.CinemaRequest;
import com.cinema.management.common.CinemaDtos.SeatTypeRequest;
import com.cinema.management.common.CinemaDtos.ShowtimeRequest;

import jakarta.validation.Valid;

@RestController
public class CinemaController {

	private final CinemaManagementService cinemaService;

	public CinemaController(CinemaManagementService cinemaService) {
		this.cinemaService = cinemaService;
	}

	@GetMapping("/api/customer/showtimes")
	public List<Map<String, Object>> customerShowtimes(
			@RequestParam(required = false) Long movieId,
			@RequestParam(required = false) Long cinemaId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return cinemaService.showtimes(movieId, cinemaId, date, false);
	}

	@GetMapping("/api/customer/cinemas")
	public List<Map<String, Object>> customerCinemas() {
		return cinemaService.publicCinemas();
	}

	@GetMapping("/api/customer/showtimes/{showtimeId}/seats")
	public Map<String, Object> seats(@PathVariable long showtimeId) {
		return cinemaService.seats(showtimeId);
	}

	@GetMapping("/api/admin/cinemas")
	public List<Map<String, Object>> cinemas() {
		return cinemaService.cinemas();
	}

	@PostMapping("/api/admin/cinemas")
	public ResponseEntity<Map<String, Object>> createCinema(@Valid @RequestBody CinemaRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(cinemaService.createCinema(request));
	}

	@PutMapping("/api/admin/cinemas/{cinemaId}")
	public Map<String, Object> updateCinema(
			@PathVariable long cinemaId,
			@Valid @RequestBody CinemaRequest request) {
		return cinemaService.updateCinema(cinemaId, request);
	}

	@GetMapping("/api/admin/auditoriums")
	public List<Map<String, Object>> auditoriums(@RequestParam(required = false) Long cinemaId) {
		return cinemaService.auditoriums(cinemaId);
	}

	@PostMapping("/api/admin/auditoriums")
	public ResponseEntity<Map<String, Object>> createAuditorium(@Valid @RequestBody AuditoriumRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(cinemaService.createAuditorium(request));
	}

	@GetMapping("/api/admin/auditoriums/{auditoriumId}/seats")
	public List<Map<String, Object>> auditoriumSeats(@PathVariable long auditoriumId) {
		return cinemaService.auditoriumSeats(auditoriumId);
	}

	@PutMapping("/api/admin/auditoriums/{auditoriumId}")
	public Map<String, Object> updateAuditorium(
			@PathVariable long auditoriumId,
			@Valid @RequestBody AuditoriumUpdateRequest request) {
		return cinemaService.updateAuditorium(auditoriumId, request);
	}

	@PutMapping("/api/admin/seats/{seatId}/type")
	public Map<String, Object> updateSeatType(
			@PathVariable long seatId,
			@Valid @RequestBody SeatTypeRequest request) {
		return cinemaService.updateSeatType(seatId, request);
	}

	@GetMapping("/api/admin/showtimes")
	public List<Map<String, Object>> adminShowtimes(
			@RequestParam(required = false) Long movieId,
			@RequestParam(required = false) Long cinemaId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return cinemaService.showtimes(movieId, cinemaId, date, true);
	}

	@PostMapping("/api/admin/showtimes")
	public ResponseEntity<Map<String, Object>> createShowtime(@Valid @RequestBody ShowtimeRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(cinemaService.createShowtime(request));
	}

	@DeleteMapping("/api/admin/showtimes/{showtimeId}")
	public ResponseEntity<Void> cancelShowtime(@PathVariable long showtimeId) {
		cinemaService.cancelShowtime(showtimeId);
		return ResponseEntity.noContent().build();
	}
}
