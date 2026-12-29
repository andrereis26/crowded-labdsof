import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { AppWithSession } from './test/renderApp'
import type { Session } from './data/auth'
import {
  accessCodeFor,
  applyChange,
  demoEvents,
  formatNumber,
  initialsOf,
  occupancy,
  suggestedLevel,
  validateEvent,
} from './data/organizer'
import { EventsApiError } from './data/eventsApi'
import { fakeEventsApi, fakeGeocoder } from './test/fakeEventsApi'

const now = new Date(2026, 9, 17, 22, 47)

const member: Session = {
  userId: 'u-1',
  role: 'ORGANIZATION_MEMBER',
  organizationId: 'org-1',
  profile: { name: 'Rita Ferreira', organizationName: 'Ribeira Live' },
}

/** Renders `path` for a signed-in member, and waits for the events to load. */
async function renderAt(path: string, events = fakeEventsApi(), session = member) {
  const view = render(
    <MemoryRouter initialEntries={[path]}>
      <AppWithSession
        now={now}
        session={session}
        eventsApiFor={() => events.api}
        geocoder={fakeGeocoder}
      />
    </MemoryRouter>,
  )
  await waitFor(() => expect(screen.queryByText('A carregar os eventos…')).not.toBeInTheDocument())
  // The page is on screen before its effects run: without this, a slow machine
  // sets the title, and asks for the incidents, in the middle of the test.
  await act(async () => {})
  return { ...view, events }
}

const nbsp = (text: string) => text.replace(/ /g, ' ')

describe('organizer helpers', () => {
  it('formats numbers and suggests crowd levels', () => {
    expect(formatNumber(1680)).toBe(nbsp('1 680'))
    expect(formatNumber(312)).toBe('312')
    expect(suggestedLevel(2790, 4500)).toBe('moderate')
    expect(suggestedLevel(4400, 4500)).toBe('full')
    const crowd = { level: 'high' as const, publishedBy: 'Ribeira Live', publishedAt: now }
    expect(occupancy({ capacity: 4500, crowd: { ...crowd, headCount: 2790 } })).toBe(62)
    expect(occupancy({ capacity: 4500, crowd: { ...crowd, headCount: 0 } })).toBe(0)
    expect(occupancy({ capacity: 0, crowd: { ...crowd, headCount: 2790 } })).toBeUndefined()
    expect(occupancy({ capacity: 4500, crowd })).toBeUndefined()
  })

  it('checks event codes and applies time changes', () => {
    const events = demoEvents()
    const [margens, jazz] = events
    expect(accessCodeFor('São João no Parque', '2026-06-23')).toBe('SAOJOAONOP26')
    expect(accessCodeFor('', '')).toBe('EVENTO')
    const copy = { ...events[2], id: 'novo', code: 'marg2026' }
    expect(validateEvent(copy, events).code).toBe(
      'Este código já é usado por outro evento futuro (Festival Margens 2026). Escolhe outro código.',
    )
    // Codes of ended events can be used again.
    expect(validateEvent({ ...copy, code: 'MARG2025' }, events).code).toBeUndefined()
    expect(validateEvent({ ...copy, code: '' }, events).code).toBe(
      'Indica o código impresso nos bilhetes.',
    )
    expect(validateEvent({ ...jazz, code: '', district: '' }, events)).toMatchObject({
      code: 'Indica o código de acesso.',
      district: 'Escolhe o distrito.',
    })
    expect(
      applyChange(margens, { kind: 'time', start: '22:30', doors: '20:30', message: '' }),
    ).toMatchObject({ date: margens.date, start: '22:30', doors: '20:30' })
    expect(applyChange(margens, { kind: 'venue', venue: 'Coliseu', message: '' }).venue).toBe(
      'Coliseu',
    )
  })
})

describe('who is signed in', () => {
  it('shortens a name to its initials', () => {
    expect(initialsOf('Miguel Sousa')).toBe('MS')
    expect(initialsOf('  Associação  Sons do minho ')).toBe('AM')
    expect(initialsOf('Rita')).toBe('R')
    expect(initialsOf('')).toBe('')
  })

  it('names the member and their organization on every page that shows them', async () => {
    await renderAt('/organization/events')
    const menu = within(screen.getByRole('complementary'))
    expect(menu.getByText('Rita Ferreira')).toBeInTheDocument()
    expect(menu.getByText('RF')).toBeInTheDocument()
    // The side menu, and the header that replaces it on phones.
    expect(screen.getAllByText('Ribeira Live')).toHaveLength(2)
    expect(screen.getByText('Ribeira Live · 4 eventos')).toBeInTheDocument()
    cleanup()

    await renderAt('/organization/events/new')
    expect(screen.getByText('Fonte: Ribeira Live')).toBeInTheDocument()
  })

  it('shows long names in full on hover, and nothing invented without names', async () => {
    const name = 'Maria do Carmo de Vasconcelos e Albuquerque da Silva Teixeira'
    const organizationName = `Associação Cultural e Recreativa ${'dos Amigos '.repeat(7)}do Porto`
    await renderAt('/organization/events', undefined, {
      ...member,
      profile: { name, organizationName },
    })
    expect(screen.getByTitle(name)).toHaveTextContent(name)
    expect(screen.getByTitle(organizationName)).toHaveTextContent(organizationName)
    cleanup()

    await renderAt('/organization/events/new', undefined, { ...member, profile: {} })
    expect(screen.getByTitle('A tua organização')).toBeInTheDocument()
    expect(screen.getByTitle('A tua conta')).toBeInTheDocument()
    expect(screen.getByText('Fonte: organização')).toBeInTheDocument()
  })
})

describe('O2–O4 events', () => {
  it('lists the events with indicators', async () => {
    await renderAt('/organization/events')
    expect(screen.getByRole('heading', { name: 'Eventos', level: 2 })).toBeInTheDocument()
    // Testing Library turns the no-break space into a plain space.
    expect(screen.getByText('1 680')).toBeInTheDocument()
    expect(screen.getAllByText('Jazz no Parque').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Público · código de acesso').length).toBe(1)
    expect(screen.queryByText(/Pedir gestão/)).not.toBeInTheDocument()
  })

  it('validates and publishes a new event', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/events/new')

    await user.click(screen.getByRole('button', { name: 'Publicar evento' }))
    expect(screen.getByText('Escreve o nome do evento.')).toBeInTheDocument()
    expect(screen.getByText('Indica o local.')).toBeInTheDocument()
    expect(screen.getByText('Indica a morada.')).toBeInTheDocument()
    expect(screen.getByText('Indica a hora de fim.')).toBeInTheDocument()
    expect(events.calls).not.toContain('create')

    await user.type(screen.getByLabelText('Nome do evento'), 'Noite Margens')
    await user.type(screen.getByLabelText('Descrição'), 'Concerto de outono.')
    fireEvent.change(screen.getByLabelText('Data'), { target: { value: '2026-11-21' } })
    fireEvent.change(screen.getByLabelText('Início'), { target: { value: '22:00' } })
    fireEvent.change(screen.getByLabelText('Fim'), { target: { value: '01:00' } })
    await user.type(screen.getByLabelText('Código do evento impresso nos bilhetes'), 'marg2026')
    expect(screen.getByText(/já é usado por outro evento futuro/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Publicar evento' })).toBeDisabled()
    await user.clear(screen.getByLabelText('Código do evento impresso nos bilhetes'))
    await user.type(screen.getByLabelText('Código do evento impresso nos bilhetes'), 'NOITE26')
    await user.type(screen.getByLabelText('Local'), 'Coliseu, Porto')
    await user.type(screen.getByLabelText('Morada'), 'Sem nome')
    await user.tab()
    expect(await screen.findByText(/Não encontrámos esta morada no mapa/)).toBeInTheDocument()
    await user.clear(screen.getByLabelText('Morada'))
    await user.type(screen.getByLabelText('Morada'), 'Rua de Passos Manuel 137, Porto')
    await user.tab()
    expect(
      await screen.findByTitle('Mapa com a localização de Rua de Passos Manuel 137, Porto'),
    ).toHaveAttribute('src', expect.stringContaining('marker=41.14960,-8.61100'))
    await user.selectOptions(screen.getByLabelText('Distrito'), 'Porto')
    await user.type(screen.getByLabelText('Capacidade'), '3000')
    await user.click(screen.getByRole('button', { name: 'Adicionar' }))
    await user.type(screen.getByLabelText('Nome da entrada ou ponto de fila'), 'Porta B{Enter}')
    expect(screen.getByRole('button', { name: 'Remover Porta B' })).toBeInTheDocument()

    await user.click(screen.getByRole('switch', { name: 'Pedir confirmação para Fila' }))
    const radius = screen.getByLabelText('Raio do evento (em metros)')
    await user.clear(radius)
    await user.type(radius, '60000')
    await user.click(screen.getByRole('button', { name: 'Publicar evento' }))
    expect(screen.getByText('Indica um raio entre 100 e 50 000 metros.')).toBeInTheDocument()
    await user.clear(radius)
    // A public event spread over a city needs a larger radius than a venue.
    await user.type(radius, '20000')

    await user.click(screen.getByRole('button', { name: 'Publicar evento' }))

    expect(
      await screen.findByRole('heading', { name: 'Noite Margens', level: 2 }),
    ).toBeInTheDocument()
    const [created] = events.events
    expect(created).toMatchObject({
      code: 'NOITE26',
      address: 'Rua de Passos Manuel 137, Porto',
      latitude: 41.1496,
      entrances: ['Porta A', 'Porta B'],
    })
    expect(created.confirmations).toMatchObject({ radiusMeters: 20000 })
    expect(created.confirmations.categories.queue).toBe(false)
    expect(screen.getByRole('status')).toHaveTextContent('Noite Margens publicado.')
    expect(screen.getAllByText('SÁB 21 NOV · 22:00 · Coliseu, Porto').length).toBeGreaterThan(0)
  })

  it('keeps field hints in tooltips that stay readable by screen readers', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/events/new')
    const hint = 'Usada para mostrar a lotação do recinto em percentagem.'

    expect(screen.getByLabelText('Capacidade')).toHaveAccessibleDescription(hint)
    expect(screen.getByLabelText('Respostas para confiança alta')).toHaveAccessibleDescription(
      'De 2 a 50.',
    )

    const [capacityInfo] = screen.getAllByRole('button', { name: 'Mais informação' })
    await user.click(capacityInfo)
    expect(screen.getByRole('tooltip', { name: hint })).toHaveClass('absolute')
    await user.keyboard('{Escape}')
    expect(screen.getByText(hint)).toHaveClass('sr-only')
  })

  it('generates the access code and QR code of a public event', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/events/new')
    await user.type(screen.getByLabelText('Nome do evento'), 'São João no Parque')
    fireEvent.change(screen.getByLabelText('Data'), { target: { value: '2026-06-23' } })
    await user.click(screen.getByRole('radio', { name: /Público/ }))

    expect(screen.getByLabelText('Código de acesso')).toHaveValue('SAOJOAONOP26')
    expect(screen.getByRole('img', { name: 'Código QR de SAOJOAONOP26' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Descarregar código QR (PNG)' })).toBeInTheDocument()
    expect(screen.getByText('Livre')).toBeInTheDocument()
  })

  it('postpones an event only after confirming the change is official', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/events/margens-inverno')

    await user.click(screen.getByRole('button', { name: 'Alterar ou cancelar' }))
    const dialog = screen.getByRole('dialog', { name: 'Alterar evento' })
    expect(
      within(dialog).getByLabelText('O bilhete continua válido para a nova data'),
    ).toBeChecked()
    await user.type(within(dialog).getByLabelText(/Reembolso/), 'Reembolso até 5 DEZ.')
    await user.click(within(dialog).getByLabelText('Confirmo que esta alteração é oficial.'))
    await user.click(within(dialog).getByRole('button', { name: 'Adiar e notificar' }))
    expect(
      within(dialog).getByText('Escolhe uma data ou hora posterior à atual.'),
    ).toBeInTheDocument()
    // Same date, later hour: a postponement too.
    fireEvent.change(within(dialog).getByLabelText('Nova hora'), { target: { value: '22:00' } })
    await user.click(within(dialog).getByRole('button', { name: 'Adiar e notificar' }))
    expect(await screen.findByText(/Evento adiado\./)).toBeInTheDocument()
    expect(screen.getByText('SÁB 12 DEZ · 22:00 · Pavilhão Municipal, Porto')).toBeInTheDocument()
  })

  it('postpones an event to a later date', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/events/margens-inverno')
    await user.click(screen.getByRole('button', { name: 'Alterar ou cancelar' }))
    const dialog = screen.getByRole('dialog', { name: 'Alterar evento' })
    await user.type(within(dialog).getByLabelText(/Reembolso/), 'Reembolso até 5 DEZ.')
    fireEvent.change(within(dialog).getByLabelText('Nova data'), {
      target: { value: '2026-12-19' },
    })
    await user.click(within(dialog).getByRole('button', { name: 'Adiar e notificar' }))
    expect(within(dialog).getByText('Confirma que a alteração é oficial.')).toBeInTheDocument()

    await user.click(within(dialog).getByLabelText('Confirmo que esta alteração é oficial.'))
    await user.click(within(dialog).getByRole('button', { name: 'Adiar e notificar' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(screen.getByRole('status')).toHaveTextContent('Evento adiado. 128 pessoas notificadas.')
    expect(screen.getByText('SÁB 19 DEZ · 21:00 · Pavilhão Municipal, Porto')).toBeInTheDocument()
  })

  it('changes the time of a public event and cancels it', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/events/jazz-no-parque')
    expect(screen.getByText('JAZZPARQUE26')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Alterar ou cancelar' }))
    let dialog = screen.getByRole('dialog', { name: 'Alterar evento' })
    await user.click(within(dialog).getByRole('radio', { name: 'Hora e portas' }))
    await user.click(within(dialog).getByLabelText('Confirmo que esta alteração é oficial.'))
    await user.click(within(dialog).getByRole('button', { name: 'Alterar hora e notificar' }))
    expect(
      within(dialog).getByText('Escolhe uma nova hora ou abertura de portas.'),
    ).toBeInTheDocument()
    fireEvent.change(within(dialog).getByLabelText('Nova hora'), { target: { value: '19:30' } })
    await user.click(within(dialog).getByRole('button', { name: 'Alterar hora e notificar' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Horário alterado. 312 pessoas')

    await user.click(screen.getByRole('button', { name: 'Alterar ou cancelar' }))
    dialog = screen.getByRole('dialog', { name: 'Alterar evento' })
    await user.click(within(dialog).getByRole('radio', { name: 'Local' }))
    await user.click(within(dialog).getByLabelText('Confirmo que esta alteração é oficial.'))
    await user.click(within(dialog).getByRole('button', { name: 'Mudar local e notificar' }))
    expect(within(dialog).getByText('Indica o novo local.')).toBeInTheDocument()
    expect(within(dialog).getByText('Indica a morada do novo local.')).toBeInTheDocument()
    await user.click(within(dialog).getByRole('radio', { name: 'Cancelar' }))
    // Public events have no ticket: no ticket or refund fields.
    expect(within(dialog).queryByText('O bilhete continua válido')).not.toBeInTheDocument()
    expect(within(dialog).getByText(/alteração crítica/)).toBeInTheDocument()
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar e notificar' }))
    expect(await screen.findByText(/Evento cancelado\./)).toBeInTheDocument()
  })
})

describe('O2–O4 with Core', () => {
  it('corrects an event without touching what an official change covers', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/events/margens-inverno/edit')

    for (const label of ['Data', 'Abertura de portas', 'Início', 'Fim', 'Local', 'Morada']) {
      expect(screen.getByLabelText(label)).toBeDisabled()
    }
    expect(screen.getByRole('link', { name: 'Alterar ou cancelar' })).toHaveAttribute(
      'href',
      '/organization/events/margens-inverno',
    )
    await user.clear(screen.getByLabelText('Capacidade'))
    await user.type(screen.getByLabelText('Capacidade'), '5000')
    await user.click(screen.getByRole('button', { name: 'Remover Porta B' }))
    await user.click(screen.getByRole('radio', { name: /Público/ }))
    await user.selectOptions(screen.getByLabelText('Distrito'), 'Braga')
    await user.click(screen.getByRole('button', { name: 'Guardar alterações' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Alterações guardadas.')
    expect(events.events.find((e) => e.id === 'margens-inverno')).toMatchObject({
      capacity: 5000,
      entrances: ['Porta A', 'Bar principal'],
      kind: 'public',
      district: 'Braga',
    })
  })

  it('deletes an event created by mistake, but not one with participants', async () => {
    const user = userEvent.setup()
    const api = fakeEventsApi(
      demoEvents().map((e) => (e.id === 'margens-inverno' ? { ...e, connected: 0 } : e)),
    )
    await renderAt('/organization/events/margens-inverno/edit', api)

    await user.click(screen.getByRole('button', { name: 'Eliminar evento' }))
    let dialog = screen.getByRole('dialog', { name: 'Eliminar evento?' })
    await user.click(within(dialog).getByRole('button', { name: 'Manter evento' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    api.refuse = 'EVENT_HAS_PARTICIPANTS'
    await user.click(screen.getByRole('button', { name: 'Eliminar evento' }))
    dialog = screen.getByRole('dialog', { name: 'Eliminar evento?' })
    await user.click(within(dialog).getByRole('button', { name: 'Eliminar evento' }))
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(/Cancela-o/)

    await user.click(within(dialog).getByRole('button', { name: 'Eliminar evento' }))
    expect(await screen.findByText('Margens Inverno eliminado.')).toBeInTheDocument()
    expect(api.events.some((e) => e.id === 'margens-inverno')).toBe(false)
  })

  it('names each page in the browser tab and in one main heading', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/live')
    expect(document.title).toBe('Ao vivo · Crowded')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Ao vivo')

    await user.click(screen.getAllByRole('link', { name: 'Alertas' })[0])
    expect(document.title).toBe('Alertas · Crowded')
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Alertas')
  })

  it('starts the form over when another event is picked in the top bar', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/events/margens-inverno/edit')

    await user.click(screen.getByRole('button', { name: /Mudar de evento/ }))
    await user.click(screen.getByRole('button', { name: /Jazz no Parque/ }))

    expect(screen.getByLabelText('Nome do evento')).toHaveValue('Jazz no Parque')
  })

  it('offers to cancel instead of deleting once participants are connected', async () => {
    await renderAt('/organization/events/jazz-no-parque/edit')

    expect(screen.queryByRole('button', { name: 'Eliminar evento' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'cancela-o' })).toHaveAttribute(
      'href',
      '/organization/events/jazz-no-parque',
    )
  })

  it('adds, replaces and removes the image of an event', async () => {
    // The browser's picker hides other types; a file dropped or pasted may still be one.
    const user = userEvent.setup({ applyAccept: false })
    const { events } = await renderAt('/organization/events/margens-inverno/edit')
    const panel = () => screen.getByText('Imagem do evento').closest('section') as HTMLElement

    await user.click(within(panel()).getByRole('button', { name: 'Adicionar imagem' }))
    await user.upload(
      screen.getByLabelText('Escolher a imagem do evento'),
      new File(['gif'], 'cartaz.gif', { type: 'image/gif' }),
    )
    expect(within(panel()).getByRole('alert')).toHaveTextContent(
      'Escolhe uma imagem JPEG, PNG ou WebP.',
    )
    const poster = new File(['png'], 'cartaz.png', { type: 'image/png' })
    await user.upload(screen.getByLabelText('Escolher a imagem do evento'), poster)
    expect(within(panel()).getByText('cartaz.png')).toBeInTheDocument()
    expect(within(panel()).queryByRole('alert')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Guardar alterações' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Alterações guardadas.')
    expect(events.images.get('margens-inverno')).toBe(poster)
    expect(events.calls).toContain('uploadImage')

    await user.click(screen.getAllByRole('link', { name: 'Editar' })[0])
    expect(within(panel()).getByText('Imagem atual')).toBeInTheDocument()
    await user.click(within(panel()).getByRole('button', { name: 'Remover' }))
    expect(within(panel()).getByRole('button', { name: 'Adicionar imagem' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Guardar alterações' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Alterações guardadas.')
    expect(events.images.has('margens-inverno')).toBe(false)
    expect(events.calls).toContain('removeImage')
  })

  it('keeps the new event when Core refuses its image', async () => {
    const user = userEvent.setup()
    const events = fakeEventsApi()
    await renderAt('/organization/events/margens-inverno/edit', events)
    await user.upload(
      screen.getByLabelText('Escolher a imagem do evento'),
      new File(['png'], 'cartaz.png', { type: 'image/png' }),
    )
    const save = screen.getByRole('button', { name: 'Guardar alterações' })
    events.api.uploadImage = async () => {
      throw new EventsApiError('IMAGE_INVALID')
    }
    await user.click(save)

    expect(await screen.findByRole('status')).toHaveTextContent(
      'Alterações guardadas. A imagem não foi guardada: Não foi possível ler esta imagem. Escolhe outra.',
    )
  })

  it('shows Core refusals on their field or above the form', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/events/margens-inverno/edit')

    events.refuse = 'EVENT_CODE_TAKEN'
    await user.click(screen.getByRole('button', { name: 'Guardar alterações' }))
    expect(
      await screen.findByText(
        'Este código já é usado por outro evento futuro. Escolhe outro código.',
      ),
    ).toBeInTheDocument()

    events.refuse = 'NOT_EVENT_ORGANIZATION'
    await user.click(screen.getByRole('button', { name: 'Guardar alterações' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Só os membros ativos da organização podem gerir os seus eventos.',
    )

    await user.clear(screen.getByLabelText('Respostas para confiança alta'))
    await user.type(screen.getByLabelText('Respostas para confiança alta'), '99')
    await user.click(screen.getByRole('button', { name: 'Guardar alterações' }))
    expect(screen.getByText('Escolhe um número entre 2 e 50.')).toBeInTheDocument()
  })

  it('keeps a change dialog open with the reason when Core refuses it', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/events/jazz-no-parque')

    await user.click(screen.getByRole('button', { name: 'Alterar ou cancelar' }))
    const dialog = screen.getByRole('dialog', { name: 'Alterar evento' })
    await user.click(within(dialog).getByRole('radio', { name: 'Local' }))
    await user.type(within(dialog).getByLabelText('Novo local'), 'Coliseu')
    await user.type(within(dialog).getByLabelText('Morada do novo local'), 'Rua de Passos Manuel')
    await user.tab()
    expect(await within(dialog).findByTitle(/Mapa com a localização/)).toBeInTheDocument()
    await user.click(within(dialog).getByLabelText('Confirmo que esta alteração é oficial.'))

    events.refuse = 'EVENT_CLOSED'
    await user.click(within(dialog).getByRole('button', { name: 'Mudar local e notificar' }))
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'Este evento já foi cancelado ou terminou.',
    )

    await user.click(within(dialog).getByRole('button', { name: 'Mudar local e notificar' }))
    expect(await screen.findByText(/Local alterado\./)).toBeInTheDocument()
    expect(events.events.find((e) => e.id === 'jazz-no-parque')).toMatchObject({
      venue: 'Coliseu',
      address: 'Rua de Passos Manuel',
      latitude: 41.1496,
    })
  })

  it('says when the map cannot be reached, not that the address is wrong', async () => {
    const user = userEvent.setup()
    render(
      <MemoryRouter initialEntries={['/organization/events/new']}>
        <AppWithSession
          now={now}
          session={member}
          eventsApiFor={() => fakeEventsApi().api}
          geocoder={() => Promise.reject(new Error('down'))}
        />
      </MemoryRouter>,
    )
    await user.type(await screen.findByLabelText('Morada'), 'Rua de Passos Manuel 137')
    await user.tab()
    expect(
      await screen.findByText(/Não foi possível consultar o mapa para confirmar a morada/),
    ).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Publicar evento' }))
    expect(screen.queryByText(/Não encontrámos esta morada/)).not.toBeInTheDocument()
    expect(screen.getAllByText(/Não foi possível consultar o mapa/)).toHaveLength(1)
  })

  it('offers to try again when the events cannot be loaded', async () => {
    const user = userEvent.setup()
    const events = fakeEventsApi()
    events.refuse = 'NETWORK'
    render(
      <MemoryRouter initialEntries={['/organization/events']}>
        <AppWithSession now={now} session={member} eventsApiFor={() => events.api} />
      </MemoryRouter>,
    )

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Não foi possível carregar os eventos.',
    )
    await user.click(screen.getByRole('button', { name: 'Tentar novamente' }))
    expect(await screen.findByRole('heading', { name: 'Eventos', level: 2 })).toBeInTheDocument()
  })

  it('starts an organization without events from O2', async () => {
    await renderAt('/organization/live', fakeEventsApi([]))

    expect(await screen.findByRole('heading', { name: 'Eventos', level: 2 })).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: /Criar evento/ }).length).toBeGreaterThan(0)
  })

  it('sends who is not signed in as a member to the sign-in', () => {
    render(
      <MemoryRouter initialEntries={['/organization/events']}>
        <AppWithSession now={now} />
      </MemoryRouter>,
    )
    expect(screen.getByRole('heading', { name: /Entrar/ })).toBeInTheDocument()
  })
})

describe('O5–O7 live operations', () => {
  it('publishes the crowd level and the queue times in Core', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/live/crowd')
    expect(screen.getByText('Ainda não publicaste a lotação deste evento.')).toBeInTheDocument()

    await user.click(screen.getByRole('radio', { name: /Elevada/ }))
    await user.click(screen.getByRole('button', { name: 'Publicar lotação' }))
    expect(await screen.findByText('Lotação publicada: Elevada.')).toBeInTheDocument()
    expect(events.calls).toContain('publishCrowd')
    expect(events.events[0].crowd?.level).toBe('high')
    expect(events.events[0].crowd?.headCount).toBeUndefined()
    expect(screen.getByText(/^Publicado por Ribeira Live/)).toBeInTheDocument()

    // Nothing to publish until a point has a time.
    expect(screen.getByRole('button', { name: 'Publicar filas' })).toBeDisabled()
    expect(screen.getAllByText('Sem tempo publicado')).toHaveLength(
      events.events[0].entrances.length,
    )
    await user.click(screen.getByRole('button', { name: 'Aumentar espera em Bar principal' }))
    expect(
      within(screen.getByRole('group', { name: 'espera em Bar principal' })).getByText('1 min'),
    ).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Publicar filas' }))
    expect(await screen.findByText('Filas publicadas.')).toBeInTheDocument()
    expect(events.calls).toContain('publishQueues')
    expect(events.events[0].queues).toMatchObject([{ point: 'Bar principal', minutes: 1 }])
    expect(screen.getByText('Manual · agora')).toBeInTheDocument()
  })

  it('publishes the people counted and suggests a level from the capacity', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/live/crowd')

    await user.type(screen.getByLabelText('Pessoas no recinto (opcional)'), '3 600')
    expect(screen.getByText('Sugestão: Elevada · 3 600 de 4 500 pessoas (80%)')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Publicar lotação' }))

    await screen.findByText('Lotação publicada: Baixa.')
    expect(events.events[0].crowd).toMatchObject({ level: 'low', headCount: 3600 })
  })

  it('shows the queue times Core has, flags old ones and why Core refused new ones', async () => {
    const user = userEvent.setup()
    const old = new Date(now.getTime() - 25 * 60000)
    const events = fakeEventsApi(
      demoEvents().map((e) => ({
        ...e,
        queues: [{ point: 'Porta A', minutes: 12, publishedBy: 'Ribeira Live', publishedAt: old }],
      })),
    )
    await renderAt('/organization/live/crowd', events)
    expect(
      within(screen.getByRole('group', { name: 'espera em Porta A' })).getByText('12 min'),
    ).toBeInTheDocument()
    expect(screen.getByText('Desatualizado')).toBeInTheDocument()

    events.refuse = 'WAIT_MINUTES_INVALID'
    await user.click(screen.getByRole('button', { name: 'Publicar filas' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Indica a espera em minutos, de 0 a 600.',
    )
    expect(screen.queryByText('Filas publicadas.')).not.toBeInTheDocument()
  })

  it('asks for queue points when the event has none', async () => {
    const events = fakeEventsApi(demoEvents().map((e) => ({ ...e, entrances: [] })))
    await renderAt('/organization/live/crowd', events)
    expect(screen.getByRole('link', { name: 'Acrescenta-os ao editar o evento' })).toHaveAttribute(
      'href',
      `/organization/events/${events.events[0].id}/edit`,
    )
    expect(screen.queryByRole('button', { name: 'Publicar filas' })).not.toBeInTheDocument()
  })

  it('shows the level Core has and why Core refused a new one', async () => {
    const user = userEvent.setup()
    const events = fakeEventsApi(
      demoEvents().map((e) => ({
        ...e,
        crowd: { level: 'full' as const, publishedBy: 'Ribeira Live', publishedAt: now },
      })),
    )
    await renderAt('/organization/live/crowd', events)
    expect(screen.getByRole('radio', { name: /Lotado/ })).toBeChecked()
    expect(screen.getByText('Publicado por Ribeira Live agora')).toBeInTheDocument()

    events.refuse = 'EVENT_CLOSED'
    await user.click(screen.getByRole('button', { name: 'Publicar lotação' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Este evento já foi cancelado ou terminou.',
    )
    expect(screen.queryByText(/Lotação publicada/)).not.toBeInTheDocument()
  })

  it('sends an alert written by hand once its type and message are filled', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/alerts')
    expect(screen.getByText('Ainda não enviaste alertas.')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Enviar alerta' }))
    expect(screen.getByText('Escolhe o tipo de alerta.')).toBeInTheDocument()
    expect(screen.getByLabelText('Mensagem')).toHaveAccessibleDescription(/Escreve a mensagem\./)
    await user.click(screen.getByRole('radio', { name: /Entrada fechada/ }))
    expect(screen.queryByText('Escolhe o tipo de alerta.')).not.toBeInTheDocument()
    await user.type(screen.getByLabelText('Mensagem'), '   ')
    await user.click(screen.getByRole('button', { name: 'Enviar alerta' }))
    expect(screen.getByText('Escreve a mensagem.')).toBeInTheDocument()
    expect(events.calls).not.toContain('sendAlert')

    await user.type(screen.getByLabelText('Mensagem'), 'A Porta B está fechada. Usem a Porta C.')
    expect(screen.queryByText('Escreve a mensagem.')).not.toBeInTheDocument()
    expect(screen.getByText('Crítico na página do evento.')).toBeInTheDocument()
    expect(screen.getByText(/bilhete ou código de acesso\) · 1 240/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Enviar alerta' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Alerta enviado a 1 240 pessoas.')
    expect(events.events[0].alerts?.[0]).toMatchObject({
      type: 'ENTRANCE_CLOSURE',
      message: 'A Porta B está fechada. Usem a Porta C.',
    })
    expect(screen.getByText('A Porta B está fechada. Usem a Porta C.')).toBeInTheDocument()
    expect(screen.getByLabelText('Mensagem')).toHaveValue('')
    expect(screen.getByRole('radio', { name: /Entrada fechada/ })).not.toBeChecked()
  })

  it('keeps the alert and says why when Core refuses it', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/alerts')

    await user.click(screen.getByRole('radio', { name: /Atraso no horário/ }))
    await user.type(screen.getByLabelText('Mensagem'), 'O concerto começa às 22h30.')
    events.refuse = 'EVENT_CLOSED'
    await user.click(screen.getByRole('button', { name: 'Enviar alerta' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Este evento já foi cancelado ou terminou.',
    )
    expect(screen.getByLabelText('Mensagem')).toHaveValue('O concerto começa às 22h30.')
    expect(screen.getByRole('radio', { name: /Atraso no horário/ })).toBeChecked()
  })

  it('sends an AI draft only once the member reviews, edits and approves it', async () => {
    const user = userEvent.setup()
    const events = fakeEventsApi(
      demoEvents().map((e, i) =>
        i === 0
          ? {
              ...e,
              crowd: { level: 'high' as const, publishedBy: 'Ribeira Live', publishedAt: now },
              queues: [
                { point: 'Porta C', minutes: 5, publishedBy: 'Ribeira Live', publishedAt: now },
              ],
            }
          : e,
      ),
    )
    await renderAt('/organization/alerts', events)

    await user.click(screen.getByRole('button', { name: 'Gerar rascunho com IA' }))
    expect(screen.getByText('Descreve o que aconteceu para gerar o rascunho.')).toBeInTheDocument()
    expect(events.calls).not.toContain('draftAlert')

    await user.type(screen.getByLabelText(/O que aconteceu\?/), 'Porta B fechada, usar C')
    await user.click(screen.getByRole('button', { name: 'Gerar rascunho com IA' }))

    const message = screen.getByLabelText('Mensagem')
    await waitFor(() => expect(message).toHaveValue('Rascunho: Porta B fechada, usar C'))
    expect(message).toHaveFocus()
    expect(screen.getByText('Rascunho gerado por IA')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: /Revê o rascunho/ })).toBeInTheDocument()
    const facts = screen.getByRole('heading', { name: 'Factos usados' }).parentElement!
    expect(facts).toHaveTextContent('Lotação elevada · Ribeira Live, 22:47')
    expect(facts).toHaveTextContent('Fila em Porta C: 5 min · Ribeira Live, 22:47')
    expect(events.calls).not.toContain('sendAlert')

    await user.click(screen.getByRole('radio', { name: /Entrada fechada/ }))
    await user.type(message, ' Sigam as indicações.')
    await user.click(screen.getByRole('button', { name: 'Aprovar e enviar' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Alerta enviado a 1 240 pessoas.')
    expect(events.events[0].alerts?.[0]).toMatchObject({
      type: 'ENTRANCE_CLOSURE',
      message: 'Rascunho: Porta B fechada, usar C Sigam as indicações.',
    })
    expect(screen.queryByText('Rascunho gerado por IA')).not.toBeInTheDocument()
    expect(screen.getByLabelText(/O que aconteceu\?/)).toHaveValue('')
    expect(screen.getByRole('button', { name: 'Enviar alerta' })).toBeInTheDocument()
  })

  it('says when there are no current facts and drops the AI label once the draft is cleared', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/alerts')

    await user.type(screen.getByLabelText(/O que aconteceu\?/), 'Concerto atrasa 15 min')
    await user.click(screen.getByRole('button', { name: 'Gerar rascunho com IA' }))
    expect(await screen.findByText(/Sem lotação, filas ou incidentes atuais/)).toBeInTheDocument()

    await user.clear(screen.getByLabelText('Mensagem'))
    expect(screen.queryByText('Rascunho gerado por IA')).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Factos usados' })).not.toBeInTheDocument()
  })

  it.each([
    [
      'AI_UNAVAILABLE',
      'A IA não conseguiu gerar o rascunho. Escreve o alerta a partir da tua descrição.',
    ],
    [
      'RATE_LIMITED',
      'Já pediste muitos rascunhos nesta hora. Escreve o alerta a partir da tua descrição.',
    ],
    [
      'HTTP_502',
      'A IA não conseguiu gerar o rascunho. Escreve o alerta a partir da tua descrição.',
    ],
  ])(
    'opens the manual editor with the description when the draft fails with %s',
    async (code, why) => {
      const user = userEvent.setup()
      const { events } = await renderAt('/organization/alerts')

      await user.type(screen.getByLabelText(/O que aconteceu\?/), '  Porta B fechada, usar C ')
      events.refuse = code
      await user.click(screen.getByRole('button', { name: 'Gerar rascunho com IA' }))

      const message = screen.getByLabelText('Mensagem')
      await waitFor(() => expect(message).toHaveValue('Porta B fechada, usar C'))
      expect(message).toHaveFocus()
      expect(screen.getByText(why)).toBeInTheDocument()
      expect(screen.queryByText('Rascunho gerado por IA')).not.toBeInTheDocument()
      expect(screen.getByRole('heading', { name: /Escreve o alerta/ })).toBeInTheDocument()

      await user.click(screen.getByRole('radio', { name: /Outro/ }))
      await user.click(screen.getByRole('button', { name: 'Enviar alerta' }))
      expect(await screen.findByText(/Alerta enviado a/)).toBeInTheDocument()
      expect(events.events[0].alerts?.[0].message).toBe('Porta B fechada, usar C')
    },
  )

  it('keeps what the member already wrote when the draft fails', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/alerts')

    await user.type(screen.getByLabelText('Mensagem'), 'Texto meu.')
    await user.type(screen.getByLabelText(/O que aconteceu\?/), 'Porta B')
    events.refuse = 'EVENT_CLOSED'
    await user.click(screen.getByRole('button', { name: 'Gerar rascunho com IA' }))

    expect(await screen.findByText('Este evento já foi cancelado ou terminou.')).toBeInTheDocument()
    expect(screen.getByLabelText('Mensagem')).toHaveValue('Texto meu.')
  })

  it('counts the alerts of the last seven days on the events page', async () => {
    const minutesAgo = (m: number) => new Date(now.getTime() - m * 60000)
    const alert = (id: string, sentAt: Date) => ({
      id,
      type: 'OTHER',
      severity: 'warning' as const,
      message: 'Olá.',
      sentAt,
    })
    const events = fakeEventsApi(
      demoEvents().map((e, i) =>
        i === 0
          ? { ...e, alerts: [alert('a1', minutesAgo(3)), alert('a2', minutesAgo(9 * 24 * 60))] }
          : e,
      ),
    )
    await renderAt('/organization/events', events)

    expect(screen.getByText('Alertas (7 dias)').parentElement).toHaveTextContent('1')
    expect(screen.getByText('Último há 3 min')).toBeInTheDocument()
  })

  const crowdAt = (publishedAt: Date, headCount?: number) => ({
    level: 'high' as const,
    headCount,
    publishedBy: 'Ribeira Live',
    publishedAt,
  })
  const card = (label: string) => screen.getByText(label).parentElement!

  it('shows the crowd level relative to the capacity, the queues, the incidents and the alerts', async () => {
    const events = fakeEventsApi(
      demoEvents().map((e) => ({
        ...e,
        crowd: crowdAt(now, 3600),
        queues: [
          { point: 'Porta A', minutes: 10, publishedBy: 'Ribeira Live', publishedAt: now },
          {
            point: 'Porta C',
            minutes: 25,
            publishedBy: 'Ribeira Live',
            publishedAt: new Date(now.getTime() - 25 * 60000),
          },
        ],
        alerts: [
          {
            id: 'a1',
            type: 'ENTRANCE_CLOSURE',
            severity: 'critical' as const,
            message: 'A Porta B está fechada.',
            sentAt: now,
          },
        ],
      })),
    )
    await renderAt('/organization/live', events)

    expect(card('Lotação')).toHaveTextContent(/Elevada · 80%\s*3\s600 de 4\s500/)
    expect(card('Fila mais longa')).toHaveTextContent('Porta C · 25 minDesatualizado')
    expect(await screen.findByText('3 por reconhecer')).toBeInTheDocument()
    expect(card('Incidentes abertos')).toHaveTextContent('4')
    expect(screen.getByText('A Porta B está fechada.')).toBeInTheDocument()
    expect(screen.getByText('22:47 · Crítico')).toBeInTheDocument()
  })

  it('shows only the level and the capacity when the people were not counted', async () => {
    const old = new Date(now.getTime() - 25 * 60000)
    const [event] = demoEvents()
    const events = fakeEventsApi([{ ...event, crowd: crowdAt(old) }])
    await renderAt('/organization/live', events)
    expect(card('Lotação')).toHaveTextContent(/Elevada\s*Capacidade: 4\s500 · Desatualizado/)

    act(() => events.change({ events: [{ ...event, capacity: 0, crowd: crowdAt(now, 3600) }] }))
    await waitFor(() => expect(card('Lotação')).toHaveTextContent('Sem capacidade definida'))
    expect(card('Lotação')).not.toHaveTextContent('%')
  })

  it('updates the open dashboard when Core changes, and stops when it closes', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/live')
    expect(await screen.findByText(/^Em direto · atualizado às/)).toBeInTheDocument()
    expect(screen.getByText('Ainda por publicar')).toBeInTheDocument()
    expect(screen.getByText('Ainda não publicaste tempos de espera.')).toBeInTheDocument()
    expect(screen.getByText('Ainda não enviaste alertas.')).toBeInTheDocument()

    const [event, ...others] = events.events
    act(() =>
      events.change({
        events: [
          {
            ...event,
            crowd: crowdAt(now, 4500),
            queues: [{ point: 'Bar', minutes: 15, publishedBy: 'Ribeira Live', publishedAt: now }],
            alerts: [
              {
                id: 'a1',
                type: 'OTHER',
                severity: 'warning',
                message: 'Água grátis.',
                sentAt: now,
              },
            ],
          },
          ...others,
        ],
        incidents: events.incidents.map((i) => ({ ...i, status: 'resolved' as const })),
      }),
    )

    expect(await screen.findByText('Elevada · 100%')).toBeInTheDocument()
    expect(screen.getByText('Bar · 15 min')).toBeInTheDocument()
    expect(screen.getByText('Água grátis.')).toBeInTheDocument()
    expect(card('Incidentes abertos')).toHaveTextContent('0')

    await user.click(screen.getAllByRole('link', { name: 'Editar' })[0])
    expect(events.watchers.size).toBe(0)
  })

  it('says when the live connection is down and reads again after a failed read', async () => {
    const { events } = await renderAt('/organization/live')
    await screen.findByText(/^Em direto/)

    act(() => events.watchers.forEach((w) => w.onDisconnected()))
    expect(screen.getByRole('status')).toHaveTextContent('A ligar às atualizações em direto…')
    act(() => events.change({}))
    expect(await screen.findByText(/^Em direto/)).toBeInTheDocument()

    vi.useFakeTimers()
    try {
      events.refuse = 'NETWORK'
      await act(async () => events.change({}))
      expect(screen.getByRole('status')).toHaveTextContent('A ligar às atualizações em direto…')
      await act(() => vi.advanceTimersByTimeAsync(5000))
      expect(screen.getByText(/^Em direto/)).toBeInTheDocument()
    } finally {
      vi.useRealTimers()
    }
  })
})

describe('O8–O9 incidents and per-event confirmations', () => {
  it('acknowledges and resolves an incident in Core and updates the open count', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/incidents/fila-porta-c')
    const nav = screen.getByRole('navigation', { name: 'Organização' })
    expect(await within(nav).findByLabelText('4 pendentes')).toBeInTheDocument()
    expect(screen.getAllByText(/^Participante anónimo · Fila · /)).toHaveLength(4)

    await user.click(screen.getByRole('button', { name: 'Reconhecer' }))
    expect(await screen.findByRole('button', { name: 'Reconhecido' })).toBeDisabled()
    expect(screen.getByRole('status')).toHaveTextContent('Incidente reconhecido.')
    await user.click(screen.getByRole('button', { name: 'Resolver' }))

    expect(await screen.findByText(/Incidente resolvido\./)).toBeInTheDocument()
    expect(within(nav).getByLabelText('3 pendentes')).toBeInTheDocument()
    expect(events.incidents.find((i) => i.id === 'fila-porta-c')?.status).toBe('resolved')
    expect(screen.queryByRole('button', { name: 'Resolver' })).not.toBeInTheDocument()
  })

  it('explains why Core refused a change and keeps the status', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/incidents/rampa-norte')
    await screen.findByRole('heading', { name: 'Rampa da entrada Norte bloqueada' })

    events.refuse = 'INCIDENT_ALREADY_RESOLVED'
    await user.click(screen.getByRole('button', { name: 'Resolver' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Este incidente já foi resolvido.')
    expect(screen.getByRole('button', { name: 'Reconhecer' })).toBeEnabled()
  })

  it('marks a report as helpful in Core, once', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/incidents/fila-porta-c')
    const buttons = await screen.findAllByRole('button', { name: /^Marcar como útil o reporte/ })
    expect(buttons).toHaveLength(4)

    await user.click(buttons[0])

    expect(await screen.findByText('Marcado como útil')).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Reporte marcado como útil.')
    expect(screen.getAllByRole('button', { name: /^Marcar como útil o reporte/ })).toHaveLength(3)
    expect(events.calls).toContain('markReportHelpful')
    expect(
      events.incidents.find((i) => i.id === 'fila-porta-c')?.reports.filter((r) => r.helpful),
    ).toHaveLength(1)
  })

  it('explains why Core refused to mark a report as helpful', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/incidents/fila-porta-c')
    const [first] = await screen.findAllByRole('button', { name: /^Marcar como útil o reporte/ })

    events.refuse = 'ALREADY_RECOGNIZED'
    await user.click(first)

    expect(await screen.findByRole('alert')).toHaveTextContent('já foi marcado como útil')
    expect(screen.queryByText('Marcado como útil')).not.toBeInTheDocument()
  })

  it('removes a wrongly grouped report to an incident of its own', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/incidents')
    await user.click(await screen.findByRole('button', { name: /Fila longa na Porta C/ }))
    await user.click(screen.getByRole('button', { name: 'Separar grupo' }))
    expect(
      await screen.findByRole('heading', { name: 'Reportes agrupados (5)' }),
    ).toBeInTheDocument()

    const [first] = screen.getAllByRole('button', { name: /^Remover do grupo o reporte das / })
    await user.click(first)

    expect(await screen.findByText(/Tem agora um incidente próprio\./)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Reportes agrupados (4)' })).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: 'Organização' })
    expect(await within(nav).findByLabelText('5 pendentes')).toBeInTheDocument()
    expect(events.calls).toContain('splitIncident')
  })

  it('explains why Core refused a split and keeps the report', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/incidents/rampa-norte')
    const [first] = await screen.findAllByRole('button', { name: /^Remover do grupo o reporte/ })

    events.refuse = 'REPORT_NOT_IN_INCIDENT'
    await user.click(first)

    expect(await screen.findByRole('alert')).toHaveTextContent('já não está neste incidente')
    expect(screen.getByRole('heading', { name: 'Reportes agrupados (2)' })).toBeInTheDocument()
  })

  it('does not split a resolved incident', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/incidents/rampa-norte')
    await user.click(await screen.findByRole('button', { name: 'Resolver' }))
    await screen.findByText(/Incidente resolvido\./)

    expect(screen.queryByRole('button', { name: /^Remover do grupo/ })).not.toBeInTheDocument()
  })

  it('offers to try again when the incidents do not load', async () => {
    const user = userEvent.setup()
    const events = fakeEventsApi()
    const incidents = events.api.incidents
    events.api.incidents = () => Promise.reject(new EventsApiError('NETWORK'))
    await renderAt('/organization/incidents', events)

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Não foi possível carregar os incidentes.',
    )
    events.api.incidents = incidents
    await user.click(screen.getByRole('button', { name: 'Tentar novamente' }))
    expect(await screen.findByRole('list', { name: 'Grupos de reportes' })).toHaveTextContent(
      'Fila longa na Porta C',
    )
  })

  it('shows the photo a participant attached to a report', async () => {
    await renderAt('/organization/incidents/fila-porta-c')

    expect(
      await screen.findAllByRole('img', { name: /^Foto anexada ao reporte das / }),
    ).toHaveLength(1)
  })

  it('filters incident groups and previews the selected one', async () => {
    const user = userEvent.setup()
    await renderAt('/organization/incidents')

    await user.click(
      await screen.findByRole('button', { name: /Rampa da entrada Norte bloqueada/ }),
    )
    expect(
      screen.getByRole('heading', { name: 'Rampa da entrada Norte bloqueada' }),
    ).toBeInTheDocument()

    await user.selectOptions(screen.getByRole('combobox', { name: 'Categoria' }), 'Acessibilidade')
    const groups = screen.getByRole('list', { name: 'Grupos de reportes' })
    expect(within(groups).getAllByText('Rampa da entrada Norte bloqueada').length).toBeGreaterThan(
      0,
    )
    expect(within(groups).queryByText('Fila longa na Porta C')).not.toBeInTheDocument()
    await user.selectOptions(
      screen.getByRole('combobox', { name: 'Categoria' }),
      'Todas as categorias',
    )

    await user.click(screen.getByRole('button', { name: 'Resolvidos · 1' }))
    expect(screen.getAllByText('Falta de água no bar principal').length).toBeGreaterThan(0)
    expect(screen.queryByText('Carteira castanha perdida')).not.toBeInTheDocument()
  })

  it('never asks confirmation for personal categories', async () => {
    await renderAt('/organization/events/festival-margens-2026/edit')
    expect(
      screen.getByRole('switch', { name: 'Pedir confirmação para Perdidos e achados' }),
    ).toBeDisabled()
    expect(screen.getByRole('switch', { name: 'Pedir confirmação para Fila' })).toBeChecked()
  })
})

describe('O12 requests', () => {
  it('previews and publishes an urgent confirmation', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/requests')
    expect(
      await screen.findByText('Ainda não publicaste pedidos neste evento.'),
    ).toBeInTheDocument()

    await user.type(screen.getByLabelText('Pergunta'), 'Vais usar o autocarro especial das 23:30?')
    await user.selectOptions(screen.getByLabelText('Respostas'), 'Sim / Não / Talvez')
    await user.click(screen.getByRole('switch', { name: 'Marcar como urgente' }))
    const preview = screen.getByRole('complementary', { name: 'Pré-visualização' })
    expect(within(preview).getByText('URGENTE')).toBeInTheDocument()
    expect(
      within(preview).getByText('Vais usar o autocarro especial das 23:30?'),
    ).toBeInTheDocument()
    expect(within(preview).getByText('Talvez')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Publicar pedido' }))
    expect(await screen.findByRole('status')).toHaveTextContent(
      'Pedido publicado e notificação enviada.',
    )
    expect(events.surveys[0]).toMatchObject({
      eventId: 'festival-margens-2026',
      type: 'confirmation',
      text: 'Vais usar o autocarro especial das 23:30?',
      options: ['Sim', 'Não', 'Talvez'],
      urgent: true,
      closesAt: undefined,
    })
    expect(screen.getByLabelText('Pergunta')).toHaveValue('')
    expect(screen.getByText(/Pedidos ativos: 1/)).toBeInTheDocument()
    const published = screen.getByRole('list', { name: 'Pedidos publicados' })
    expect(within(published).getByText('Vais usar o autocarro especial das 23:30?')).toBeVisible()
    expect(within(published).getByText('0 respostas')).toBeInTheDocument()
  })

  it('publishes a multiple choice request that closes later today', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/requests')

    await user.click(screen.getByRole('radio', { name: /Escolha múltipla/ }))
    await user.type(screen.getByLabelText('Pergunta'), 'Onde queres um novo bar?')
    await user.type(screen.getByLabelText('Opção 1'), 'Junto ao palco')
    await user.type(screen.getByLabelText('Opção 2'), 'Entrada Norte')
    await user.click(screen.getByRole('button', { name: 'Adicionar opção' }))
    await user.type(screen.getByLabelText('Opção 3'), 'Rio')
    await user.click(screen.getByRole('button', { name: 'Remover a opção 3' }))
    for (let n = 3; n <= 6; n++) {
      await user.click(screen.getByRole('button', { name: 'Adicionar opção' }))
    }
    expect(screen.queryByRole('button', { name: 'Adicionar opção' })).not.toBeInTheDocument()
    fireEvent.change(screen.getByLabelText(/Prazo/), { target: { value: '23:30' } })

    await user.click(screen.getByRole('button', { name: 'Publicar pedido' }))
    expect(await screen.findByRole('status')).toHaveTextContent(
      'Pedido publicado na página do evento.',
    )
    expect(events.surveys[0]).toMatchObject({
      type: 'choice',
      options: ['Junto ao palco', 'Entrada Norte'],
      urgent: false,
      closesAt: new Date(2026, 9, 17, 23, 30),
    })
    expect(screen.getByText(/Até às 23:30/)).toBeInTheDocument()
  })

  it('says what is missing before publishing, and where Core refuses it', async () => {
    const user = userEvent.setup()
    const { events } = await renderAt('/organization/requests')

    await user.click(screen.getByRole('radio', { name: /Escolha múltipla/ }))
    await user.type(screen.getByLabelText('Opção 1'), 'Só uma')
    fireEvent.change(screen.getByLabelText(/Prazo/), { target: { value: '21:00' } })
    await user.click(screen.getByRole('button', { name: 'Publicar pedido' }))
    expect(screen.getByText('Escreve a pergunta.')).toBeInTheDocument()
    expect(screen.getByText('Escreve pelo menos 2 opções.')).toBeInTheDocument()
    expect(
      screen.getByText('Esta hora já passou. Escolhe uma hora mais tarde, ou nenhuma.'),
    ).toBeInTheDocument()
    expect(events.calls).not.toContain('publishSurvey')

    await user.type(screen.getByLabelText('Pergunta'), 'Onde queres um novo bar?')
    await user.type(screen.getByLabelText('Opção 2'), 'só uma')
    await user.clear(screen.getByLabelText(/Prazo/))
    events.refuse = 'SURVEY_OPTION_REPEATED'
    await user.click(screen.getByRole('button', { name: 'Publicar pedido' }))
    expect(await screen.findByText('Cada opção tem um texto diferente.')).toBeInTheDocument()
    expect(screen.getByLabelText('Opção 1')).toHaveValue('Só uma')

    events.refuse = 'EVENT_CLOSED'
    await user.click(screen.getByRole('button', { name: 'Publicar pedido' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Este evento já foi cancelado ou terminou.',
    )
  })

  it('shows the answers to each request without who gave them', async () => {
    const events = fakeEventsApi()
    const results = (responses: number, counts: number[], ideas: string[] = []) => ({
      responses,
      counts,
      ideas,
    })
    events.surveys = [
      {
        eventId: 'festival-margens-2026',
        id: 'bar',
        type: 'choice',
        text: 'Qual o melhor sítio para um novo bar?',
        options: ['Junto ao palco', 'Junto à Entrada Norte'],
        urgent: false,
        publishedAt: new Date(2026, 9, 17, 22, 17),
        open: true,
        results: results(4, [1, 3]),
      },
      {
        eventId: 'festival-margens-2026',
        id: 'artista',
        type: 'idea',
        text: 'Que artista gostavas de ver?',
        options: [],
        urgent: true,
        publishedAt: new Date(2026, 9, 17, 20, 0),
        closesAt: new Date(2026, 9, 17, 21, 0),
        open: false,
        results: results(2, [], ['Capitão Fausto', 'Rosalía']),
      },
      {
        eventId: 'festival-margens-2026',
        id: 'vazio',
        type: 'idea',
        text: 'Que comida falta?',
        options: [],
        urgent: false,
        publishedAt: new Date(2026, 9, 17, 22, 40),
        open: true,
        results: results(0, []),
      },
    ]
    await renderAt('/organization/requests', events)

    const published = await screen.findByRole('list', { name: 'Pedidos publicados' })
    const bar = within(published).getByText('Qual o melhor sítio para um novo bar?').closest('li')!
    expect(bar).toHaveTextContent('Aberto · publicado há 30 min')
    expect(bar).toHaveTextContent('4 respostas')
    expect(bar).toHaveTextContent('Junto ao palco1 · 25%')
    expect(bar).toHaveTextContent('Junto à Entrada Norte3 · 75%')
    const idea = within(published).getByText('Que artista gostavas de ver?').closest('li')!
    expect(idea).toHaveTextContent('URGENTE')
    expect(idea).toHaveTextContent('Terminado')
    expect(within(idea).getByText('Rosalía')).toBeInTheDocument()
    expect(within(published).getByText('Ainda sem ideias.')).toBeInTheDocument()
    expect(screen.getByText('Pedidos ativos: 2 · Ideias recebidas: 2')).toBeInTheDocument()
  })

  it('offers to try again when the requests do not load', async () => {
    const user = userEvent.setup()
    const events = fakeEventsApi()
    const surveys = events.api.surveys
    events.api.surveys = () => Promise.reject(new EventsApiError('NETWORK'))
    await renderAt('/organization/requests', events)

    expect(await screen.findByText('Não foi possível carregar os pedidos.')).toBeInTheDocument()
    events.api.surveys = surveys
    await user.click(screen.getByRole('button', { name: 'Tentar novamente' }))
    expect(
      await screen.findByText('Ainda não publicaste pedidos neste evento.'),
    ).toBeInTheDocument()
  })
})
