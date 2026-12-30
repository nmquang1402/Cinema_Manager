export default function FilterMenu({
  cinemas = [],
  selectedCinemaId = '',
  onCinemaChange,
  selectedMovieStatus = '',
  onMovieStatusChange,
  showCinemaSelector = false,
  showStatusSelector = false,
}) {
  if (!showCinemaSelector && !showStatusSelector) return null
  const selectedCinema = cinemas.find((cinema) => String(cinema.id) === String(selectedCinemaId))
  return (
    <div className="filter-menu">
      <nav className="filter-menu-inner" aria-label="Bộ lọc phim">
        <div className="filter-controls">
          {showCinemaSelector && (
            <label className="header-select">
              <span className="header-select-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" focusable="false">
                  <path d="M12 21s7-5.6 7-11a7 7 0 1 0-14 0c0 5.4 7 11 7 11Zm0-8.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5Z" />
                </svg>
              </span>
              <select
                aria-label="Chọn rạp phim"
                value={selectedCinemaId}
                onChange={(event) => onCinemaChange?.(event.target.value)}
              >
                <option value="">Tất cả rạp</option>
                {cinemas.map((cinema) => (
                  <option key={cinema.id} value={String(cinema.id)}>{cinema.name}</option>
                ))}
              </select>
            </label>
          )}
          {showStatusSelector && (
            <label className="header-select">
              <span className="header-select-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" focusable="false">
                  <path d="M4 5h16v14H4V5Zm3 3v2h2V8H7Zm0 4v2h2v-2H7Zm8-4v2h2V8h-2Zm0 4v2h2v-2h-2ZM7 15v2h2v-2H7Zm8 0v2h2v-2h-2Z" />
                </svg>
              </span>
              <select
                aria-label="Chọn trạng thái phim"
                value={selectedMovieStatus}
                onChange={(event) => onMovieStatusChange?.(event.target.value)}
              >
                <option value="">Đang chiếu &amp; sắp chiếu</option>
                <option value="NOW_SHOWING">Đang chiếu</option>
                <option value="COMING_SOON">Sắp chiếu</option>
              </select>
            </label>
          )}
        </div>
        {showCinemaSelector && selectedCinema?.address && (
          <span className="filter-location" title={selectedCinema.address}>
            <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
              <path d="M12 21s7-5.6 7-11a7 7 0 1 0-14 0c0 5.4 7 11 7 11Zm0-8.5a2.5 2.5 0 1 1 0-5 2.5 2.5 0 0 1 0 5Z" />
            </svg>
            {selectedCinema.address}
          </span>
        )}
      </nav>
    </div>
  )
}
