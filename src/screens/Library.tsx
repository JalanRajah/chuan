import { useState } from 'react'
import { postLink } from '../data/links'
import { names, platformOf, type Bookmark, type Post } from '../data/model'
import { photo } from '../data/runtime'
import { Circle, Empty, Filters, Icon, Network, Sheet, type Filter } from '../ui'

function label(record: Bookmark, sample?: Post) {
  if (record.title) return record.title
  if (sample) return sample.name + ' · ' + sample.text.slice(0, 36)
  return record.key.replace(/^https:\/\/(www\.)?/, '')
}

export function Library({
  saved,
  samples,
  add,
  edit,
}: {
  saved: Bookmark[]
  samples: Map<string, Post>
  add: () => void
  edit: (record: Bookmark) => void
}) {
  const [filter, setFilter] = useState<Filter>('all')
  const results = saved.filter((s) => filter === 'all' || platformOf(s.key) === filter)
  return (
    <>
      <header className="page-title">
        <h1>收藏</h1>
        <div className="grow" />
        <Circle icon="add" label="导入链接" onClick={add} accent />
      </header>
      <Filters value={filter} change={setFilter} />
      {!results.length && (
        <Empty
          icon="saved"
          title="还没有收藏"
          hint="从首页收藏动态，或粘贴 Instagram 和 X 的帖子链接。"
          action="导入链接"
          run={add}
        />
      )}
      {results.map((record) => {
        const sample = samples.get(record.key)
        const platform = platformOf(record.key)
        return (
          <button className="bookmark" key={record.key} onClick={() => edit(record)}>
            <div className="grow">
              <small>
                <Network platform={platform} />
                {names[platform]}
                {sample && ' · 示例'} · {new Date(record.savedAt).toLocaleDateString('zh-CN')}
              </small>
              <h2>{label(record, sample)}</h2>
              {record.note && <p>{record.note}</p>}
              {record.tags && <span>{record.tags}</span>}
            </div>
            {sample?.sample?.image && <img alt="" src={photo(sample.sample.image)} />}
            <Icon name="next" size={18} />
          </button>
        )
      })}
    </>
  )
}

type EditorProps = {
  record?: Bookmark
  sample?: Post
  initial?: string
  saved: Bookmark[]
  close: () => void
  save: (record: Bookmark) => void
  remove: (key: string) => void
  open: (key: string) => void
}
export function Editor(props: EditorProps) {
  const { record, initial, saved, close } = props
  const [value, setValue] = useState(initial ?? '')
  const [error, setError] = useState('')
  const key = record?.key ?? postLink(value)
  const existing = record ?? saved.find((item) => item.key === key)
  return (
    <Sheet title={record ? '编辑收藏' : '导入链接'} close={close}>
      {!record && (
        <>
          <label>
            帖子链接
            <input
              type="text"
              inputMode="url"
              autoComplete="off"
              maxLength={4096}
              value={value}
              placeholder="粘贴 Instagram 或 X 链接"
              onChange={(event) => {
                setValue(event.target.value)
                setError('')
              }}
            />
          </label>
          {error && (
            <p role="alert" className="error">
              {error}
            </p>
          )}
          {existing && <p className="hint">已收藏此链接，保存将更新原记录。</p>}
        </>
      )}
      {key ? (
        <Fields key={key} {...props} itemKey={key} existing={existing} />
      ) : (
        <>
          <p className="hint">
            支持 Instagram 帖子、Reels 和 X 帖子。保存前会移除链接中的跟踪参数，不访问原网页。
          </p>
          <button className="primary" onClick={() => setError('请提供有效的 Instagram 或 X 帖子 HTTPS 链接')}>
            检查链接
          </button>
        </>
      )}
    </Sheet>
  )
}

function Fields({
  itemKey,
  existing,
  sample,
  save,
  remove,
  open,
  record,
}: EditorProps & { itemKey: string; existing?: Bookmark }) {
  const [title, setTitle] = useState(existing?.title ?? '')
  const [note, setNote] = useState(existing?.note ?? '')
  const [tags, setTags] = useState(existing?.tags ?? '')
  const [confirm, setConfirm] = useState(false)
  return (
    <form
      onSubmit={(event) => {
        event.preventDefault()
        save({ key: itemKey, title: title.trim(), note: note.trim(), tags: tags.trim(), savedAt: Date.now() })
      }}
    >
      <div className="link-preview">
        <Network platform={platformOf(itemKey)} />
        <span className="grow">{sample ? '示例 · ' + sample.name : itemKey}</span>
        {record && (
          <Circle icon="open" label={sample ? '查看示例' : '打开原文'} onClick={() => open(itemKey)} />
        )}
      </div>
      <label>
        标题 <span>选填</span>
        <input
          maxLength={80}
          value={title}
          placeholder="给这条收藏起个名字"
          onChange={(event) => setTitle(event.target.value)}
        />
      </label>
      <label>
        标签 <span>选填</span>
        <input
          maxLength={100}
          value={tags}
          placeholder="旅行、摄影"
          onChange={(event) => setTags(event.target.value)}
        />
      </label>
      <label>
        备注 <span>选填</span>
        <textarea
          rows={3}
          maxLength={1000}
          value={note}
          placeholder="写下想保留的内容"
          onChange={(event) => setNote(event.target.value)}
        />
      </label>
      <button className="primary">{existing ? '保存修改' : '保存到收藏'}</button>
      {record && (
        <button
          type="button"
          className="secondary danger"
          onClick={() => (confirm ? remove(itemKey) : setConfirm(true))}
        >
          {confirm ? '确认删除收藏和备注' : '删除收藏'}
        </button>
      )}
    </form>
  )
}
