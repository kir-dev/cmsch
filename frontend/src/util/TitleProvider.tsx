import { createContext, type FC, type PropsWithChildren, useContext, useEffect, useId, useState } from 'react'

export interface TitleContext {
  addTitle: (id: string, title: string) => void
  removeTitle: (id: string) => void
}
// eslint-disable-next-line react-refresh/only-export-components
export const TitleContext = createContext<TitleContext>({ addTitle: () => {}, removeTitle: () => {} })

export const Title = ({ text }: { text: string | undefined }) => {
  const titleContext = useContext(TitleContext)
  // Unique per Title, so equal titles don't remove each other
  const id = useId()
  useEffect(() => {
    if (!text) return

    titleContext.addTitle(id, text)
    return () => titleContext.removeTitle(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [text])

  return null
}

export const TitleProvider: FC<PropsWithChildren & { titleTemplate: (title?: string) => string }> = ({ children, titleTemplate }) => {
  const [titles, setTitles] = useState<{ id: string; title: string }[]>([])

  return (
    <TitleContext.Provider
      value={{
        // Functional updates, the Title clean-ups hold the context of an older render
        addTitle: (id: string, title: string) => setTitles((current) => [...current, { id, title }]),
        removeTitle: (id: string) => setTitles((current) => current.filter((e) => e.id !== id))
      }}
    >
      <title>{titleTemplate(titles[titles.length - 1]?.title)}</title>
      {children}
    </TitleContext.Provider>
  )
}
