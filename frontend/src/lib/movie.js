export function movieStatusLabel(status) {
  if (status === 'NOW_SHOWING') return 'Đang chiếu'
  if (status === 'COMING_SOON') return 'Sắp chiếu'
  if (status === 'ENDED') return 'Đã hết đợt chiếu'
  if (status === 'UNSCHEDULED') return 'Chưa xếp lịch chiếu'
  return status
}
