// Keep only the post identifier. Sharing parameters can identify the sender.
export function postLink(text: string): string | undefined {
  for (const token of text.match(/https:\/\/[^\s<>"'，。！？、）】]+/gi) ?? []) {
    const raw = token.replace(/[.,!?)\]]+$/, '')
    if (/[\\\u0000-\u001f]/.test(raw) || raw.includes('/../')) continue
    let url: URL
    try {
      url = new URL(raw)
    } catch {
      continue
    }
    if (url.username || url.password || url.port || raw.split('/')[2].includes('@')) continue
    const host = url.hostname.toLowerCase()
    if (['instagram.com', 'www.instagram.com', 'm.instagram.com'].includes(host)) {
      const match = url.pathname.match(/^\/(p|reel|tv)\/([a-zA-Z0-9_-]{1,80})\/?$/)
      if (match) return 'https://www.instagram.com/' + match[1] + '/' + match[2] + '/'
    } else if (/^(?:(?:www|mobile)\.)?(?:twitter|x)\.com$/.test(host)) {
      const match = url.pathname.match(
        /^\/([a-zA-Z0-9_]{1,15}|i\/web)\/status\/(\d{1,24})(?:\/(?:photo|video)\/\d+)?\/?$/,
      )
      if (match) return 'https://x.com/' + match[1].toLowerCase() + '/status/' + match[2]
    }
  }
}

export function checkSource(url: string, path: string) {
  let endpoint: URL
  try {
    endpoint = new URL(url)
  } catch {
    throw new Error('请填写完整的 HTTPS 地址')
  }
  if (
    !/^https:\/\/[^/]/i.test(url) ||
    /[\s\\?#]/.test(url) ||
    url.length > 1024 ||
    endpoint.username ||
    endpoint.password ||
    url.split('/')[2].includes('@')
  ) {
    throw new Error('仅支持 HTTPS 地址，请移除账号、参数和片段')
  }
  if (path.length > 120 || (path && !/^[\w-]+(\.[\w-]+)*$/.test(path))) {
    throw new Error('路径仅支持字段名、数字和点号')
  }
  return { url: endpoint.href, path }
}
