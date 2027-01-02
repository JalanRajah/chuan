// Installed in the top-level website only. The readiness probe returns just a boolean.
function installReader(site, origins, pagePaths, authPaths, initialTop, initialBottom, dock, pauseInPage = true, installXhsLogin, installXhsFeed, ios = null, watchXHome) {
  if (window !== top || !origins.includes(location.origin)) return
  const key = Symbol.for('chuan.reader')
  if (window[key]) return

  const routes = Object.entries(pagePaths).map(([kind, path]) => [kind, new RegExp(path)])
  const auth = new RegExp(authPaths)
  const layoutFor = path => routes.find(([, pattern]) => pattern.test(path))?.[0]
  const reading = () => !!layoutFor(location.pathname)
  // The host also revokes playback while an account sheet covers a visible WebView.
  let hostActive = site !== 'dy' || !document.hidden
  const suspended = () => pauseInPage && (!hostActive || document.hidden) && reading()
  const douyin = site === 'dy' && pauseInPage ? douyinPlayback() : null

  function douyinPlayback() {
    let firstShow = document.hidden
    let interrupted = null
    let pending = 0
    const isPlayer = video => video instanceof HTMLVideoElement && video.closest('#slidelist') &&
      video.closest('.xgplayer') && video.closest('[data-e2e="feed-active-video"]')
    function cancelPlay() {
      clearTimeout(pending)
      pending = 0
      document.removeEventListener('canplay', onPlayable, true)
    }
    function forget() {
      firstShow = false
      interrupted = null
      cancelPlay()
    }
    // A user's own pause always takes precedence, even if the layout is still settling.
    window.addEventListener('pointerdown', forget, true)
    window.addEventListener('keydown', forget, true)
    function onPlayable(event) {
      if (!isPlayer(event.target) || (!firstShow && event.target !== interrupted)) return
      cancelPlay()
      enter(true)
    }
    function enter(afterReady = false) {
      if ((!firstShow && !interrupted) || pending) return
      const previous = firstShow ? null : interrupted
      // A slow first segment can outlast layout retries. Wait for one media event
      // without polling the DOM until the network catches up.
      if (!afterReady) document.addEventListener('canplay', onPlayable, true)
      // WebView visibility, the active slide and its media source can arrive in any order.
      const delays = [50, 100, 200, 400, 800, 1500, 2500]
      function attempt() {
        pending = 0
        if (!hostActive || layoutFor(location.pathname) !== 'VIDEO') return forget()
        if (!document.hidden) {
          const candidates = previous ? [previous] : document.querySelectorAll('#slidelist [data-e2e="feed-active-video"] video')
          for (const video of candidates) {
            if (!isPlayer(video) || !video.isConnected || video.error || !(video.currentSrc || video.src)) continue
            const box = video.getBoundingClientRect()
            if (box.left < innerWidth / 2 && box.right > innerWidth / 2 &&
                box.top < innerHeight / 2 && box.bottom > innerHeight / 2) {
              forget()
              if (video.paused && !video.ended) video.play().catch(() => {})
              return
            }
          }
        }
        if (delays.length) pending = setTimeout(attempt, delays.shift())
        else if (afterReady) forget()
        else pending = setTimeout(forget, 45000)
      }
      attempt()
    }
    return {
      enter,
      cancelPlay,
      forget,
      remember(video) {
        if (!firstShow && isPlayer(video) && !video.ended && !video.paused) interrupted = video
      }
    }
  }
  function pauseMedia() {
    if (!suspended()) return
    douyin?.cancelPlay()
    for (const media of document.querySelectorAll('video,audio')) {
      douyin?.remember(media)
      if (!media.paused) media.pause()
    }
  }
  if (pauseInPage) {
    document.addEventListener('visibilitychange', pauseMedia)
    const preventHiddenPlayback = event => {
      if (suspended() && event.target instanceof HTMLMediaElement) event.target.pause()
    }
    document.addEventListener('play', preventHiddenPlayback, true)
    if (douyin) document.addEventListener('playing', preventHiddenPlayback, true)
  }
  window[key] = Object.freeze({
    setActive(value, entering = false) {
      if (!pauseInPage || typeof value !== 'boolean' || !reading()) return
      const wasActive = hostActive
      hostActive = value
      if (value && entering && douyin) douyin.enter()
      else if (value && !wasActive && !document.hidden) douyin?.forget()
      else pauseMedia()
    },
    hasContent() {
      if (!reading() || !document.body) return false
      // Bounded hit tests instead of walking the feed, copying text or capturing pixels.
      for (const y of [0.3, 0.5, 0.7]) {
        const item = document.elementFromPoint(innerWidth / 2, innerHeight * y)
        const content = item?.closest('video, img, canvas, article, [role=article], .note-item, p, h1, h2')
        if (!content) continue
        const rect = content.getBoundingClientRect()
        if (rect.width >= 32 && rect.height >= 12) return true
      }
      return false
    }
  })
  const officialX = site === 'x' && !!ios
  const allowed = url => origins.includes(url.origin) && !url.username && !url.password &&
    (layoutFor(url.pathname) || auth.test(url.pathname))
  const seekBar = '#slidelist .xgplayer:not(:fullscreen) .xgplayer-controls .xgplayer-progress'

  // Keep the content, media controls, detail close buttons and official sign-in prompts.
  const controls = {
    dy: `
      #douyin-mobile-header, #douyin-header, #douyin-sidebar,
      [data-e2e="douyin-header"], [data-e2e="douyin-sidebar"],
      #videoSideBar, #videoSideCard, [data-e2e="feed-comment-icon"], [data-e2e="feed-follow-icon"],
      [data-e2e="video-play-more"], [data-e2e="video-avatar"],
      [data-e2e="video-player-digg"], [data-e2e="video-player-comment"],
      [data-e2e="video-player-collect"], [data-e2e="video-player-share"],
      [data-e2e="video-player-follow"], [data-e2e="comment-list"],
      a[href^="/search/"], a[href^="snssdk1128:"],
      a[href^="https://live.douyin.com/"], a[href^="https://creator.douyin.com/"]`,
    xhs: `
      .header-container, .main-container .side-bar, .bottom-menu,
      .feeds-page .channel-container, .floating-btn-sets,
      .xhs-translate-banner, .xhs-feedback-notice,
      .note-item .like-wrapper, .note-container .comments-container,
      .note-container .interactions, .note-container .like-wrapper, .note-container .collect-wrapper,
      .note-container .follow-btn, .note-container .follow-wrapper,
      .note-container .engage-bar, .note-container .share-wrapper,
      .note-container .comment-input, .note-container .author .reds-button-new`,
    x: `
      [data-testid="BottomBar"], [data-testid="sidebarColumn"],
      [data-testid="SideNav_NewTweet_Button"], [data-testid="FloatingActionButtons_Tweet_Button"],
      [data-testid="AppTabBar_Home_Link"], [data-testid="AppTabBar_Explore_Link"],
      [data-testid="AppTabBar_Notifications_Link"], [data-testid="AppTabBar_DirectMessage_Link"],
      [data-testid="AppTabBar_Profile_Link"], [data-testid="TopNavBar"],
      [data-testid="tweetTextarea_0"], [data-testid="tweetButtonInline"],
      [data-testid="reply"], [data-testid="retweet"], [data-testid="unretweet"],
      [data-testid="like"], [data-testid="unlike"], [data-testid="bookmark"],
      [data-testid="removeBookmark"], [data-testid="caret"], [data-testid$="-follow"], [data-testid$="-unfollow"],
      [data-testid="DMDrawer"], [data-testid="GrokDrawer"], [data-testid="UserCell"] [data-testid$="-follow"],
      a[href^="/compose/"], a[href^="/messages"], a[href^="/notifications"], a[href$="/analytics"],
      a[href="/explore"], a[href="/settings"], a[href="/i/bookmarks"], a[href^="/i/grok"],
      a[href^="/i/flow/signup"], a[href^="twitter://"], a[href^="https://play.google.com/"]`,
    ig: `
      nav[role="navigation"], [role="navigation"] a[href^="/direct/"],
      a[href^="/accounts/activity"], a[href^="/direct/"], a[href^="/explore/"],
      a[href^="/create/"], a[href^="/accounts/edit"], a[href^="/stories/"],
      a[href^="instagram://"], a[href^="/accounts/emailsignup"], a[href^="https://play.google.com/"],
      [data-testid="post-comment-root"], form:has(textarea),
      [aria-label="New post"], [aria-label="新帖子"], [aria-label="Notifications"], [aria-label="通知"]`
  }[site]

  const labels = [
    'Like', 'Unlike', 'Comment', 'Reply', 'Repost', 'Share', 'Share post', 'Send', 'Save', 'Remove bookmark',
    'Bookmark', 'Follow', 'Unfollow', 'More options', 'More actions',
    '赞', '点赞', '取消赞', '取消点赞', '评论', '回复', '转发', '分享', '分享帖子', '发送',
    '收藏', '取消收藏', '保存', '关注', '取消关注', '更多选项', '更多操作'
  ].map(name => '[aria-label="' + name + '"]').join(',')
  const actions = controls + ', :is(button,[role="button"]):is(' + labels + ')'
  // Only full-height players need the host's cutout and gesture insets inside the page.
  const videoInsets = `
    :root {
      --chuan-head: max(var(--chuan-top, ${initialTop}px), env(safe-area-inset-top, 0px));
      --chuan-clearance: calc(${dock}px + max(var(--chuan-bottom, ${initialBottom}px), env(safe-area-inset-bottom, 0px)));
    }`
  const layouts = {
    dy: { VIDEO: `
      /* Size the route before the feed mounts, including the initial loading frame. */
      body, #root, #root > .header-ui {
        width: 100% !important; min-width: 0 !important; overflow-x: hidden !important;
      }
      #root > div > div:has(> .parent-route-container), .parent-route-container, #slidelist {
        margin: 0 !important; padding: 0 !important; width: 100vw !important;
        height: 100vh !important; min-height: 0 !important;
      }
      #slidelist [data-e2e="slideList"], #slidelist [data-e2e="slideList"] > div:has(.dySwiperSlide),
      #slidelist .dySwiperSlide, #slidelist .sliderVideo {
        width: 100vw !important; max-width: 100vw !important; height: 100vh !important;
      }
      /* The media uses the whole slide. Only the caption and seek bar move. */
      #slidelist .slider-video:not(:fullscreen) {
        top: 0 !important; height: 100% !important;
      }
      #slidelist .xgplayer:not(:fullscreen) {
        border-radius: 0 !important;
      }
      #slidelist .xgplayer:not(:fullscreen) .xg-video-container {
        inset: 0 !important; width: 100% !important; height: 100% !important;
      }
      #slidelist .xg-video-container video {
        width: 100% !important; height: 100% !important; object-fit: contain !important;
      }
      /* The site's progress track and caption are anchored above a 48px button row. */
      #slidelist .xgplayer:not(:fullscreen) :is(.xgplayer-controls, #video-info-wrap) {
        translate: 0 calc(48px - var(--chuan-clearance)) !important;
      }
      #slidelist .xgplayer:not(:fullscreen) .xgplayer-controls :is(.xg-left-grid, .xg-right-grid) {
        display: none !important;
      }
      #slidelist .xgplayer:not(:fullscreen) .xgplayer-controls {
        pointer-events: none !important;
        background: transparent !important;
      }
      ${seekBar} {
        pointer-events: auto !important;
        touch-action: pan-y !important;
      }
      ${seekBar}[data-chuan-seeking] .xgplayer-progress-played {
        width: var(--chuan-seek) !important;
      }
      /* Continue the caption shadow to the bottom edge without a seam at the seek bar. */
      #slidelist .xgplayer:not(:fullscreen) .mobile-video-info-mask {
        bottom: calc(-1 * var(--chuan-clearance)) !important;
        height: calc(160px + var(--chuan-clearance)) !important;
        background: linear-gradient(to top, rgba(0,0,0,.12), rgba(0,0,0,.4) var(--chuan-clearance), transparent) !important;
        pointer-events: none !important;
      }
      #slidelist [data-e2e="feed-video-nickname"] { pointer-events: none !important; }`,
      DETAIL: `
        #root, .parent-route-container { min-width: 0 !important; max-width: 100vw !important; }
        #root main :is(img,video) { max-width: 100% !important; max-height: 100dvh !important; }`
    },
    xhs: { base: `
      .layout .main-container, .main-container .main-content, .feeds-page {
        margin-top: 0 !important; padding-top: 0 !important;
      }
      .main-container .with-side-bar { margin-left: 0 !important; }
      .note-item .author-wrapper, .note-container .author { pointer-events: none !important; }
      .note-container { max-width: 100vw !important; max-height: 100dvh !important; }`,
      FEED: `
        .feeds-page { padding-bottom: ${dock}px !important; }
        .login-container, .note-detail-mask .note-container {
          max-height: calc(100dvh - ${dock}px) !important;
        }`,
      DETAIL: `
        .note-container :is(.media-container, .swiper, video) {
          max-height: 100dvh !important; max-width: 100vw !important;
        }`
    },
    x: { base: `
      header[role="banner"]:has(a[href="/home"]), nav:has(a[href="/notifications"]),
      [role="group"]:has([data-testid="reply"],[data-testid="retweet"]),
      [data-testid="primaryColumn"] [role="tablist"]:has([role="tab"]),
      [data-testid="primaryColumn"] [data-testid="toolBar"]:has([data-testid="fileInput"]) {
        display: none !important;
      }`,
      FEED: `
        [data-testid="primaryColumn"] { padding-bottom: ${dock}px !important; }`,
      DETAIL: `
        [data-testid="swipe-to-dismiss"] :is(img,video), [role="dialog"] video {
          max-height: 100dvh !important; object-fit: contain !important;
        }`
    },
    ig: { base: `
      header:has(a[href^="/direct/"]), [role="navigation"]:has(a[href="/reels/"]) {
        display: none !important;
      }`,
      SAFE: `
        /* The welcome screen places a text fallback below the logo and its footer
           image a couple of pixels past the viewport. Leave signed-in articles alone. */
        section > nav div:has(> svg[role="img"]:only-child) { font-size: 0 !important; line-height: 0 !important; }
        section > main[role="main"] > div > div:only-child > img:only-child {
          translate: 0 -12px !important;
        }`,
      VIDEO: `
        main video, article video { object-fit: contain !important; }
        header:has(a[href^="/accounts/login"]) { padding-top: var(--chuan-head) !important; }
        :is(main, article) video::-webkit-media-controls-panel { padding-bottom: var(--chuan-clearance); }`,
      DETAIL: `
        article video { max-height: 100dvh !important; object-fit: contain !important; }`
    }
  }[site]
  const login = site === 'xhs' ? installXhsLogin?.() : null
  const feed = site === 'xhs' ? installXhsFeed?.() : null
  const common = (layouts.base || '') + (login?.css || '') + (feed?.css || '') + `
    ${actions}, input[type="file"] { display: none !important; }
    :is(button,[role="button"]):not(:has(article,video)):has(svg:is(${labels})) {
      display: none !important;
    }`

  // A single stylesheet handles lazy-loaded cards and same-document navigation.
  let sheet
  let style
  let applied
  let stopXHome
  function presentation() {
    const path = location.pathname
    const layout = layoutFor(path)
    if (!officialX) return layout
    if (auth.test(path) || layout === 'SAFE' || /\/(?:photo|video)\/\d+\/?$/.test(path)) return
    if (layout) return layout
    // A presentation-only route. Never widen the legacy reader's navigation policy.
    if (/^\/(?:explore|search|i\/lists\/\d+|[a-zA-Z0-9_]{1,15})\/?$/.test(path) &&
        !/^\/(?:settings|account|messages|notifications|compose|logout|login|signup|privacy|tos|help|i)\/?$/.test(path)) return 'TIMELINE'
  }

  function stylesFor(kind) {
    const clearance = 'html { scroll-padding-bottom: ' + dock + 'px; --chuan-dock: ' + dock + 'px; }'
    if (officialX) return clearance + ios.base + (kind === 'FEED' ? ios.home : '')
    const extra = ios && kind !== 'SAFE' ? ios.base : ''
    return common + (kind === 'VIDEO' ? videoInsets : '') +
      (kind === 'FEED' ? clearance : '') + (layouts[kind] || '') + extra
  }

  function update() {
    const kind = presentation()
    if (kind && kind !== applied) pauseMedia()
    if ('adoptedStyleSheets' in document && 'replaceSync' in CSSStyleSheet.prototype) {
      if (!sheet) sheet = new CSSStyleSheet()
      if (kind && applied !== kind) sheet.replaceSync(stylesFor(kind))
      const active = document.adoptedStyleSheets.includes(sheet)
      if (active !== !!kind) {
        document.adoptedStyleSheets = active ? document.adoptedStyleSheets.filter(s => s !== sheet)
          : [...document.adoptedStyleSheets, sheet]
      }
    } else if (document.documentElement) {
      if (!style) style = document.createElement('style')
      if (kind && applied !== kind) style.textContent = stylesFor(kind)
      if (!kind) style.remove()
      else if (!style.isConnected) (document.head || document.documentElement).append(style)
    } else return
    login?.setEnabled(!!kind)
    // A note may open as a layer above the same feed. Keep its scroll geometry.
    feed?.setEnabled(kind === 'FEED' || kind === 'DETAIL')
    if (officialX && kind !== applied) {
      stopXHome?.()
      stopXHome = kind === 'FEED' ? watchXHome?.() : null
    }
    applied = kind
  }

  // Keep navigation and the official page's controls intact in the live X browser.
  // Re-evaluate styling for same-document destinations without patching history methods.
  window.navigation?.addEventListener('currententrychange', update)
  window.addEventListener('popstate', update)
  window.addEventListener('pageshow', update)
  document.addEventListener('DOMContentLoaded', update, { once: true })
  update()
  if (officialX) return

  function cancel(event) {
    event.preventDefault()
    event.stopImmediatePropagation()
  }
  function restrict(event) {
    if (!reading() || !(event.target instanceof Element)) return
    const target = event.target
    if (target.closest(actions)) return cancel(event)
    const link = target.closest('a[href]')
    if (!link) return
    try {
      if (!allowed(new URL(link.getAttribute('href'), document.baseURI))) cancel(event)
    } catch {
      cancel(event)
    }
  }
  window.addEventListener('click', restrict, true)
  window.addEventListener('auxclick', restrict, true)
  // The mobile track displays playback progress but doesn't seek on touch in WebView.
  // Preview the drag on the existing track and seek only once, on release.
  if (site === 'dy') window.addEventListener('touchstart', event => {
    if (layoutFor(location.pathname) !== 'VIDEO' || event.touches.length !== 1 || !(event.target instanceof Element)) return
    const bar = event.target.closest(seekBar)
    const video = bar?.closest('.xgplayer')?.querySelector('.xg-video-container video')
    if (!video?.seekable.length || !Number.isFinite(video.duration)) return
    const { left, width } = bar.getBoundingClientRect()
    if (!width) return
    const start = event.touches[0]
    const fraction = x => Math.max(0, Math.min(1, (x - left) / width))
    const gesture = new AbortController()
    const options = { signal: gesture.signal, capture: true, passive: true }
    const reset = () => {
      gesture.abort()
      bar.removeAttribute('data-chuan-seeking')
      bar.style.removeProperty('--chuan-seek')
    }
    bar.addEventListener('touchmove', move => {
      if (move.touches.length !== 1) return reset()
      const point = move.touches[0]
      const dx = Math.abs(point.clientX - start.clientX)
      const dy = Math.abs(point.clientY - start.clientY)
      if (dy > 6 && dy > dx) return reset()
      bar.toggleAttribute('data-chuan-seeking', true)
      bar.style.setProperty('--chuan-seek', fraction(point.clientX) * 100 + '%')
    }, options)
    bar.addEventListener('touchcancel', reset, options)
    bar.addEventListener('touchend', end => {
      reset()
      if (!end.touches.length && end.changedTouches[0]?.identifier === start.identifier &&
          layoutFor(location.pathname) === 'VIDEO' && video.isConnected && Number.isFinite(video.duration)) {
        video.currentTime = fraction(end.changedTouches[0].clientX) * video.duration
      }
    }, options)
  }, { capture: true, passive: true })
  window.addEventListener('dblclick', event => {
    if ((site === 'ig' || site === 'dy') && reading() && event.target instanceof Element &&
        event.target.closest('article,video,img,xgplayer,.xgplayer,[data-e2e="feed-active-video"]')) cancel(event)
  }, true)
  window.addEventListener('keydown', event => {
    if (site === 'x' && reading() && event.target instanceof Element &&
        !event.ctrlKey && !event.metaKey && !event.altKey &&
        !event.target.closest('input,textarea,[contenteditable="true"],[role="dialog"]') &&
        /^[bnlmfrtus]$/i.test(event.key)) cancel(event)
  }, true)
  // Also handle SPA navigation without replacing history methods or changing form submissions.
  if (window.navigation) {
    navigation.addEventListener('navigate', event => {
      if (reading() && event.cancelable && !allowed(new URL(event.destination.url))) event.preventDefault()
    })
  }
}
