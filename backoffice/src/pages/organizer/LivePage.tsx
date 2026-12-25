import { Bell, DoorClosed, Megaphone, Pencil, TriangleAlert, Users } from 'lucide-react'
import { Link } from 'react-router'
import {
  ago,
  connected,
  formatNumber,
  formatTime,
  incidentStatusTag,
  isOutdated,
  occupancy,
  reportsLabel,
  type Incident,
  type OrgEvent,
  type PublishedQueue,
} from '../../data/organizer'
import {
  ButtonLink,
  ConfidenceBadge,
  CrowdMeter,
  IconTile,
  LiveDot,
  PageHeader,
  Panel,
  ProgressBar,
  StatCard,
  Tag,
  TextLink,
} from '../../ui/components'
import { crowdLevels } from '../../ui/styles'
import { categoryIcon, categoryTile } from '../../ui/categories'
import { SentAlerts } from './AlertPage'

/** Wait time that fills a queue bar. */
const FULL_QUEUE_MINUTES = 40

/** O7 · Dashboard ao vivo: what Core has about the event now. */
export function LivePage({
  event,
  liveSince,
  incidents,
  now,
}: {
  event: OrgEvent
  /** When the data was last read; undefined while the live connection is down. */
  liveSince?: Date
  /** Undefined until they load. */
  incidents?: Incident[]
  now: Date
}) {
  const actions = (
    <>
      <ButtonLink to="/organization/live/crowd" variant="secondary" icon={Pencil}>
        <span className="max-sm:hidden">Atualizar lotação e filas</span>
        <span className="sm:hidden">Lotação e filas</span>
      </ButtonLink>
      <ButtonLink to="/organization/alerts" icon={Megaphone}>
        Enviar alerta
      </ButtonLink>
    </>
  )

  const open = incidents?.filter((i) => i.status !== 'resolved')
  const unacknowledged = open?.filter((i) => i.status === 'open').length
  const queues = event.queues ?? []
  const longest = queues.reduce<PublishedQueue | undefined>(
    (max, q) => (q.minutes > (max?.minutes ?? 0) ? q : max),
    undefined,
  )
  const recent = [...(incidents ?? [])].sort(
    (a, b) => b.createdAt.getTime() - a.createdAt.getTime(),
  )

  return (
    <div className="flex flex-col gap-4 lg:gap-5">
      <PageHeader
        title="Ao vivo"
        description={
          liveSince ? (
            <span className="inline-flex items-center gap-2">
              <LiveDot />
              Em direto · atualizado às {formatTime(liveSince)}
            </span>
          ) : (
            <span role="status">A ligar às atualizações em direto…</span>
          )
        }
        actions={<div className="flex gap-2.5 max-sm:hidden">{actions}</div>}
      />

      <div className="grid grid-cols-2 gap-2.5 lg:grid-cols-4 lg:gap-4">
        <CrowdCard event={event} now={now} />
        <StatCard
          icon={DoorClosed}
          label="Fila mais longa"
          value={longest ? `${longest.point} · ${longest.minutes}\u00a0min` : '—'}
          note={longest && isOutdated(longest.publishedAt, now) ? 'Desatualizado' : undefined}
          noteClassName="font-medium text-warning"
        />
        <StatCard
          icon={TriangleAlert}
          iconClassName="text-danger"
          label="Incidentes abertos"
          value={open ? open.length : '—'}
          note={
            open &&
            (unacknowledged
              ? `${unacknowledged} por reconhecer`
              : open.length > 0
                ? 'Todos reconhecidos'
                : undefined)
          }
          noteClassName={unacknowledged ? 'font-medium text-danger' : 'text-ink-secondary'}
        />
        <StatCard icon={Bell} label="Pessoas ligadas" value={formatNumber(connected(event))} />
      </div>

      <div className="grid grid-cols-2 gap-2.5 sm:hidden">{actions}</div>

      <div className="flex flex-col gap-4 max-lg:order-last lg:flex-row lg:items-start">
        <Panel
          title="Alertas enviados"
          titleClassName="text-base"
          className="min-w-0 flex-1 gap-1"
          action={<TextLink to="/organization/alerts">Enviar alerta</TextLink>}
        >
          <SentAlerts alerts={event.alerts ?? []} />
        </Panel>
        <Panel
          title="Filas por ponto"
          titleClassName="text-base"
          className="gap-3.5 max-lg:hidden lg:w-[400px] lg:shrink-0"
          action={<TextLink to="/organization/live/crowd">Editar</TextLink>}
        >
          {queues.length === 0 && (
            <p className="text-sm text-ink-secondary">Ainda não publicaste tempos de espera.</p>
          )}
          {queues.map((q) => (
            <QueueBar key={q.point} queue={q} stale={isOutdated(q.publishedAt, now)} />
          ))}
        </Panel>
      </div>

      <Panel
        title="Incidentes recentes"
        titleClassName="text-base"
        className="gap-0.5"
        action={
          <TextLink to="/organization/incidents">
            Ver todos{open ? ` (${open.length})` : ''}
          </TextLink>
        }
      >
        {incidents?.length === 0 && (
          <p className="py-2 text-sm text-ink-secondary">Ainda não há incidentes.</p>
        )}
        <ul>
          {recent.slice(0, 3).map((i) => (
            <IncidentRow key={i.id} incident={i} now={now} />
          ))}
        </ul>
      </Panel>
    </div>
  )
}

/** The crowd level in words, next to how full the venue is when the people
 * were counted; its meter only repeats the word. */
function CrowdCard({ event, now }: { event: OrgEvent; now: Date }) {
  const { crowd, capacity } = event
  const ratio = occupancy(event)
  if (!crowd) {
    return <StatCard icon={Users} label="Lotação" value="—" note="Ainda por publicar" />
  }
  const people = crowd.headCount
  const reference = !capacity
    ? 'Sem capacidade definida'
    : people === undefined
      ? `Capacidade: ${formatNumber(capacity)}`
      : `${formatNumber(people)} de ${formatNumber(capacity)}`
  return (
    <StatCard
      icon={Users}
      label="Lotação"
      value={crowdLevels[crowd.level].label + (ratio === undefined ? '' : ` · ${ratio}%`)}
      note={
        <>
          {reference}
          {isOutdated(crowd.publishedAt, now) && (
            <span className="font-medium text-warning"> · Desatualizado</span>
          )}
        </>
      }
    >
      <CrowdMeter level={crowd.level} stretch />
    </StatCard>
  )
}

function QueueBar({ queue: q, stale }: { queue: PublishedQueue; stale: boolean }) {
  const long = q.minutes >= FULL_QUEUE_MINUTES / 2
  const color = stale ? 'bg-muted-bar' : long ? 'bg-crowd-moderate' : 'bg-crowd-low'
  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex items-center justify-between gap-2">
        <p className="flex items-center gap-1.5 text-sm font-medium">
          {q.point}
          {stale && <Tag tone="warning">Desatualizado</Tag>}
        </p>
        <p className="text-sm font-semibold">~{q.minutes} min</p>
      </div>
      <ProgressBar value={q.minutes / FULL_QUEUE_MINUTES} className={color} />
    </div>
  )
}

export function IncidentRow({
  incident: i,
  now,
  note,
}: {
  incident: Incident
  now: Date
  note?: string
}) {
  const tag = incidentStatusTag[i.status]
  return (
    <li className="border-b border-border last:border-b-0">
      <Link
        to={`/organization/incidents/${i.id}`}
        className="flex items-center gap-3 py-3 hover:opacity-80"
      >
        <IconTile icon={categoryIcon[i.category]} className={categoryTile[i.category]} />
        <div className="min-w-0 flex-1">
          <p className="text-sm font-semibold">{i.title}</p>
          <div className="mt-[3px] flex flex-wrap items-center gap-1.5 text-xs text-ink-secondary">
            {note ?? `${reportsLabel(i.reports.length)} · ${ago(i.createdAt, now)}`}
            {i.confidence && <ConfidenceBadge level={i.confidence} />}
          </div>
        </div>
        <Tag tone={tag.tone}>{tag.label}</Tag>
      </Link>
    </li>
  )
}
