import { useLayoutEffect, useRef, useState } from 'react'
import { AccountSelect } from './AccountSelect'
import type { StartPageOption } from './StartPagePicker'
import type { AccountBook, SelectAccount } from './previewAccounts'

type Props = {
  active: boolean
  onAccount: SelectAccount
  accounts: AccountBook
  platforms: readonly StartPageOption[]
}

/** The catalogue and the dock have separate orders. Samples never have accounts. */
export function PlatformAccounts({ active, onAccount, accounts, platforms }: Props) {
  const list = useRef<HTMLDivElement>(null)
  const [maxFaces, setMaxFaces] = useState(5)

  useLayoutEffect(() => {
    const observer = new ResizeObserver(([entry]) => {
      const width = entry.contentRect.width
      setMaxFaces(width < 270 ? 2 : width < 310 ? 3 : 5)
    })
    observer.observe(list.current!)
    return () => observer.disconnect()
  }, [])
  return (
    <div ref={list} className="platform-accounts" role="group" aria-label="平台账号">
      {platforms.map(({ value, label, icon }) => (
        <div className="account-platform" key={value}>
          <div className="account-platform-label">
            {icon}
            <span>{label}</span>
          </div>
          <AccountSelect kind="directory" site={value} label={label} accounts={accounts[value]}
            onAccount={onAccount} maxFaces={maxFaces} active={active} />
        </div>
      ))}
    </div>
  )
}
