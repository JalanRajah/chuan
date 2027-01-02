// Only activate the exact home tab requested from Chuan. X owns all feed rendering.
function chooseHomeTab(id) {
  if (window !== top || !['https://x.com', 'https://www.x.com', 'https://mobile.x.com'].includes(location.origin)
      || !/^\/home\/?$/.test(location.pathname)) return null
  const choices = {
    'for-you': /^(?:For you|为你推荐|為你推薦|推薦|推荐)$/i,
    'x-following': /^(?:Following|正在关注|正在跟隨|跟隨中|已关注|关注中)$/i,
  }
  if (!Object.hasOwn(choices, id)) return null
  const visible = el => !!el.getClientRects().length
  if ([...document.querySelectorAll('[role="dialog"],[aria-modal="true"],input[type="password"]')].some(visible)) return null
  for (const bar of document.querySelectorAll('[role="tablist"]')) {
    if (!visible(bar) || bar.closest('article,[role="article"],aside,[role="dialog"]')) continue
    const tabs = [...bar.querySelectorAll('[role="tab"]')].filter(visible)
    const find = pattern => tabs.find(tab => [tab.getAttribute('aria-label'), tab.textContent].some(
      label => pattern.test((label || '').replace(/[\u200b-\u200f\ufeff]/g, '').trim())))
    const recommended = find(choices['for-you'])
    const following = find(choices['x-following'])
    if (!recommended || !following || recommended === following) continue
    const tab = id === 'for-you' ? recommended : following
    if (tab.getAttribute('aria-selected') === 'true') return true
    if (tab.getAttribute('aria-disabled') === 'true' || tab.disabled) return false
    tab.click()
    return true
  }
  return false
}
