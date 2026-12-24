import { useState } from 'react'
import { checkSource } from '../data/links'
import { names, platforms, type Platform, type Source, type Sources, type Snapshot } from '../data/model'
import { Icon, Network, Row, Sheet } from '../ui'

type Props = {
  data: Snapshot
  configure: (platform: Platform) => void
  switchDemo: () => void
}
export function SourceList({ data, configure, switchDemo }: Props) {
  return (
    <>
      <header className="page-title">
        <h1>来源</h1>
      </header>
      <div className="inset">
        <p className="intro">选择平台，配置你有权访问的只读 JSON 接口。</p>
        <div className="group">
          {platforms.map((id) => {
            const source = data.sources[id]
            return (
              <button key={id} className="row source-row" onClick={() => configure(id)}>
                <Network platform={id} />
                <span className="grow">
                  {names[id]}
                  <small>{source ? new URL(source.url).host : '未配置接口'}</small>
                </span>
                <span className="subtle">{source ? (data.demo ? '已暂停' : '编辑') : '配置'}</span>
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
                detail="仅显示内置样例，暂停读取接口"
              />
            </div>
            <p className="footnote">每个平台的配置页都可以查看 JSON 样例。样例中的作者和内容均为虚构。</p>
          </>
        )}
        <h2 className="group-label">数据说明</h2>
        <p className="explain">
          地址保存在本机。接口模式会在启动和手动刷新时读取数据，不携带登录凭证，不加载远端图片。移除配置后，已收藏的链接仍会保留。
        </p>
      </div>
    </>
  )
}

export function Configure({
  platform,
  sources,
  samples,
  connect,
  forget,
  close,
  busy,
}: {
  platform: Platform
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
  async function submit() {
    setError('')
    try {
      await connect(checkSource(url.trim(), path.trim()))
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <Sheet title={names[platform] + ' 接口'} close={close} locked={busy}>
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
          路径应指向包含 {platform === 'ig' ? 'items' : 'data'} 数组的对象，或直接指向帖子数组。最多读取前 100
          条。
        </p>
        {samples && (
          <details>
            <summary>查看 JSON 样例</summary>
            <pre>
              {JSON.stringify(samples[platform], (key, value) => (key === '_sample' ? undefined : value), 2)}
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
    </Sheet>
  )
}
