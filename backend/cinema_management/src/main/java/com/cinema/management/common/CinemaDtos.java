package com.cinema.management.common;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class CinemaDtos {

	private CinemaDtos() {
	}

	public record MovieRequest(
			@NotBlank(message = "Vui lòng nhập tên phim")
			@Size(max = 255, message = "Tên phim quá dài")
			String title,
			String synopsis,
			@NotNull(message = "Vui lòng nhập thời lượng phim")
			@Min(value = 1, message = "Thời lượng phải lớn hơn 0")
			@Max(value = 600, message = "Thời lượng không hợp lệ")
			Integer durationMinutes,
			LocalDate releaseDate,
			@NotNull(message = "Vui lòng chọn ngày bắt đầu chiếu")
			LocalDate showingStartDate,
			@NotNull(message = "Vui lòng chọn ngày kết thúc chiếu")
			LocalDate showingEndDate,
			@Size(max = 2048, message = "Đường dẫn poster quá dài")
			String posterUrl,
			@Size(max = 2048, message = "Đường dẫn trailer quá dài")
			String trailerUrl,
			List<@NotBlank String> genres,
			List<@NotBlank String> directors,
			List<@NotBlank String> actors) {
	}

	public record CinemaRequest(
			@NotBlank(message = "Vui lòng nhập tên rạp")
			@Size(max = 150)
			String name,
			@NotBlank(message = "Vui lòng nhập địa chỉ")
			@Size(max = 500)
			String address,
			@Size(max = 20)
			String phone,
			@NotBlank(message = "Vui lòng chọn trạng thái")
			String status) {
	}

	public record AuditoriumRequest(
			@NotNull
			@Positive
			Long cinemaId,
			@NotBlank
			@Size(max = 80)
			String name,
			@NotNull
			@Min(1)
			@Max(999)
			Integer rows,
			@NotNull
			@Min(1)
			@Max(999)
			Integer columns,
			List<@NotBlank String> vipSeats) {
	}

	public record AuditoriumUpdateRequest(
			@NotBlank
			@Size(max = 80)
			String name,
			@NotBlank
			String status) {
	}

	public record SeatTypeRequest(
			@NotBlank
			String typeCode) {
	}

	public record ShowtimeRequest(
			@NotNull
			@Positive
			Long movieId,
			@NotNull
			@Positive
			Long auditoriumId,
			@NotNull
			OffsetDateTime startsAt,
			@NotNull
			@Min(0)
			Long regularPriceVnd,
			@NotNull
			@Min(0)
			Long vipPriceVnd) {
	}

	public record BookingRequest(
			@NotNull
			@Positive
			Long showtimeId,
			@NotEmpty(message = "Vui lòng chọn ít nhất một ghế")
			@Size(max = 10, message = "Mỗi lần chỉ được đặt tối đa 10 ghế")
			List<@NotNull @Positive Long> seatIds) {
	}

	public record SimulatePaymentRequest(
			@NotNull
			Boolean success) {
	}

	public record PaymentRequest(
			@NotBlank
			String provider) {
	}

	public record CounterSaleRequest(
			@NotNull
			@Positive
			Long showtimeId,
			@NotEmpty
			@Size(max = 10)
			List<@NotNull @Positive Long> seatIds,
			@NotBlank
			@Size(max = 100)
			String buyerName,
			@NotBlank
			@Size(max = 20)
			String buyerPhone) {
	}

	public record StaffRequest(
			@NotBlank
			@Size(max = 100)
			String fullName,
			@NotBlank
			@Email
			@Size(max = 190)
			String email,
			@NotBlank
			@Size(max = 20)
			String phone,
			@NotBlank(message = "Vui lòng nhập mật khẩu")
			@Size(min = 8, max = 72, message = "Mật khẩu phải có từ 8 đến 72 ký tự")
			String password,
			@Positive
			Long cinemaId) {
	}

	public record StaffUpdateRequest(
			@NotBlank
			@Size(max = 100)
			String fullName,
			@NotBlank
			@Size(max = 20)
			String phone,
			@NotNull
			@Positive
			Long cinemaId) {
	}

	public record AccountStatusRequest(
			@NotNull
			Boolean locked) {
	}

	public record ShiftRequest(
			@NotNull
			@Positive
			Long cinemaId) {
	}

	public record CheckInRequest(
			@NotBlank
			String ticketCode) {
	}
}
