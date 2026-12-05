import { Button, type ButtonProps } from '@/components/ui/button'
import type { FC } from 'react'
import { useNavigate } from 'react-router'

export type LinkProps = {
  external?: boolean
  href: string
  newTab?: boolean
}

const SAFE_PROTOCOLS = ['http:', 'https:', 'mailto:', 'tel:']

// The href may come from staff-edited data, so only allow navigating to safe schemes (no javascript: etc.)
const toSafeExternalUrl = (href: string) => {
  try {
    const url = new URL(href, location.href)
    return SAFE_PROTOCOLS.includes(url.protocol) ? url.href : undefined
  } catch {
    return undefined
  }
}

export const LinkButton: FC<LinkProps & ButtonProps> = ({ external, href, children, newTab = true, ...props }) => {
  const navigate = useNavigate()
  return (
    <Button
      {...props}
      onClick={() => {
        if (external) {
          const url = toSafeExternalUrl(href)
          if (!url) return
          if (newTab) {
            window.open(url, '_blank', 'noopener,noreferrer')
          } else {
            location.href = url
          }
        } else {
          navigate(href)
        }
      }}
    >
      {children}
    </Button>
  )
}
