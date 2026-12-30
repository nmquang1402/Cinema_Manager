import { useEffect, useRef, useState } from 'react'
import FilterMenu from '../components/FilterMenu.jsx'
import Header from '../components/Header.jsx'
import MovieCard from '../components/MovieCard.jsx'
import SiteFooter from '../components/SiteFooter.jsx'
import { apiRequest, errorMessage } from '../lib/api.js'

const heroSlideCount = 3

export default function HomePage({
  user,
  onLogout,
  cinemas,
  selectedCinemaId,
  onCinemaChange,
  selectedMovieStatus,
  onMovieStatusChange,
}) {
  const [movies, setMovies] = useState([])
  const [favoriteIds, setFavoriteIds] = useState(new Set())
  const [query, setQuery] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [savingFavoriteId, setSavingFavoriteId] = useState(null)
  const [heroSlide, setHeroSlide] = useState(0)
  const searchBoxRef = useRef(null)
  const isCustomer = user?.roles?.includes('CUSTOMER')
  const status = selectedMovieStatus

  useEffect(() => {
    const reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
    if (reduceMotion) return undefined
    const timer = window.setTimeout(() => {
      setHeroSlide((current) => (current + 1) % heroSlideCount)
    }, 6000)
    return () => window.clearTimeout(timer)
  }, [heroSlide])

  function goToSlide(step) {
    setHeroSlide((current) => (current + step + heroSlideCount) % heroSlideCount)
  }

  useEffect(() => {
    const targetId = window.location.hash.slice(1)
    if (!targetId) return
    window.requestAnimationFrame(() => {
      document.getElementById(targetId)?.scrollIntoView({ behavior: 'smooth' })
    })
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    const params = new URLSearchParams()
    if (query.trim()) params.set('query', query.trim())
    if (status) params.set('status', status)
    const suffix = params.toString() ? `?${params}` : ''
    setLoading(true)
    setError('')
    apiRequest(`/api/customer/movies${suffix}`, { signal: controller.signal })
      .then(setMovies)
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
      .finally(() => setLoading(false))
    return () => controller.abort()
  }, [query, status])

  useEffect(() => {
    if (!isCustomer) {
      setFavoriteIds(new Set())
      return
    }
    const controller = new AbortController()
    apiRequest('/api/customer/movies/favorites', { signal: controller.signal })
      .then((favorites) => setFavoriteIds(new Set(favorites.map((movie) => String(movie.id)))))
      .catch((requestError) => {
        if (requestError.name !== 'AbortError') setError(errorMessage(requestError))
      })
    return () => controller.abort()
  }, [isCustomer])

  function scrollSearchToTop() {
    const box = searchBoxRef.current
    if (!box) return
    const header = document.querySelector('.site-header')
    const headerHeight = header ? header.getBoundingClientRect().height : 0
    const top = box.getBoundingClientRect().top + window.scrollY - headerHeight - 12
    if (window.scrollY > Math.max(0, top)) {
      window.scrollTo({ top: Math.max(0, top), behavior: 'smooth' })
    }
  }

  async function toggleFavorite(movie) {
    const movieKey = String(movie.id)
    const isFavorite = favoriteIds.has(movieKey)
    setSavingFavoriteId(movieKey)
    setError('')
    try {
      await apiRequest(`/api/customer/movies/${movie.id}/favorite`, {
        method: isFavorite ? 'DELETE' : 'POST',
      })
      setFavoriteIds((current) => {
        const next = new Set(current)
        if (isFavorite) next.delete(movieKey)
        else next.add(movieKey)
        return next
      })
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setSavingFavoriteId(null)
    }
  }

  return (
    <>
      <Header user={user} onLogout={onLogout} />
      <FilterMenu
        cinemas={cinemas}
        selectedCinemaId={selectedCinemaId}
        onCinemaChange={onCinemaChange}
        selectedMovieStatus={selectedMovieStatus}
        onMovieStatusChange={onMovieStatusChange}
        showCinemaSelector
        showStatusSelector
      />
      <main>
        <section className="home-hero" aria-roledescription="carousel" aria-label="Thông tin quảng cáo NMQ Cinema">
          <button
            type="button"
            className="hero-arrow hero-arrow-prev"
            aria-label="Slide trước"
            onClick={() => goToSlide(-1)}
          >
            <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M15 5l-7 7 7 7" /></svg>
          </button>
          <div className="hero-slides">
            {Array.from({ length: heroSlideCount }, (_, index) => (
              <div
                className={`hero-slide${index === heroSlide ? ' active' : ''}`}
                key={index}
                aria-hidden={index !== heroSlide}
              >
                <p className="hero-ad">Liên hệ quảng cáo qua email: <a href="mailto:nmquang1422003@gmail.com">nmquang1422003@gmail.com</a></p>
              </div>
            ))}
          </div>
          <button
            type="button"
            className="hero-arrow hero-arrow-next"
            aria-label="Slide sau"
            onClick={() => goToSlide(1)}
          >
            <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M9 5l7 7-7 7" /></svg>
          </button>
        </section>
        <section className="movies-section" id="phim">
          <div className="section-head">
            <div>
              <p className="section-kicker">Phim tại NMQ</p>
              <h2>Đang chiếu &amp; sắp chiếu</h2>
            </div>
            <label className="catalog-search" ref={searchBoxRef}>
              <span className="catalog-search-icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" focusable="false"><path d="M10.5 4a6.5 6.5 0 1 0 3.9 11.7l4.2 4.2 1.4-1.4-4.2-4.2A6.5 6.5 0 0 0 10.5 4Zm0 2a4.5 4.5 0 1 1 0 9 4.5 4.5 0 0 1 0-9Z" /></svg>
              </span>
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                onFocus={scrollSearchToTop}
                onPointerDown={scrollSearchToTop}
                placeholder="Tìm phim theo tên…"
                aria-label="Tìm phim"
              />
            </label>
          </div>
          {error && <p className="form-message error-message" role="alert">{error}</p>}
          {loading && <p className="empty-state">Đang tải phim…</p>}
          {!loading && movies.length === 0 && <p className="empty-state">Chưa có phim phù hợp.</p>}
          <div className="movie-grid">
            {movies.map((movie) => (
              <MovieCard
                key={movie.id}
                movie={movie}
                isCustomer={isCustomer}
                isFavorite={favoriteIds.has(String(movie.id))}
                savingFavorite={savingFavoriteId === String(movie.id)}
                onToggleFavorite={() => toggleFavorite(movie)}
              />
            ))}
          </div>
        </section>
      </main>
      <SiteFooter />
    </>
  )
}
