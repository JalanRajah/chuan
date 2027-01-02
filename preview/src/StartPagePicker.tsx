import { useLayoutEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react'
import { Check } from 'lucide-react'
import type { Platform } from './previewAccounts'

export type StartPageOption = { value: Platform; label: string; icon: ReactNode }

type Props = {
  platforms: readonly StartPageOption[]
  selected: Platform
  onChoose: (platform: Platform) => boolean
  onCancel: () => void
}

export function StartPagePicker({ platforms, selected, onChoose, onCancel }: Props) {
  const checked = useRef<HTMLButtonElement>(null)
  const [failed, setFailed] = useState(false)
  useLayoutEffect(() => { checked.current?.focus() }, [])
  function navigate(e: KeyboardEvent<HTMLDivElement>) {
    const items = Array.from(e.currentTarget.querySelectorAll('button'))
    const index = items.indexOf(document.activeElement as HTMLButtonElement)
    let next: number
    switch (e.key) {
      case 'ArrowRight': next = index + 1; break
      case 'ArrowLeft': next = index - 1; break
      case 'ArrowDown':
      case 'ArrowUp': {
        const columns = getComputedStyle(e.currentTarget).display === 'grid' ? 2 : 1
        next = index + (e.key === 'ArrowDown' ? columns : -columns)
        break
      }
      case 'Home': next = 0; break
      case 'End': next = items.length - 1; break
      case 'Tab': next = index + (e.shiftKey ? -1 : 1); break
      default: return
    }
    e.preventDefault()
    items[(next + items.length) % items.length].focus()
  }

  return (
    <div className="start-picker">
      <button className="start-picker-outside" type="button" aria-hidden="true" tabIndex={-1} onClick={onCancel} />
      <div className="start-picker-frame">
        <div className="start-picker-menu" id="start-page-menu" role="menu" aria-label="设置起始页" onKeyDown={navigate}>
          {platforms.map(({ value, label, icon }) => (
            <button key={value} type="button" role="menuitemradio" aria-checked={value === selected}
              ref={value === selected ? checked : undefined} tabIndex={value === selected ? 0 : -1}
              onClick={() => { if (!onChoose(value)) setFailed(true) }}>
              <span aria-hidden="true" className="start-option-icon">{icon}</span>
              <span>{label}</span>
              {value === selected && <Check aria-hidden="true" size={20} strokeWidth={2.3} />}
            </button>
          ))}
          {failed && <p role="alert">无法保存起始页，请允许本地存储后重试。</p>}
        </div>
      </div>
    </div>
  )
}
