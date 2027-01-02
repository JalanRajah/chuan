import type { PlatformAction } from './platform'

// Local editorial fixtures only. Keeping labels and destinations keyed by the
// same IDs makes adding a menu entry without a content page a type error.
export type Photo = 'sea' | 'surf' | 'alps' | 'tokyo' | 'kyoto' | 'earth' | 'moon' | 'astronaut' | 'forest'
type Entry = readonly [Photo, string, string]
type Page =
  | { layout: 'stories' | 'explore' | 'video' }
  | { layout: 'rows' | 'ranking' | 'tiles'; lead: Entry; entries: readonly Entry[] }

export const sections = {
  stories: { layout: 'stories' },
  reels: { layout: 'video' },
  explore: { layout: 'explore' },
  trends: {
    layout: 'ranking',
    lead: ['earth', '从太空看地球', '科学与探索 · 热门话题'],
    entries: [
      ['moon', '#月球摄影', '科学 · 2.8 万条帖子'],
      ['tokyo', '东京的蓝调时刻', '摄影 · 1.9 万条帖子'],
      ['surf', '冲浪季', '体育 · 1.5 万条帖子'],
      ['astronaut', '阿波罗计划', '科学 · 9,642 条帖子'],
      ['kyoto', '京都慢行', '旅行 · 7,818 条帖子'],
      ['alps', '阿尔卑斯山徒步', '户外 · 6,270 条帖子'],
    ],
  },
  lists: {
    layout: 'rows',
    lead: ['astronaut', '太空漫游手记', '在轨日记 · 26 位成员'],
    entries: [
      ['alps', '山野观察手记', '行走日记 · 32 位成员'],
      ['surf', '海边的清晨', '慢慢看海 · 18 位成员'],
      ['tokyo', '街角摄影师', '散步相机 · 56 位成员'],
      ['moon', '月面档案', '光影档案 · 12 位成员'],
      ['forest', '植物观察员', '五月花园 · 24 位成员'],
    ],
  },
  communities: {
    layout: 'rows',
    lead: ['tokyo', '街头摄影社', '1.8 万位成员 · 城市与摄影'],
    entries: [
      ['surf', '去海边冲浪', '8,420 位成员'],
      ['earth', '观星指南', '6,198 位成员'],
      ['alps', '山野徒步小组', '5,706 位成员'],
      ['kyoto', '京都散步地图', '3,924 位成员'],
      ['astronaut', '太空探索爱好者', '2,820 位成员'],
      ['forest', '城市植物图鉴', '1,249 位成员'],
    ],
  },
  spaces: {
    layout: 'rows',
    lead: ['moon', '夜聊 · 第一次拍月亮', '光影档案主持 · 327 人在听'],
    entries: [
      ['kyoto', '散步去哪里？', '行走日记主持 · 183 人在听'],
      ['surf', '冲浪新手的第一块板', '慢慢看海主持 · 95 人在听'],
      ['tokyo', '城市夜景拍摄分享', '散步相机主持 · 76 人在听'],
      ['alps', '山里的清晨', '山野来信主持 · 51 人在听'],
      ['astronaut', '载人航天往事', '在轨日记主持 · 43 人在听'],
    ],
  },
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
  live: { layout: 'video' },
  dramas: {
    layout: 'tiles',
    lead: ['kyoto', '小路尽头的灯', '全 12 集 · 都市故事'],
    entries: [
      ['surf', '追浪的人', '第 1 集 · 离岸风'],
      ['tokyo', '末班车', '第 1 集 · 无人站台'],
      ['alps', '山间来信', '第 1 集 · 大雪之前'],
      ['earth', '轨道之外', '第 1 集 · 第一束光'],
    ],
  },
  music: {
    layout: 'rows',
    lead: ['surf', '海风歌单', '夏日精选 · 轻音乐'],
    entries: [
      ['alps', '山谷回声', '山野 · 03:45'],
      ['tokyo', '午夜路口', '街角乐团 · 03:18'],
      ['forest', '一场迟来的雨', '林间 · 02:52'],
      ['kyoto', '晚灯', '四季 · 03:27'],
      ['earth', '等到天亮', '蓝星 · 04:12'],
    ],
  },
  hot: {
    layout: 'ranking',
    lead: ['earth', '从太空看城市夜景', '今日热榜 · 自然风光'],
    entries: [
      ['surf', '航拍镜头下的冲浪瞬间', '821 万热度'],
      ['kyoto', '京都的黄昏', '763 万热度'],
      ['alps', '山顶日出有多美', '624 万热度'],
      ['tokyo', '好像走进了电影里', '518 万热度'],
      ['forest', '五秒看完一朵花开', '470 万热度'],
      ['moon', '今天你拍月亮了吗', '381 万热度'],
    ],
  },
} as const satisfies Record<PlatformAction['id'], Page>
