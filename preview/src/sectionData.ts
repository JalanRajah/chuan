import type { SectionAction } from './platform'

// Local editorial fixtures only. Keeping labels and destinations keyed by the
// same IDs makes adding a menu entry without a content page a type error.
export type Photo = 'sea' | 'surf' | 'alps' | 'tokyo' | 'kyoto' | 'earth' | 'moon' | 'astronaut' | 'forest'
type Entry = readonly [Photo, string, string]
type Page =
  | { layout: 'stories' | 'explore' | 'video' }
  | { layout: 'x'; view: 'following' | 'history' | 'profile' }
  | { layout: 'rows' | 'tiles'; lead: Entry; entries: readonly Entry[] }

export const sections = {
  stories: { layout: 'stories' },
  reels: { layout: 'video' },
  explore: { layout: 'explore' },
  'x-following': { layout: 'x', view: 'following' },
  history: { layout: 'x', view: 'history' },
  profile: { layout: 'x', view: 'profile' },
  notes: {
    layout: 'tiles',
    lead: ['kyoto', '一个人的京都散步路线', '行走日记 · 旅行笔记'],
    entries: [
      ['tokyo', '电车停运前的东京', '街角档案'],
      ['alps', '山间小屋的第一个清晨', '山野来信'],
      ['surf', '冲浪课前要准备什么', '慢慢看海'],
      ['forest', '林子里，风吹了一整天', '五月花园'],
    ],
  },
  nearby: {
    layout: 'tiles',
    lead: ['tokyo', '东京 · 下班后去哪儿', '街角档案 · 同城精选'],
    entries: [
      ['forest', '代代木公园的林间小道', '涩谷区 · 1.2 km'],
      ['tokyo', '新宿霓虹街拍机位', '新宿区 · 3.1 km'],
      ['moon', '六本木看月亮', '港区 · 4.8 km'],
      ['sea', '风从东京湾吹过来', '江东区 · 8.2 km'],
    ],
  },
  topics: {
    layout: 'rows',
    lead: ['surf', '# 夏天就去海边', '3.6 万篇笔记'],
    entries: [
      ['kyoto', '# 小巷散步计划', '1.4 万篇笔记'],
      ['tokyo', '# 下班后的两小时', '9,681 篇笔记'],
      ['alps', '# 第一次徒步', '8,002 篇笔记'],
      ['moon', '# 晒出你拍的月亮', '7,153 篇笔记'],
      ['forest', '# 植物日记', '4,762 篇笔记'],
    ],
  },
  following: {
    layout: 'rows',
    lead: ['surf', '今天的浪刚刚好', '慢慢看海 · 3 分钟前'],
    entries: [
      ['forest', '慢慢开花', '雨后，绣球开了 · 12 分钟前'],
      ['tokyo', '街角档案', '等最后一班电车 · 35 分钟前'],
      ['earth', '在轨日记', '今晚飞过了你的城市 · 1 小时前'],
      ['alps', '山野来信', '在山脊上等日出 · 2 小时前'],
      ['kyoto', '行走日记', '小巷里第一盏灯亮了 · 昨天'],
    ],
  },
  liked: {
    layout: 'tiles',
    lead: ['kyoto', '傍晚的京都', '行走日记 · 昨天喜欢'],
    entries: [
      ['alps', '雪线上的第一束光', '山野来信'],
      ['surf', '和海浪并肩', '慢慢看海'],
      ['moon', '从月球看地球升起', '光影档案'],
      ['tokyo', '雨停后的东京街头', '街角档案'],
    ],
  },
  favorites: {
    layout: 'tiles',
    lead: ['alps', '周末徒步路线', '山野来信 · 收藏于「旅行清单」'],
    entries: [
      ['sea', '海边慢门怎么拍', '摄影技巧'],
      ['kyoto', '京都散步地图', '旅行清单'],
      ['forest', '给阳台上的花换盆', '我的花园'],
      ['earth', '怎么找到过境的空间站', '观星指南'],
    ],
  },
} as const satisfies Record<SectionAction['id'], Page>
