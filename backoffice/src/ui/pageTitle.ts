import { useEffect } from 'react'

/** Names the browser tab after the page, so tabs, the history and screen
 * readers tell one page from another. */
export function usePageTitle(title: string) {
  useEffect(() => {
    document.title = `${title} · Crowded`
  }, [title])
}
