import type { IconName, IconTone } from '../design/icons'

/**
 * Presentation metadata for backend biller categories (handoff 6.1):
 * icon/tone/group are visual styling only — availability and behaviour come
 * from the backend. Unknown categories fall back to the generic receipt icon
 * while preserving the category label.
 */
export interface CategoryMeta {
  name: string
  icon: IconName
  tone: IconTone | ''
  group: 'Utilities' | 'Recharge' | 'Finance' | 'Other'
}

const META: Record<string, { icon: IconName; tone: IconTone | ''; group: CategoryMeta['group'] }> = {
  electricity: { icon: 'bolt', tone: 'orange', group: 'Utilities' },
  'mobile prepaid': { icon: 'phone', tone: '', group: 'Recharge' },
  dth: { icon: 'tv', tone: 'purple', group: 'Recharge' },
  fastag: { icon: 'car', tone: 'green', group: 'Recharge' },
  water: { icon: 'droplet', tone: '', group: 'Utilities' },
  'lpg gas': { icon: 'flame', tone: 'orange', group: 'Utilities' },
  'credit card': { icon: 'card', tone: 'purple', group: 'Finance' },
  'broadband postpaid': { icon: 'wifi', tone: '', group: 'Utilities' },
  'mobile postpaid': { icon: 'phone', tone: '', group: 'Utilities' },
  gas: { icon: 'flame', tone: 'orange', group: 'Utilities' },
  insurance: { icon: 'shield', tone: 'green', group: 'Finance' },
  'loan repayment': { icon: 'bank', tone: 'purple', group: 'Finance' },
  'education fees': { icon: 'graduation', tone: 'orange', group: 'Other' },
  'municipal services': { icon: 'building', tone: '', group: 'Other' },
  'municipal taxes': { icon: 'building', tone: '', group: 'Other' },
  'housing society': { icon: 'building', tone: 'green', group: 'Other' },
  'cable tv': { icon: 'tv', tone: 'purple', group: 'Utilities' },
  'landline postpaid': { icon: 'phone', tone: '', group: 'Utilities' },
  echallan: { icon: 'receipt', tone: 'orange', group: 'Other' },
  'prepaid meter': { icon: 'bolt', tone: 'orange', group: 'Recharge' },
  'ncmc recharge': { icon: 'card', tone: '', group: 'Recharge' },
  'national pension system': { icon: 'bank', tone: 'green', group: 'Finance' },
  'ev recharge': { icon: 'fuel', tone: 'green', group: 'Recharge' },
  'agent collection': { icon: 'user', tone: 'purple', group: 'Other' },
  'fleet card recharge': { icon: 'card', tone: '', group: 'Recharge' },
  'clubs and associations': { icon: 'building', tone: '', group: 'Other' },
  rental: { icon: 'receipt', tone: '', group: 'Other' },
  subscription: { icon: 'receipt', tone: '', group: 'Other' },
}

export function categoryMeta(name: string): CategoryMeta {
  const key = name.trim().toLowerCase()
  const meta = META[key]
  if (meta) return { name, ...meta }
  return { name, icon: 'receipt', tone: '', group: 'Other' }
}

export const GROUPS = ['All', 'Utilities', 'Recharge', 'Finance', 'Other'] as const
export type Group = (typeof GROUPS)[number]
