// Load test of the principal journeys: participants who sign in, join an event,
// follow it and report, while its organization publishes and others import tickets.
// It fails when a target is missed. Settings and results are in README.md.
import http from 'k6/http'
import { check, fail, sleep } from 'k6'

const api = __ENV.API_URL
const users = Number(__ENV.USERS)
const hold = Number(__ENV.HOLD)
const ramp = 15
const organizerAccount = { email: 'equipa@ribeira-live.test', password: __ENV.DEMO_PASSWORD }

const venue = { latitude: 41.17, longitude: -8.678 }
const ticketPdf = open('./data/ticket.pdf', 'b')
const ticketPicture = open('./data/ticket.png', 'b')

/** What each journey asks for, so the summary has one line per request. */
const requests = {
  'Sign in': ['POST /auth/login', 'GET /me'],
  'Connect to an event': ['POST /connections', 'GET /me/connections'],
  'Get notified of changes': [
    'GET /notifications',
    'POST /notifications/{id}/read',
    'GET /events/{id}/changes',
  ],
  'Check conditions and decide': [
    'GET /events/{id}',
    'GET /events/{id}/surveys',
    'POST /events/{id}/reports',
  ],
  'Manage the event on the day': [
    'PUT /events/{id}/crowd',
    'PUT /events/{id}/queues',
    'POST /events/{id}/alerts',
    'POST /events/{id}/changes',
    'GET /events/{id}/incidents',
  ],
}
const imports = ['POST /tickets (PDF)', 'POST /tickets (picture)']

// 95% of requests within 2 seconds, and of ticket imports within 30.
const thresholds = {
  'http_req_duration{kind:page}': ['p(95)<2000'],
  'http_req_duration{kind:import}': ['p(95)<30000'],
  'http_req_failed{kind:page}': ['rate<0.01'],
  'http_req_failed{kind:import}': ['rate<0.01'],
  checks: ['rate>0.99'],
}
for (const name of Object.values(requests).flat()) {
  thresholds[`http_req_duration{name:${name}}`] = ['p(95)<2000']
}
for (const name of imports) thresholds[`http_req_duration{name:${name}}`] = ['p(95)<30000']

export const options = {
  thresholds,
  setupTimeout: '3m',
  summaryTrendStats: ['count', 'med', 'p(95)', 'max'],
  scenarios: {
    participants: {
      executor: 'ramping-vus',
      exec: 'participant',
      startVUs: 0,
      stages: [
        { duration: `${ramp}s`, target: users },
        { duration: `${hold}s`, target: users },
      ],
      gracefulRampDown: '10s',
    },
    // The live streams every open app keeps: the event page's and the notifications'.
    streams: {
      executor: 'per-vu-iterations',
      exec: 'streams',
      vus: users,
      iterations: 1,
      maxDuration: `${ramp + hold + 15}s`,
    },
    organizer: {
      executor: 'constant-vus',
      exec: 'organizer',
      vus: 1,
      duration: `${ramp + hold}s`,
    },
    // Few at a time, as people import tickets days before the event.
    imports: {
      executor: 'constant-arrival-rate',
      exec: 'importTicket',
      rate: 10,
      timeUnit: '1m',
      duration: `${ramp + hold}s`,
      preAllocatedVUs: 5,
      maxVUs: 20,
    },
  },
}

/** Each participant's own address: the API limits requests and sign-ins by address.
 * 198.18.0.0/15 is reserved for load tests. */
const addressOf = (n) => `198.18.${Math.floor(n / 250)}.${(n % 250) + 1}`

function params(name, { token, address, kind = 'page', json = true, ...rest } = {}) {
  return {
    ...rest,
    headers: {
      'X-Forwarded-For': address,
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(json ? { 'Content-Type': 'application/json' } : {}),
    },
    tags: { name, kind },
  }
}

function send(method, path, body, name, options) {
  const payload = options.json === false ? body : body && JSON.stringify(body)
  const response = http.request(method, `${api}${path}`, payload, params(name, options))
  const ok = check(response, { 'answered 2xx': (r) => r.status >= 200 && r.status < 300 })
  if (!ok) console.error(`${name}: HTTP ${response.status} ${String(response.body).slice(0, 200)}`)
  return response
}

const account = (n) => ({
  email: `load-${String(n).padStart(4, '0')}@crowded.test`,
  password: 'Carga-de-teste-1', // ggignore: accounts of the local stack only
})

function signIn(credentials, address, kind = 'page') {
  const response = send('POST', '/auth/login', credentials, 'POST /auth/login', { address, kind })
  if (response.status !== 200) fail('cannot sign in')
  return response.json('accessToken')
}

/** Creates the event and the accounts, which stay for the next run. */
export function setup() {
  const address = addressOf(0)
  const token = signIn(organizerAccount, address, 'setup')
  const now = Date.now()
  const accessCode = `CARGA-${now.toString(36).toUpperCase()}`
  const event = send(
    'POST',
    '/events',
    {
      name: 'Teste de carga',
      description: 'Criado pelo teste de carga.',
      type: 'PUBLIC',
      accessCode,
      startDateTime: new Date(now + 24 * 3600 * 1000).toISOString(),
      endDateTime: new Date(now + 30 * 3600 * 1000).toISOString(),
      venue: { name: 'Parque da Cidade', address: 'Porto', district: 'Porto', ...venue },
      capacity: 5000,
      queuePoints: ['Porta A', 'Bar principal'],
    },
    'setup',
    { token, address, kind: 'setup' },
  ).json()

  const tokens = []
  for (let n = 1; n <= users; n += 1) {
    http.post(
      `${api}/auth/register`,
      JSON.stringify(account(n)),
      params('setup', {
        address: addressOf(n),
        kind: 'setup',
        responseCallback: http.expectedStatuses({ min: 200, max: 299 }, 409),
      }),
    )
    const participant = signIn(account(n), addressOf(n), 'setup')
    send('POST', '/connections', { accessCode }, 'setup', {
      token: participant,
      address: addressOf(n),
      kind: 'setup',
    })
    tokens.push(participant)
  }
  return { eventId: event.id, accessCode, organizer: token, tokens }
}

let session

/** Signs in and joins the event once, then keeps coming back to it as a person would. */
export function participant({ eventId, accessCode }) {
  const n = ((__VU - 1) % users) + 1
  const address = addressOf(n)
  const first = !session
  if (first) {
    session = signIn(account(n), address)
    send('GET', '/me', null, 'GET /me', { token: session, address })
    send('POST', '/connections', { accessCode }, 'POST /connections', { token: session, address })
  }
  const as = { token: session, address }
  send('GET', '/me/connections', null, 'GET /me/connections', as)
  send('GET', '/notifications', null, 'GET /notifications', as)
  sleep(1 + Math.random() * 2)

  send('GET', `/events/${eventId}`, null, 'GET /events/{id}', as)
  send('GET', `/events/${eventId}/surveys`, null, 'GET /events/{id}/surveys', as)
  sleep(2 + Math.random() * 3)

  if (first) {
    const report = {
      categoryCode: 'QUEUE_LENGTH',
      reportedQueuePoint: 'Porta A',
      reportedWaitMinutes: 10 + (n % 20),
      location: venue,
    }
    send(
      'POST',
      `/events/${eventId}/reports`,
      { report: http.file(JSON.stringify(report), 'report.json', 'application/json') },
      'POST /events/{id}/reports',
      { ...as, json: false },
    )
  }
  const { notifications } = send('GET', '/notifications', null, 'GET /notifications', as).json()
  const unread = notifications.find((notification) => !notification.readAt)
  if (unread) {
    send('POST', `/notifications/${unread.id}/read`, null, 'POST /notifications/{id}/read', as)
    send('GET', `/events/${eventId}/changes`, null, 'GET /events/{id}/changes', as)
  }
  sleep(2 + Math.random() * 3)
}

/** Holds a participant's two live streams open until the test ends, when k6 cuts them. */
export function streams({ eventId, tokens }) {
  const n = __VU % users
  const stream = (path) => ({
    method: 'GET',
    url: `${api}${path}`,
    params: params('live stream', {
      token: tokens[n],
      address: addressOf(n + 1),
      kind: 'stream',
      timeout: `${ramp + hold}s`,
      responseType: 'none',
    }),
  })
  http.batch([stream(`/events/${eventId}/live`), stream('/notifications/stream')])
}

let round = 0

/** The organization on the day: on-site information all the time, an alert and a change. */
export function organizer({ eventId, organizer: token }) {
  const as = { token, address: addressOf(0) }
  const event = `/events/${eventId}`
  const level = ['LOW', 'MODERATE', 'HIGH'][round % 3]
  send('PUT', `${event}/crowd`, { level }, 'PUT /events/{id}/crowd', as)
  send(
    'PUT',
    `${event}/queues`,
    { queues: [{ pointName: 'Porta A', waitMinutes: 10 + round }] },
    'PUT /events/{id}/queues',
    as,
  )
  send('GET', event, null, 'GET /events/{id}', as)
  send('GET', `${event}/incidents`, null, 'GET /events/{id}/incidents', as)
  if (round % 4 === 1) {
    const alert = { type: 'OTHER', message: `Aviso de teste ${round}.` }
    send('POST', `${event}/alerts`, alert, 'POST /events/{id}/alerts', as)
  }
  if (round % 4 === 2) {
    const start = new Date(Date.now() + (25 + round / 10) * 3600 * 1000).toISOString()
    const change = { type: 'TIME_CHANGE', newValue: { startDateTime: start }, message: 'Teste.' }
    send('POST', `${event}/changes`, change, 'POST /events/{id}/changes', as)
  }
  round += 1
  sleep(8)
}

/** Imports a ticket as a PDF or a picture, up to where the event code is asked for. */
export function importTicket({ tokens }) {
  const n = Math.floor(Math.random() * users)
  const pdf = Math.random() < 0.5
  const file = pdf
    ? http.file(ticketPdf, 'ticket.pdf', 'application/pdf')
    : http.file(ticketPicture, 'ticket.png', 'image/png')
  send('POST', '/tickets', { file }, imports[pdf ? 0 : 1], {
    token: tokens[n],
    address: addressOf(n + 1),
    kind: 'import',
    json: false,
    timeout: '60s',
  })
}

/** Cancels the test event, so nobody finds it open later. */
export function teardown({ eventId, organizer: token }) {
  send(
    'POST',
    `/events/${eventId}/changes`,
    { type: 'CANCELLATION', ticketStillValid: false, message: 'Fim do teste de carga.' },
    'teardown',
    { token, address: addressOf(0), kind: 'setup' },
  )
}

/** The results as Markdown, ready for README.md. */
export function handleSummary({ metrics }) {
  const seconds = (ms) => `${(ms / 1000).toFixed(2)} s`
  const row = (journey, name, metric, target) => {
    if (!metric || !metric.values.count) return `| ${journey} | \`${name}\` | 0 | – | – | – | not run |`
    const { count, med, max } = metric.values
    const p95 = metric.values['p(95)']
    const result = p95 < target * 1000 ? 'met' : '**missed**'
    return `| ${journey} | \`${name}\` | ${count} | ${seconds(med)} | ${seconds(p95)} | ${seconds(max)} | ${result} |`
  }
  const duration = (selector) => metrics[`http_req_duration{${selector}}`]
  const failed = (kind) => (metrics[`http_req_failed{kind:${kind}}`].values.rate * 100).toFixed(2)
  const lines = [
    `${users} participants at the same time for ${hold} s, after a ${ramp} s ramp.`,
    `Failed: ${failed('page')}% of requests, ${failed('import')}% of ticket imports.`,
    '',
    '| Journey | Request | Count | Median | p95 | Max | Target |',
    '|---|---|---|---|---|---|---|',
    row('**All**', 'all but ticket imports', duration('kind:page'), 2),
    ...Object.entries(requests).flatMap(([journey, names]) =>
      names.map((name) => row(journey, name, duration(`name:${name}`), 2)),
    ),
    ...imports.map((name) => row('Connect to an event', name, duration(`name:${name}`), 30)),
  ]
  const missed = Object.entries(metrics).flatMap(([name, metric]) =>
    Object.entries(metric.thresholds ?? {})
      .filter(([, { ok }]) => !ok)
      .map(([target]) => `- ${name}: ${target}`),
  )
  if (missed.length) lines.push('', 'Missed:', ...missed)
  return { stdout: `${lines.join('\n')}\n` }
}
