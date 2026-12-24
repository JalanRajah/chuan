import { useState } from 'react'
import { checkSource } from '../data/links'
import { android } from '../data/runtime'
import { names, platforms, type Platform, type Source, type Sources, type Snapshot } from '../data/model'
import { Icon, Network, Row, Sheet } from '../ui'

type Props = {
  data: Snapshot
  issues: Partial<Record<Platform, string>>
  configure: (platform: Platform) => void
  switchDemo: () => void
}
export function SourceList({ data, configure, switchDemo, issues }: Props) {
  return (
    <div className="inset">
      <p className="intro">
        {android ? '分别登录平台，在首页查看动态。' : '在 Android 版中登录平台，或在这里配置只读 JSON 接口。'}
      </p>
      <div className="group">
        {platforms.map((id) => {
          const source = data.sources[id]
          const signedIn = data.sessions?.[id]
          const status = signedIn
            ? issues[id]
              ? '需要检查登录或动态页'
              : id === 'x' && data.xForYou !== false
                ? '已登录 · 为你推荐'
                : '已登录 · 正在关注'
            : source
              ? new URL(source.url).host
              : android
                ? '未登录'
                : '未配置接口'
          return (
            <button key={id} className="row source-row" onClick={() => configure(id)}>
              <Network platform={id} />
              <span className="grow">
                {names[id]}
                <small>{status}</small>
              </span>
              <span className="subtle">
                {signedIn || source ? (data.demo ? '已暂停' : '管理') : android ? '登录' : '配置'}
              </span>
              <Icon name="next" size={18} />
            </button>
          )
        })}
      </div>
      {data.samples && (
        <>
          <h2 className="group-label">本机预览</h2>
          <div className="group">
            <Row
              icon="code"
              title="示例模式"
              checked={data.demo}
              onClick={switchDemo}
              detail="仅显示内置样例，暂停读取来源"
            />
          </div>
          <p className="footnote">可在自定义接口中查看 JSON 样例。样例中的作者和内容均为虚构。</p>
        </>
      )}
      <h2 className="group-label">数据说明</h2>
      <p className="explain">
        {android && '登录会话只保存在本机。首页会自动读取所选页面的帖子，退出登录后收藏仍保留。'}
        自定义接口只在启动、配置和手动刷新时读取，不携带登录凭证。
      </p>
    </div>
  )
}

export function Configure({
  platform,
  signedIn,
  debugDevice,
  session,
  review,
  issue,
  sources,
  samples,
  connect,
  forget,
  close,
  busy,
}: {
  platform: Platform
  signedIn: boolean
  debugDevice?: boolean
  session: (login: boolean) => Promise<void>
  review?: () => void
  issue?: string
  sources: Sources
  samples: Snapshot['samples']
  busy: boolean
  connect: (source: Source) => Promise<void>
  forget: () => void
  close: () => void
}) {
  const source = sources[platform]
  const [url, setUrl] = useState(source?.url ?? '')
  const [path, setPath] = useState(source?.path ?? '')
  const [error, setError] = useState('')
  const [removing, setRemoving] = useState(false)
  const [signingOut, setSigningOut] = useState(false)
  const [custom, setCustom] = useState(!!source)
  async function change(login: boolean) {
    setError('')
    try {
      await session(login)
    } catch (e) {
      setError((e as Error).message)
    }
  }
  async function submit() {
    setError('')
    try {
      await connect(checkSource(url.trim(), path.trim()))
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <Sheet title={names[platform]} close={close} locked={busy}>
      <p className="explain">
        {!android
          ? '请在 Android 版 Chuan 中登录。浏览器预览可测试自定义接口。'
          : signedIn
            ? platform === 'x'
              ? '可在首页切换“为你推荐”和“正在关注”。'
              : '已保存本机登录会话。首页只读取关注动态。'
            : '在平台网页完成登录后，点右上角“完成”。登录会话只保存在本机。'}
        {android && source && '登录期间暂停此平台的自定义接口，退出后恢复。'}
      </p>
      {debugDevice && <p className="hint">此系统允许远程调试网页，建议在自己的普通手机上登录。</p>}
      {issue && <p className="error">{issue}</p>}
      {signedIn && review && (
        <button className="primary" disabled={busy} onClick={review}>
          打开 {names[platform]} 首页
        </button>
      )}
      <button
        className={signedIn && review ? 'secondary' : 'primary'}
        disabled={!android || busy}
        onClick={() => void change(true)}
      >
        {signedIn ? '重新登录' : '登录 ' + names[platform]}
      </button>
      {signedIn ? (
        <button
          className="secondary danger"
          disabled={busy}
          onClick={() => (signingOut ? void change(false) : setSigningOut(true))}
        >
          {signingOut ? '确认退出本机登录' : '退出登录'}
        </button>
      ) : (
        <button className="secondary" disabled={busy} onClick={() => setCustom(!custom)}>
          {custom ? '收起自定义接口' : '自定义接口'}
        </button>
      )}
      {error && !custom && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {!signedIn && custom && (
        <form
          onSubmit={(event) => {
            event.preventDefault()
            void submit()
          }}
        >
          <label>
            接口地址
            <input
              value={url}
              inputMode="url"
              autoComplete="off"
              spellCheck={false}
              placeholder="https://example.org/feed.json"
              onChange={(e) => setUrl(e.target.value)}
              maxLength={1024}
              required
            />
          </label>
          <p className="hint">
            仅支持 HTTPS GET。请勿填写密码、令牌或含凭证的链接。地址不能包含查询参数和片段。
          </p>
          <label>
            JSON 路径 <span>选填</span>
            <input
              value={path}
              autoComplete="off"
              spellCheck={false}
              placeholder="例如 result.feed，留空从根读取"
              onChange={(e) => setPath(e.target.value)}
              maxLength={120}
            />
          </label>
          <p className="hint">
            路径应指向包含 {platform === 'ig' ? 'items' : 'data'} 数组的对象，或直接指向帖子数组。最多读取前
            100 条。
          </p>
          {samples && (
            <details>
              <summary>查看 JSON 样例</summary>
              <pre>
                {JSON.stringify(
                  samples[platform],
                  (key, value) => (key === '_sample' ? undefined : value),
                  2,
                )}
              </pre>
            </details>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <p className="hint">验证通过后切换到接口模式。重新打开应用时会自动读取已保存的来源。</p>
          <button className="primary" disabled={busy}>
            {busy ? '正在验证…' : '测试并保存'}
          </button>
          {source && (
            <button
              type="button"
              className="secondary danger"
              disabled={busy}
              onClick={() => (removing ? forget() : setRemoving(true))}
            >
              {removing ? '确认移除接口' : '移除接口'}
            </button>
          )}
        </form>
      )}
    </Sheet>
  )
}
