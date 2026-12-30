import { useEffect, useState } from 'react'
import { apiRequest, errorMessage, formatDateTime, formatMoney } from '../lib/api.js'

const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' })
const monthStart = () => `${today().slice(0, 7)}-01`
const currentDateTimeLocal = () => {
  const now = new Date()
  now.setMinutes(now.getMinutes() - now.getTimezoneOffset())
  return now.toISOString().slice(0, 16)
}
const emptyMovie = () => ({
  id: '',
  title: '',
  synopsis: '',
  durationMinutes: 120,
  releaseDate: today(),
  showingStartDate: '',
  showingEndDate: '',
  posterUrl: '',
  trailerUrl: '',
  genres: '',
  directors: '',
  actors: '',
})

const sections = [
  ['movies', 'Phim'],
  ['cinemas', 'Rạp & phòng'],
  ['showtimes', 'Suất chiếu'],
  ['accounts', 'Tài khoản'],
  ['staff', 'Nhân viên'],
  ['reports', 'Báo cáo'],
]

const accountRoleLabels = {
  CUSTOMER: 'Khách hàng',
  STAFF: 'Nhân viên',
  ADMIN: 'Quản trị viên',
}

function localizedAccountRoles(roles) {
  return String(roles || '')
    .split(',')
    .map((role) => accountRoleLabels[role.trim()] || role.trim())
    .filter(Boolean)
}

function splitNames(value) {
  return value.split(',').map((item) => item.trim()).filter(Boolean)
}

function movieStatusLabel(status) {
  if (status === 'NOW_SHOWING') return 'Đang chiếu'
  if (status === 'COMING_SOON') return 'Sắp chiếu'
  if (status === 'ENDED') return 'Đã hết đợt chiếu'
  if (status === 'UNSCHEDULED') return 'Chưa xếp lịch chiếu'
  return status
}

function defaultVipSeats(rows, columns) {
  const rowCount = Number(rows)
  const columnCount = Number(columns)
  if (rowCount < 3 || columnCount < 3) return []

  const rowLabel = (rowNumber) => {
    let label = ''
    let current = rowNumber
    while (current > 0) {
      current -= 1
      label = String.fromCharCode(65 + current % 26) + label
      current = Math.floor(current / 26)
    }
    return label
  }

  const seats = []
  for (let row = 2; row < rowCount; row += 1) {
    for (let column = 2; column < columnCount; column += 1) {
      seats.push(`${rowLabel(row)}${column}`)
    }
  }
  return seats
}

function showtimeDate(value) {
  if (!value) return null
  const text = String(value)
  const date = new Date(/[zZ]|[+-]\d\d:\d\d$/.test(text) ? text : `${text.replace(' ', 'T')}Z`)
  return Number.isNaN(date.getTime()) ? null : date
}

function showtimeDateKey(value) {
  const date = showtimeDate(value)
  if (!date) return ''
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Ho_Chi_Minh',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(date)
  const part = (type) => parts.find((item) => item.type === type)?.value
  return `${part('year')}-${part('month')}-${part('day')}`
}

function showtimeDateLabel(dateKey) {
  const date = new Date(`${dateKey}T12:00:00+07:00`)
  return new Intl.DateTimeFormat('vi-VN', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'Asia/Ho_Chi_Minh',
  }).format(date)
}

function showtimeTime(value) {
  const date = showtimeDate(value)
  if (!date) return formatDateTime(value)
  return new Intl.DateTimeFormat('vi-VN', {
    hour: '2-digit',
    minute: '2-digit',
    timeZone: 'Asia/Ho_Chi_Minh',
  }).format(date)
}

function showtimeHasStarted(value) {
  const date = showtimeDate(value)
  return Boolean(date && date.getTime() <= Date.now())
}

const showtimeStatusLabels = {
  SCHEDULED: 'Đã xếp lịch',
  CANCELLED: 'Đã hủy',
  COMPLETED: 'Đã hoàn tất',
}

export default function AdminWorkspace() {
  const [tab, setTab] = useState('movies')
  const [movies, setMovies] = useState([])
  const [cinemas, setCinemas] = useState([])
  const [auditoriums, setAuditoriums] = useState([])
  const [showtimes, setShowtimes] = useState([])
  const [users, setUsers] = useState([])
  const [staff, setStaff] = useState([])
  const [report, setReport] = useState(null)
  const [movieForm, setMovieForm] = useState(emptyMovie)
  const [cinemaForm, setCinemaForm] = useState({ name: '', address: '', phone: '', status: 'ACTIVE' })
  const [roomForm, setRoomForm] = useState({ cinemaId: '', name: '', rows: 5, columns: 6, vipSeats: '' })
  const [showtimeForm, setShowtimeForm] = useState({
    movieId: '',
    auditoriumId: '',
    startsAt: '',
    regularPriceVnd: 100000,
    vipPriceVnd: 150000,
  })
  const [staffForm, setStaffForm] = useState({ fullName: '', email: '', phone: '', password: '' })
  const [search, setSearch] = useState('')
  const [reportDates, setReportDates] = useState({ from: monthStart(), to: today() })
  const [expandedRoom, setExpandedRoom] = useState(null)
  const [roomSeats, setRoomSeats] = useState([])
  const [showtimeToCancel, setShowtimeToCancel] = useState(null)
  const [showtimeFilters, setShowtimeFilters] = useState({ date: '', cinemaId: '', movieId: '', status: '' })
  const [posterUploading, setPosterUploading] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const schedulableMovies = movies.filter((movie) => ['NOW_SHOWING', 'COMING_SOON'].includes(movie.status))
  const selectedShowtimeMovie = schedulableMovies.find(
    (movie) => String(movie.id) === String(showtimeForm.movieId),
  )
  const nowForInput = currentDateTimeLocal()
  const releaseStartForInput = selectedShowtimeMovie?.release_date
    ? `${String(selectedShowtimeMovie.release_date).slice(0, 10)}T00:00`
    : ''
  const showingStartForInput = selectedShowtimeMovie?.showing_start_date
    ? `${String(selectedShowtimeMovie.showing_start_date).slice(0, 10)}T00:00`
    : ''
  const showtimeStartMin = [releaseStartForInput, showingStartForInput, nowForInput]
    .filter(Boolean)
    .sort()
    .at(-1)
  const showingEndDateForInput = selectedShowtimeMovie?.showing_end_date
    ? String(selectedShowtimeMovie.showing_end_date).slice(0, 10)
    : ''
  const showtimeStartMax = showingEndDateForInput ? `${showingEndDateForInput}T23:59` : undefined
  const schedulableAuditoriums = auditoriums.filter(
    (room) => room.status === 'ACTIVE' && room.cinema_status === 'ACTIVE',
  )
  const showtimeCinemaOptions = [...new Map(showtimes.map((item) => [
    String(item.cinema_id),
    { id: item.cinema_id, name: item.cinema_name },
  ])).values()]
  const showtimeMovieOptions = [...new Map(showtimes.map((item) => [
    String(item.movie_id),
    { id: item.movie_id, title: item.movie_title },
  ])).values()]
  const filteredShowtimes = showtimes.filter((item) => (
    (!showtimeFilters.date || showtimeDateKey(item.starts_at) === showtimeFilters.date)
    && (!showtimeFilters.cinemaId || String(item.cinema_id) === showtimeFilters.cinemaId)
    && (!showtimeFilters.movieId || String(item.movie_id) === showtimeFilters.movieId)
    && (!showtimeFilters.status || item.status === showtimeFilters.status)
  ))
  const showtimeDateGroups = filteredShowtimes.reduce((groups, item) => {
    const dateKey = showtimeDateKey(item.starts_at) || 'unknown'
    if (!groups[dateKey]) groups[dateKey] = []
    groups[dateKey].push(item)
    return groups
  }, {})

  async function loadUsers(query = search) {
    const params = new URLSearchParams()
    if (query.trim()) params.set('query', query.trim())
    const queryString = params.toString()
    setUsers(await apiRequest(`/api/admin/customers${queryString ? `?${queryString}` : ''}`))
  }

  async function loadSection(section = tab) {
    setError('')
    if (section === 'movies') setMovies(await apiRequest('/api/admin/movies'))
    if (section === 'cinemas') {
      const [nextCinemas, nextRooms] = await Promise.all([
        apiRequest('/api/admin/cinemas'),
        apiRequest('/api/admin/auditoriums'),
      ])
      setCinemas(nextCinemas)
      setAuditoriums(nextRooms)
    }
    if (section === 'showtimes') {
      const [nextMovies, nextRooms, nextShowtimes] = await Promise.all([
        apiRequest('/api/admin/movies'),
        apiRequest('/api/admin/auditoriums'),
        apiRequest('/api/admin/showtimes'),
      ])
      setMovies(nextMovies)
      setAuditoriums(nextRooms)
      setShowtimes(nextShowtimes)
    }
    if (section === 'accounts') await loadUsers()
    if (section === 'staff') {
      setStaff(await apiRequest('/api/admin/staff'))
    }
  }

  useEffect(() => {
    loadSection(tab).catch((requestError) => setError(errorMessage(requestError)))
  }, [tab])

  async function perform(callback, successMessage, refresh = true) {
    setError('')
    setMessage('')
    setBusy(true)
    try {
      await callback()
      if (refresh) await loadSection()
      if (successMessage) setMessage(successMessage)
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setBusy(false)
    }
  }

  async function submitMovie(event) {
    event.preventDefault()
    if (movieForm.releaseDate && movieForm.showingStartDate && movieForm.showingStartDate < movieForm.releaseDate) {
      setError('Ngày bắt đầu chiếu phải từ ngày phát hành phim trở đi')
      setMessage('')
      return
    }
    const editing = Boolean(movieForm.id)
    const payload = {
      title: movieForm.title,
      synopsis: movieForm.synopsis,
      durationMinutes: Number(movieForm.durationMinutes),
      releaseDate: movieForm.releaseDate || null,
      showingStartDate: movieForm.showingStartDate,
      showingEndDate: movieForm.showingEndDate,
      posterUrl: movieForm.posterUrl || null,
      trailerUrl: movieForm.trailerUrl || null,
      genres: splitNames(movieForm.genres),
      directors: splitNames(movieForm.directors),
      actors: splitNames(movieForm.actors),
    }
    await perform(async () => {
      await apiRequest(editing ? `/api/admin/movies/${movieForm.id}` : '/api/admin/movies', {
        method: editing ? 'PUT' : 'POST',
        body: JSON.stringify(payload),
      })
      setMovieForm(emptyMovie())
    }, editing ? 'Đã cập nhật phim.' : 'Đã thêm phim.')
  }

  function editMovie(movie) {
    setMovieForm({
      id: String(movie.id),
      title: movie.title || '',
      synopsis: movie.synopsis || '',
      durationMinutes: movie.duration_minutes || 120,
      releaseDate: movie.release_date ? String(movie.release_date).slice(0, 10) : '',
      showingStartDate: movie.showing_start_date ? String(movie.showing_start_date).slice(0, 10) : '',
      showingEndDate: movie.showing_end_date ? String(movie.showing_end_date).slice(0, 10) : '',
      posterUrl: movie.poster_url || '',
      trailerUrl: movie.trailer_url || '',
      genres: movie.genres || '',
      directors: movie.directors || '',
      actors: movie.actors || '',
    })
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  async function uploadPoster(event) {
    const file = event.target.files?.[0]
    if (!file) return
    setError('')
    setMessage('')
    setPosterUploading(true)
    try {
      const form = new FormData()
      form.append('file', file)
      const uploaded = await apiRequest('/api/admin/media', { method: 'POST', body: form })
      if (!uploaded?.url) throw new Error('Không nhận được đường dẫn ảnh sau khi tải lên.')
      setMovieForm((current) => ({ ...current, posterUrl: uploaded.url }))
      setMessage('Đã tải ảnh poster lên.')
    } catch (requestError) {
      setError(errorMessage(requestError))
    } finally {
      setPosterUploading(false)
      event.target.value = ''
    }
  }

  async function submitCinema(event) {
    event.preventDefault()
    await perform(async () => {
      await apiRequest('/api/admin/cinemas', { method: 'POST', body: JSON.stringify(cinemaForm) })
      setCinemaForm({ name: '', address: '', phone: '', status: 'ACTIVE' })
    }, 'Đã thêm rạp.')
  }

  async function toggleCinema(cinema) {
    await perform(() => apiRequest(`/api/admin/cinemas/${cinema.id}`, {
      method: 'PUT',
      body: JSON.stringify({
        name: cinema.name,
        address: cinema.address,
        phone: cinema.phone,
        status: cinema.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE',
      }),
    }), 'Đã cập nhật trạng thái rạp.')
  }

  async function toggleAuditorium(room) {
    await perform(() => apiRequest(`/api/admin/auditoriums/${room.id}`, {
      method: 'PUT',
      body: JSON.stringify({
        name: room.name,
        status: room.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE',
      }),
    }), 'Đã cập nhật trạng thái phòng chiếu.')
  }

  async function submitRoom(event) {
    event.preventDefault()
    const customVipSeats = splitNames(roomForm.vipSeats)
    await perform(async () => {
      await apiRequest('/api/admin/auditoriums', {
        method: 'POST',
        body: JSON.stringify({
          cinemaId: Number(roomForm.cinemaId),
          name: roomForm.name,
          rows: Number(roomForm.rows),
          columns: Number(roomForm.columns),
          vipSeats: customVipSeats.length
            ? customVipSeats
            : defaultVipSeats(roomForm.rows, roomForm.columns),
        }),
      })
      setRoomForm({ cinemaId: '', name: '', rows: 5, columns: 6, vipSeats: '' })
    }, 'Đã tạo phòng và sơ đồ ghế.')
  }

  async function toggleRoomSeats(roomId) {
    if (expandedRoom === roomId) {
      setExpandedRoom(null)
      setRoomSeats([])
      return
    }
    await perform(async () => {
      setRoomSeats(await apiRequest(`/api/admin/auditoriums/${roomId}/seats`))
      setExpandedRoom(roomId)
    }, '', false)
  }

  async function submitShowtime(event) {
    event.preventDefault()
    const selectedMovie = schedulableMovies.find(
      (movie) => String(movie.id) === String(showtimeForm.movieId),
    )
    const endDate = selectedMovie?.showing_end_date
      ? String(selectedMovie.showing_end_date).slice(0, 10)
      : ''
    if (endDate && showtimeForm.startsAt && showtimeForm.startsAt.slice(0, 10) > endDate) {
      setError('Suất chiếu không được vượt quá ngày kết thúc chiếu của phim')
      setMessage('')
      return
    }
    await perform(() => apiRequest('/api/admin/showtimes', {
      method: 'POST',
      body: JSON.stringify({
        movieId: Number(showtimeForm.movieId),
        auditoriumId: Number(showtimeForm.auditoriumId),
        startsAt: new Date(showtimeForm.startsAt).toISOString(),
        regularPriceVnd: Number(showtimeForm.regularPriceVnd),
        vipPriceVnd: Number(showtimeForm.vipPriceVnd),
      }),
    }), 'Đã tạo suất chiếu.')
  }

  async function cancelShowtime(showtimeId) {
    await perform(async () => {
      await apiRequest(`/api/admin/showtimes/${showtimeId}`, { method: 'DELETE' })
      setShowtimes((current) => current.map((item) => (
        String(item.id) === String(showtimeId) ? { ...item, status: 'CANCELLED' } : item
      )))
      setShowtimeToCancel(null)
    }, 'Đã hủy suất chiếu.', false)
  }

  async function toggleAccount(user) {
    await perform(() => apiRequest(`/api/admin/users/${user.id}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ locked: user.status !== 'LOCKED' }),
    }), user.status === 'LOCKED' ? 'Đã mở khóa tài khoản.' : 'Đã khóa tài khoản.')
  }

  async function submitStaff(event) {
    event.preventDefault()
    await perform(async () => {
      await apiRequest('/api/admin/staff', {
        method: 'POST',
        body: JSON.stringify(staffForm),
      })
      setStaffForm({ fullName: '', email: '', phone: '', password: '' })
    }, 'Đã tạo tài khoản nhân viên.')
  }

  async function deleteStaff(employee) {
    if (!window.confirm(`Xóa tài khoản nhân viên ${employee.full_name}?`)) return
    await perform(
      () => apiRequest(`/api/admin/staff/${employee.id}`, { method: 'DELETE' }),
      'Đã xóa tài khoản nhân viên.',
    )
  }

  async function runReport(event) {
    event.preventDefault()
    await perform(async () => {
      const params = new URLSearchParams(reportDates)
      setReport(await apiRequest(`/api/admin/reports/revenue?${params}`))
    }, '', false)
  }

  return (
    <div className="workspace-content">
      <nav className="workspace-tabs menu-bar" aria-label="Chức năng quản trị">
        {sections.map(([value, label]) => (
          <button className={tab === value ? 'active' : ''} key={value} onClick={() => setTab(value)} type="button">{label}</button>
        ))}
      </nav>
      {error && <p className="form-message error-message" role="alert">{error}</p>}
      {message && <p className="form-message success-message" role="status">{message}</p>}

      {tab === 'movies' && (
        <div className="workspace-columns">
          <section className="panel">
            <div className="panel-heading"><div><p className="eyebrow">{movieForm.id ? 'CHỈNH SỬA' : 'DANH MỤC'}</p><h2>{movieForm.id ? 'Cập nhật phim' : 'Thêm phim'}</h2></div></div>
            <form className="stack-form" onSubmit={submitMovie}>
              <label className="field">Tên phim<input value={movieForm.title} onChange={(event) => setMovieForm({ ...movieForm, title: event.target.value })} required maxLength={255} /></label>
              <label className="field">Mô tả<textarea rows="3" value={movieForm.synopsis} onChange={(event) => setMovieForm({ ...movieForm, synopsis: event.target.value })} /></label>
              <div className="form-grid">
                <label className="field">Thời lượng (phút)<input type="number" min="1" max="600" value={movieForm.durationMinutes} onChange={(event) => setMovieForm({ ...movieForm, durationMinutes: event.target.value })} required /></label>
                <label className="field">Ngày phát hành<input type="date" value={movieForm.releaseDate} onChange={(event) => setMovieForm({ ...movieForm, releaseDate: event.target.value })} /></label>
              </div>
              <div className="form-grid">
                <label className="field">Bắt đầu chiếu<input type="date" min={movieForm.releaseDate || undefined} value={movieForm.showingStartDate} onChange={(event) => setMovieForm({ ...movieForm, showingStartDate: event.target.value })} required /></label>
                <label className="field">Kết thúc chiếu<input type="date" min={movieForm.showingStartDate || undefined} value={movieForm.showingEndDate} onChange={(event) => setMovieForm({ ...movieForm, showingEndDate: event.target.value })} required /></label>
              </div>
              <p className="helper-text">Trạng thái sẽ tự động chuyển giữa sắp chiếu, đang chiếu và đã hết theo khoảng thời gian này.</p>
              <label className="field">Thể loại (phân cách bằng dấu phẩy)<input value={movieForm.genres} onChange={(event) => setMovieForm({ ...movieForm, genres: event.target.value })} placeholder="Hành động, Phiêu lưu" /></label>
              <label className="field">Đạo diễn<input value={movieForm.directors} onChange={(event) => setMovieForm({ ...movieForm, directors: event.target.value })} /></label>
              <label className="field">Diễn viên<input value={movieForm.actors} onChange={(event) => setMovieForm({ ...movieForm, actors: event.target.value })} /></label>
              <label className="field">Poster URL<input type="url" value={movieForm.posterUrl} onChange={(event) => setMovieForm({ ...movieForm, posterUrl: event.target.value })} /></label>
              <label className="field">
                Tải ảnh poster lên
                <input type="file" accept="image/jpeg,image/png,image/webp" disabled={posterUploading} onChange={uploadPoster} />
              </label>
              {posterUploading && <p className="helper-text">Đang tải ảnh lên…</p>}
              {movieForm.posterUrl && <img className="movie-poster poster-preview" src={movieForm.posterUrl} alt="Xem trước poster" />}
              <label className="field">Trailer URL<input type="url" value={movieForm.trailerUrl} onChange={(event) => setMovieForm({ ...movieForm, trailerUrl: event.target.value })} /></label>
              <div className="button-row">
                <button className="submit-button compact" type="submit" disabled={busy}>{movieForm.id ? 'Lưu thay đổi' : 'Thêm phim'}</button>
                {movieForm.id && <button className="secondary-button" type="button" onClick={() => setMovieForm(emptyMovie())}>Bỏ chỉnh sửa</button>}
              </div>
            </form>
          </section>
          <section className="panel">
            <div className="panel-heading"><div><p className="eyebrow">DỮ LIỆU</p><h2>Danh sách phim</h2></div></div>
            <div className="record-list">
              {movies.map((movie) => (
                <article className="record-card" key={movie.id}>
                  <div><strong>{movie.title}</strong><p>{movieStatusLabel(movie.status)} · {movie.showing_start_date ? String(movie.showing_start_date).slice(0, 10) : 'Chưa đặt ngày'} – {movie.showing_end_date ? String(movie.showing_end_date).slice(0, 10) : 'Chưa đặt ngày'} · {movie.duration_minutes} phút · {movie.genres || 'Chưa phân loại'}</p></div>
                  <div className="button-row">
                    <button className="secondary-button" type="button" onClick={() => editMovie(movie)}>Sửa</button>
                    <button className="secondary-button danger-button" type="button" disabled={busy} onClick={() => {
                      if (window.confirm(`Xóa phim “${movie.title}”?`)) perform(() => apiRequest(`/api/admin/movies/${movie.id}`, { method: 'DELETE' }), 'Đã xóa phim.')
                    }}>Xóa</button>
                  </div>
                </article>
              ))}
              {movies.length === 0 && <p className="empty-state">Chưa có phim.</p>}
            </div>
          </section>
        </div>
      )}

      {tab === 'cinemas' && (
        <div className="workspace-columns">
          <section className="panel">
            <div className="panel-heading"><div><p className="eyebrow">ĐỊA ĐIỂM</p><h2>Thêm rạp</h2></div></div>
            <form className="stack-form" onSubmit={submitCinema}>
              <label className="field">Tên rạp<input value={cinemaForm.name} onChange={(event) => setCinemaForm({ ...cinemaForm, name: event.target.value })} required /></label>
              <label className="field">Địa chỉ<input value={cinemaForm.address} onChange={(event) => setCinemaForm({ ...cinemaForm, address: event.target.value })} required /></label>
              <label className="field">Số điện thoại<input value={cinemaForm.phone} onChange={(event) => setCinemaForm({ ...cinemaForm, phone: event.target.value })} /></label>
              <button className="submit-button" type="submit" disabled={busy}>Tạo rạp</button>
            </form>
          </section>
          <section className="panel">
            <div className="panel-heading"><div><p className="eyebrow">CẤU HÌNH</p><h2>Tạo phòng chiếu</h2></div></div>
            <form className="stack-form" onSubmit={submitRoom}>
              <label className="field">Rạp<select required value={roomForm.cinemaId} onChange={(event) => setRoomForm({ ...roomForm, cinemaId: event.target.value })}><option value="">Chọn rạp</option>{cinemas.map((cinema) => <option key={cinema.id} value={cinema.id}>{cinema.name}</option>)}</select></label>
              <label className="field">Tên phòng<input value={roomForm.name} onChange={(event) => setRoomForm({ ...roomForm, name: event.target.value })} required /></label>
              <div className="form-grid">
                <label className="field">Số hàng<input type="number" min="1" max="30" value={roomForm.rows} onChange={(event) => setRoomForm({ ...roomForm, rows: event.target.value })} required /></label>
                <label className="field">Số ghế mỗi hàng<input type="number" min="1" max="40" value={roomForm.columns} onChange={(event) => setRoomForm({ ...roomForm, columns: event.target.value })} required /></label>
              </div>
              <p className="helper-text">Mặc định 5 hàng × 6 ghế = 30 ghế.</p>
              <label className="field">Mã ghế VIP tùy chỉnh, cách nhau bằng dấu phẩy<input value={roomForm.vipSeats} onChange={(event) => setRoomForm({ ...roomForm, vipSeats: event.target.value })} placeholder="Để trống để dùng bố trí mặc định" /></label>
              <p className="helper-text">Mặc định: từ hàng 2 đến áp chót, lấy các ghế giữa và chừa ghế ngoài cùng mỗi bên.</p>
              <button className="submit-button" type="submit" disabled={busy}>Tạo phòng & ghế</button>
            </form>
          </section>
          <section className="panel panel-wide">
            <div className="panel-heading"><div><p className="eyebrow">CƠ SỞ VẬT CHẤT</p><h2>Rạp & phòng hiện có</h2></div></div>
            <div className="cinema-groups">
              {cinemas.map((cinema) => (
                <section className="cinema-group" key={`cinema-${cinema.id}`}>
                  <header className="cinema-group-heading">
                    <div>
                      <h3>{cinema.name}</h3>
                      <p>{cinema.address} · {cinema.phone || 'Chưa có số điện thoại'} · {cinema.status}</p>
                    </div>
                    <button className="secondary-button" type="button" disabled={busy} onClick={() => toggleCinema(cinema)}>{cinema.status === 'ACTIVE' ? 'Ngừng hoạt động' : 'Kích hoạt'}</button>
                  </header>
                  <div className="cinema-room-list">
                    {auditoriums.filter((room) => Number(room.cinema_id) === Number(cinema.id)).map((room) => (
                      <article className="record-card room-record" key={`room-${room.id}`}>
                        <div>
                          <strong>{room.name}</strong>
                          <p>{room.seat_rows} hàng × {room.seat_columns} ghế · {room.seat_count} ghế · {room.status}</p>
                          <button className="link-button" type="button" onClick={() => toggleRoomSeats(room.id)}>{expandedRoom === room.id ? 'Ẩn sơ đồ ghế' : 'Xem sơ đồ ghế'}</button>
                          {expandedRoom === room.id && (
                            <div className="admin-seat-map">
                              <p className="screen-label">MÀN HÌNH</p>
                              <div className="admin-seat-map-scroll">
                                <div className="admin-seat-grid" style={{ '--seat-columns': room.seat_columns }}>
                                  {roomSeats.map((seat) => (
                                    <span className={`admin-seat ${seat.seat_type.toLowerCase()}${seat.status !== 'ACTIVE' ? ' inactive' : ''}`} key={seat.id} title={`${seat.seat_code} · ${seat.seat_type} · ${seat.status}`}>
                                      {seat.seat_code}
                                    </span>
                                  ))}
                                </div>
                              </div>
                              {roomSeats.length === 0 && <p className="empty-state">Phòng chưa có ghế.</p>}
                              <div className="seat-legend">
                                <span><i className="seat-dot available" /> Ghế thường</span>
                                <span><i className="seat-dot vip" /> VIP</span>
                                <span><i className="seat-dot inactive" /> Ngừng hoạt động</span>
                              </div>
                            </div>
                          )}
                        </div>
                        <button className={`secondary-button${room.status === 'ACTIVE' ? ' danger-button' : ''}`} type="button" disabled={busy} onClick={() => toggleAuditorium(room)}>{room.status === 'ACTIVE' ? 'Ngừng hoạt động' : 'Kích hoạt'}</button>
                      </article>
                    ))}
                    {auditoriums.every((room) => Number(room.cinema_id) !== Number(cinema.id)) && <p className="empty-state">Rạp này chưa có phòng chiếu.</p>}
                  </div>
                </section>
              ))}
              {cinemas.length === 0 && <p className="empty-state">{auditoriums.length ? 'Không tìm thấy rạp của các phòng chiếu.' : 'Chưa có rạp hoặc phòng chiếu.'}</p>}
            </div>
          </section>
        </div>
      )}

      {tab === 'showtimes' && (
        <div className="workspace-columns showtime-workspace-columns">
          <section className="panel showtime-create-panel">
            <div className="panel-heading"><div><p className="eyebrow">LỊCH CHIẾU</p><h2>Tạo suất chiếu</h2></div></div>
            <form className="stack-form" onSubmit={submitShowtime}>
              <label className="field">Phim<select required value={showtimeForm.movieId} onChange={(event) => setShowtimeForm({ ...showtimeForm, movieId: event.target.value })}><option value="">Chọn phim</option>{schedulableMovies.map((movie) => <option key={movie.id} value={movie.id}>{movie.title} · {movie.status}</option>)}</select></label>
              {schedulableMovies.length === 0 && <p className="helper-text">Chưa có phim đang chiếu hoặc sắp chiếu để xếp lịch.</p>}
              <label className="field">Phòng<select required value={showtimeForm.auditoriumId} onChange={(event) => setShowtimeForm({ ...showtimeForm, auditoriumId: event.target.value })}><option value="">Chọn phòng đang hoạt động</option>{schedulableAuditoriums.map((room) => <option key={room.id} value={room.id}>{room.cinema_name} · {room.name}</option>)}</select></label>
              {schedulableAuditoriums.length === 0 && <p className="helper-text">Chưa có phòng thuộc rạp đang hoạt động.</p>}
              <label className="field">Thời gian bắt đầu<input type="datetime-local" min={showtimeStartMin} max={showtimeStartMax} value={showtimeForm.startsAt} onChange={(event) => setShowtimeForm({ ...showtimeForm, startsAt: event.target.value })} required /></label>
              <div className="form-grid">
                <label className="field">Giá thường (VND)<input type="number" min="0" value={showtimeForm.regularPriceVnd} onChange={(event) => setShowtimeForm({ ...showtimeForm, regularPriceVnd: event.target.value })} required /></label>
                <label className="field">Giá VIP (VND)<input type="number" min="0" value={showtimeForm.vipPriceVnd} onChange={(event) => setShowtimeForm({ ...showtimeForm, vipPriceVnd: event.target.value })} required /></label>
              </div>
              <button className="submit-button" type="submit" disabled={busy || schedulableMovies.length === 0 || schedulableAuditoriums.length === 0}>Tạo lịch chiếu</button>
            </form>
          </section>
          <section className="panel showtime-management-panel">
            <div className="panel-heading">
              <div><p className="eyebrow">KẾ HOẠCH</p><h2>Suất chiếu</h2></div>
              <span className="showtime-count">{filteredShowtimes.length} / {showtimes.length} suất</span>
            </div>
            <div className="showtime-filters" aria-label="Lọc suất chiếu">
              <label className="field">Ngày chiếu
                <input type="date" value={showtimeFilters.date} onChange={(event) => setShowtimeFilters({ ...showtimeFilters, date: event.target.value })} />
              </label>
              <label className="field">Rạp
                <select value={showtimeFilters.cinemaId} onChange={(event) => setShowtimeFilters({ ...showtimeFilters, cinemaId: event.target.value })}>
                  <option value="">Tất cả rạp</option>
                  {showtimeCinemaOptions.map((cinema) => <option key={cinema.id} value={cinema.id}>{cinema.name}</option>)}
                </select>
              </label>
              <label className="field">Phim
                <select value={showtimeFilters.movieId} onChange={(event) => setShowtimeFilters({ ...showtimeFilters, movieId: event.target.value })}>
                  <option value="">Tất cả phim</option>
                  {showtimeMovieOptions.map((movie) => <option key={movie.id} value={movie.id}>{movie.title}</option>)}
                </select>
              </label>
              <label className="field">Trạng thái
                <select value={showtimeFilters.status} onChange={(event) => setShowtimeFilters({ ...showtimeFilters, status: event.target.value })}>
                  <option value="">Tất cả trạng thái</option>
                  <option value="SCHEDULED">Đã xếp lịch</option>
                  <option value="CANCELLED">Đã hủy</option>
                  <option value="COMPLETED">Đã hoàn tất</option>
                </select>
              </label>
            </div>
            {(showtimeFilters.date || showtimeFilters.cinemaId || showtimeFilters.movieId || showtimeFilters.status) && (
              <button className="link-button showtime-filter-reset" type="button" onClick={() => setShowtimeFilters({ date: '', cinemaId: '', movieId: '', status: '' })}>Xóa bộ lọc</button>
            )}
            {showtimes.length === 0 && <p className="empty-state">Chưa có suất chiếu. Tạo suất mới bằng biểu mẫu bên cạnh.</p>}
            {showtimes.length > 0 && filteredShowtimes.length === 0 && <p className="empty-state">Không có suất chiếu phù hợp với bộ lọc.</p>}
            <div className="showtime-day-list">
              {Object.entries(showtimeDateGroups).map(([dateKey, items]) => (
                <section className="showtime-day-group" key={dateKey}>
                  <header className="showtime-day-heading">
                    <h3>{dateKey === 'unknown' ? 'Ngày chưa xác định' : showtimeDateLabel(dateKey)}</h3>
                    <span>{items.length} suất</span>
                  </header>
                  <div className="showtime-record-list">
                    {items.map((item) => {
                      const hasStarted = item.status === 'SCHEDULED' && showtimeHasStarted(item.starts_at)
                      return (
                        <article className="showtime-record" key={item.id}>
                          <time className="showtime-time" dateTime={item.starts_at}>{showtimeTime(item.starts_at)}</time>
                          <div className="showtime-record-details">
                          <div className="showtime-record-title">
                            <strong>{item.movie_title}</strong>
                            <span className={`showtime-status ${hasStarted ? 'started' : item.status.toLowerCase()}`}>
                              {hasStarted ? 'Đã bắt đầu' : showtimeStatusLabels[item.status] || item.status}
                            </span>
                          </div>
                          <p>{item.cinema_name} · {item.auditorium_name}</p>
                          <p>{formatMoney(item.regular_price_vnd)} / thường · {formatMoney(item.vip_price_vnd)} / VIP</p>
                          </div>
                          {item.status === 'SCHEDULED' && !hasStarted && (
                          <div className="button-row showtime-record-actions">
                            {showtimeToCancel === item.id ? (
                              <>
                                <span className="helper-text">Xác nhận hủy suất này?</span>
                                <button className="secondary-button danger-button" type="button" disabled={busy} onClick={() => cancelShowtime(item.id)}>Xác nhận hủy</button>
                                <button className="secondary-button" type="button" disabled={busy} onClick={() => setShowtimeToCancel(null)}>Giữ lại</button>
                              </>
                            ) : (
                              <button className="secondary-button danger-button" type="button" disabled={busy} onClick={() => setShowtimeToCancel(item.id)}>Hủy suất</button>
                            )}
                          </div>
                          )}
                        </article>
                      )
                    })}
                  </div>
                </section>
              ))}
            </div>
          </section>
        </div>
      )}

      {tab === 'accounts' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">PHÂN QUYỀN</p><h2>Tài khoản khách hàng</h2></div></div>
          <form className="inline-form" onSubmit={(event) => { event.preventDefault(); perform(() => loadUsers(), '', false) }}>
            <label className="field">Tìm theo tên, email hoặc số điện thoại<input value={search} onChange={(event) => setSearch(event.target.value)} /></label>
            <button className="submit-button compact" type="submit" disabled={busy}>Tìm</button>
          </form>
          <div className="record-list">
            {users.map((user) => {
              const roles = localizedAccountRoles(user.roles)
              return (
                <article className="record-card" key={user.id}>
                  <div>
                    <strong>{user.full_name}</strong>
                    <p>{user.email} · {user.phone || 'Chưa có số điện thoại'}</p>
                    <p aria-label={`Vai trò: ${roles.join(', ')}`}>
                      Vai trò: {roles.join(' · ') || 'Chưa phân quyền'}
                    </p>
                    <p>{user.status} · {formatDateTime(user.created_at)}</p>
                  </div>
                  <button className={`secondary-button${user.status === 'ACTIVE' ? ' danger-button' : ''}`} type="button" disabled={busy} onClick={() => toggleAccount(user)}>{user.status === 'LOCKED' ? 'Mở khóa' : 'Khóa tài khoản'}</button>
                </article>
              )
            })}
            {users.length === 0 && <p className="empty-state">Không tìm thấy tài khoản.</p>}
          </div>
        </section>
      )}

      {tab === 'staff' && (
        <div className="workspace-columns">
          <section className="panel">
            <div className="panel-heading"><div><p className="eyebrow">NHÂN SỰ</p><h2>Tạo tài khoản nhân viên</h2></div></div>
            <form className="stack-form" onSubmit={submitStaff}>
              <label className="field">Họ tên<input value={staffForm.fullName} onChange={(event) => setStaffForm({ ...staffForm, fullName: event.target.value })} required /></label>
              <label className="field">Email<input type="email" value={staffForm.email} onChange={(event) => setStaffForm({ ...staffForm, email: event.target.value })} required /></label>
              <label className="field">Số điện thoại<input value={staffForm.phone} onChange={(event) => setStaffForm({ ...staffForm, phone: event.target.value })} required /></label>
              <label className="field">Mật khẩu<input type="password" minLength={8} maxLength={72} value={staffForm.password} onChange={(event) => setStaffForm({ ...staffForm, password: event.target.value })} required /></label>
              <button className="submit-button" type="submit" disabled={busy}>Tạo tài khoản</button>
            </form>
          </section>
          <section className="panel">
            <div className="panel-heading"><div><p className="eyebrow">ĐỘI NGŨ</p><h2>Nhân viên</h2></div></div>
            <div className="record-list">
              {staff.map((employee) => (
                <article className="record-card" key={employee.id}>
                  <div>
                    <strong>{employee.full_name}</strong>
                    <p>{employee.staff_code} · {employee.email} · {employee.phone}</p>
                    <p>{employee.cinema_name || 'Chưa phân rạp'} · {employee.status}</p>
                  </div>
                  <button className="secondary-button danger-button" type="button" disabled={busy} onClick={() => deleteStaff(employee)}>Xóa tài khoản</button>
                </article>
              ))}
              {staff.length === 0 && <p className="empty-state">Chưa có nhân viên.</p>}
            </div>
          </section>
        </div>
      )}

      {tab === 'reports' && (
        <section className="panel">
          <div className="panel-heading"><div><p className="eyebrow">DOANH THU VÉ RẠP</p><h2>Báo cáo</h2></div></div>
          <form className="inline-form" onSubmit={runReport}>
            <label className="field">Từ ngày<input type="date" value={reportDates.from} onChange={(event) => setReportDates({ ...reportDates, from: event.target.value })} required /></label>
            <label className="field">Đến ngày<input type="date" value={reportDates.to} onChange={(event) => setReportDates({ ...reportDates, to: event.target.value })} required /></label>
            <button className="submit-button compact" type="submit" disabled={busy}>Xem báo cáo</button>
          </form>
          {report && (
            <>
              <div className="summary-grid">
                <article><span>Doanh thu</span><strong>{formatMoney(report.totals.revenue_vnd)}</strong></article>
                <article><span>Giao dịch thành công</span><strong>{report.totals.successful_payments}</strong></article>
              </div>
              <div className="workspace-columns report-columns">
                <div><h3>Theo ngày</h3>{report.byDay.map((row) => <p className="report-line" key={row.revenue_date}>{String(row.revenue_date).slice(0, 10)} <strong>{formatMoney(row.revenue_vnd)}</strong></p>)}</div>
                <div><h3>Theo phim</h3>{report.byMovie.map((row) => <p className="report-line" key={row.movie_id}>{row.title} <strong>{formatMoney(row.revenue_vnd)}</strong></p>)}</div>
              </div>
            </>
          )}
        </section>
      )}
    </div>
  )
}
