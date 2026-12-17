-- Target: MySQL 8.0.16+ (CHECK constraints are enforced from 8.0.16).
-- Reset OTPs are stored as hashes with an expiry; login uses secure server sessions.
-- Poster and trailer files should be stored outside MySQL; save their URLs below.
-- Signed BIGINT identifiers match the JPA-generated users and roles tables.

CREATE DATABASE IF NOT EXISTS cinema_manager
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE cinema_manager;
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(190) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NULL,
    password VARCHAR(255) NOT NULL,
    status ENUM('ACTIVE', 'LOCKED') NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email),
    UNIQUE KEY uk_users_phone (phone)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS roles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    role_code VARCHAR(30) NOT NULL,
    role_name VARCHAR(80) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_roles_code (role_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS password_reset_otps (
    email VARCHAR(190) NOT NULL,
    otp_hash VARCHAR(100) NOT NULL,
    expires_at DATETIME NOT NULL,
    attempts TINYINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (email)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS cinemas (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(150) NOT NULL,
    address VARCHAR(500) NOT NULL,
    phone VARCHAR(20) NULL,
    status ENUM('ACTIVE', 'INACTIVE') NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_cinemas_status (status)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS staff_profiles (
    user_id BIGINT NOT NULL,
    staff_code VARCHAR(30) NOT NULL,
    cinema_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_staff_profiles_code (staff_code),
    CONSTRAINT fk_staff_profiles_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_staff_profiles_cinema FOREIGN KEY (cinema_id) REFERENCES cinemas (id)
        ON DELETE SET NULL
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS staff_shifts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    staff_user_id BIGINT NOT NULL,
    cinema_id BIGINT NOT NULL,
    started_at DATETIME NOT NULL,
    ended_at DATETIME NULL,
    status ENUM('IN_PROGRESS', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'IN_PROGRESS',
    PRIMARY KEY (id),
    KEY idx_staff_shifts_staff_status (staff_user_id, status),
    KEY idx_staff_shifts_cinema_started (cinema_id, started_at),
    CONSTRAINT fk_staff_shifts_staff FOREIGN KEY (staff_user_id) REFERENCES staff_profiles (user_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_staff_shifts_cinema FOREIGN KEY (cinema_id) REFERENCES cinemas (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS movies (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(255) NOT NULL,
    synopsis TEXT NULL,
    duration_minutes SMALLINT NOT NULL,
    release_date DATE NULL,
    showing_start_date DATE NULL,
    showing_end_date DATE NULL,
    poster_url VARCHAR(2048) NULL,
    trailer_url VARCHAR(2048) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_movies_title (title),
    KEY idx_movies_showing_period (showing_start_date, showing_end_date)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS genres (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(80) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_genres_name (name)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS movie_genres (
    movie_id BIGINT NOT NULL,
    genre_id BIGINT NOT NULL,
    PRIMARY KEY (movie_id, genre_id),
    CONSTRAINT fk_movie_genres_movie FOREIGN KEY (movie_id) REFERENCES movies (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_movie_genres_genre FOREIGN KEY (genre_id) REFERENCES genres (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS movie_people (
    id BIGINT NOT NULL AUTO_INCREMENT,
    full_name VARCHAR(150) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_movie_people_name (full_name)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS movie_credits (
    movie_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    credit_type ENUM('DIRECTOR', 'ACTOR') NOT NULL,
    PRIMARY KEY (movie_id, person_id, credit_type),
    CONSTRAINT fk_movie_credits_movie FOREIGN KEY (movie_id) REFERENCES movies (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_movie_credits_person FOREIGN KEY (person_id) REFERENCES movie_people (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS auditoriums (
    id BIGINT NOT NULL AUTO_INCREMENT,
    cinema_id BIGINT NOT NULL,
    name VARCHAR(80) NOT NULL,
    seat_rows SMALLINT NOT NULL,
    seat_columns SMALLINT NOT NULL,
    status ENUM('ACTIVE', 'INACTIVE') NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY (id),
    UNIQUE KEY uk_auditoriums_cinema_name (cinema_id, name),
    CONSTRAINT fk_auditoriums_cinema FOREIGN KEY (cinema_id) REFERENCES cinemas (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS seat_types (
    id BIGINT NOT NULL AUTO_INCREMENT,
    type_code VARCHAR(30) NOT NULL,
    type_name VARCHAR(80) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_seat_types_code (type_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS seats (
    id BIGINT NOT NULL AUTO_INCREMENT,
    auditorium_id BIGINT NOT NULL,
    seat_type_id BIGINT NOT NULL,
    seat_row VARCHAR(3) NOT NULL,
    seat_number SMALLINT NOT NULL,
    seat_code VARCHAR(10) NOT NULL,
    status ENUM('ACTIVE', 'INACTIVE') NOT NULL DEFAULT 'ACTIVE',
    PRIMARY KEY (id),
    UNIQUE KEY uk_seats_auditorium_code (auditorium_id, seat_code),
    UNIQUE KEY uk_seats_auditorium_position (auditorium_id, seat_row, seat_number),
    UNIQUE KEY uk_seats_id_auditorium (id, auditorium_id),
    CONSTRAINT fk_seats_auditorium FOREIGN KEY (auditorium_id) REFERENCES auditoriums (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_seats_type FOREIGN KEY (seat_type_id) REFERENCES seat_types (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS showtimes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    movie_id BIGINT NOT NULL,
    auditorium_id BIGINT NOT NULL,
    starts_at DATETIME NOT NULL,
    ends_at DATETIME NOT NULL,
    regular_price_vnd BIGINT NOT NULL,
    vip_price_vnd BIGINT NOT NULL,
    status ENUM('SCHEDULED', 'CANCELLED', 'COMPLETED') NOT NULL DEFAULT 'SCHEDULED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_showtimes_auditorium_start (auditorium_id, starts_at),
    UNIQUE KEY uk_showtimes_id_auditorium (id, auditorium_id),
    KEY idx_showtimes_movie_start (movie_id, starts_at),
    CONSTRAINT fk_showtimes_movie FOREIGN KEY (movie_id) REFERENCES movies (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_showtimes_auditorium FOREIGN KEY (auditorium_id) REFERENCES auditoriums (id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_showtimes_time CHECK (ends_at > starts_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS bookings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_code VARCHAR(40) NOT NULL,
    user_id BIGINT NULL,
    buyer_name VARCHAR(100) NULL,
    buyer_phone VARCHAR(20) NULL,
    sales_channel ENUM('ONLINE', 'COUNTER') NOT NULL DEFAULT 'ONLINE',
    sold_by_staff_user_id BIGINT NULL,
    showtime_id BIGINT NOT NULL,
    status ENUM('PENDING', 'BOOKED', 'CANCELLED', 'EXPIRED') NOT NULL DEFAULT 'PENDING',
    total_amount_vnd BIGINT NOT NULL,
    expires_at DATETIME NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_bookings_code (booking_code),
    UNIQUE KEY uk_bookings_id_showtime (id, showtime_id),
    KEY idx_bookings_user_created (user_id, created_at),
    KEY idx_bookings_status_expiry (status, expires_at),
    KEY idx_bookings_staff_sales (sold_by_staff_user_id, created_at),
    CONSTRAINT fk_bookings_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_sold_by_staff FOREIGN KEY (sold_by_staff_user_id) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_showtime FOREIGN KEY (showtime_id) REFERENCES showtimes (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS showtime_seats (
    id BIGINT NOT NULL AUTO_INCREMENT,
    showtime_id BIGINT NOT NULL,
    auditorium_id BIGINT NOT NULL,
    seat_id BIGINT NOT NULL,
    status ENUM('AVAILABLE', 'HELD', 'BOOKED', 'PASS_PENDING') NOT NULL DEFAULT 'AVAILABLE',
    active_booking_id BIGINT NULL,
    hold_expires_at DATETIME NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_showtime_seats_showtime_seat (showtime_id, seat_id),
    UNIQUE KEY uk_showtime_seats_id_showtime (id, showtime_id),
    KEY idx_showtime_seats_status_expiry (showtime_id, status, hold_expires_at),
    CONSTRAINT fk_showtime_seats_showtime FOREIGN KEY (showtime_id, auditorium_id)
        REFERENCES showtimes (id, auditorium_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_showtime_seats_seat FOREIGN KEY (seat_id, auditorium_id)
        REFERENCES seats (id, auditorium_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_showtime_seats_booking FOREIGN KEY (active_booking_id, showtime_id)
        REFERENCES bookings (id, showtime_id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS booking_seats (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NOT NULL,
    showtime_id BIGINT NOT NULL,
    showtime_seat_id BIGINT NOT NULL,
    price_vnd BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_booking_seats_booking_seat (booking_id, showtime_seat_id),
    KEY idx_booking_seats_showtime_seat (showtime_seat_id),
    CONSTRAINT fk_booking_seats_booking FOREIGN KEY (booking_id, showtime_id)
        REFERENCES bookings (id, showtime_id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_booking_seats_showtime_seat FOREIGN KEY (showtime_seat_id, showtime_id)
        REFERENCES showtime_seats (id, showtime_id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS tickets (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ticket_code VARCHAR(64) NOT NULL,
    booking_seat_id BIGINT NOT NULL,
    current_owner_id BIGINT NULL,
    status ENUM('BOOKED', 'PASS_PENDING', 'CHECKED_IN', 'CANCELLED') NOT NULL DEFAULT 'BOOKED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tickets_code (ticket_code),
    UNIQUE KEY uk_tickets_booking_seat (booking_seat_id),
    KEY idx_tickets_owner_status (current_owner_id, status),
    CONSTRAINT fk_tickets_booking_seat FOREIGN KEY (booking_seat_id) REFERENCES booking_seats (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_owner FOREIGN KEY (current_owner_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ticket_passes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ticket_id BIGINT NOT NULL,
    seller_id BIGINT NOT NULL,
    buyer_id BIGINT NULL,
    asking_price_vnd BIGINT NOT NULL,
    seller_refund_vnd BIGINT NULL,
    status ENUM('LISTED', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'LISTED',
    listed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at DATETIME NULL,
    PRIMARY KEY (id),
    KEY idx_ticket_passes_status_listed (status, listed_at),
    KEY idx_ticket_passes_seller (seller_id, status),
    CONSTRAINT fk_ticket_passes_ticket FOREIGN KEY (ticket_id) REFERENCES tickets (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_passes_seller FOREIGN KEY (seller_id) REFERENCES users (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_passes_buyer FOREIGN KEY (buyer_id) REFERENCES users (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS payment_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    booking_id BIGINT NULL,
    ticket_pass_id BIGINT NULL,
    related_transaction_id BIGINT NULL,
    provider ENUM('MOMO', 'ZALOPAY', 'OTHER') NOT NULL,
    transaction_type ENUM('PAYMENT', 'REFUND', 'PAYOUT') NOT NULL,
    provider_transaction_code VARCHAR(120) NULL,
    amount_vnd BIGINT NOT NULL,
    status ENUM('PENDING', 'SUCCESS', 'FAILED', 'CANCELLED') NOT NULL DEFAULT 'PENDING',
    qr_code_url VARCHAR(2048) NULL,
    checkout_url VARCHAR(2048) NULL,
    qr_image_url VARCHAR(2048) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payment_provider_code (provider, provider_transaction_code),
    KEY idx_payment_booking_status (booking_id, status),
    KEY idx_payment_pass_status (ticket_pass_id, status),
    CONSTRAINT fk_payment_booking FOREIGN KEY (booking_id) REFERENCES bookings (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_payment_ticket_pass FOREIGN KEY (ticket_pass_id) REFERENCES ticket_passes (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_payment_related_transaction FOREIGN KEY (related_transaction_id) REFERENCES payment_transactions (id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_payment_target CHECK (
        (booking_id IS NOT NULL AND ticket_pass_id IS NULL)
        OR (booking_id IS NULL AND ticket_pass_id IS NOT NULL)
    )
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ticket_checkins (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ticket_id BIGINT NOT NULL,
    staff_user_id BIGINT NOT NULL,
    checked_in_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ticket_checkins_ticket (ticket_id),
    KEY idx_ticket_checkins_staff_time (staff_user_id, checked_in_at),
    CONSTRAINT fk_ticket_checkins_ticket FOREIGN KEY (ticket_id) REFERENCES tickets (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_ticket_checkins_staff FOREIGN KEY (staff_user_id) REFERENCES staff_profiles (user_id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS movie_views (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    movie_id BIGINT NOT NULL,
    viewed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_movie_views_user_time (user_id, viewed_at),
    KEY idx_movie_views_movie_time (movie_id, viewed_at),
    CONSTRAINT fk_movie_views_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_movie_views_movie FOREIGN KEY (movie_id) REFERENCES movies (id)
        ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS movie_favorites (
    user_id BIGINT NOT NULL,
    movie_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, movie_id),
    CONSTRAINT fk_movie_favorites_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_movie_favorites_movie FOREIGN KEY (movie_id) REFERENCES movies (id)
        ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS user_genre_preferences (
    user_id BIGINT NOT NULL,
    genre_id BIGINT NOT NULL,
    preference_weight DECIMAL(5, 2) NOT NULL DEFAULT 1.00,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, genre_id),
    CONSTRAINT fk_user_genre_preferences_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_user_genre_preferences_genre FOREIGN KEY (genre_id) REFERENCES genres (id)
        ON DELETE RESTRICT
) ENGINE=InnoDB;

INSERT IGNORE INTO roles (role_code, role_name)
VALUES
    ('CUSTOMER', 'Khách hàng'),
    ('STAFF', 'Nhân viên'),
    ('ADMIN', 'Quản trị viên');

INSERT IGNORE INTO seat_types (type_code, type_name)
VALUES
    ('REGULAR', 'Ghế thường'),
    ('VIP', 'Ghế VIP');
