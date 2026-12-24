import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  errorField,
  eventErrorMessage,
  EventsApiError,
  fromJson,
  httpEventsApi,
  instantOf,
  nearestDate,
  scheduleOf,
  toChangeBody,
  toCorrectionBody,
  toCreateBody,
} from './eventsApi'
import { defaultConfirmations, demoEvents, type OrgEvent } from './organizer'

function recording(status: number, body: unknown) {
  const calls: { url: string; init?: RequestInit }[] = []
  const fetchImpl: typeof fetch = (input, init) => {
    calls.push({ url: String(input), init })
    return Promise.resolve(
      new Response(body === undefined ? null : JSON.stringify(body), { status }),
    )
  }
  return { calls, fetchImpl }
}

const iso = (date: string, time: string) => instantOf(date, time).toISOString()

const json = {
  id: 'e-1',
  name: 'São João no Parque',
  description: 'Concerto gratuito.',
  type: 'PUBLIC' as const,
  status: 'POSTPONED' as const,
  ticketEventCode: null,
  accessCode: 'SAOJOAO26',
  startDateTime: iso('2026-06-23', '21:00'),
  doorsOpenAt: iso('2026-06-23', '20:00'),
  endDateTime: iso('2026-06-24', '02:00'),
  venue: {
    name: 'Parque da Cidade',
    address: 'Estrada Interior',
    district: 'Porto',
    latitude: 41.17,
    longitude: -8.678,
  },
  capacity: 20000,
  connectedUsers: 312,
  queuePoints: ['Porta A', 'Bar'],
  confirmations: {
    categories: ['CROWD_LEVEL', 'ON_SITE_PROBLEM'],
    venueRadiusMeters: 1000,
    highConfidenceAnswers: 12,
    maxPromptsPerHour: 1,
  },
}

const margens = (): OrgEvent => demoEvents()[2]

describe('events in Core', () => {
  it('reads an event in the local time of the organization', () => {
    expect(fromJson(json)).toMatchObject({
      id: 'e-1',
      date: '2026-06-23',
      doors: '20:00',
      start: '21:00',
      end: '02:00',
      venue: 'Parque da Cidade',
      address: 'Estrada Interior',
      latitude: 41.17,
      district: 'Porto',
      capacity: 20000,
      connected: 312,
      status: 'published',
      kind: 'public',
      code: 'SAOJOAO26',
      entrances: ['Porta A', 'Bar'],
      confirmations: {
        categories: { crowd: true, queue: false, accessibility: false, venue: true, lost: false },
        radiusMeters: 1000,
        highConfidenceAnswers: 12,
        maxPromptsPerHour: 1,
      },
    })
    expect(
      fromJson({
        ...json,
        type: 'TICKETED',
        status: 'ONGOING',
        ticketEventCode: 'MARG-2026',
        accessCode: null,
        doorsOpenAt: null,
        capacity: null,
        venue: { ...json.venue, latitude: null, longitude: null },
      }),
    ).toMatchObject({ kind: 'ticketed', status: 'live', code: 'MARG-2026', doors: '', capacity: 0 })
  })

  it('puts an end before the start on the next day and late doors on the day before', () => {
    expect(
      scheduleOf({ date: '2026-12-12', doors: '20:00', start: '21:00', end: '02:00' }),
    ).toEqual({
      startDateTime: iso('2026-12-12', '21:00'),
      doorsOpenAt: iso('2026-12-12', '20:00'),
      endDateTime: iso('2026-12-13', '02:00'),
    })
    expect(
      scheduleOf({ date: '2026-12-12', doors: '23:30', start: '00:30', end: '05:00' }),
    ).toEqual({
      startDateTime: iso('2026-12-12', '00:30'),
      doorsOpenAt: iso('2026-12-11', '23:30'),
      endDateTime: iso('2026-12-12', '05:00'),
    })
    expect(
      scheduleOf({ date: '2026-12-12', doors: '', start: '21:00', end: '23:00' }).doorsOpenAt,
    ).toBeNull()
  })

  it('creates an event with the code of its type and its setup', () => {
    const body = toCreateBody({
      ...margens(),
      name: ' Margens Inverno ',
      code: 'marginv26 ',
      confirmations: {
        ...defaultConfirmations(),
        categories: { crowd: true, queue: false, accessibility: false, venue: false, lost: true },
      },
    })
    expect(body).toMatchObject({
      name: 'Margens Inverno',
      type: 'TICKETED',
      ticketEventCode: 'MARGINV26',
      venue: {
        name: 'Pavilhão Municipal, Porto',
        address: 'Rua de Dom Manuel II, 4050-346 Porto',
        district: 'Porto',
        latitude: 41.148,
      },
      capacity: 4500,
      queuePoints: ['Porta A', 'Porta B', 'Bar principal'],
      // A personal category never asks for confirmations, even when switched on.
      confirmations: { categories: ['CROWD_LEVEL'], venueRadiusMeters: 500 },
    })
    expect(body).not.toHaveProperty('accessCode')
    expect(toCreateBody({ ...margens(), kind: 'public', code: 'abc1' })).toMatchObject({
      type: 'PUBLIC',
      accessCode: 'ABC1',
    })
  })

  it('corrects only what changed', () => {
    const before = margens()
    expect(toCorrectionBody(before, before)).toEqual({})
    expect(
      toCorrectionBody(before, {
        ...before,
        name: 'Margens de Inverno ',
        capacity: 5000,
        code: 'inverno26',
        entrances: ['Porta A'],
        confirmations: { ...before.confirmations, maxPromptsPerHour: 5 },
      }),
    ).toEqual({
      name: 'Margens de Inverno',
      capacity: 5000,
      ticketEventCode: 'INVERNO26',
      queuePoints: ['Porta A'],
      confirmations: {
        categories: ['CROWD_LEVEL', 'QUEUE_LENGTH', 'ACCESSIBILITY_BARRIER', 'ON_SITE_PROBLEM'],
        venueRadiusMeters: 500,
        highConfidenceAnswers: 8,
        maxPromptsPerHour: 5,
      },
    })
  })

  it('sends a new type with the code in its field, and a new district', () => {
    const before = margens()
    expect(toCorrectionBody(before, { ...before, kind: 'public', district: 'Braga' })).toEqual({
      type: 'PUBLIC',
      accessCode: before.code,
      district: 'Braga',
    })
  })

  it('turns each official change into its request', () => {
    const e = margens()
    expect(
      toChangeBody(e, {
        kind: 'postpone',
        date: '2026-12-19',
        start: '21:00',
        doors: '20:00',
        message: ' Muda de data. ',
        ticketValid: true,
        refund: ' ',
      }),
    ).toEqual({
      type: 'POSTPONEMENT',
      newValue: {
        startDateTime: iso('2026-12-19', '21:00'),
        doorsOpenAt: iso('2026-12-19', '20:00'),
      },
      ticketStillValid: true,
      refundInfo: undefined,
      message: 'Muda de data.',
    })
    expect(toChangeBody(e, { kind: 'time', start: '21:30', doors: '20:00', message: '' })).toEqual({
      type: 'TIME_CHANGE',
      newValue: { startDateTime: iso('2026-12-12', '21:30'), doorsOpenAt: undefined },
      message: undefined,
    })
    expect(
      toChangeBody(e, {
        kind: 'venue',
        venue: 'Coliseu',
        address: 'Rua de Passos Manuel 137',
        latitude: 41.146,
        longitude: -8.606,
        message: '',
      }),
    ).toMatchObject({
      type: 'VENUE_CHANGE',
      newValue: { venueName: 'Coliseu', address: 'Rua de Passos Manuel 137', latitude: 41.146 },
    })
    expect(
      toChangeBody(e, { kind: 'cancel', message: '', ticketValid: false, refund: 'No site' }),
    ).toEqual({
      type: 'CANCELLATION',
      ticketStillValid: false,
      refundInfo: 'No site',
      message: undefined,
    })
  })

  it('puts a new start time on the day nearest to the current start', () => {
    const late = { date: '2026-12-12', start: '23:00' }
    expect(nearestDate(late, '23:30')).toBe('2026-12-12')
    expect(nearestDate(late, '00:30')).toBe('2026-12-13')
    expect(nearestDate({ date: '2026-12-13', start: '01:00' }, '22:00')).toBe('2026-12-12')
    expect(nearestDate({ date: '2026-12-12', start: '21:00' }, '18:00')).toBe('2026-12-12')

    const body = toChangeBody(
      { ...margens(), start: '23:00', doors: '22:00', end: '02:00' },
      { kind: 'time', start: '00:30', doors: '22:00', message: '' },
    )
    // Later the same night, not 22 h earlier.
    expect(body).toEqual({
      type: 'TIME_CHANGE',
      newValue: { startDateTime: iso('2026-12-13', '00:30'), doorsOpenAt: undefined },
      message: undefined,
    })
  })

  it("calls Core with the member's session", async () => {
    const { calls, fetchImpl } = recording(200, [json])
    const api = httpEventsApi(fetchImpl, '/api/')

    expect(await api.list()).toHaveLength(1)
    expect(calls[0].url).toBe('/api/organizations/me/events')
    // The browser sends the session's cookies; there is no token to add.
    expect(new Headers(calls[0].init?.headers).get('Authorization')).toBeNull()

    const created = recording(201, json)
    expect((await httpEventsApi(created.fetchImpl, '/api').create(margens())).id).toBe('e-1')
    expect(created.calls[0].init?.method).toBe('POST')
    expect(created.calls[0].url).toBe('/api/events')

    const corrected = recording(200, json)
    const before = margens()
    const correctApi = httpEventsApi(corrected.fetchImpl, '/api')
    expect(await correctApi.correct(before, before)).toBe(before)
    expect(corrected.calls).toHaveLength(0)
    await correctApi.correct(before, { ...before, capacity: 1 })
    expect(corrected.calls[0]).toMatchObject({ url: `/api/events/${before.id}` })
    expect(corrected.calls[0].init?.method).toBe('PATCH')
    expect(JSON.parse(String(corrected.calls[0].init?.body))).toEqual({ capacity: 1 })

    const changed = recording(201, { changeId: 'c-1', severity: 'CRITICAL' })
    await httpEventsApi(changed.fetchImpl, '/api').publishChange(before, {
      kind: 'cancel',
      message: '',
    })
    expect(changed.calls[0].url).toBe(`/api/events/${before.id}/changes`)
  })

  it('publishes the crowd level and reads it with its source', async () => {
    const crowd = {
      level: 'HIGH',
      provenance: {
        sourceType: 'ORGANIZATION',
        sourceName: 'Ribeira Live',
        lastUpdatedAt: '2026-11-14T21:05:00Z',
        confirmed: true,
      },
    }
    const published = recording(200, crowd)

    expect(await httpEventsApi(published.fetchImpl, '/api').publishCrowd('e-1', 'high')).toEqual({
      level: 'high',
      publishedBy: 'Ribeira Live',
      publishedAt: new Date('2026-11-14T21:05:00Z'),
    })
    expect(published.calls[0].url).toBe('/api/events/e-1/crowd')
    expect(published.calls[0].init?.method).toBe('PUT')
    expect(JSON.parse(String(published.calls[0].init?.body))).toEqual({ level: 'HIGH' })
    expect(fromJson({ ...json, crowd: { ...crowd, level: 'FULL' } }).crowd?.level).toBe('full')
    expect(fromJson({ ...json, crowd: null }).crowd).toBeUndefined()

    const counted = recording(200, { ...crowd, headCount: 3600 })
    const api = httpEventsApi(counted.fetchImpl, '/api')
    expect((await api.publishCrowd('e-1', 'high', 3600)).headCount).toBe(3600)
    expect(JSON.parse(String(counted.calls[0].init?.body))).toEqual({
      level: 'HIGH',
      headCount: 3600,
    })

    const closed = recording(409, { code: 'EVENT_CLOSED' })
    await expect(httpEventsApi(closed.fetchImpl).publishCrowd('e-1', 'low')).rejects.toMatchObject({
      code: 'EVENT_CLOSED',
    })
  })

  it('publishes queue times and reads every time Core keeps', async () => {
    const bar = {
      pointName: 'Bar',
      waitMinutes: 15,
      provenance: {
        sourceType: 'ORGANIZATION',
        sourceName: 'Ribeira Live',
        lastUpdatedAt: '2026-11-14T21:05:00Z',
        confirmed: true,
      },
    }
    const published = recording(200, { queues: [bar] })

    expect(
      await httpEventsApi(published.fetchImpl, '/api').publishQueues('e-1', [
        { point: 'Bar', minutes: 15 },
      ]),
    ).toEqual([
      {
        point: 'Bar',
        minutes: 15,
        publishedBy: 'Ribeira Live',
        publishedAt: new Date('2026-11-14T21:05:00Z'),
      },
    ])
    expect(published.calls[0].url).toBe('/api/events/e-1/queues')
    expect(published.calls[0].init?.method).toBe('PUT')
    expect(JSON.parse(String(published.calls[0].init?.body))).toEqual({
      queues: [{ pointName: 'Bar', waitMinutes: 15 }],
    })
    expect(fromJson({ ...json, queues: [bar] }).queues?.[0].point).toBe('Bar')
    expect(fromJson(json).queues).toEqual([])

    const unknown = recording(400, { code: 'QUEUE_POINT_UNKNOWN' })
    await expect(
      httpEventsApi(unknown.fetchImpl).publishQueues('e-1', [{ point: 'WC', minutes: 5 }]),
    ).rejects.toMatchObject({ code: 'QUEUE_POINT_UNKNOWN' })
  })

  it('sends an alert and reads the active alerts Core keeps', async () => {
    const closure = {
      id: 'a-1',
      type: 'ENTRANCE_CLOSURE',
      severity: 'CRITICAL' as const,
      message: 'Porta A fechada.',
      sentAt: '2026-11-14T21:05:00Z',
    }
    const sent = recording(201, { ...closure, recipientsCount: 312 })

    expect(
      await httpEventsApi(sent.fetchImpl, '/api').sendAlert(
        'e-1',
        'ENTRANCE_CLOSURE',
        'Porta A fechada.',
      ),
    ).toEqual({
      id: 'a-1',
      type: 'ENTRANCE_CLOSURE',
      severity: 'critical',
      message: 'Porta A fechada.',
      sentAt: new Date('2026-11-14T21:05:00Z'),
      recipients: 312,
    })
    expect(sent.calls[0].url).toBe('/api/events/e-1/alerts')
    expect(sent.calls[0].init?.method).toBe('POST')
    expect(JSON.parse(String(sent.calls[0].init?.body))).toEqual({
      type: 'ENTRANCE_CLOSURE',
      message: 'Porta A fechada.',
    })
    expect(fromJson({ ...json, activeAlerts: [closure] }).alerts?.[0]).toMatchObject({
      id: 'a-1',
      severity: 'critical',
    })
    expect(fromJson(json).alerts).toEqual([])

    const closed = recording(409, { code: 'EVENT_CLOSED' })
    await expect(
      httpEventsApi(closed.fetchImpl).sendAlert('e-1', 'OTHER', 'Olá.'),
    ).rejects.toMatchObject({ code: 'EVENT_CLOSED' })
  })

  it('publishes a request and reads the answers Core counted', async () => {
    const survey = {
      id: 's-1',
      type: 'CHOICE',
      text: 'Onde queres um novo bar?',
      options: ['Palco', 'Entrada'],
      urgent: true,
      publishedAt: '2026-11-14T21:00:00Z',
      closesAt: '2026-11-14T22:30:00Z',
      open: true,
      results: { responses: 3, counts: [1, 2], ideas: [] },
    }
    const listed = recording(200, [survey, { ...survey, id: 's-2', closesAt: null, results: null }])

    const [counted, asParticipant] = await httpEventsApi(listed.fetchImpl, '/api').surveys('e-1')
    expect(listed.calls[0].url).toBe('/api/events/e-1/surveys')
    expect(counted).toEqual({
      id: 's-1',
      type: 'choice',
      text: 'Onde queres um novo bar?',
      options: ['Palco', 'Entrada'],
      urgent: true,
      publishedAt: new Date('2026-11-14T21:00:00Z'),
      closesAt: new Date('2026-11-14T22:30:00Z'),
      open: true,
      results: { responses: 3, counts: [1, 2], ideas: [] },
    })
    expect(asParticipant.closesAt).toBeUndefined()
    expect(asParticipant.results).toEqual({ responses: 0, counts: [0, 0], ideas: [] })

    const sent = recording(201, { ...survey, type: 'IDEA', options: [], closesAt: null })
    const published = await httpEventsApi(sent.fetchImpl, '/api').publishSurvey('e-1', {
      type: 'idea',
      text: 'Que artista gostavas de ver?',
      options: [],
      urgent: false,
    })
    expect(published.type).toBe('idea')
    expect(sent.calls[0].url).toBe('/api/events/e-1/surveys')
    expect(sent.calls[0].init?.method).toBe('POST')
    expect(JSON.parse(String(sent.calls[0].init?.body))).toEqual({
      type: 'IDEA',
      text: 'Que artista gostavas de ver?',
      options: [],
      urgent: false,
      closesAt: null,
    })

    const closing = recording(201, survey)
    await httpEventsApi(closing.fetchImpl).publishSurvey('e-1', {
      type: 'confirmation',
      text: 'Vens?',
      options: ['Sim', 'Não'],
      urgent: true,
      closesAt: new Date('2026-11-14T22:30:00Z'),
    })
    expect(JSON.parse(String(closing.calls[0].init?.body))).toMatchObject({
      type: 'CONFIRMATION',
      options: ['Sim', 'Não'],
      closesAt: '2026-11-14T22:30:00.000Z',
    })
    for (const code of [
      'SURVEY_TEXT_REQUIRED',
      'SURVEY_TEXT_TOO_LONG',
      'SURVEY_OPTIONS_REQUIRED',
      'SURVEY_OPTIONS_TOO_MANY',
      'SURVEY_OPTION_INVALID',
      'SURVEY_OPTION_REPEATED',
      'SURVEY_CLOSES_IN_PAST',
    ]) {
      expect(eventErrorMessage(code)).not.toBe(eventErrorMessage('UNKNOWN'))
    }
  })

  it('asks Core for an AI alert draft and reads the facts it was written from', async () => {
    const drafted = recording(200, {
      message: 'A Porta B está fechada. Usem a Porta C.',
      facts: {
        crowd: {
          level: 'HIGH',
          provenance: { sourceName: 'Ribeira Live', lastUpdatedAt: '2026-11-14T21:00:00Z' },
        },
        queues: [
          {
            pointName: 'Porta C',
            waitMinutes: 5,
            provenance: { sourceName: 'Ribeira Live', lastUpdatedAt: '2026-11-14T21:01:00Z' },
          },
        ],
        openIncidents: [{ summary: 'Fila enorme', reportedAt: '2026-11-14T20:50:00Z' }],
      },
    })

    expect(
      await httpEventsApi(drafted.fetchImpl, '/api').draftAlert('e-1', 'Porta B fechada'),
    ).toEqual({
      message: 'A Porta B está fechada. Usem a Porta C.',
      facts: {
        crowd: {
          level: 'high',
          publishedBy: 'Ribeira Live',
          publishedAt: new Date('2026-11-14T21:00:00Z'),
        },
        queues: [
          {
            point: 'Porta C',
            minutes: 5,
            publishedBy: 'Ribeira Live',
            publishedAt: new Date('2026-11-14T21:01:00Z'),
          },
        ],
        openIncidents: [{ summary: 'Fila enorme', reportedAt: new Date('2026-11-14T20:50:00Z') }],
      },
    })
    expect(drafted.calls[0].url).toBe('/api/events/e-1/alerts/draft')
    expect(drafted.calls[0].init?.method).toBe('POST')
    expect(JSON.parse(String(drafted.calls[0].init?.body))).toEqual({ brief: 'Porta B fechada' })

    const none = recording(200, {
      message: 'Olá.',
      facts: { crowd: null, queues: [], openIncidents: [] },
    })
    expect((await httpEventsApi(none.fetchImpl).draftAlert('e-1', 'Olá')).facts.crowd).toBe(
      undefined,
    )

    const down = recording(503, { code: 'AI_UNAVAILABLE' })
    await expect(httpEventsApi(down.fetchImpl).draftAlert('e-1', 'Olá')).rejects.toMatchObject({
      code: 'AI_UNAVAILABLE',
    })
    expect(eventErrorMessage('AI_UNAVAILABLE')).toBe(
      'A IA não conseguiu gerar o rascunho. Escreve o alerta a partir da tua descrição.',
    )
  })

  it('reads the incidents without their reporters and with each report as the member sees it', async () => {
    const listed = recording(200, [
      {
        id: 'i-1',
        summary: 'Fila longa na Porta C',
        status: 'ACKNOWLEDGED',
        groupingMethod: 'AI_SIMILARITY',
        createdAt: '2026-11-14T20:50:00Z',
        reports: [
          {
            id: 'r-1',
            categoryCode: 'QUEUE_LENGTH',
            description: null,
            reportedCrowdLevel: null,
            reportedQueuePoint: 'Porta C',
            reportedWaitMinutes: 30,
            reportedAt: '2026-11-14T20:49:00Z',
            confidenceLevel: 'MEDIUM',
            hasPhoto: true,
            helpful: true,
          },
          {
            id: 'r-2',
            categoryCode: 'CROWD_LEVEL',
            description: 'Muita gente.',
            reportedCrowdLevel: 'FULL',
            reportedQueuePoint: null,
            reportedWaitMinutes: null,
            reportedAt: '2026-11-14T20:51:00Z',
            confidenceLevel: 'HIGH',
            hasPhoto: false,
            helpful: false,
          },
          {
            id: 'r-3',
            categoryCode: 'CUSTOM_CATEGORY',
            description: 'Outra coisa.',
            reportedCrowdLevel: null,
            reportedQueuePoint: null,
            reportedWaitMinutes: null,
            reportedAt: '2026-11-14T20:52:00Z',
            confidenceLevel: null,
            hasPhoto: false,
            helpful: false,
          },
        ],
      },
      {
        id: 'i-2',
        summary: 'Carteira perdida',
        status: 'OPEN',
        groupingMethod: 'CATEGORY_TIME_WINDOW',
        createdAt: '2026-11-14T20:40:00Z',
        reports: [],
      },
    ])

    const [queue, empty] = await httpEventsApi(listed.fetchImpl, '/api').incidents('e-1')

    expect(listed.calls[0].url).toBe('/api/events/e-1/incidents')
    expect(queue).toEqual({
      id: 'i-1',
      eventId: 'e-1',
      title: 'Fila longa na Porta C',
      aiSummary: true,
      category: 'queue',
      status: 'in-progress',
      confidence: 'high',
      createdAt: new Date('2026-11-14T20:50:00Z'),
      reports: [
        {
          id: 'r-1',
          category: 'queue',
          description: undefined,
          detail: 'Porta C · 30 min',
          at: new Date('2026-11-14T20:49:00Z'),
          confidence: 'medium',
          photo: '/api/reports/r-1/photo',
          helpful: true,
        },
        {
          id: 'r-2',
          category: 'crowd',
          description: 'Muita gente.',
          detail: 'Lotação: Lotado',
          at: new Date('2026-11-14T20:51:00Z'),
          confidence: 'high',
          photo: undefined,
          helpful: false,
        },
        {
          id: 'r-3',
          category: 'venue',
          description: 'Outra coisa.',
          detail: undefined,
          at: new Date('2026-11-14T20:52:00Z'),
          confidence: undefined,
          photo: undefined,
          helpful: false,
        },
      ],
    })
    expect(empty).toMatchObject({ aiSummary: false, category: 'venue', status: 'open' })
    expect(empty.confidence).toBeUndefined()
  })

  it('acknowledges and resolves an incident, and explains a refusal', async () => {
    const acknowledged = recording(200, { status: 'ACKNOWLEDGED' })
    expect(
      await httpEventsApi(acknowledged.fetchImpl, '/api').changeIncidentStatus(
        'i-1',
        'in-progress',
      ),
    ).toBe('in-progress')
    expect(acknowledged.calls[0].url).toBe('/api/incidents/i-1')
    expect(acknowledged.calls[0].init?.method).toBe('PATCH')
    expect(JSON.parse(String(acknowledged.calls[0].init?.body))).toEqual({
      status: 'ACKNOWLEDGED',
    })

    const resolved = recording(200, { status: 'RESOLVED' })
    expect(await httpEventsApi(resolved.fetchImpl).changeIncidentStatus('i-1', 'resolved')).toBe(
      'resolved',
    )
    expect(JSON.parse(String(resolved.calls[0].init?.body))).toEqual({ status: 'RESOLVED' })

    const again = recording(409, { code: 'INCIDENT_ALREADY_RESOLVED' })
    await expect(
      httpEventsApi(again.fetchImpl).changeIncidentStatus('i-1', 'resolved'),
    ).rejects.toMatchObject({ code: 'INCIDENT_ALREADY_RESOLVED' })
    expect(eventErrorMessage('INCIDENT_ALREADY_RESOLVED')).toBe(
      'Este incidente já foi resolvido. Recarrega a página.',
    )
    expect(eventErrorMessage('INCIDENT_NOT_OPEN')).toMatch(/já foi reconhecido/)
    expect(eventErrorMessage('INCIDENT_NOT_FOUND')).toMatch(/já não existe/)
  })

  it('splits reports out of an incident, and explains a refusal', async () => {
    const split = recording(201, { incidentId: 'i-2' })
    await httpEventsApi(split.fetchImpl, '/api').splitIncident('i-1', ['r-1'])
    expect(split.calls[0].url).toBe('/api/incidents/i-1/split')
    expect(split.calls[0].init?.method).toBe('POST')
    expect(JSON.parse(String(split.calls[0].init?.body))).toEqual({ reportIds: ['r-1'] })

    const refused = recording(400, { code: 'REPORT_NOT_IN_INCIDENT' })
    await expect(
      httpEventsApi(refused.fetchImpl).splitIncident('i-1', ['r-1']),
    ).rejects.toMatchObject({ code: 'REPORT_NOT_IN_INCIDENT' })
    expect(eventErrorMessage('REPORT_NOT_IN_INCIDENT')).toMatch(/já não está neste incidente/)
    expect(eventErrorMessage('SPLIT_LEAVES_NO_REPORTS')).toMatch(/pelo menos um reporte/)
  })

  it('marks a report as helpful, and explains a refusal', async () => {
    const marked = recording(201, {
      recognitionId: 'g-1',
      impact: 'INCIDENT_RESOLVED',
      reachedUsers: null,
    })
    await httpEventsApi(marked.fetchImpl, '/api').markReportHelpful('r-1')
    expect(marked.calls[0].url).toBe('/api/reports/r-1/helpful')
    expect(marked.calls[0].init?.method).toBe('POST')

    const again = recording(409, { code: 'ALREADY_RECOGNIZED' })
    await expect(httpEventsApi(again.fetchImpl).markReportHelpful('r-1')).rejects.toMatchObject({
      code: 'ALREADY_RECOGNIZED',
    })
    expect(eventErrorMessage('ALREADY_RECOGNIZED')).toMatch(/já foi marcado como útil/)
    expect(eventErrorMessage('REPORT_NOT_FOUND')).toMatch(/já não existe/)
  })

  it('gives each upload of the event image its own address, and uploads and removes it', async () => {
    const api = httpEventsApi(fetch, '/api')
    expect(api.imageUrl({ id: 'e-1', imageUpdatedAt: '2026-11-19T10:00:00Z' })).toBe(
      '/api/events/e-1/image?v=2026-11-19T10%3A00%3A00Z',
    )
    expect(api.imageUrl({ id: 'e-1' })).toBe('/api/events/e-1/image')

    const uploaded = recording(204, undefined)
    const file = new Blob(['png'], { type: 'image/png' })
    await httpEventsApi(uploaded.fetchImpl, '/api').uploadImage('e-1', file)
    expect(uploaded.calls[0].init?.method).toBe('PUT')
    expect(uploaded.calls[0].init?.body).toBe(file)
    const headers = new Headers(uploaded.calls[0].init?.headers)
    expect(headers.get('Content-Type')).toBe('image/png')

    const removed = recording(204, undefined)
    await httpEventsApi(removed.fetchImpl, '/api').removeImage('e-1')
    expect(removed.calls[0]).toMatchObject({ url: '/api/events/e-1/image' })
    expect(removed.calls[0].init?.method).toBe('DELETE')

    const refused = recording(400, { code: 'IMAGE_TOO_LARGE' })
    await expect(
      httpEventsApi(refused.fetchImpl).uploadImage('e-1', new Blob(['x'])),
    ).rejects.toMatchObject({ code: 'IMAGE_TOO_LARGE' })
    expect(eventErrorMessage('IMAGE_TOO_LARGE')).toBe(
      'A imagem tem mais de 5 MB. Escolhe uma mais pequena.',
    )
    expect(eventErrorMessage('IMAGE_TYPE_NOT_ACCEPTED')).toBe(
      'Escolhe uma imagem JPEG, PNG ou WebP.',
    )
    expect(eventErrorMessage('IMAGE_INVALID')).toBe(
      'Não foi possível ler esta imagem. Escolhe outra.',
    )
    expect(fromJson({ ...json, imageUpdatedAt: '2026-11-13T10:00:00Z' }).imageUpdatedAt).toBe(
      '2026-11-13T10:00:00Z',
    )
    expect(fromJson(json).imageUpdatedAt).toBeUndefined()
  })

  it('reports Core refusals and lost connections by their code', async () => {
    const refused = recording(409, { code: 'EVENT_CODE_TAKEN' })
    await expect(httpEventsApi(refused.fetchImpl).create(margens())).rejects.toMatchObject({
      code: 'EVENT_CODE_TAKEN',
    })

    const failed = recording(500, undefined)
    await expect(httpEventsApi(failed.fetchImpl).list()).rejects.toMatchObject({
      code: 'HTTP_500',
    })

    const offline: typeof fetch = () => Promise.reject(new TypeError('offline'))
    await expect(httpEventsApi(offline).list()).rejects.toBeInstanceOf(EventsApiError)
  })

  it('places each refusal on its field, in European Portuguese', () => {
    expect(errorField('EVENT_CODE_TAKEN')).toBe('code')
    expect(errorField('CODE_INVALID')).toBe('code')
    expect(errorField('NAME_TOO_LONG')).toBe('name')
    expect(errorField('DESCRIPTION_REQUIRED')).toBe('description')
    expect(errorField('CAPACITY_OUT_OF_RANGE')).toBe('capacity')
    expect(errorField('QUEUE_POINT_REPEATED')).toBe('entrances')
    expect(errorField('START_IN_PAST')).toBe('start')
    expect(errorField('END_BEFORE_START')).toBe('end')
    expect(errorField('DISTRICT_UNKNOWN')).toBe('district')
    expect(errorField('LOCATION_REQUIRED')).toBe('address')
    expect(errorField('VENUE_REQUIRED')).toBe('venue')
    expect(errorField('NOT_ORGANIZATION_MEMBER')).toBeUndefined()

    for (const code of [
      'EVENT_CODE_TAKEN',
      'CODE_INVALID',
      'START_IN_PAST',
      'DOORS_AFTER_START',
      'END_BEFORE_START',
      'POSTPONEMENT_NOT_LATER',
      'NOTHING_CHANGES',
      'DISTRICT_UNKNOWN',
      'LOCATION_REQUIRED',
      'CAPACITY_REQUIRED',
      'QUEUE_POINT_REPEATED',
      'EVENT_CLOSED',
      'NOT_EVENT_ORGANIZATION',
      'NETWORK',
    ]) {
      expect(eventErrorMessage(code)).not.toBe(eventErrorMessage('UNKNOWN'))
    }
  })
})

describe('watching an event', () => {
  afterEach(() => vi.useRealTimers())

  /** A stream the test drives; `readyState` 2 is one the browser gave up on. */
  class FakeStream extends EventTarget {
    readyState = 1
    onerror?: () => void
    close() {
      this.readyState = 2
    }
    drop(readyState: number) {
      this.readyState = readyState
      this.onerror?.()
    }
  }

  it('tells each update, and reopens a refused stream after refreshing the session', async () => {
    vi.useFakeTimers()
    vi.stubGlobal('EventSource', { CLOSED: 2 })
    const streams: { url: string; stream: FakeStream }[] = []
    const { calls, fetchImpl } = recording(200, {})
    const api = httpEventsApi(fetchImpl, '/api', (url) => {
      const stream = new FakeStream()
      streams.push({ url, stream })
      return stream as unknown as EventSource
    })
    const watcher = { onUpdate: vi.fn(), onDisconnected: vi.fn() }

    const stop = api.watch('e-1', watcher)
    expect(streams[0].url).toBe('/api/events/e-1/live')
    streams[0].stream.dispatchEvent(new Event('event'))
    expect(watcher.onUpdate).toHaveBeenCalledTimes(1)

    // The browser reopens this one itself.
    streams[0].stream.drop(0)
    await vi.advanceTimersByTimeAsync(10_000)
    expect(watcher.onDisconnected).toHaveBeenCalledTimes(1)
    expect(streams).toHaveLength(1)

    streams[0].stream.drop(2)
    await vi.advanceTimersByTimeAsync(5_000)
    expect(calls.map((c) => c.url)).toEqual(['/api/events/e-1'])
    expect(streams).toHaveLength(2)

    streams[1].stream.drop(2)
    stop()
    await vi.advanceTimersByTimeAsync(10_000)
    expect(streams).toHaveLength(2)
    vi.unstubAllGlobals()
  })
})
