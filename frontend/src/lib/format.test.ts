import { describe, expect, it } from 'vitest'
import { formatPriceShort, formatPromotionEnd, nameWithWeight } from './format'

describe('formatPromotionEnd', () => {
  it('shows the last day of a promotion ending at midnight Vietnam time', () => {
    // 17/10 00:00 in Vietnam: the promotion runs "đến hết 16/10"
    expect(formatPromotionEnd('2026-10-16T17:00:00Z')).toBe('Đến hết 16/10/2026')
    expect(formatPromotionEnd('2026-10-16T17:00:00Z', { year: false })).toBe('Đến hết 16/10')
    expect(formatPromotionEnd('2026-10-16T17:00:00Z', { prefix: false })).toBe('16/10/2026')
    // New year: 1/1 00:00 ends on 31/12 of the previous year
    expect(formatPromotionEnd('2026-12-31T17:00:00Z')).toBe('Đến hết 31/12/2026')
  })

  it('shows the moment when it ended in the middle of a day (ended early)', () => {
    expect(formatPromotionEnd('2026-10-16T08:30:00Z')).toBe('16/10/2026 15:30')
  })
})

describe('formatPriceShort', () => {
  it('shortens round amounts for compact copy', () => {
    expect(formatPriceShort(199_000)).toBe('199k')
    expect(formatPriceShort(1_000_000)).toBe('1tr')
    expect(formatPriceShort(1_500_000)).toBe('1,5tr')
    expect(formatPriceShort(199_500)).toBe('199.500₫')
  })
})

describe('nameWithWeight', () => {
  it('adds the weight unless the name already has one (same rule as the server)', () => {
    expect(nameWithWeight('Hạnh nhân sấy', 500)).toBe('Hạnh nhân sấy 500g')
    expect(nameWithWeight('Mắc ca 500g', 500)).toBe('Mắc ca 500g')
    expect(nameWithWeight('Mắc ca 500 g', 500)).toBe('Mắc ca 500 g')
    expect(nameWithWeight('Hạt điều túi 1KG', 1000)).toBe('Hạt điều túi 1KG')
    expect(nameWithWeight('Granola 1,5 kg', 1500)).toBe('Granola 1,5 kg')
    expect(nameWithWeight('Óc chó 250gr', 250)).toBe('Óc chó 250gr')
    // A count is not a weight
    expect(nameWithWeight('Combo 5 gói', 500)).toBe('Combo 5 gói 500g')
    expect(nameWithWeight('Hạt mix', null)).toBe('Hạt mix')
  })
})
