// One snapshot of the signed-in user's navigation controls on long press.
// Never inspect the feed, message bodies, login fields or browser storage.
function readAccount(site, host, path) {
  if (window !== top || location.origin !== 'https://' + host || location.pathname !== path) return null

  const controls = {
    x: {
      self: '[data-testid="SideNav_AccountSwitcher_Button"], [data-testid="DashButton_ProfileIcon_Link"]',
      profile: 'a[data-testid="AppTabBar_Profile_Link"]',
      inbox: '[data-testid="AppTabBar_DirectMessage_Link"]'
    },
    ig: {
      self: 'nav a:has(img[alt*="profile picture" i]), nav a:has(img[alt*="头像"]), ' +
        '[role="navigation"] a:has(img[alt*="profile picture" i]), [role="navigation"] a:has(img[alt*="头像"])',
      inbox: 'a[href^="/direct/inbox"]'
    },
    xhs: {
      self: '.side-bar a[href^="/user/profile/"], .header-container .user-avatar, .bottom-menu .user-avatar',
      inbox: '.side-bar a[href^="/notification"], .bottom-menu a[href^="/notification"]'
    },
    dy: {
      self: '[data-e2e="douyin-header"] [data-e2e="user-info"], [data-e2e="top-user"], #douyin-header .user-info',
      inbox: '[data-e2e="top-message"], [data-e2e="douyin-header"] [data-e2e="message"]'
    }
  }[site]
  if (!controls) return null
  const nav = selector => [...document.querySelectorAll(selector)].find(el =>
    !el.closest('article, .note-item, .note-container, [data-testid="tweet"], [data-e2e="feed-active-video"]'))
  const profile = controls.profile && nav(controls.profile)
  const self = nav(controls.self) || profile
  const picture = self?.matches('img') ? self : self?.querySelector('img')
  const text = el => el?.textContent?.trim().slice(0, 64) || ''
  const generic = /^(?:profile|me|我的?|头像|个人主页|个人中心|用户头像|默认头像|请先登录|登录|log in|sign in)$/i
  let name = text(self?.querySelector('[data-e2e="user-name"], .user-name, .nickname, [data-testid="UserName"]'))
  let handle = ''
  if (site === 'x') {
    const labels = [...(self?.querySelectorAll('span') || [])].filter(e => !e.childElementCount).map(text).filter(Boolean)
    const user = profile?.getAttribute('href')?.match(/^\/(\w{1,15})\/?$/)?.[1]
    handle = labels.find(t => /^@\w{1,15}$/.test(t)) || (user ? '@' + user : '')
    if (!name && handle) name = labels.find(t => !t.startsWith('@') && !generic.test(t)) || ''
  }
  if (site === 'ig') {
    const user = self?.getAttribute('href')?.match(/^\/([a-zA-Z0-9._]{1,30})\/?$/)?.[1]
    if (user) handle = '@' + user
  }
  const alt = picture?.alt?.trim().replace(/(?:['’]s profile picture|的头像)$/i, '') || ''
  if (!name && alt && !generic.test(alt) && !/profile picture|avatar|https?:/i.test(alt)) name = alt
  if (generic.test(name)) name = ''
  if (!name && handle) name = handle.slice(1)

  // Count only explicit inbox badges, never infer zero from a missing node.
  const inbox = nav(controls.inbox)
  const badge = inbox?.querySelector('[data-testid="badge"], [class*="badge" i], .unread, [data-count]')
  let digits = (badge?.getAttribute('data-count') || text(badge) || text(inbox)).match(/^(\d{1,6})(\+?)$/)
  if (!digits && inbox) {
    const label = [inbox, ...inbox.querySelectorAll('[aria-label]')]
      .map(n => n.getAttribute('aria-label') || '').join(' ')
    digits = label.match(/(?:^|[^\d])(\d{1,6})(\+?)\s*(?:条?未读|unread|new message)/i)
  }
  // 100 is the display threshold for 99+. Do not invent an exact number for a smaller cap.
  const unread = !digits ? null : !digits[2] ? Number(digits[1]) : Number(digits[1]) >= 99 ? 100 : null
  let avatar = ''
  if (name && picture?.complete && picture.naturalWidth) {
    try {
      const canvas = document.createElement('canvas')
      canvas.width = canvas.height = 88
      const w = picture.naturalWidth, h = picture.naturalHeight, side = Math.min(w, h)
      canvas.getContext('2d').drawImage(picture, (w-side)/2, (h-side)/2, side, side, 0, 0, 88, 88)
      avatar = canvas.toDataURL('image/jpeg', .82).split(',')[1] || ''
    } catch {
      // A cross-origin image stays in the website. Use the local gradient avatar.
    }
  }
  return { name: name.slice(0, 64), handle, unread, avatar }
}
