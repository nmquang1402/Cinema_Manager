import { movieStatusLabel } from '../lib/movie.js'

export default function MovieCard({
  movie,
  isCustomer,
  isFavorite,
  savingFavorite,
  onToggleFavorite,
}) {
  return (
    <article className="movie-card">
      {movie.poster_url
        ? <img className="movie-poster" src={movie.poster_url} alt={`Áp phích phim ${movie.title}`} loading="lazy" />
        : <div className="movie-poster poster-placeholder" aria-hidden="true">NMQ</div>}
      <div className="movie-copy">
        <span className={`movie-status${movie.status === 'COMING_SOON' ? ' upcoming' : ''}`}>
          {movieStatusLabel(movie.status)}
        </span>
        <h3>{movie.title}</h3>
        <p className="movie-meta">
          <span>{movie.genres || 'Chưa phân loại'}</span>
          <span>{movie.duration_minutes} phút</span>
        </p>
        <div className="movie-actions">
          <a className="submit-button compact button-link" href={`/movies/${movie.id}#lich-chieu`}>Mua vé</a>
          <a className="secondary-button button-link" href={`/movies/${movie.id}`}>Xem chi tiết</a>
          {isCustomer && (
            <button
              className="text-button favorite-button"
              type="button"
              disabled={savingFavorite}
              aria-pressed={isFavorite}
              onClick={onToggleFavorite}
            >
              {isFavorite ? 'Bỏ lưu' : 'Lưu phim'}
            </button>
          )}
        </div>
      </div>
    </article>
  )
}
