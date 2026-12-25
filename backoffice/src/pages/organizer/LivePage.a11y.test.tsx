import { render, screen, waitFor } from '@testing-library/react'
import axe from 'axe-core'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { Session } from '../../data/auth'
import { demoEvents } from '../../data/organizer'
import { fakeEventsApi, fakeGeocoder } from '../../test/fakeEventsApi'
import { AppWithSession } from '../../test/renderApp'

/** WCAG 2.1 A and AA rules of axe. Colour contrast needs a real layout, which jsdom has not:
 * it is checked in the browser instead. */
async function violations(container: HTMLElement) {
  const result = await axe.run(container, {
    runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
    rules: { 'color-contrast': { enabled: false } },
  })
  return result.violations.map(
    (v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`,
  )
}

const member: Session = { userId: 'u-1', role: 'ORGANIZATION_MEMBER', organizationId: 'org-1' }

const now = new Date(2026, 9, 17, 22, 47)

describe('O5 and O7 live operations accessibility', () => {
  it.each([
    ['/organization/live', 'Ao vivo'],
    ['/organization/live/crowd', 'Lotação e filas'],
  ])('has no WCAG 2.1 AA violations in %s', async (path, title) => {
    const published = { publishedBy: 'Ribeira Live', publishedAt: now }
    const events = fakeEventsApi(
      demoEvents().map((e) => ({
        ...e,
        crowd: { level: 'high' as const, headCount: 3600, ...published },
        queues: [{ point: 'Porta A', minutes: 25, ...published }],
      })),
    )
    const { container } = render(
      <MemoryRouter initialEntries={[path]}>
        <AppWithSession
          now={now}
          session={member}
          eventsApiFor={() => events.api}
          geocoder={fakeGeocoder}
        />
      </MemoryRouter>,
    )
    await waitFor(() =>
      expect(screen.getByRole('heading', { name: title, level: 2 })).toBeVisible(),
    )
    // The level is in words, not only in the colour of its meter.
    expect(screen.getAllByText(/Elevada/).length).toBeGreaterThan(0)
    expect(await violations(container)).toEqual([])
  })
})
