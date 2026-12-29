// One snapshot of the signed-in user's navigation controls on explicit interaction.
// Never inspect the feed, message bodies, login fields or browser storage.
function readAccount(site, host, path, sidebar = false) {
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
  const outsidePost = el =>
    !el.closest('article, .note-item, .note-container, [data-testid="tweet"], [data-e2e="feed-active-video"]')
  const nav = selector => [...document.querySelectorAll(selector)].find(outsidePost)
  const profile = controls.profile && nav(controls.profile)
  const self = nav(controls.self) || profile
  const picture = self?.matches('img') ? self : self?.querySelector('img') || profile?.querySelector('img')
  function thumbnail() {
    if (!picture?.complete || !picture.naturalWidth || !picture.naturalHeight) return ''
    try {
      const canvas = document.createElement('canvas')
      canvas.width = canvas.height = 88
      const w = picture.naturalWidth, h = picture.naturalHeight, side = Math.min(w, h)
      canvas.getContext('2d').drawImage(picture, (w-side)/2, (h-side)/2, side, side, 0, 0, 88, 88)
      return canvas.toDataURL('image/jpeg', .82).split(',')[1] || ''
    } catch {
      // Cross-origin images stay in the website.
      return ''
    }
  }
  const text = el => el?.textContent?.trim().slice(0, 64) || ''
  // Only the current user's own navigation links count. No requests or clicks.
  function xCounts(handle) {
    const counts = { following: null, followers: null }
    if (!handle) return counts
    const owner = handle.slice(1).toLowerCase()
    const roots = 'nav, header, [role="navigation"], [role="banner"], [data-testid="Drawer"], ' +
      '[data-testid="DrawerHeader"], [data-testid="SideNav"], ' + controls.self
    const links = document.querySelectorAll(':is(' + roots + ') a:is([href*="/follow" i], [href*="/verified_followers" i])')
    for (const link of links) {
      if (!outsidePost(link) || link.closest('[data-testid="UserCell"]') || link.origin !== location.origin) continue
      const match = link.pathname.match(/^\/(\w{1,15})\/(following|followers|verified_followers)\/?$/i)
      if (!match || match[1].toLowerCase() !== owner) continue
      const route = match[2].toLowerCase()
      const key = route === 'following' ? 'following' : 'followers'
      if (counts[key] != null) continue
      const label = key === 'following'
        ? /following|正在关注|正在關注|正在跟隨|关注中/i
        : /followers?|关注者|關注者|跟隨者|粉丝|粉絲/i
      for (const raw of [text(link), link.getAttribute('aria-label'), link.title]) {
        // X can point the total followers label at the verified followers tab.
        if (!raw || raw.length > 64 || (route === 'verified_followers' && !label.test(raw))) continue
        const value = raw.replace(label, '').trim().replace(/\s+/g, ' ').replace(/ ([kmb万萬亿億])/i, '$1')
        if (/^[0-9][0-9,. ]*[kmb万萬亿億]?\+?$/i.test(value)) {
          counts[key] = value
          break
        }
      }
      if (counts.following && counts.followers) break
    }
    return counts
  }
  const generic = /^(?:profile|me|我的?|头像|个人主页|个人中心|用户头像|默认头像|请先登录|登录|log in|sign in)$/i
  let name = text(self?.querySelector('[data-e2e="user-name"], .user-name, .nickname, [data-testid="UserName"]'))
  let handle = ''
  if (site === 'x') {
    const labels = [...(self?.querySelectorAll('span') || [])].filter(e => !e.childElementCount).map(text).filter(Boolean)
    const user = profile?.origin === location.origin ? profile.pathname.match(/^\/(\w{1,15})\/?$/)?.[1] : null
    handle = labels.find(t => /^@\w{1,15}$/.test(t)) || (user ? '@' + user : '')
    // No inbox access or account registration just for opening the drawer.
    if (sidebar) {
      // Some mobile headers expose only the signed-in user's avatar button.
      const owner = self?.querySelector('[data-testid^="UserAvatar-Container-"]')
        ?.getAttribute('data-testid')?.match(/^UserAvatar-Container-(\w{1,15})$/)?.[1]
      if (!handle && owner) handle = '@' + owner
      if (owner && handle.toLowerCase() !== '@' + owner.toLowerCase()) return null
      if (user && handle.toLowerCase() !== '@' + user.toLowerCase()) return null
      return { handle, avatar: thumbnail(), ...xCounts(handle) }
    }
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
  return { name: name.slice(0, 64), handle, unread, avatar: name ? thumbnail() : '' }
}
