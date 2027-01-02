import { useEffect, useRef } from 'react'
import { ArrowLeft, ChevronRight } from 'lucide-react'
import type { Reader } from './live'

function RecentPosts({ reader }: { reader: Reader }) {
  const close = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    close.current?.focus({ preventScroll: true })
    return () => document.querySelector<HTMLElement>('.dock [aria-selected=true]')?.focus({ preventScroll: true })
  }, [])
  return <section className="live-history" role="dialog" aria-modal="true" aria-label="历史">
    <header><h1>历史</h1><button type="button" ref={close} onClick={reader.closeHistory}>完成</button></header>
    {!reader.recent?.length && <p>这里会显示本次会话中打开过的 X 帖子。</p>}
    {reader.recent?.map(item => <button className="live-visit" type="button" key={item.id}
      onClick={() => { reader.send('visit', { id: item.id }); reader.closeHistory() }}>
      <span>{item.author}<small>帖子 {item.id}</small></span><ChevronRight size={18} aria-hidden="true" />
    </button>)}
  </section>
}

export function SiteControls({ reader }: { reader: Reader }) {
  const page = reader.page
  if (reader.recent) return <RecentPosts reader={reader} />
  if (page?.surface === 'error') return <div className="live-error" role="alert">
    {page.error}
    <button type="button" onClick={() => reader.send('retry')}>重试</button>
    <button type="button" onClick={() => reader.send('close')}>返回</button>
  </div>
  if (!page || !reader.header) return null
  return <div className="live-header">
    <button type="button" aria-label="返回" onClick={() => reader.send('close')}><ArrowLeft size={22} /></button>
    <strong>{page.host}</strong>
    {page.surface === 'login' && <button type="button" onClick={() => reader.send('done')}>完成</button>}
  </div>
}
