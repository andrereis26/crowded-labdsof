import { EventsApiError, type EventsApi, type EventWatcher } from '../data/eventsApi'
import type { Geocoder } from '../data/geocoding'
import {
  alertTypes,
  applyChange,
  demoEvents,
  demoIncidents,
  slug,
  type Incident,
  type OrgEvent,
  type Survey,
} from '../data/organizer'

/** {@link EventsApi} in memory, seeded with the demo events, for the pages'
 * tests. `refuse` makes the next call fail with that code, as Core would. */
export function fakeEventsApi(events: OrgEvent[] = demoEvents()) {
  let stored = events
  let incidents = demoIncidents(new Date())
  let surveys: (Survey & { eventId: string })[] = []
  const images = new Map<string, Blob>()
  const watchers = new Set<EventWatcher>()
  const fake = {
    refuse: undefined as string | undefined,
    calls: [] as string[],
    get events() {
      return stored
    },
    get images() {
      return images
    },
    get incidents() {
      return incidents
    },
    get surveys() {
      return surveys
    },
    set surveys(list) {
      surveys = list
    },
    /** Who follows an event live now. */
    watchers,
    /** Changes what Core has, as another member or a participant would, and
     * tells who is watching. */
    change(next: { events?: OrgEvent[]; incidents?: Incident[] }) {
      stored = next.events ?? stored
      incidents = next.incidents ?? incidents
      for (const watcher of watchers) watcher.onUpdate()
    },
  }
  const check = (call: string) => {
    fake.calls.push(call)
    const code = fake.refuse
    fake.refuse = undefined
    if (code) throw new EventsApiError(code)
  }
  const api: EventsApi = {
    async list() {
      check('list')
      return stored
    },
    async create(event) {
      check('create')
      const created: OrgEvent = {
        ...event,
        id: slug(event.name) || 'evento',
        name: event.name.trim(),
        code: event.code.trim().toUpperCase(),
        status: 'published',
      }
      stored = [created, ...stored]
      return created
    },
    async correct(before, after) {
      check('correct')
      const corrected = { ...after, name: after.name.trim(), code: after.code.toUpperCase() }
      stored = stored.map((e) => (e.id === before.id ? corrected : e))
      return corrected
    },
    async remove(eventId) {
      check('remove')
      stored = stored.filter((e) => e.id !== eventId)
    },
    async publishChange(event, change) {
      check('publishChange')
      stored = stored.map((e) => (e.id === event.id ? applyChange(e, change) : e))
    },
    watch(_eventId, watcher) {
      watchers.add(watcher)
      watcher.onUpdate()
      return () => watchers.delete(watcher)
    },
    async publishCrowd(eventId, level, headCount) {
      check('publishCrowd')
      const crowd = { level, headCount, publishedBy: 'Ribeira Live', publishedAt: new Date() }
      stored = stored.map((e) => (e.id === eventId ? { ...e, crowd } : e))
      return crowd
    },
    async publishQueues(eventId, waits) {
      check('publishQueues')
      const event = stored.find((e) => e.id === eventId)
      const published = new Map((event?.queues ?? []).map((q) => [q.point, q]))
      for (const w of waits) {
        published.set(w.point, { ...w, publishedBy: 'Ribeira Live', publishedAt: new Date() })
      }
      const queues = (event?.entrances ?? []).flatMap((p) => published.get(p) ?? [])
      stored = stored.map((e) => (e.id === eventId ? { ...e, queues } : e))
      return queues
    },
    async sendAlert(eventId, type, message) {
      check('sendAlert')
      const alert = {
        id: `alerta-${fake.calls.length}`,
        type,
        severity: alertTypes[type].severity,
        message,
        sentAt: new Date(),
      }
      stored = stored.map((e) =>
        e.id === eventId ? { ...e, alerts: [alert, ...(e.alerts ?? [])] } : e,
      )
      return { ...alert, recipients: stored.find((e) => e.id === eventId)?.connected ?? 0 }
    },
    async draftAlert(eventId, brief) {
      check('draftAlert')
      const event = stored.find((e) => e.id === eventId)
      return {
        message: `Rascunho: ${brief}`,
        facts: { crowd: event?.crowd, queues: event?.queues ?? [], openIncidents: [] },
      }
    },
    async surveys(eventId) {
      check('surveys')
      return surveys.filter((s) => s.eventId === eventId)
    },
    async publishSurvey(eventId, survey) {
      check('publishSurvey')
      const published = {
        ...survey,
        eventId,
        id: `pedido-${fake.calls.length}`,
        publishedAt: new Date(),
        open: true,
        results: { responses: 0, counts: survey.options.map(() => 0), ideas: [] },
      }
      surveys = [published, ...surveys]
      return published
    },
    imageUrl(event) {
      return `/api/events/${event.id}/image?v=${event.imageUpdatedAt ?? ''}`
    },
    async uploadImage(eventId, file) {
      check('uploadImage')
      images.set(eventId, file)
      stored = stored.map((e) =>
        e.id === eventId ? { ...e, imageUpdatedAt: new Date().toISOString() } : e,
      )
    },
    async removeImage(eventId) {
      check('removeImage')
      images.delete(eventId)
      stored = stored.map((e) => (e.id === eventId ? { ...e, imageUpdatedAt: undefined } : e))
    },
    async incidents(eventId) {
      check('incidents')
      return incidents.filter((i) => i.eventId === eventId)
    },
    async markReportHelpful(reportId) {
      check('markReportHelpful')
      incidents = incidents.map((i) => ({
        ...i,
        reports: i.reports.map((r) => (r.id === reportId ? { ...r, helpful: true } : r)),
      }))
    },
    async changeIncidentStatus(incidentId, status) {
      check('changeIncidentStatus')
      incidents = incidents.map((i) => (i.id === incidentId ? { ...i, status } : i))
      return status
    },
    async splitIncident(incidentId, reportIds) {
      check('splitIncident')
      incidents = incidents.flatMap((i) => {
        if (i.id !== incidentId) return [i]
        const moved = i.reports.filter((r) => reportIds.includes(r.id))
        return [
          { ...i, id: `${i.id}-split`, title: 'Fila: Porta C', aiSummary: false, reports: moved },
          { ...i, reports: i.reports.filter((r) => !reportIds.includes(r.id)) },
        ]
      })
    },
  }
  return Object.assign(fake, { api })
}

/** Finds every address that names a street, at a fixed place in Porto. */
export const fakeGeocoder: Geocoder = async (address) =>
  /rua|avenida|estrada|praça/i.test(address) ? { latitude: 41.1496, longitude: -8.611 } : undefined
