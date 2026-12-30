function seatRowLabel(rowNumber) {
  let value = rowNumber
  let label = ''
  while (value > 0) {
    value -= 1
    label = String.fromCharCode(65 + (value % 26)) + label
    value = Math.floor(value / 26)
  }
  return label
}

export function buildSeatPositions(seatMap) {
  const rows = Number(seatMap?.seat_rows) || 0
  const columns = Number(seatMap?.seat_columns) || 0
  const seatsByPosition = new Map(
    (seatMap?.seats || []).map((seat) => [`${seat.seat_row}:${seat.seat_number}`, seat]),
  )

  return Array.from({ length: rows * columns }, (_, index) => {
    const row = Math.floor(index / columns) + 1
    const column = (index % columns) + 1
    return {
      row,
      column,
      seat: seatsByPosition.get(`${seatRowLabel(row)}:${column}`) || null,
    }
  })
}
