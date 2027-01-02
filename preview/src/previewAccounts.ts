import type { ActionSite } from './platform'

export type Platform = ActionSite['value']
// Live handles are window-scoped selection keys. Only the label is displayed.
export type Profile = { handle: string; name: string; sampleImage?: number; label?: string; photo?: string }
export type Accounts = { active: string | null; saved: Profile[]; addLabel?: string }
export type SelectAccount = (site: Platform, handle: string) => void
export type AccountBook = Record<Platform, Accounts>

const key = 'chuan.preview.accounts.v1'

// Only display data for the offline demo. Never store a cookie, login URL or token here.
function samples(...saved: Profile[]): Accounts {
  return { active: saved[0]?.handle ?? null, saved }
}
export function demoAccounts(): AccountBook {
  return {
    ig: samples(
      { name: 'slow:tide', handle: '@slow.tide' },
      { name: 'Haruka', handle: '@haru.frame' },
    ),
    x: samples(
      { name: 'Nora Wilder', handle: '@nora.wilder' },
      { name: 'Adam Marsh', handle: '@adam.marsh' },
      { name: 'Priya Raman', handle: '@priya' },
    ),
    xhs: samples(
      { name: '晚风放映室', handle: '@wanfeng' },
      { name: '青木日记', handle: '@qingmu' },
    ),
    dy: samples(
      { name: '阿泽的镜头', handle: '@azfilm' },
      { name: '一寸山河', handle: '@hillwalk' },
    ),
  }
}

// A separate preview link can exercise overflow without changing a saved account book.
export function manyAccounts(): AccountBook {
  const book = demoAccounts()
  const extra = [
    { name: '星野', handle: '@hoshino' },
    { name: 'Sam Park', handle: '@sam.park' },
    { name: '山海集', handle: '@sea.mountain' },
    { name: '东京夜行', handle: '@nightwalk' },
    { name: '小满', handle: '@xiaoman' },
    { name: '宇宙来信', handle: '@orbit' },
    { name: '漫游', handle: '@lunar' },
    { name: '山野手记', handle: '@field.notes' },
    { name: 'Mia Chen', handle: '@mia.chen' },
    { name: '远山', handle: '@distant.hill' },
    { name: 'Sunroom', handle: '@sunroom' },
    { name: '林间散步', handle: '@woodwalk' },
  ]
  for (const [site, group] of Object.entries(book)) {
    const suffix = site === 'ig' ? '' : '.' + site
    group.saved.push(...extra.slice(0, 14 - group.saved.length).map((item, index) => ({
      name: item.name, handle: item.handle + suffix, sampleImage: index,
    })))
  }
  return book
}

// Keep the quick switcher's title in the safe area and let the list use the space
// below it. The dock yields on short screens instead of squeezing out the last row.
export function quickAccountPlacement(height: number, buttonHeight: number) {
  const compact = height < 440
  const buttonTop = compact ? 8 : Math.min(72, height * .09)
  const gap = height < 200 ? 6 : 12
  const top = buttonTop + buttonHeight + gap
  const bottom = compact ? 8 : 80
  return { buttonTop, gap, top, maxHeight: Math.max(0, height - top - bottom), side: 'below' as const }
}

// Coordinates are local to the available area of the menu or the scrolled platform directory.
export function accountPlacement(height: number, top: number, bottom: number, contentHeight: number, gap = 6) {
  const edge = 8
  const below = height - bottom - gap - edge
  const above = top - gap - edge
  if (Math.max(above, below) < 72) {
    return { side: 'below', top: edge, maxHeight: Math.max(0, height - edge * 2) }
  }
  if (below < contentHeight && above > below) {
    return { side: 'above', top: top - gap - Math.min(above, contentHeight), maxHeight: above }
  }
  return { side: 'below', top: bottom + gap, maxHeight: below }
}

export function activeProfile(accounts: Accounts) {
  return accounts.saved.find(profile => profile.handle === accounts.active)
}

export function selectProfile(accounts: Accounts, handle: string): Accounts {
  if (accounts.active === handle || !accounts.saved.some(p => p.handle === handle)) return accounts
  return { ...accounts, active: handle }
}

// The toolbar and directory share a single book. A stale or foreign selection is a no-op.
export function selectAccount(book: AccountBook, site: Platform, handle: string): AccountBook {
  const group = selectProfile(book[site], handle)
  return group === book[site] ? book : { ...book, [site]: group }
}

export function removeProfile(accounts: Accounts, handle: string): Accounts {
  const saved = accounts.saved.filter(profile => profile.handle !== handle)
  if (saved.length === accounts.saved.length) return accounts
  const active = accounts.active === handle ? saved[0]?.handle ?? null : accounts.active
  return { active, saved }
}

export type Removal = { before: Accounts; after: Accounts; handle: string }

// A manual switch produces a new group, even if the user later returns to the fallback.
export function restoreProfile(accounts: Accounts, { before, after, handle }: Removal): Accounts {
  if (accounts === after) return before
  const index = before.saved.findIndex(profile => profile.handle === handle)
  if (index < 0 || accounts.saved.some(profile => profile.handle === handle)) return accounts
  const saved = accounts.saved.slice()
  saved.splice(index, 0, before.saved[index])
  return { saved, active: accounts.active ?? handle }
}

const validHandle = /^@[\p{L}\p{N}_.-]{1,32}$/u
const sameId = (id: string) => id.toLowerCase()

function validGroup(data: unknown): data is Accounts {
  if (!data || typeof data !== 'object' || !('saved' in data) || !('active' in data)) return false
  if (!Array.isArray(data.saved)) return false
  const ids = new Set<string>()
  for (const item of data.saved) {
    if (typeof item?.handle !== 'string' || !validHandle.test(item.handle) ||
        typeof item.name !== 'string' || !item.name.trim() || item.name.length > 32) return false
    const id = sameId(item.handle)
    if (ids.has(id)) return false
    ids.add(id)
  }
  return data.saved.length === 0 ? data.active === null : data.saved.some(p => p.handle === data.active)
}

export function readAccounts(): AccountBook {
  const book = demoAccounts()
  try {
    const data = JSON.parse(localStorage.getItem(key) ?? 'null')
    for (const id of Object.keys(book) as Platform[]) {
      if (validGroup(data?.[id])) book[id] = data[id]
    }
  } catch {
    // The offline HTML can still be used with storage disabled.
  }
  return book
}

export function saveAccounts(book: AccountBook): boolean {
  try {
    localStorage.setItem(key, JSON.stringify(book))
    return true
  } catch {
    return false
  }
}
