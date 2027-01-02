/** Extra local names only. A match locates an existing icon and never creates a destination. */
const aliases: Record<string, string[]> = {
  ig: ['ig', 'ins', '照片墙'],
  x: ['twitter', '推特', '推文'],
  xhs: ['xhs', 'xiaohongshu', 'rednote', '小紅書'],
  dy: ['dy', 'douyin'],
  'sample-Threads': ['串串', '脆'],
  'sample-Mastodon': ['长毛象', '長毛象'],
  'sample-微博': ['weibo', '新浪微博'],
  'sample-Reddit': ['红迪'],
  'sample-Telegram': ['tg', '电报', '電報'],
  'sample-Bilibili': ['b站', '哔哩哔哩', '嗶哩嗶哩'],
  'sample-YouTube': ['yt', '油管'],
  'sample-Bluesky': ['bsky', '蓝天', '藍天'],
}

export type PlatformScope = 'pinned' | 'available' | 'samples'

export function platformEntry(id: string, label: string, order: readonly string[]) {
  const sample = id.startsWith('sample-')
  const scope: PlatformScope = sample ? 'samples' : order.includes(id) ? 'pinned' : 'available'
  return {
    scope,
    value: id,
    label: sample ? label.replace(/（示例）$/, '') : label,
    keywords: aliases[id] ?? [],
  }
}
