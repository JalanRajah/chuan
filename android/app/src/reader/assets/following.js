// Evaluated only in the platform's own top-level page. Do not read form fields,
// storage, request headers, or application state. Return visible content only.
(platform, verify, maySwitch, forYou = false, advance = false) => {
  const ig = platform === 'ig'
  const hosts = ig ? ['instagram.com', 'www.instagram.com'] : ['x.com', 'www.x.com']
  const state = (state) => ({ state })
  if (forYou && platform !== 'x') return state('unsupported')
  if (window.top !== window || location.protocol !== 'https:' || location.port || !hosts.includes(location.hostname))
    return state('wait')
  const path = location.pathname
  const visible = (node) => node && !node.closest('[hidden],[aria-hidden="true"]') &&
    node.getClientRects().length && getComputedStyle(node).visibility === 'visible'
  const all = (root, selector) => [...root.querySelectorAll(selector)].filter(visible)
  const first = (root, selector) => all(root, selector)[0]
  const text = (node) => node?.innerText?.trim() || ''
  const label = (node) => (text(node) || node?.getAttribute('aria-label') || '').trim().toLowerCase()
  if (/^\/(challenge|checkpoint|accounts\/(suspended|two_factor_authentication)|account\/access)(\/|$)/.test(path))
    return state('challenge')
  if (/^\/(accounts\/login|login|i\/flow\/login)(\/|$)/.test(path) || first(document, 'input[type=password]'))
    return state('expired')
  if (ig ? path !== '/' : !/^\/home\/?$/.test(path)) return state('wait')
  // On X, server-rendered tabs can appear before the client handles clicks.
  // A blocking dialog must be handled by the user, never by the reader.
  if (!ig && document.readyState !== 'complete' && !first(document, 'main [data-testid="cellInnerDiv"]'))
    return state('wait')
  if (!ig) {
    const dialog = first(document, '[role="dialog"],[aria-modal="true"]')
    if (dialog) {
      const terms = /^(?:updates to our terms of service|服务条款更新|服務條款更新)/i.test(text(dialog))
      return state(terms ? 'terms' : 'prompt')
    }
  }

  const authenticated = first(document, ig
    ? 'a[href^="/direct/"],a[href^="/accounts/edit"],a[href^="/accounts/activity"],a[href^="/notifications/"],svg[aria-label="Messenger"]'
    : '[data-testid="AppTabBar_Profile_Link"],[data-testid="SideNav_AccountSwitcher_Button"],[data-testid="AppTabBar_Notifications_Link"],a[href="/compose/post"],nav a[href="/notifications"],nav a[href="/messages"]')
  if (!authenticated) {
    if (first(document, 'a[href^="/accounts/login"],a[href^="/login"],a[href^="/i/flow/login"],[data-testid="loginButton"]'))
      return state('expired')
    return state('wait')
  }
  if (verify) return state('signedIn')

  const following = new Set(['following', '正在关注', '关注中', '已关注', '正在關注', '關注中', '已關注',
    '追蹤中', '正在追蹤', 'フォロー中', '팔로잉', 'siguiendo', 'abonnements', 'folge ich', 'seguindo'])
  if (!ig) following.add('关注')
  const recommended = new Set(['for you', '为你推荐', '为您推荐', '推荐', '為你推薦', '為您推薦', '推薦',
    'おすすめ', '추천', 'para ti', 'pour vous', 'für dich', 'para você', 'per te', 'voor jou'])
  const main = first(document, 'main,[role="main"]') || document
  const outsidePost = (node) => !node.closest('article,[role="article"],aside,[role="dialog"]')
  const isFollowing = (node) => outsidePost(node) && following.has(label(node))
  const tabs = all(main, '[role="tablist"] [role="tab"]').filter(outsidePost)
  const requested = forYou ? recommended : following
  const tab = tabs.find((node) => requested.has(label(node)))
  const selected = tab?.getAttribute('aria-selected') === 'true'
  const heading = ig && all(document, 'header h1,header h2,header [role="heading"],main > h1,header [aria-haspopup],header button,header [role="button"],[role="banner"] [role="button"],nav [aria-current="page"]')
    .some(isFollowing)
  const articleSelector = ig ? 'article,[role="article"]' : 'article'
  const markedFollowing = (post) => ig && all(post, 'header button,header [role="button"]').some((b) => following.has(label(b)))
  // A URL parameter alone cannot prove the site honored the Following filter.
  if (!selected && !heading) {
    if (tab && tab.getAttribute('aria-selected') === 'false') {
      if (!maySwitch) return state('unselected')
      if (tab.matches(':disabled,[aria-disabled="true"]') || first(main, '[role="tablist"][aria-busy="true"]'))
        return state('wait')
      // Exclude the old timeline while the site's client switches tabs.
      window.__chuanPrevious = new WeakSet(all(main, articleSelector))
      tab.click()
      return state('switch')
    }
    if (ig && maySwitch) {
      const link = all(document, 'header a[href],nav a[href],[role="menu"] a[href]').find((a) =>
        isFollowing(a) && a.origin === location.origin && a.pathname === '/' &&
        new URL(a.href).searchParams.get('variant') === 'following')
      if (link && link.href !== location.href) {
        link.click()
        return state('switch')
      }
    }
    // Some Instagram versions show an explicit Following relation per author.
    // Mixed home feeds are usable only for these individually confirmed posts.
    if (!ig || !all(main, articleSelector).some(markedFollowing)) return state('unsupported')
  }
  const panelId = selected && tab.getAttribute('aria-controls')
  const panel = panelId ? document.getElementById(panelId) : main
  if (!panel || (panel !== document && !visible(panel)) || first(panel, '[aria-busy="true"]'))
    return state('wait')

  const posts = []
  const seen = new Set()
  // The site may virtualize the list or keep all previously rendered nodes.
  // Scan an overlapping window at the current scroll position in either case.
  const rendered = all(panel, articleSelector)
  let scroller = document.scrollingElement
  for (let node = rendered[0]?.parentElement; node && node !== document.body; node = node.parentElement) {
    if (node.scrollHeight > node.clientHeight + 1 && /^(auto|scroll|overlay)$/.test(getComputedStyle(node).overflowY)) {
      scroller = node
      break
    }
  }
  const top = scroller === document.scrollingElement ? 0 : scroller.getBoundingClientRect().top
  const height = scroller.clientHeight || innerHeight
  const articles = rendered.filter((item) => item.getBoundingClientRect().bottom >= top - height / 2).slice(0, 40)
  if (advance) {
    if (!articles.length && first(panel, '[role="progressbar"]')) return state('wait')
    // Keep a partial viewport of overlap. Never jump straight to the bottom
    // of a virtual list, whose scrollHeight includes unrendered placeholders.
    const last = articles[Math.min(articles.length, 12) - 1]
    const distance = last ? last.getBoundingClientRect().bottom - top - height / 2 : height
    const delta = Math.max(height * 0.7, Math.min(height * 2.5, distance))
    const before = scroller.scrollTop
    scroller.scrollBy({ top: delta, behavior: 'instant' })
    return state(scroller.scrollTop > before + 1 ? 'moved' : 'edge')
  }
  const urlOf = (a) => a && a.protocol === 'https:' && !a.port && hosts.includes(a.hostname) ? a.pathname : ''
  // Mobile X puts the avatar in an author link, not inside [data-post-avatar].
  // Match the permalink's author so quoted posts and suggested users can't supply it.
  function portrait(article, username) {
    const profile = '/' + username.toLowerCase()
    const image = all(article, 'a[href] img').find((img) => {
      if (img.closest(articleSelector) !== article || img.closest('[role="link"]:not(a),[data-testid="tweetText"]'))
        return false
      const path = urlOf(img.closest('a[href]')).replace(/\/$/, '').toLowerCase()
      if (ig) return (path === profile || path === '/stories' + profile) &&
        (img.closest('header') || (img.width > 0 && img.width <= 96))
      return path === profile && (img.currentSrc || img.src).startsWith('https://pbs.twimg.com/profile_images/')
    })
    return (image?.currentSrc || image?.src)?.slice(0, 4096)
  }
  const sponsored = /^(ad|promoted|sponsored|suggested for you|广告|廣告|推广|推廣|赞助内容|贊助|为你推荐|為你推薦|おすすめ|プロモーション)$/i
  for (const article of articles) {
    if (!selected && !heading && !markedFollowing(article)) continue
    // X wraps its presentational article in a single semantic article. A real
    // ancestor above that wrapper still means a nested quote, not a feed item.
    const card = !ig && article.matches('div[role="article"] > article[role="none"]')
      ? article.parentElement : article
    if (window.__chuanPrevious?.has(article) || card.parentElement?.closest('article,[role="article"]') ||
        article.closest('[data-testid="placementTracking"],aside,[role="dialog"]') ||
        first(article, '[data-testid="placementTracking"]') ||
        (!forYou && first(article, '[data-testid="socialContext"]')) ||
        all(article, 'span,small').some((s) => !s.children.length && sponsored.test(text(s)))) continue
    const belongs = (node) => node.closest('article') === article && !node.closest('[role="link"]')
    const time = ig ? first(article, 'time[datetime]') : all(article, 'time[datetime]').find((t) => t.closest('article') === article)
    let created = Date.parse(time?.getAttribute('datetime') || '')
    let url, username, name, body, media, video
    const permalink = urlOf(time?.closest('a[href]'))
    if (ig) {
      if (!Number.isFinite(created) || created <= 0) continue
      if (all(article, 'header button,header [role="button"]').some((b) =>
        /^(follow|follow back|关注|回关|追蹤|關注|フォローする|팔로우)$/i.test(label(b)))) continue
      const pattern = /^\/(?:([\w.]{1,30})\/)?(p|reel|tv)\/([\w-]{1,80})\/?$/
      const match = permalink.match(pattern) ||
        all(article, 'a[href]').map((a) => urlOf(a).match(pattern)).find(Boolean)
      if (!match) continue
      url = 'https://www.instagram.com/' + match[2] + '/' + match[3] + '/'
      const profile = all(article, 'a[href]').map((a) => urlOf(a).match(/^\/([\w.]{1,30})\/?$/))
        .find((m) => m && !/^(explore|reels|direct|accounts|stories|p|tv|reel)$/i.test(m[1]))
      username = match[1] || profile?.[1]
      if (!username) continue
      name = username
      const caption = first(article, 'h1,[data-testid="post-caption"]') ||
        all(article, 'span[dir="auto"],span[dir="ltr"]').find((span) =>
          !span.closest('header,a,button,[role="button"],time,ul') && text(span) !== username &&
          !/^(view all|more$|liked by|likes?$|查看全部|更多$|赞$|翻译)/i.test(text(span)) && text(span))
      body = text(caption)
      media = all(article, 'img').find((img) => img.width >= 180 && !img.closest('header'))?.currentSrc
      video = all(article, 'video').find((v) => v.closest(articleSelector) === article)
    } else {
      // New mobile X uses plain articles and a timestamp link, without
      // data-testid or <time>. Never use a status URL embedded in the body.
      const modern = !article.matches('[data-testid="tweet"]')
      if (modern && (!article.querySelector('[data-post-avatar]') ||
          !article.querySelector('[data-engagement-action]'))) continue
      const stamp = modern && all(article, 'a[href*="/status/"][data-base-ui-tooltip-trigger]')
        .find((a) => belongs(a) && !a.closest('div[lang]'))
      const match = (modern ? urlOf(stamp) : permalink).match(/^\/(\w{1,15})\/status\/(\d{1,24})\/?$/)
      if (!match) continue
      username = match[1]
      url = 'https://x.com/' + username.toLowerCase() + '/status/' + match[2]
      const author = modern ? all(article, 'a[href]').find((a) =>
        belongs(a) && urlOf(a).toLowerCase() === '/' + username.toLowerCase() && !a.closest('div[lang]') && text(a))
        : first(article, '[data-testid="User-Name"] a')
      if (modern && !author) continue
      if (modern && !Number.isFinite(created)) {
        // Public Snowflake post identifiers store UTC milliseconds above the
        // 22 worker/sequence bits. Keep the ID as a string for the original URL.
        if (!/^\d{15,19}$/.test(match[2])) continue
        created = Number(BigInt(match[2]) >> 22n) + 1288834974657
        if (created > Date.now() + 86400000) continue
      }
      if (!Number.isFinite(created) || created <= 0) continue
      name = text(author) || username
      body = text(all(article, modern ? 'div[lang]' : '[data-testid="tweetText"]').find(belongs))
      const image = modern
        ? all(article, 'img').find((img) => belongs(img) && (img.currentSrc || img.src).startsWith('https://pbs.twimg.com/media/'))
        : first(article, '[data-testid="tweetPhoto"] img')
      video = all(article, 'video[poster]').find(belongs)
      media = image?.currentSrc || image?.src
    }
    if (seen.has(url)) continue
    seen.add(url)
    media = video?.poster || media
    const src = ig && video && (video.currentSrc || video.src)
    const placeholder = video ? '视频动态' : media ? '图片动态' : '查看原文'
    posts.push({ url, user: { username, name: name.slice(0, 80), avatar: portrait(article, username) },
      text: (body || placeholder).slice(0, 5000),
      created_at: created, media: media?.slice(0, 4096), hasVideo: !!video,
      videoSrc: src && src.startsWith('https://') ? src.slice(0, 4096) : undefined })
    if (posts.length === 20) break
  }
  if (posts.length) return { state: 'ready', posts }
  if (!articles.length) {
    if (first(panel, '[role="progressbar"],[aria-busy="true"]')) return state('wait')
    // Mobile X sometimes renders only a welcome heading instead of emptyState.
    // Accept it only inside the selected timeline, never inside a post.
    const welcome = !ig && selected &&
      all(panel, 'section [role="heading"],section h1,section h2,section h3').some((node) =>
        outsidePost(node) && /^(?:welcome to x|欢迎使用\s*x|歡迎使用\s*x|xへようこそ)[!！]?$/i.test(label(node)))
    if (welcome || first(panel, '[data-testid="emptyState"],[data-testid="empty-feed"]'))
      return { state: 'ready', posts: [] }
  }
  return state('empty')
}
