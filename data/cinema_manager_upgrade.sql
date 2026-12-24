USE cinema_manager;
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS pending_registrations (
    email VARCHAR(190) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NULL,
    password_hash VARCHAR(255) NOT NULL,
    otp_hash VARCHAR(100) NOT NULL,
    expires_at DATETIME NOT NULL,
    attempts TINYINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (email),
    KEY idx_pending_registrations_phone (phone)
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

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bookings' AND column_name = 'buyer_name'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE bookings ADD COLUMN buyer_name VARCHAR(100) NULL AFTER user_id',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bookings' AND column_name = 'buyer_phone'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE bookings ADD COLUMN buyer_phone VARCHAR(20) NULL AFTER buyer_name',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bookings' AND column_name = 'sales_channel'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE bookings ADD COLUMN sales_channel ENUM(''ONLINE'', ''COUNTER'') NOT NULL DEFAULT ''ONLINE'' AFTER buyer_phone',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bookings' AND column_name = 'sold_by_staff_user_id'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE bookings ADD COLUMN sold_by_staff_user_id BIGINT NULL AFTER sales_channel',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'bookings'
        AND column_name = 'user_id' AND is_nullable = 'NO'
);
SET @upgrade_sql = IF(@upgrade_count > 0,
    'ALTER TABLE bookings MODIFY COLUMN user_id BIGINT NULL',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'bookings' AND index_name = 'idx_bookings_staff_sales'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE bookings ADD KEY idx_bookings_staff_sales (sold_by_staff_user_id, created_at)',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.table_constraints
    WHERE constraint_schema = DATABASE() AND table_name = 'bookings'
        AND constraint_name = 'fk_bookings_sold_by_staff' AND constraint_type = 'FOREIGN KEY'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE bookings ADD CONSTRAINT fk_bookings_sold_by_staff FOREIGN KEY (sold_by_staff_user_id) REFERENCES users (id) ON DELETE RESTRICT',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'tickets'
        AND column_name = 'current_owner_id' AND is_nullable = 'NO'
);
SET @upgrade_sql = IF(@upgrade_count > 0,
    'ALTER TABLE tickets MODIFY COLUMN current_owner_id BIGINT NULL',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

SET @upgrade_count = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'payment_transactions'
        AND column_name = 'provider' AND column_type LIKE '%''SEPAY''%'
);
SET @upgrade_sql = IF(@upgrade_count = 0,
    'ALTER TABLE payment_transactions MODIFY COLUMN provider ENUM(''MOMO'', ''ZALOPAY'', ''SEPAY'', ''OTHER'') NOT NULL',
    'SELECT 1');
PREPARE upgrade_stmt FROM @upgrade_sql;
EXECUTE upgrade_stmt;
DEALLOCATE PREPARE upgrade_stmt;

CREATE TABLE IF NOT EXISTS chat_conversations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_chat_conversations_user_updated (user_id, updated_at),
    CONSTRAINT fk_chat_conversations_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS chat_messages (
    id BIGINT NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT NOT NULL,
    role ENUM('user', 'assistant', 'tool', 'system') NOT NULL,
    content MEDIUMTEXT NOT NULL,
    tool_calls JSON NULL,
    tool_call_id VARCHAR(64) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_chat_messages_conversation_created (conversation_id, created_at),
    CONSTRAINT fk_chat_messages_conversation FOREIGN KEY (conversation_id) REFERENCES chat_conversations (id)
        ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS chat_actions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT NOT NULL,
    message_id BIGINT NULL,
    action_type VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL,
    booking_id BIGINT NULL,
    payload JSON NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_chat_actions_conversation_status (conversation_id, status),
    CONSTRAINT fk_chat_actions_conversation FOREIGN KEY (conversation_id) REFERENCES chat_conversations (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_chat_actions_booking FOREIGN KEY (booking_id) REFERENCES bookings (id)
        ON DELETE SET NULL
) ENGINE=InnoDB;
