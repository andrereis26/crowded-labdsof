import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { usePageEnter } from './motion'

function Page() {
  const ref = usePageEnter<HTMLDivElement>()
  return <div ref={ref}>Eventos</div>
}

describe('usePageEnter', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    // jsdom has no Web Animations API; the tests add and remove it.
    delete (HTMLElement.prototype as Partial<HTMLElement>).animate
    delete (window as Partial<Window>).matchMedia
  })

  it('moves the page in when it is shown', () => {
    const animate = vi.fn()
    HTMLElement.prototype.animate = animate
    render(
      <MemoryRouter>
        <Page />
      </MemoryRouter>,
    )
    expect(animate).toHaveBeenCalledOnce()
    expect(animate.mock.calls[0][0][0]).toMatchObject({ transform: 'translateY(6px)' })
  })

  it('only fades with reduced motion', () => {
    const animate = vi.fn()
    HTMLElement.prototype.animate = animate
    window.matchMedia = vi.fn().mockReturnValue({ matches: true })
    render(
      <MemoryRouter>
        <Page />
      </MemoryRouter>,
    )
    expect(animate.mock.calls[0][0]).toEqual([{ opacity: 0 }, { opacity: 1 }])
  })

  it('does nothing without the Web Animations API', () => {
    expect(() =>
      render(
        <MemoryRouter>
          <Page />
        </MemoryRouter>,
      ),
    ).not.toThrow()
  })
})
