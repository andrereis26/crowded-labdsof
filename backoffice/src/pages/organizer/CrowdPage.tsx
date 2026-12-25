import { ChartNoAxesColumn, DoorClosed, Send, Users } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { eventErrorMessage, EventsApiError, type QueueWait } from '../../data/eventsApi'
import {
  ago,
  formatNumber,
  isOutdated,
  suggestedLevel,
  type OrgEvent,
  type PublishedQueue,
} from '../../data/organizer'
import { Button, CrowdMeter, PageHeader, Panel, SuccessBanner, Tag } from '../../ui/components'
import { crowdLevels, type CrowdLevel } from '../../ui/styles'
import { Field, RadioOption, Stepper, TextInput } from '../../ui/forms'

const levels = Object.keys(crowdLevels) as CrowdLevel[]

/** O5 · Atualizar lotação e filas, published in Core. The member may count the
 * people at the venue, which the dashboard compares with its capacity. */
export function CrowdPage({
  event,
  now,
  onPublishLevel,
  onPublishQueues,
}: {
  event: OrgEvent
  now: Date
  onPublishLevel: (level: CrowdLevel, headCount?: number) => Promise<void>
  onPublishQueues: (waits: QueueWait[]) => Promise<void>
}) {
  const [level, setLevel] = useState<CrowdLevel>(event.crowd?.level ?? 'low')
  // Digits only; empty when the people were not counted.
  const [people, setPeople] = useState(String(event.crowd?.headCount ?? ''))
  // Only the points with a time, published or set here, are published.
  const [minutes, setMinutes] = useState<Record<string, number>>(() =>
    Object.fromEntries((event.queues ?? []).map((q) => [q.point, q.minutes])),
  )
  const [message, setMessage] = useState('')
  const [failure, setFailure] = useState('')
  const [queueFailure, setQueueFailure] = useState('')
  const [sending, setSending] = useState(false)
  const [sendingQueues, setSendingQueues] = useState(false)

  const headCount = people === '' ? undefined : Number(people)

  const publishLevel = async () => {
    setSending(true)
    setFailure('')
    setMessage('')
    try {
      await onPublishLevel(level, headCount)
      setMessage(`Lotação publicada: ${crowdLevels[level].label}.`)
    } catch (error) {
      setFailure(eventErrorMessage(error instanceof EventsApiError ? error.code : 'UNKNOWN'))
    } finally {
      setSending(false)
    }
  }

  const waits = event.entrances
    .filter((point) => minutes[point] !== undefined)
    .map((point) => ({ point, minutes: minutes[point] }))

  const publishQueues = async () => {
    setSendingQueues(true)
    setQueueFailure('')
    setMessage('')
    try {
      await onPublishQueues(waits)
      setMessage('Filas publicadas.')
    } catch (error) {
      setQueueFailure(eventErrorMessage(error instanceof EventsApiError ? error.code : 'UNKNOWN'))
    } finally {
      setSendingQueues(false)
    }
  }

  return (
    <div className="flex flex-col gap-4 lg:gap-5">
      <PageHeader title="Lotação e filas" />
      <SuccessBanner>{message}</SuccessBanner>

      <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:gap-6">
        <Panel
          title="Lotação atual"
          titleClassName="text-base"
          className="gap-3.5 lg:w-[520px] lg:shrink-0"
        >
          <div role="radiogroup" aria-label="Lotação atual" className="grid grid-cols-2 gap-2.5">
            {levels.map((l) => (
              <RadioOption
                key={l}
                name="crowd-level"
                value={l}
                checked={level === l}
                onChange={(v) => setLevel(v as CrowdLevel)}
                card
                className="flex-col !items-start !gap-2 !p-3.5"
              >
                <CrowdMeter level={l} />
                <span className="text-base font-semibold">{crowdLevels[l].label}</span>
                <span className="text-xs text-ink-secondary">{crowdLevels[l].hint}</span>
              </RadioOption>
            ))}
          </div>
          <Field
            label="Pessoas no recinto (opcional)"
            help="Mostra a lotação em percentagem da capacidade no teu painel ao vivo."
          >
            {(p) => (
              <TextInput
                {...p}
                icon={Users}
                inputMode="numeric"
                maxLength={7}
                value={people}
                onChange={(e) => setPeople(e.target.value.replace(/\D/g, ''))}
              />
            )}
          </Field>
          {headCount !== undefined && event.capacity > 0 && (
            <p className="flex items-center gap-2 rounded-[10px] bg-success-soft px-3 py-2.5 text-[13px] font-medium text-success">
              <ChartNoAxesColumn size={18} className="shrink-0" aria-hidden />
              Sugestão: {crowdLevels[suggestedLevel(headCount, event.capacity)].label} ·{' '}
              {formatNumber(headCount)} de {formatNumber(event.capacity)} pessoas (
              {Math.round((headCount / event.capacity) * 100)}%)
            </p>
          )}
          <p className="text-xs text-ink-secondary">
            {event.crowd
              ? `Publicado por ${event.crowd.publishedBy} ${ago(event.crowd.publishedAt, now)}`
              : 'Ainda não publicaste a lotação deste evento.'}
          </p>
          {failure && (
            <p role="alert" className="text-sm text-danger">
              {failure}
            </p>
          )}
          <Button size="lg" icon={Send} onClick={() => void publishLevel()} disabled={sending}>
            Publicar lotação
          </Button>
        </Panel>

        <Panel title="Filas por ponto" titleClassName="text-base" className="min-w-0 flex-1 gap-1">
          {event.entrances.length === 0 ? (
            <p className="py-2 text-sm text-ink-secondary">
              Este evento ainda não tem entradas nem pontos de fila.{' '}
              <Link
                to={`/organization/events/${event.id}/edit`}
                className="font-semibold text-ink underline"
              >
                Acrescenta-os ao editar o evento
              </Link>
              .
            </p>
          ) : (
            <>
              <ul>
                {event.entrances.map((point) => (
                  <QueueRow
                    key={point}
                    name={point}
                    published={event.queues?.find((q) => q.point === point)}
                    minutes={minutes[point]}
                    now={now}
                    onChange={(m) => setMinutes((all) => ({ ...all, [point]: m }))}
                  />
                ))}
              </ul>
              {queueFailure && (
                <p role="alert" className="pt-3 text-sm text-danger">
                  {queueFailure}
                </p>
              )}
              <div className="pt-3">
                <Button
                  size="lg"
                  icon={Send}
                  onClick={() => void publishQueues()}
                  disabled={sendingQueues || waits.length === 0}
                  className="max-sm:w-full"
                >
                  Publicar filas
                </Button>
              </div>
            </>
          )}
        </Panel>
      </div>
    </div>
  )
}

function QueueRow({
  name,
  published,
  minutes,
  now,
  onChange,
}: {
  name: string
  published?: PublishedQueue
  minutes?: number
  now: Date
  onChange: (minutes: number) => void
}) {
  return (
    <li className="flex items-center gap-3 border-b border-border py-3">
      <DoorClosed size={20} className="shrink-0" aria-hidden />
      <div className="min-w-0 flex-1">
        <p className="flex flex-wrap items-center gap-1.5 text-[15px] font-semibold">
          {name}
          {published && isOutdated(published.publishedAt, now) && (
            <Tag tone="warning">Desatualizado</Tag>
          )}
        </p>
        <p className="mt-[3px] text-xs text-ink-secondary">
          {published ? `Manual · ${ago(published.publishedAt, now)}` : 'Sem tempo publicado'}
        </p>
      </div>
      <Stepper value={minutes ?? 0} onChange={onChange} label={`espera em ${name}`} />
    </li>
  )
}
