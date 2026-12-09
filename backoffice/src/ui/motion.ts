import { useEffect, useRef } from 'react'
import { useLocation } from 'react-router'

/** Arrival of a page's content after navigation: a short fade with a small rise
 * (fade only with reduced motion). It animates the element in place, so the
 * page keeps its state, and it skips browsers without the Web Animations API. */
export function usePageEnter<T extends HTMLElement>() {
  const ref = useRef<T>(null)
  const { pathname } = useLocation()

  useEffect(() => {
    const el = ref.current
    if (!el || typeof el.animate !== 'function') return
    const still = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
    el.animate(
      still
        ? [{ opacity: 0 }, { opacity: 1 }]
        : [
            { opacity: 0, transform: 'translateY(6px)' },
            { opacity: 1, transform: 'none' },
          ],
      { duration: 220, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' },
    )
  }, [pathname])

  return ref
}
