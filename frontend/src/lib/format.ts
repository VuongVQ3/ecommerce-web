const vnd = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 0 })

/** 185000 -> "185.000₫" (whole dong, no space before the symbol). */
export const formatPrice = (value: number) => `${vnd.format(value)}₫`

/** ISO timestamp -> "14/10/2026 01:26", Vietnam time (one format across the shop and the back office). */
export const formatDateTime = (iso: string) => formatAdminDateTime(iso)

const vnd1 = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 1 })

/** Short price for compact copy: 199000 -> "199k", 1000000 -> "1tr". Falls back to formatPrice when not round. */
export function formatPriceShort(value: number): string {
  if (value >= 1_000_000 && value % 100_000 === 0) return `${vnd1.format(value / 1_000_000)}tr`
  if (value % 1000 === 0) return `${vnd.format(value / 1000)}k`
  return formatPrice(value)
}

export const formatWeight =(grams: number) => (grams >= 1000 ? `${grams / 1000}kg` : `${grams}g`)

/** A weight written in a name: "500g", "500 g", "1kg", "1,5 kg", "250gr", "100 gram" (not "5 gói") */
const WEIGHT_IN_NAME = /\d+(?:[.,]\d+)?\s*(?:kg|gr|gram|gam|g)(?![\p{L}\p{N}_])/iu

/**
 * "Hạnh nhân sấy 500g" for a name without a weight; the name as is when it already has one ("Mắc ca 500g" never
 * becomes "Mắc ca 500g 500g"). Same rule as PageMetaService.nameWithWeight on the server.
 */
export const nameWithWeight = (name: string, grams: number | null | undefined) =>
  !grams || grams <= 0 || WEIGHT_IN_NAME.test(name) ? name : `${name} ${formatWeight(grams)}`

const VN = 'Asia/Ho_Chi_Minh'
const partsFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: VN,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

function vnParts(iso: string | Date) {
  const parts = partsFormatter.formatToParts(typeof iso === 'string' ? new Date(iso) : iso)
  const get = (type: string) => parts.find((p) => p.type === type)?.value ?? ''
  return { day: get('day'), month: get('month'), year: get('year'), hour: get('hour'), minute: get('minute') }
}

/** Back office date-times, always Vietnam time: "14/10/2026 01:26". */
export function formatAdminDateTime(iso: string | Date): string {
  const p = vnParts(iso)
  return `${p.day}/${p.month}/${p.year} ${p.hour}:${p.minute}`
}

/** Vietnam date only: "14/10/2026" (blog posts). */
export function formatDate(iso: string | Date): string {
  const p = vnParts(iso)
  return `${p.day}/${p.month}/${p.year}`
}

/** Compact form for narrow tables: "14/10 01:26". */
export function formatShortDateTime(iso: string | Date): string {
  const p = vnParts(iso)
  return `${p.day}/${p.month} ${p.hour}:${p.minute}`
}

/** "vừa xong", "5 phút trước", "2 giờ trước", "3 ngày trước", then the date. */
export function formatRelative(iso: string, now: number = Date.now()): string {
  const minutes = Math.floor((now - Date.parse(iso)) / 60_000)
  if (minutes < 1) return 'vừa xong'
  if (minutes < 60) return `${minutes} phút trước`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours} giờ trước`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days} ngày trước`
  return formatAdminDateTime(iso).slice(0, 10)
}

/**
 * End of a promotion. ends_at is exclusive: a promotion chosen "đến hết 16/10" ends at 17/10 00:00 Vietnam time, so a
 * midnight end shows the day before it: "Đến hết 16/10/2026". An end in the middle of a day (ended early) shows that
 * moment: "16/10/2026 15:30".
 *
 * @param year false for short storefront texts ("Đến hết 16/10")
 * @param prefix false for a bare date in a "from – to" range ("16/10/2026")
 */
export function formatPromotionEnd(endsAt: string, { year = true, prefix = true }: { year?: boolean; prefix?: boolean } = {}): string {
  const end = vnParts(endsAt)
  const day = (p: ReturnType<typeof vnParts>) => `${p.day}/${p.month}${year ? `/${p.year}` : ''}`
  if (end.hour !== '00' || end.minute !== '00') return `${day(end)} ${end.hour}:${end.minute}`
  const last = day(vnParts(new Date(Date.parse(endsAt) - 1)))
  return prefix ? `Đến hết ${last}` : last
}
