import { format } from 'date-fns'
import { hu } from 'date-fns/locale'
import { useEffect, useState } from 'react'
import Values from 'values.js'
import { FormFieldVariants } from './views/form.view'

export const useIsLightMode = () => useColorModeValue(true, false)

export function useColorModeValue<T>(light: T, dark: T): T {
  const [isDark, setIsDark] = useState(() => document.documentElement.classList.contains('dark'))

  useEffect(() => {
    const observer = new MutationObserver(() => {
      setIsDark(document.documentElement.classList.contains('dark'))
    })
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] })
    return () => observer.disconnect()
  }, [])

  return isDark ? dark : light
}

export const TIMESTAMP_OPTIONS: Intl.DateTimeFormatOptions = {
  month: 'short',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit'
}

export const DETAILED_TIMESTAMP_OPTIONS: Intl.DateTimeFormatOptions = {
  month: 'short',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  weekday: 'long'
}

export const GROUP_BY_DAY_OPTIONS: Intl.DateTimeFormatOptions = {
  month: 'short',
  day: '2-digit',
  weekday: 'long'
}

export const HOUR_AND_MIN_OPTIONS: Intl.DateTimeFormatOptions = {
  hour: '2-digit',
  minute: '2-digit'
}

export const stringifyTimeStamp = (timeStamp: number, options: Intl.DateTimeFormatOptions = TIMESTAMP_OPTIONS): string => {
  return new Date(timeStamp * 1000).toLocaleString('hu-HU', options)
}

export const stringifyTimeRange = (fromTimeStamp: number, toTimeStamp: number) => {
  const from = new Date(fromTimeStamp)
  const to = new Date(toTimeStamp)
  if (from.toDateString() === to.toDateString()) {
    return `${from.toLocaleString('hu-HU', GROUP_BY_DAY_OPTIONS)} ${from.toLocaleString(
      'hu-HU',
      HOUR_AND_MIN_OPTIONS
    )} - ${to.toLocaleString('hu-HU', HOUR_AND_MIN_OPTIONS)}`
  } else {
    return `${from.toLocaleString('hu-HU', TIMESTAMP_OPTIONS)} - ${to.toLocaleString('hu-HU', TIMESTAMP_OPTIONS)}`
  }
}

export function getColorShadesForColor(color: string) {
  const colors = new Values(color)
  const tints = colors.tints(21).reverse()
  const shades = colors.shades(21)
  const result: Record<number, string> = {}
  tints.forEach((t, i) => {
    result[(i + 1) * 100] = t.hexString()
  })
  result[500] = color
  shades.forEach((t, i) => {
    result[(i + 6) * 100] = t.hexString()
  })
  return result
}

export function joinPath(...parts: (string | number | undefined)[]) {
  // The first part is a constant prefix (may contain '/'), the rest are single path segments and are encoded,
  // so values from the URL or a QR code can't add extra segments (e.g. '../../x')
  return parts
    .filter((part) => part !== undefined && part !== null && part !== '')
    .map((part, index) => (index === 0 ? String(part) : encodeURIComponent(String(part))))
    .join('/')
}

export function isCheckbox(type: FormFieldVariants) {
  return type === FormFieldVariants.CHECKBOX || type === FormFieldVariants.MUST_AGREE
}

export function isMultiCheckbox(type?: FormFieldVariants) {
  return type === FormFieldVariants.MULTI_CHECKBOX
}

export function isGridField(type?: FormFieldVariants | undefined) {
  return type === FormFieldVariants.CHOICE_GRID || type === FormFieldVariants.SELECTION_GRID
}

export function isCurrentEvent(now: number, event: { timestampStart: number; timestampEnd: number }) {
  return event.timestampStart <= now && event.timestampEnd >= now
}

export function isUpcomingEvent(now: number, event: { timestampStart: number; timestampEnd: number }) {
  const diff = event.timestampStart - now
  return diff > 0 && diff < 3600
}

export function formatHu(date: Date | number, formatString: string) {
  return format(date, formatString, { locale: hu })
}

export function useOpaqueBackground(intensity: number = 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10) {
  return useColorModeValue('rgba(0,0,0,' + intensity / 10 + ')', 'rgba(255,255,255,' + intensity / 10 + ')')
}
