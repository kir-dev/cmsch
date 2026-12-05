import AppleWalletImage from '@/assets/AppleWalletHu.svg'
import GoogleWalletImage from '@/assets/GoogleWalletHu.svg'
import { PASS_SERVER_URL, PASS_TEMPLATE } from '@/util/configs/environment.config'
import { joinPath } from '@/util/core-functions.util'
import { useMemo } from 'react'

interface WalletButtonProps {
  userId: string
  name: string
  type: 'google' | 'apple'
}

export function WalletButton({ userId, type, name }: WalletButtonProps) {
  const url = useMemo(() => {
    if (!PASS_SERVER_URL || !PASS_TEMPLATE) return
    try {
      const urlFactory = new URL(joinPath(PASS_SERVER_URL, type, PASS_TEMPLATE))
      urlFactory.searchParams.append('name', name)
      urlFactory.searchParams.append('userId', userId)
      return urlFactory.toString()
    } catch {
      // Invalid PASS_SERVER_URL, don't crash the profile page
      return undefined
    }
  }, [name, userId, type])

  if (!url) return null

  return (
    <a href={url} target="_blank" rel="noopener noreferrer">
      <img
        className="max-w-full w-48 mb-3"
        src={type === 'apple' ? AppleWalletImage : GoogleWalletImage}
        alt={type === 'apple' ? 'Apple Wallet' : 'Google Wallet'}
      />
    </a>
  )
}
