#!/usr/bin/env node
// Plays the participants of a live demonstration through the public API: the demo accounts join
// an event that is taking place, report the same problem from near its venue and confirm each
// other's reports, until the organization's dashboard shows them as one incident.
//
// Usage: node scripts/demo/run-demo.mjs
// Reads .env (scripts/local/setup.sh creates it):
//   DEMO_API_URL   the API to act on, default http://localhost:<HTTP_PORT>/api
//   DEMO_PASSWORD  password of the demo accounts, default crowded-demo
//
// Each run creates one public event of Ribeira Live, open for three hours. Run it only where the
// demo data is loaded, never where there are real participants. Needs Node 22 or later. Exits 1
// when a step fails.

import { readFileSync } from 'node:fs'
import { createInterface } from 'node:readline/promises'
import { parseEnv } from 'node:util'

const ORGANIZER = 'equipa@ribeira-live.test'

const PARTICIPANTS = [
  {
    email: 'ana@crowded.test',
    description: 'A Entrada Sul está cheia, quase não se consegue andar.',
    offset: [0.0004, 0.0002],
  },
  {
    email: 'bruno@crowded.test',
    description: 'Entrada Sul completamente cheia, ninguém avança.',
    offset: [-0.0005, 0.0003],
  },
  {
    email: 'carla@crowded.test',
    description: 'Demasiada gente na Entrada Sul, está tudo parado.',
    offset: [0.0002, -0.0006],
  },
]

const VENUE = {
  name: 'Avenida dos Aliados',
  address: 'Avenida dos Aliados, 4000-064 Porto',
  district: 'Porto',
  latitude: 41.1488,
  longitude: -8.611,
}

// The demo data cannot hold entry codes encrypted with an environment's own key, so its tickets
// have no QR code to show. They are imported again, as their owners would.
const SEEDED_TICKETS = [
  {
    email: 'ana@crowded.test',
    id: '40000000-0000-4000-8000-000000000001',
    file: 'margens-ana.pdf',
    eventCode: 'MARG-2026',
  },
  {
    email: 'ana@crowded.test',
    id: '40000000-0000-4000-8000-000000000002',
    file: 'fado-ana.pdf',
    eventCode: 'FADO-2026',
  },
  {
    email: 'carla@crowded.test',
    id: '40000000-0000-4000-8000-000000000006',
    file: 'margens-carla.pdf',
    eventCode: 'MARG-2026',
  },
]

/** Between two reports, so the audience sees the dashboard change. */
const PAUSE_MS = 3000
const GROUPING_TIMEOUT_MS = 60_000

const MINUTE = 60_000

function readSettings() {
  let env
  try {
    env = parseEnv(readFileSync(new URL('../../.env', import.meta.url), 'utf8'))
  } catch {
    console.error('Error: cannot read .env: run scripts/local/setup.sh first')
    process.exit(1)
  }
  return {
    api: (env.DEMO_API_URL || `http://localhost:${env.HTTP_PORT || 8080}/api`).replace(/\/+$/, ''),
    password: env.DEMO_PASSWORD || 'crowded-demo',
  }
}

const { api, password } = readSettings()

const say = (text) => console.log(text)
const warn = (text) => console.warn(`Warning: ${text}`)
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const nameOf = (email) => email.split('@')[0]

/** Calls the API; `body` is sent as JSON, or as it is when it is a form. */
async function call(token, method, path, body) {
  const form = body instanceof FormData
  let response
  try {
    response = await fetch(`${api}${path}`, {
      method,
      headers: {
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...(body === undefined || form ? {} : { 'Content-Type': 'application/json' }),
      },
      body: body === undefined || form ? body : JSON.stringify(body),
      signal: AbortSignal.timeout(40_000),
    })
  } catch (e) {
    throw new Error(`${method} ${path}: no answer from ${api}`, { cause: e })
  }
  const text = await response.text()
  let json
  try {
    json = text ? JSON.parse(text) : undefined
  } catch {
    json = undefined
  }
  return { ok: response.ok, status: response.status, json }
}

const reasonOf = ({ status, json }) => `HTTP ${status}${json?.code ? ` ${json.code}` : ''}`

/** Calls the API and returns the answer's body; anything but a success ends the demonstration. */
async function must(token, method, path, body) {
  const result = await call(token, method, path, body)
  if (!result.ok) throw new Error(`${method} ${path}: ${reasonOf(result)}`)
  return result.json
}

async function signIn(email) {
  const { accessToken } = await must(undefined, 'POST', '/auth/login', { email, password })
  return accessToken
}

function ticketForm(file) {
  const form = new FormData()
  const pdf = readFileSync(new URL(`tickets/${file}`, import.meta.url))
  form.append('file', new Blob([pdf], { type: 'application/pdf' }), file)
  return form
}

/**
 * Replaces a ticket of the demo data by an import of the same one, so its QR code can be shown.
 * The old one is removed only once the file was accepted and its event still takes tickets.
 */
async function reimportTicket(token, { email, id, file, eventCode }) {
  const { connections } = await must(token, 'GET', '/me/connections')
  const seeded = connections.find((c) => c.connectionId === id)
  if (!seeded) return
  const { name, status, startDateTime } = seeded.event
  if (['CANCELLED', 'ENDED'].includes(status) || new Date(startDateTime) <= new Date()) {
    warn(`${nameOf(email)}'s ticket of "${name}" keeps no QR code: the event is over`)
    return
  }
  const accepted = await call(token, 'POST', '/tickets', ticketForm(file))
  if (!accepted.ok) {
    warn(`${nameOf(email)}'s ticket of "${name}" keeps no QR code: ${reasonOf(accepted)}`)
    return
  }
  await must(token, 'DELETE', `/me/connections/${id}`)
  let imported = accepted.json
  // The event code was read from the file, which led to the connection just removed.
  if (imported.status === 'CONNECTED') {
    imported = await must(token, 'POST', '/tickets', ticketForm(file))
  }
  if (imported.status === 'NEEDS_EVENT_CODE') {
    imported = await must(token, 'POST', `/ticket-imports/${imported.importId}/event-code`, {
      eventCode,
    })
  }
  await must(token, 'GET', `/tickets/${imported.ticketId}/entry-code`)
  say(`  ${nameOf(email)}'s ticket of "${name}" now shows its QR code`)
}

/** An event whose doors are open, where two answers are enough for high confidence. */
async function createEvent(organizer) {
  const now = Date.now()
  const at = (minutes) => new Date(now + minutes * MINUTE).toISOString()
  const accessCode = `DEMO-${now.toString(36).toUpperCase()}`
  const event = await must(organizer, 'POST', '/events', {
    name: 'Concerto de demonstração',
    description: 'Evento criado pelo script de demonstração.',
    type: 'PUBLIC',
    accessCode,
    // Core takes only a start in the future; the event counts as taking place from the doors.
    doorsOpenAt: at(-60),
    startDateTime: at(10),
    endDateTime: at(180),
    venue: VENUE,
    capacity: 15000,
    queuePoints: ['Entrada Sul', 'Entrada Norte'],
    confirmations: {
      categories: ['CROWD_LEVEL'],
      venueRadiusMeters: 500,
      highConfidenceAnswers: 2,
      maxPromptsPerHour: 10,
    },
  })
  return { id: event.id, accessCode }
}

/** Reports the crowd at the entrance, and returns the report's id. */
async function report(eventId, participant) {
  const form = new FormData()
  const content = {
    categoryCode: 'CROWD_LEVEL',
    description: participant.description,
    reportedCrowdLevel: 'FULL',
    location: participant.location,
  }
  form.append('report', new Blob([JSON.stringify(content)], { type: 'application/json' }))
  const { reportId } = await must(participant.token, 'POST', `/events/${eventId}/reports`, form)
  return reportId
}

/** Answers "Yes" for whoever Core asked about the report, and returns how many answered. */
async function confirm(reportId, participants) {
  let answers = 0
  for (const { email, token, location } of participants) {
    const path = `/reports/${reportId}/confirmation`
    const prompt = await call(token, 'GET', path)
    if (prompt.status === 404) continue // not asked: the reporter, or someone asked just before
    if (!prompt.ok) throw new Error(`GET ${path}: ${reasonOf(prompt)}`)
    await must(token, 'PUT', path, { answer: 'YES', location })
    say(`  ${nameOf(email)} confirms it`)
    answers += 1
  }
  return answers
}

/** Waits until every report is in an incident, and returns the one with most of them. */
async function groupedIncident(organizer, eventId, reportIds) {
  const deadline = Date.now() + GROUPING_TIMEOUT_MS
  while (Date.now() < deadline) {
    const incidents = await must(organizer, 'GET', `/events/${eventId}/incidents`)
    const grouped = incidents.flatMap((i) => i.reports.map((r) => r.id))
    if (reportIds.every((id) => grouped.includes(id))) {
      const largest = incidents.reduce((a, b) => (b.reports.length > a.reports.length ? b : a))
      if (largest.reports.length < 2) throw new Error('the reports were not grouped together')
      return largest
    }
    await sleep(1000)
  }
  throw new Error(`the reports are in no incident after ${GROUPING_TIMEOUT_MS / 1000} s`)
}

async function waitForPresenter() {
  if (!process.stdin.isTTY) return
  const prompt = createInterface({ input: process.stdin, output: process.stdout })
  await prompt.question('Open it, then press Enter to send the reports. ')
  prompt.close()
}

async function main() {
  say(`Demonstration on ${api}`)
  const organizer = await signIn(ORGANIZER)
  const participants = []
  for (const { offset, ...person } of PARTICIPANTS) {
    participants.push({
      ...person,
      token: await signIn(person.email),
      location: {
        latitude: VENUE.latitude + offset[0],
        longitude: VENUE.longitude + offset[1],
      },
    })
  }

  say('Tickets')
  for (const ticket of SEEDED_TICKETS) {
    await reimportTicket(participants.find((p) => p.email === ticket.email).token, ticket)
  }

  say('Event')
  const event = await createEvent(organizer)
  for (const { token } of participants) {
    await must(token, 'POST', '/connections', { accessCode: event.accessCode })
  }
  say(`  "Concerto de demonstração" is open; access code ${event.accessCode}`)
  if (api.endsWith('/api')) {
    const backoffice = `${api.slice(0, -'/api'.length)}/backoffice/organization`
    say(`  ${backoffice}/events/${event.id}, then its live dashboard, as ${ORGANIZER}`)
  }
  await waitForPresenter()

  // Only participants who share their location are asked to confirm. Those who had not are put
  // back as they were, so the app still asks them.
  const consentGiven = []
  try {
    for (const { token } of participants) {
      const { locationConsentGranted } = await must(token, 'GET', '/me')
      if (locationConsentGranted) continue
      await must(token, 'PUT', '/me/location-consent', { granted: true })
      // An account that was never asked cannot go back to that: it stays granted.
      if (locationConsentGranted === false) consentGiven.push(token)
    }

    say('Reports')
    const reportIds = []
    let answers = 0
    for (const participant of participants) {
      if (reportIds.length > 0) await sleep(PAUSE_MS)
      const reportId = await report(event.id, participant)
      reportIds.push(reportId)
      say(`  ${nameOf(participant.email)} reports: ${participant.description}`)
      answers += await confirm(reportId, participants)
    }
    if (answers === 0) throw new Error('nobody was asked to confirm a report')

    say('Incident')
    const incident = await groupedIncident(organizer, event.id, reportIds)
    say(`  "${incident.summary}": ${incident.reports.length} reports, ${answers} confirmations`)
    for (const { confidenceLevel, description } of incident.reports) {
      say(`  ${confidenceLevel} confidence: ${description}`)
    }
  } finally {
    for (const token of consentGiven) {
      await must(token, 'PUT', '/me/location-consent', { granted: false })
    }
  }
}

try {
  await main()
} catch (e) {
  const cause = e.cause?.cause?.message ?? e.cause?.message
  console.error(`Error: ${e.message}${cause ? ` (${cause})` : ''}`)
  process.exitCode = 1
}
