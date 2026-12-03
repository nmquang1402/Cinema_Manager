-- Import after cinema_manager_schema.sql into a fresh cinema_manager database.
-- Demo account password for all users: password
-- Passwords below are BCrypt hashes; do not reuse these demo credentials in production.

USE cinema_manager;
SET NAMES utf8mb4;

INSERT IGNORE INTO roles (id, role_code, role_name)
VALUES
    (1, 'CUSTOMER', 'Khách hàng'),
    (2, 'STAFF', 'Nhân viên'),
    (3, 'ADMIN', 'Quản trị viên');

INSERT IGNORE INTO seat_types (id, type_code, type_name)
VALUES
    (1, 'REGULAR', 'Ghế thường'),
    (2, 'VIP', 'Ghế VIP');

INSERT INTO users (id, email, full_name, phone, password, status)
VALUES
    (1, 'an.nguyen@example.com', 'Nguyễn An', '0901000001',
     '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ACTIVE'),
    (2, 'binh.tran@example.com', 'Trần Bình', '0901000002',
     '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ACTIVE'),
    (3, 'chi.staff@example.com', 'Lê Chi', '0901000003',
     '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ACTIVE'),
    (4, 'dung.staff@example.com', 'Phạm Dũng', '0901000004',
     '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ACTIVE'),
    (5, 'ha.admin@example.com', 'Hoàng Hà', '0901000005',
     '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'ACTIVE');

INSERT INTO user_roles (user_id, role_id)
VALUES
    (1, 1),
    (2, 1),
    (3, 2),
    (4, 2),
    (5, 3);

INSERT INTO cinemas (id, name, address, phone, status)
VALUES
    (1, 'Lumière Quận 1', '123 Đường Nguyễn Huệ, Quận 1, TP. Hồ Chí Minh', '02830000001', 'ACTIVE'),
    (2, 'Lumière Cầu Giấy', '45 Đường Trần Duy Hưng, Cầu Giấy, Hà Nội', '02430000002', 'ACTIVE'),
    (3, 'Lumière Hải Châu', '78 Đường Bạch Đằng, Hải Châu, Đà Nẵng', '02363000003', 'ACTIVE');

INSERT INTO staff_profiles (user_id, staff_code, cinema_id)
VALUES
    (3, 'STF-0001', 1),
    (4, 'STF-0002', 2);

INSERT INTO staff_shifts (id, staff_user_id, cinema_id, started_at, ended_at, status)
VALUES
    (1, 3, 1, '2026-11-25 08:00:00', NULL, 'IN_PROGRESS'),
    (2, 3, 1, '2026-11-24 08:00:00', '2026-11-24 16:00:00', 'COMPLETED'),
    (3, 4, 2, '2026-11-24 14:00:00', '2026-11-24 22:00:00', 'COMPLETED');

INSERT INTO movies
    (id, title, synopsis, duration_minutes, release_date, showing_start_date, showing_end_date,
     poster_url, trailer_url)
VALUES
    (1, 'Dải Ngân Hà', 'Một chuyến phiêu lưu vượt qua những vì sao.', 120, '2026-11-01',
     '2026-11-01', '2026-12-31',
     'https://example.com/posters/dai-ngan-ha.jpg', 'https://example.com/trailers/dai-ngan-ha'),
    (2, 'Ngày Mai Bắt Đầu', 'Câu chuyện về một khởi đầu mới.', 110, '2026-12-02',
     '2026-12-05', '2027-01-31',
     'https://example.com/posters/ngay-mai.jpg', 'https://example.com/trailers/ngay-mai'),
    (3, 'Con Đường Trở Về', 'Hành trình tìm lại gia đình và chính mình.', 105, '2026-10-15',
     '2026-10-15', '2026-11-30',
     'https://example.com/posters/con-duong.jpg', 'https://example.com/trailers/con-duong');

INSERT INTO genres (id, name)
VALUES
    (1, 'Khoa học viễn tưởng'),
    (2, 'Tâm lý'),
    (3, 'Phiêu lưu');

INSERT INTO movie_genres (movie_id, genre_id)
VALUES
    (1, 1),
    (2, 2),
    (3, 3);

INSERT INTO movie_people (id, full_name)
VALUES
    (1, 'Nguyễn Minh Đạo'),
    (2, 'Trần Khánh Linh'),
    (3, 'Lê Hoàng Nam');

INSERT INTO movie_credits (movie_id, person_id, credit_type)
VALUES
    (1, 1, 'DIRECTOR'),
    (1, 2, 'ACTOR'),
    (2, 3, 'DIRECTOR');

INSERT INTO auditoriums (id, cinema_id, name, seat_rows, seat_columns, status)
VALUES
    (1, 1, 'Phòng 1', 1, 1, 'ACTIVE'),
    (2, 2, 'Phòng 1', 1, 1, 'ACTIVE'),
    (3, 3, 'Phòng 1', 1, 1, 'ACTIVE');

INSERT INTO seats
    (id, auditorium_id, seat_type_id, seat_row, seat_number, seat_code, status)
VALUES
    (1, 1, 1, 'A', 1, 'A1', 'ACTIVE'),
    (2, 2, 2, 'A', 1, 'A1', 'ACTIVE'),
    (3, 3, 1, 'A', 1, 'A1', 'ACTIVE');

INSERT INTO showtimes
    (id, movie_id, auditorium_id, starts_at, ends_at, regular_price_vnd, vip_price_vnd, status)
VALUES
    (1, 1, 1, '2026-12-01 18:00:00', '2026-12-01 20:00:00', 100000, 150000, 'SCHEDULED'),
    (2, 2, 2, '2026-12-02 18:00:00', '2026-12-02 19:50:00', 110000, 160000, 'SCHEDULED'),
    (3, 3, 3, '2026-12-03 18:00:00', '2026-12-03 19:45:00', 100000, 150000, 'SCHEDULED');

INSERT INTO bookings
    (id, booking_code, user_id, showtime_id, status, total_amount_vnd, expires_at)
VALUES
    (1, 'BK-2026-0001', 1, 1, 'BOOKED', 100000, NULL),
    (2, 'BK-2026-0002', 1, 2, 'BOOKED', 150000, NULL),
    (3, 'BK-2026-0003', 2, 3, 'BOOKED', 100000, NULL);

INSERT INTO showtime_seats
    (id, showtime_id, auditorium_id, seat_id, status, active_booking_id, hold_expires_at)
VALUES
    (1, 1, 1, 1, 'PASS_PENDING', NULL, NULL),
    (2, 2, 2, 2, 'BOOKED', NULL, NULL),
    (3, 3, 3, 3, 'BOOKED', NULL, NULL);

INSERT INTO booking_seats (id, booking_id, showtime_id, showtime_seat_id, price_vnd)
VALUES
    (1, 1, 1, 1, 100000),
    (2, 2, 2, 2, 150000),
    (3, 3, 3, 3, 100000);

INSERT INTO tickets (id, ticket_code, booking_seat_id, current_owner_id, status)
VALUES
    (1, 'TK-2026-0001', 1, 1, 'PASS_PENDING'),
    (2, 'TK-2026-0002', 2, 2, 'BOOKED'),
    (3, 'TK-2026-0003', 3, 2, 'CHECKED_IN');

INSERT INTO ticket_passes
    (id, ticket_id, seller_id, buyer_id, asking_price_vnd, seller_refund_vnd, status, listed_at, completed_at)
VALUES
    (1, 1, 1, NULL, 90000, NULL, 'LISTED', '2026-11-25 10:00:00', NULL),
    (2, 2, 1, 2, 145000, 140000, 'COMPLETED', '2026-11-24 10:00:00', '2026-11-25 11:00:00'),
    (3, 3, 2, NULL, 95000, NULL, 'CANCELLED', '2026-11-24 12:00:00', NULL);

INSERT INTO payment_transactions
    (id, booking_id, ticket_pass_id, related_transaction_id, provider, transaction_type,
     provider_transaction_code, amount_vnd, status, qr_code_url)
VALUES
    (1, 1, NULL, NULL, 'MOMO', 'PAYMENT', 'MOMO-DEMO-0001', 100000, 'SUCCESS', NULL),
    (2, 2, NULL, NULL, 'ZALOPAY', 'PAYMENT', 'ZALO-DEMO-0002', 150000, 'SUCCESS', NULL),
    (3, 3, NULL, NULL, 'MOMO', 'PAYMENT', 'MOMO-DEMO-0003', 100000, 'SUCCESS', NULL),
    (4, NULL, 2, NULL, 'ZALOPAY', 'PAYMENT', 'ZALO-PASS-DEMO-0004', 145000, 'SUCCESS', NULL),
    (5, NULL, 2, 4, 'OTHER', 'PAYOUT', 'PAYOUT-DEMO-0005', 140000, 'SUCCESS', NULL);

INSERT INTO ticket_checkins (id, ticket_id, staff_user_id, checked_in_at)
VALUES
    (1, 3, 3, '2026-12-03 18:05:00');

INSERT INTO movie_views (id, user_id, movie_id, viewed_at)
VALUES
    (1, 1, 1, '2026-11-25 09:00:00'),
    (2, 1, 2, '2026-11-25 09:10:00'),
    (3, 2, 3, '2026-11-25 09:20:00');

INSERT INTO user_genre_preferences (user_id, genre_id, preference_weight)
VALUES
    (1, 1, 1.00),
    (1, 2, 0.80),
    (2, 3, 1.20);
