import type { Platform } from './previewAccounts'

// Only a platform ID is saved, separate from appearance, login profiles and post URLs.
const startPageKey = 'chuan.startPage'

export function readStartPage(platforms: readonly { value: Platform }[]): Platform {
  try {
    const saved = localStorage.getItem(startPageKey)
    return platforms.find(site => site.value === saved)?.value ?? platforms[0].value
  } catch {
    return platforms[0].value
  }
}

export function saveStartPage(platform: Platform): boolean {
  try {
    localStorage.setItem(startPageKey, platform)
    return true
  } catch {
    return false
  }
}
