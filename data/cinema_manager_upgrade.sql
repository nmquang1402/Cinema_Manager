USE cinema_manager;
SET NAMES utf8mb4;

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
