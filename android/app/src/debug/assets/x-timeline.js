// Run only in the selected X home document. Return display fields, never HTML,
// input values, storage, request headers or the site's private application state.
function readTimeline(requested, advance, switched) {
  if (window !== top || !['https://x.com', 'https://www.x.com', 'https://mobile.x.com'].includes(location.origin)
    || !/^\/home\/?$/.test(location.pathname)) return null
  const text = (node, size = 80) => (node?.innerText || node?.textContent || '').trim().slice(0, size)
  const visible = node => !!node?.getClientRects().length
  if ([...document.querySelectorAll('[role="dialog"],[aria-modal="true"],input[type="password"],iframe[src*="captcha"]')].some(visible)) {
    return { status: 'prompt' }
  }
  const main = document.querySelector('[data-testid="primaryColumn"]') || document.querySelector('main,[role="main"]') || document.body
  if (!main) return { status: 'waiting' }
  const choices = [...document.querySelectorAll('[role="tablist"] [role="tab"]')].filter(el => !el.closest('article, [role="article"]'))
  const feeds = {
    'for-you': /^(?:For you|为你推荐|為你推薦|推薦|推荐)$/i,
    'x-following': /^(?:Following|正在关注|正在跟隨|跟隨中|已关注|关注中)$/i,
  }
  const matches = (el, key) => {
    const values = [el.getAttribute('aria-label'), el.innerText, text(el), ...[...el.querySelectorAll('span')].map(n => text(n))]
    return values.some(label => feeds[key]?.test((label || '').replace(/[\u200b-\u200f\ufeff]/g, '').replace(/\s+/g, ' ').trim()))
  }
  const selected = Object.keys(feeds).find(key => choices.some(
    el => el.getAttribute('aria-selected') === 'true' && matches(el, key)))
  if (requested && selected !== requested) {
    const target = choices.find(el => matches(el, requested))
    if (!target || switched) return { status: 'waiting' }
    // Only a timeline tab explicitly selected from the local menu can be activated.
    target.click()
    return { status: 'switching' }
  }
  if (advance) {
    window.scrollBy({ top: Math.max(280, innerHeight * .88), behavior: 'instant' })
    return { status: 'moving' }
  }
  const image = src => {
    try {
      const u = new URL(src)
      if (u.origin !== 'https://pbs.twimg.com' || u.username || u.password ||
        !/^\/(?:profile_images|sticky|media|ext_tw_video_thumb|amplify_video_thumb|tweet_video_thumb|card_img)\/[\w./-]+$/.test(u.pathname)) return ''
      const query = new URLSearchParams()
      for (const key of ['format', 'name']) {
        const value = u.searchParams.get(key)
        if (value && /^[\w-]{1,16}$/.test(value)) query.set(key, value)
      }
      return u.origin + u.pathname + (query.size ? '?' + query : '')
    } catch { return '' }
  }
  const posts = []
  const added = new Set()
  // Only use the site's own account button. Avatars in the timeline are other people.
  const profile = document.querySelector('header button[aria-label*="account" i] img, header button[aria-label*="账号"] img, [data-testid="DashButton_ProfileIcon_Link"] img')
  const face = !profile?.closest('article,[role="article"]') ? image(profile?.currentSrc || profile?.src) : ''
  const photo = face.startsWith('https://pbs.twimg.com/profile_images/') ? face : ''
  const articleNodes = main.querySelectorAll('article,[role="article"],[data-testid="tweet"]')
  for (const article of articleNodes) {
    const time = article.querySelector('a[href*="/status/"] time')
    const link = time?.closest('a') || article.querySelector('a[href*="/status/"]')
    const parts = link?.origin === location.origin && link.pathname.match(/^\/([a-zA-Z0-9_]{1,15})\/status\/(\d{1,24})(?:\/(?:video|photo)\/\d+)?\/?$/)
    if (!parts || !visible(article)) continue
    const [, author, id] = parts
    if (added.has(id)) continue
    added.add(id)
    const head = article.querySelector('[data-testid="User-Name"]')
    const authorLink = [...article.querySelectorAll('a[href="/' + author + '"]')].find(a => text(a) && !text(a).startsWith('@'))
    const name = text(head?.querySelector('a[role="link"] span') || authorLink || head?.querySelector('span')) || author
    const content = article.querySelector('[data-testid="tweetText"]') || article.querySelector('div[lang]')
    let body = ''
    if (content) {
      const copy = content.cloneNode(true)
      for (const img of copy.querySelectorAll('img[alt]')) img.replaceWith(img.alt)
      for (const br of copy.querySelectorAll('br')) br.replaceWith('\n')
      body = text(copy, 6000)
    }
    const avatar = image(article.querySelector('[data-testid="Tweet-User-Avatar"] img, [data-testid^="UserAvatar-Container-"] img, img[src*="/profile_images/"]')?.src)
    const player = article.querySelector('video,[data-testid="videoPlayer"],[data-testid="videoComponent"]')
    const photos = [...article.querySelectorAll('[data-testid="tweetPhoto"] img, [data-testid="videoPlayer"] img, img[src*="video_thumb/"], img[src*="pbs.twimg.com/media/"]')]
      .map(el => image(el.currentSrc || el.src)).filter(Boolean)
    const poster = image(article.querySelector('video')?.poster)
    if (poster) photos.unshift(poster)
    const count = selector => text(article.querySelector(selector), 18)
    const counts = [
      count('[data-testid="reply"],[aria-label$="Reply" i]'), count('[data-testid="retweet"],[data-testid="unretweet"],[aria-label$="Repost" i]'),
      count('[data-testid="like"],[data-testid="unlike"],[aria-label$="Like" i]'), count('a[href$="/analytics"]'),
    ]
    const age = text(time, 24) || (text(link).length <= 24 ? text(link) : '')
    posts.push({ id, name, handle: '@' + author, age, body, avatar, video: !!player,
      photos: [...new Set(photos)].slice(0, 4), counts,
      liked: !!article.querySelector('[data-testid="unlike"]'),
      bookmarked: !!article.querySelector('[data-testid="removeBookmark"]') })
    if (posts.length === 20) break
  }
  if (!posts.length && [...document.querySelectorAll('a[href*="/i/flow/login"],[data-testid="loginButton"]')].some(visible)) {
    return { status: 'prompt' }
  }
  if (!posts.length && selected === 'x-following') {
    const welcome = [...main.querySelectorAll('h1,h2,[role="heading"],span')].some(node =>
      visible(node) && /^(?:Welcome to X|欢迎使用 X|歡迎使用 X|暂无关注动态|你还没有关注任何人)[!！。]?$/i.test(text(node)))
    if (welcome) return { status: 'no-following', selected, photo }
  }
  return { status: posts.length ? 'ready' : 'waiting', posts, selected, photo }
}
