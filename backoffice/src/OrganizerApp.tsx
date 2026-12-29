import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { Navigate, Route, Routes, useLocation, useMatch, useNavigate } from 'react-router'
import type { EventsApi, QueueWait } from './data/eventsApi'
import type { Profile } from './data/auth'
import type { CrowdLevel } from './ui/styles'
import type { Geocoder } from './data/geocoding'
import {
  type AlertType,
  type EventChange,
  type Incident,
  type IncidentStatus,
  type OrgEvent,
} from './data/organizer'
import { OrganizerLayout, type OrganizerScope } from './layout/OrganizerLayout'
import { AlertPage } from './pages/organizer/AlertPage'
import { CrowdPage } from './pages/organizer/CrowdPage'
import { EventDetailPage } from './pages/organizer/EventDetailPage'
import { EventFormPage } from './pages/organizer/EventFormPage'
import { EventsPage } from './pages/organizer/EventsPage'
import { IncidentDetailPage } from './pages/organizer/IncidentDetailPage'
import { IncidentsPage } from './pages/organizer/IncidentsPage'
import { LivePage } from './pages/organizer/LivePage'
import { MorePage } from './pages/organizer/MorePage'
import { RequestPage } from './pages/organizer/RequestPage'
import { Button, Panel } from './ui/components'

const titles: [string, string][] = [
  ['/organization/live/crowd', 'Lotação e filas'],
  ['/organization/live', 'Ao vivo'],
  ['/organization/incidents', 'Incidentes'],
  ['/organization/alerts', 'Alertas'],
  ['/organization/requests', 'Pedidos'],
  ['/organization/more', 'Mais'],
]

/** How often the times on screen ("há 3 min") are worked out again. */
const CLOCK_MS = 30_000

/** How long to wait before reading an event again after a failed read. */
const RETRY_MS = 5_000

/** Organizer area: the member's events, their live state, alerts, incidents
 * and requests, all from Core. `startedAt` is the time until the clock ticks. */
export function OrganizerApp({
  now: startedAt,
  profile,
  api,
  geocode,
  onSignOut,
}: {
  now: Date
  /** The member's name and their organization's; absent until Core says. */
  profile?: Profile
  api: EventsApi
  geocode: Geocoder
  onSignOut: () => void
}) {
  const [loaded, setLoaded] = useState<OrgEvent[]>()
  const [loadError, setLoadError] = useState(false)
  const [now, setNow] = useState(startedAt)
  /** The current event's incidents; `list` is undefined while they load. */
  const [incidents, setIncidents] = useState<{
    eventId?: string
    list?: Incident[]
    failed?: boolean
  }>({})
  const location = useLocation()
  const navigate = useNavigate()

  useEffect(() => {
    const clock = setInterval(() => setNow(new Date()), CLOCK_MS)
    return () => clearInterval(clock)
  }, [])

  const load = useCallback(async () => {
    try {
      setLoaded(await api.list())
      setLoadError(false)
    } catch {
      setLoadError(true)
    }
  }, [api])

  const loadSurveys = useCallback((eventId: string) => api.surveys(eventId), [api])

  useEffect(() => {
    let current = true
    api.list().then(
      (found) => {
        if (!current) return
        setLoaded(found)
        setLoadError(false)
      },
      () => current && setLoadError(true),
    )
    return () => {
      current = false
    }
  }, [api])

  // Opening an event page makes it the current event of the top bar, and it
  // stays current on the other pages (adjusting state while rendering).
  const eventMatch = useMatch('/organization/events/:id/*')
  const routeEventId = eventMatch?.params.id
  const isEvent = (id?: string): id is string => !!id && !!loaded?.some((e) => e.id === id)
  const [currentId, setCurrentId] = useState<string>()
  const [seenRouteId, setSeenRouteId] = useState<string>()
  if (routeEventId !== seenRouteId && loaded) {
    setSeenRouteId(routeEventId)
    if (isEvent(routeEventId)) setCurrentId(routeEventId)
  }
  const currentEventId = (loaded?.find((e) => e.id === currentId) ?? loaded?.[0])?.id

  const [incidentsAttempt, setIncidentsAttempt] = useState(0)

  useEffect(() => {
    if (!currentEventId) return
    let current = true
    api.incidents(currentEventId).then(
      (list) => current && setIncidents({ eventId: currentEventId, list }),
      () => current && setIncidents({ eventId: currentEventId, failed: true }),
    )
    return () => {
      current = false
    }
  }, [api, currentEventId, incidentsAttempt])

  // While the dashboard is open, each change in Core reads the event again.
  const onDashboard = location.pathname === '/organization/live'
  const [liveSince, setLiveSince] = useState<Date>()
  useEffect(() => {
    if (!onDashboard || !currentEventId) return
    let latest = 0
    let retry: ReturnType<typeof setTimeout> | undefined
    const refresh = async () => {
      clearTimeout(retry)
      const read = ++latest
      try {
        const [events, list] = await Promise.all([api.list(), api.incidents(currentEventId)])
        // A later change is already being read, or the dashboard is closed.
        if (read !== latest) return
        setLoaded(events)
        setIncidents({ eventId: currentEventId, list })
        setLiveSince(new Date())
      } catch {
        if (read !== latest) return
        setLiveSince(undefined)
        retry = setTimeout(() => void refresh(), RETRY_MS)
      }
    }
    const stop = api.watch(currentEventId, {
      onUpdate: () => void refresh(),
      onDisconnected: () => {
        // What is being read may already be old when the stream reopens.
        latest++
        clearTimeout(retry)
        setLiveSince(undefined)
      },
    })
    return () => {
      latest = -1
      clearTimeout(retry)
      stop()
      setLiveSince(undefined)
    }
  }, [api, currentEventId, onDashboard])

  if (!loaded) {
    return (
      <main className="mx-auto max-w-md p-6">
        {loadError ? (
          <div role="alert" className="flex flex-col gap-3">
            <p className="text-sm text-danger">
              Não foi possível carregar os eventos. Verifica a ligação e tenta novamente.
            </p>
            <Button variant="secondary" onClick={() => void load()}>
              Tentar novamente
            </Button>
          </div>
        ) : (
          <p role="status" className="text-sm text-ink-secondary">
            A carregar os eventos…
          </p>
        )}
      </main>
    )
  }

  const events = loaded.map((e) => (e.imageUpdatedAt ? { ...e, image: api.imageUrl(e) } : e))
  const current = events.find((e) => e.id === currentId) ?? events[0]
  const ownIncidents = incidents.eventId === current?.id ? incidents : {}
  const eventIncidents = ownIncidents.list
  const incidentsFailed = !!ownIncidents.failed
  const openIncidents = (eventIncidents ?? []).filter((i) => i.status !== 'resolved').length

  const path = location.pathname
  const onEventPage = isEvent(routeEventId)
  const scope: OrganizerScope =
    path.startsWith('/organization/events') && !onEventPage
      ? { kind: 'organization', title: 'Eventos' }
      : {
          kind: 'event',
          title:
            onEventPage && current
              ? current.name
              : (titles.find(([p]) => path.startsWith(p))?.[1] ?? 'Crowded'),
        }
  const focused =
    path === '/organization/events/new' ||
    path.endsWith('/edit') ||
    path === '/organization/requests'

  const selectEvent = (id: string) => {
    setCurrentId(id)
    if (onEventPage) navigate(path.replace(`/events/${routeEventId}`, `/events/${id}`))
  }

  const keep = (saved: OrgEvent) => {
    setLoaded((all = []) =>
      all.some((e) => e.id === saved.id)
        ? all.map((e) => (e.id === saved.id ? saved : e))
        : [saved, ...all],
    )
    setCurrentId(saved.id)
    return saved
  }

  const create = async (event: OrgEvent) => keep(await api.create(event))
  const correct = async (before: OrgEvent, after: OrgEvent) =>
    keep(await api.correct(before, after))
  const remove = async (eventId: string) => {
    await api.remove(eventId)
    setLoaded((all = []) => all.filter((e) => e.id !== eventId))
    setCurrentId((id) => (id === eventId ? undefined : id))
  }
  /** Uploads or removes the event's image, after the event is saved. */
  const changeImage = async (eventId: string, file: File | null) => {
    if (file) {
      await api.uploadImage(eventId, file)
      // A new time gives the image a new address, so the old one is not shown from the cache.
      const updatedAt = new Date().toISOString()
      setLoaded((all = []) =>
        all.map((e) => (e.id === eventId ? { ...e, imageUpdatedAt: updatedAt } : e)),
      )
    } else {
      await api.removeImage(eventId)
      setLoaded((all = []) =>
        all.map((e) =>
          e.id === eventId ? { ...e, imageUpdatedAt: undefined, image: undefined } : e,
        ),
      )
    }
  }
  /** After an official change, the event as Core has it now. */
  const publishChange = async (event: OrgEvent, change: EventChange) => {
    await api.publishChange(event, change)
    await load()
  }

  /** Publishes the level in Core and keeps it on the event. */
  const publishCrowd = async (event: OrgEvent, level: CrowdLevel, headCount?: number) => {
    const crowd = await api.publishCrowd(event.id, level, headCount)
    setLoaded((all = []) => all.map((e) => (e.id === event.id ? { ...e, crowd } : e)))
  }

  /** Publishes the waiting times in Core and keeps them on the event. */
  const publishQueues = async (event: OrgEvent, waits: QueueWait[]) => {
    const queues = await api.publishQueues(event.id, waits)
    setLoaded((all = []) => all.map((e) => (e.id === event.id ? { ...e, queues } : e)))
  }

  /** Sends the alert in Core and shows it first among the event's alerts. */
  const sendAlert = async (event: OrgEvent, type: AlertType, message: string) => {
    const { recipients, ...alert } = await api.sendAlert(event.id, type, message)
    setLoaded((all = []) =>
      all.map((e) => (e.id === event.id ? { ...e, alerts: [alert, ...(e.alerts ?? [])] } : e)),
    )
    return recipients
  }

  /** Acknowledges or resolves the incident in Core and keeps its new status. */
  const changeIncident = async (incident: Incident, next: Exclude<IncidentStatus, 'open'>) => {
    const status = await api.changeIncidentStatus(incident.id, next)
    setIncidents((all) => ({
      ...all,
      list: all.list?.map((i) => (i.id === incident.id ? { ...i, status } : i)),
    }))
  }
  /** Marks the report as helpful in Core and shows it marked. */
  const markHelpful = async (reportId: string) => {
    await api.markReportHelpful(reportId)
    setIncidents((all) => ({
      ...all,
      list: all.list?.map((i) => ({
        ...i,
        reports: i.reports.map((r) => (r.id === reportId ? { ...r, helpful: true } : r)),
      })),
    }))
  }
  const retryIncidents = () => setIncidentsAttempt((n) => n + 1)
  /** Moves the report to an incident of its own in Core, and loads that new one. */
  const splitReport = async (incidentId: string, reportId: string) => {
    await api.splitIncident(incidentId, [reportId])
    setIncidents((all) => ({
      ...all,
      list: all.list?.map((i) =>
        i.id === incidentId ? { ...i, reports: i.reports.filter((r) => r.id !== reportId) } : i,
      ),
    }))
    retryIncidents()
  }

  /** Pages about the current event need one: without events, O2 explains how
   * to create the first. */
  const forEvent = (page: (event: OrgEvent) => ReactNode) =>
    current ? page(current) : <Navigate to="/organization/events" />

  const organizationName = profile?.organizationName

  return (
    <OrganizerLayout
      profile={profile}
      scope={scope}
      focused={focused}
      events={events}
      currentEvent={current}
      openIncidents={openIncidents}
      now={now}
      onSelectEvent={selectEvent}
      onSignOut={onSignOut}
    >
      <Routes>
        <Route index element={<Navigate to="events" replace />} />
        <Route
          path="events"
          element={<EventsPage events={events} organizationName={organizationName} now={now} />}
        />
        <Route
          path="events/new"
          element={
            <EventFormPage
              organizationName={organizationName}
              events={events}
              geocode={geocode}
              onCreate={create}
              onCorrect={correct}
              onImage={changeImage}
            />
          }
        />
        <Route
          path="events/:id"
          element={
            <EventDetailPage
              events={events}
              now={now}
              geocode={geocode}
              onPublishChange={publishChange}
            />
          }
        />
        <Route
          path="events/:id/edit"
          element={
            // Switching events in the top bar keeps this route: a new key starts
            // the form over, so it never shows or saves the previous event.
            <EventFormPage
              key={routeEventId}
              organizationName={organizationName}
              events={events}
              geocode={geocode}
              onCreate={create}
              onCorrect={correct}
              onImage={changeImage}
              onDelete={remove}
            />
          }
        />
        <Route
          path="live"
          element={forEvent((event) => (
            <LivePage event={event} liveSince={liveSince} incidents={eventIncidents} now={now} />
          ))}
        />
        <Route
          path="live/crowd"
          element={forEvent((event) => (
            <CrowdPage
              key={event.id}
              event={event}
              now={now}
              onPublishLevel={(level, headCount) => publishCrowd(event, level, headCount)}
              onPublishQueues={(waits) => publishQueues(event, waits)}
            />
          ))}
        />
        <Route
          path="incidents"
          element={
            <IncidentsPage
              incidents={eventIncidents}
              failed={incidentsFailed}
              onRetry={retryIncidents}
              now={now}
            />
          }
        />
        <Route
          path="incidents/:id"
          element={
            <IncidentDetailPage
              incidents={eventIncidents}
              failed={incidentsFailed}
              onRetry={retryIncidents}
              now={now}
              onChange={changeIncident}
              onMarkHelpful={markHelpful}
              onSplit={splitReport}
            />
          }
        />
        <Route
          path="alerts"
          element={forEvent((event) => (
            <AlertPage
              key={event.id}
              event={event}
              onDraft={(brief) => api.draftAlert(event.id, brief)}
              onSend={(type, message) => sendAlert(event, type, message)}
            />
          ))}
        />
        <Route
          path="requests"
          element={forEvent((event) => (
            <RequestPage
              key={event.id}
              event={event}
              now={now}
              onLoad={loadSurveys}
              onPublish={(survey) => api.publishSurvey(event.id, survey)}
            />
          ))}
        />
        <Route path="more" element={<MorePage onSignOut={onSignOut} />} />
        <Route
          path="*"
          element={
            <Panel title={scope.title}>
              <p className="text-sm text-ink-secondary">Disponível em breve.</p>
            </Panel>
          }
        />
      </Routes>
    </OrganizerLayout>
  )
}
