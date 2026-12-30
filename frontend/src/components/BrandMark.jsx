export default function BrandMark() {
  // Logo Q theo mẫu: nền vàng, vành tròn đậm màu mực, chấm đỏ giữa tâm, đuôi chéo góc dưới phải.
  return (
    <span className="brand-mark" aria-hidden="true">
      <svg viewBox="0 0 48 48" focusable="false">
        <circle className="q-ring" cx="24" cy="24" r="8.64" />
        <circle className="q-dot" cx="24" cy="24" r="2.38" />
        <path className="q-tail" d="M31 31 L32.3 32.3" />
      </svg>
    </span>
  )
}
