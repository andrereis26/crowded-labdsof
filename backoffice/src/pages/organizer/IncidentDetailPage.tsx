import {
  Award,
  Check,
  ChevronLeft,
  CircleCheck,
  CornerDownRight,
  Megaphone,
  Pencil,
} from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { eventErrorMessage, EventsApiError } from '../../data/eventsApi'
import {
  ago,
  categories,
  formatTime,
  incidentStatusTag,
  type Incident,
  type IncidentStatus,
} from '../../data/organizer'
import {
  AiTag,
  Breadcrumb,
  Button,
  ButtonLink,
  ConfidenceBadge,
  IconTile,
  Panel,
  SuccessBanner,
  Tag,
} from '../../ui/components'
import { categoryIcon, categoryTile } from '../../ui/categories'

const SHOWN_REPORTS = 4

const done: Record<Exclude<IncidentStatus, 'open'>, string> = {
  'in-progress': 'Incidente reconhecido.',
  resolved: 'Incidente resolvido.',
}

/** O9 · Detalhe do incidente. `incidents` is undefined while they load. */
export function IncidentDetailPage({
  incidents,
  failed,
  onRetry,
  now,
  onChange,
  onMarkHelpful,
  onSplit,
}: {
  incidents?: Incident[]
  failed: boolean
  onRetry: () => void
  now: Date
  onChange: (incident: Incident, status: Exclude<IncidentStatus, 'open'>) => Promise<void>
  onMarkHelpful: (reportId: string) => Promise<void>
  onSplit: (incidentId: string, reportId: string) => Promise<void>
}) {
  const { id } = useParams()
  const [showAll, setShowAll] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [marking, setMarking] = useState<string>()
  const incident = incidents?.find((i) => i.id === id)

  if (failed) {
    return (
      <div role="alert" className="flex flex-col items-start gap-3">
        <p className="text-sm text-danger">
          Não foi possível carregar os incidentes. Verifica a ligação e tenta novamente.
        </p>
        <Button variant="secondary" onClick={onRetry}>
          Tentar novamente
        </Button>
      </div>
    )
  }
  if (!incidents) {
    return (
      <p role="status" className="text-sm text-ink-secondary">
        A carregar o incidente…
      </p>
    )
  }
  if (!incident) {
    return (
      <p className="text-sm text-ink-secondary">
        Não encontrámos este incidente.{' '}
        <Link to="/organization/incidents" className="font-semibold text-primary">
          Voltar aos incidentes
        </Link>
      </p>
    )
  }

  const i = incident
  const tag = incidentStatusTag[i.status]
  const resolved = i.status === 'resolved'
  const acknowledged = i.status !== 'open'
  const change = async (status: Exclude<IncidentStatus, 'open'>) => {
    setBusy(true)
    setError('')
    setMessage('')
    try {
      await onChange(i, status)
      setMessage(`${done[status]} Quem o reportou e quer atualizações vai ser notificado.`)
    } catch (e) {
      setError(eventErrorMessage(e instanceof EventsApiError ? e.code : 'UNKNOWN'))
    } finally {
      setBusy(false)
    }
  }
  const markHelpful = async (reportId: string) => {
    setMarking(reportId)
    setError('')
    setMessage('')
    try {
      await onMarkHelpful(reportId)
      setMessage(
        'Reporte marcado como útil. Quem o enviou vai saber o impacto, se tiver os reconhecimentos ligados.',
      )
    } catch (e) {
      setError(eventErrorMessage(e instanceof EventsApiError ? e.code : 'UNKNOWN'))
    } finally {
      setMarking(undefined)
    }
  }
  const split = async (reportId: string) => {
    setBusy(true)
    setError('')
    setMessage('')
    try {
      await onSplit(i.id, reportId)
      setMessage('Reporte removido do grupo. Tem agora um incidente próprio.')
    } catch (e) {
      setError(eventErrorMessage(e instanceof EventsApiError ? e.code : 'UNKNOWN'))
    } finally {
      setBusy(false)
    }
  }
  const queueName = /Porta \w/.exec(i.title)?.[0]
  const reports = showAll ? i.reports : i.reports.slice(0, SHOWN_REPORTS)

  return (
    <div className="flex flex-col gap-4 lg:gap-[18px]">
      <Link
        to="/organization/incidents"
        className="-ml-1.5 flex items-center text-[17px] text-primary lg:hidden"
      >
        <ChevronLeft size={26} aria-hidden />
        Incidentes
      </Link>
      <div className="max-lg:hidden">
        <Breadcrumb
          items={[{ label: 'Incidentes', to: '/organization/incidents' }, { label: i.title }]}
        />
      </div>

      <div className="flex flex-wrap items-center gap-3.5">
        <span className="max-lg:hidden">
          <IconTile
            icon={categoryIcon[i.category]}
            className={`${categoryTile[i.category]} rounded-xl !p-2.5`}
            size={24}
          />
        </span>
        <div className="min-w-0 flex-1">
          <h2 className="text-[26px] leading-tight font-bold tracking-[-0.26px]">{i.title}</h2>
          <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
            <Tag tone={tag.tone}>{tag.label}</Tag>
            <Tag>{categories[i.category].label}</Tag>
            {i.aiSummary && <AiTag>Gerado por IA</AiTag>}
            {i.confidence && <ConfidenceBadge level={i.confidence} />}
            <span className="text-xs text-ink-secondary">Aberto {ago(i.createdAt, now)}</span>
          </div>
        </div>
        {!resolved && (
          <div className="flex gap-2.5 max-lg:order-last max-lg:w-full">
            <Button
              variant="secondary"
              icon={Check}
              disabled={acknowledged || busy}
              onClick={() => void change('in-progress')}
              className="max-lg:flex-1"
            >
              {acknowledged ? 'Reconhecido' : 'Reconhecer'}
            </Button>
            <Button
              variant="approve"
              icon={CircleCheck}
              disabled={busy}
              onClick={() => void change('resolved')}
              className="max-lg:flex-1"
            >
              Resolver
            </Button>
          </div>
        )}
      </div>

      <SuccessBanner>{message}</SuccessBanner>
      {error && (
        <p role="alert" className="text-sm text-danger">
          {error}
        </p>
      )}

      <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:gap-6">
        <div className="flex min-w-0 flex-1 flex-col gap-4">
          <Panel
            title={`Reportes agrupados (${i.reports.length})`}
            titleClassName="text-base"
            className="gap-0.5"
            action={
              i.reports.length > SHOWN_REPORTS && (
                <button
                  type="button"
                  onClick={() => setShowAll((s) => !s)}
                  className="text-[13px] font-semibold text-primary hover:underline"
                >
                  {showAll ? 'Mostrar menos' : 'Mostrar todos'}
                </button>
              )
            }
          >
            <ul id="reports">
              {reports.map((r) => (
                <li key={r.id} className="flex items-center gap-3 border-t border-border py-[11px]">
                  {/* The photo sits below the text, and before it where the column is wide enough. */}
                  <div className="flex min-w-0 flex-1 flex-col items-start gap-2 xl:flex-row-reverse xl:items-center xl:gap-3">
                    <div className="min-w-0 xl:flex-1">
                      <p className="text-sm font-medium">
                        {r.description
                          ? `“${r.description}”`
                          : (r.detail ?? categories[r.category].label)}
                      </p>
                      <p className="mt-0.5 flex flex-wrap items-center gap-1.5 text-xs text-ink-secondary">
                        Participante anónimo · {categories[r.category].label} · {formatTime(r.at)}
                        {r.description && r.detail && ` · ${r.detail}`}
                        {r.confidence && <ConfidenceBadge level={r.confidence} />}
                      </p>
                      <div className="mt-1.5 flex flex-wrap items-center gap-2">
                        {r.helpful ? (
                          <p className="flex items-center gap-1 text-xs font-semibold text-success">
                            <Award size={14} aria-hidden />
                            Marcado como útil
                          </p>
                        ) : (
                          <Button
                            variant="secondary"
                            size="sm"
                            icon={Award}
                            disabled={marking !== undefined}
                            onClick={() => void markHelpful(r.id)}
                            aria-label={`Marcar como útil o reporte das ${formatTime(r.at)}`}
                          >
                            Marcar como útil
                          </Button>
                        )}
                        {i.reports.length > 1 && !resolved && (
                          <Button
                            variant="secondary"
                            size="sm"
                            icon={CornerDownRight}
                            disabled={busy}
                            onClick={() => void split(r.id)}
                            aria-label={`Remover do grupo o reporte das ${formatTime(r.at)}`}
                          >
                            Remover do grupo
                          </Button>
                        )}
                      </div>
                    </div>
                    {r.photo && (
                      <img
                        src={r.photo}
                        alt={`Foto anexada ao reporte das ${formatTime(r.at)}`}
                        className="h-[62px] w-[92px] shrink-0 rounded-lg object-cover xl:h-[42px] xl:w-14"
                      />
                    )}
                  </div>
                </li>
              ))}
            </ul>
          </Panel>
        </div>

        <div className="flex flex-col gap-4 lg:w-[380px] lg:shrink-0">
          <Panel title="Ações" className="gap-2.5">
            <ButtonLink to="/organization/alerts" variant="secondary" icon={Megaphone}>
              Enviar alerta sobre isto
            </ButtonLink>
            {queueName && (
              <ButtonLink
                to="/organization/live/crowd"
                variant="secondary"
                icon={Pencil}
                className="max-lg:hidden"
              >
                Atualizar fila da {queueName}
              </ButtonLink>
            )}
          </Panel>
        </div>
      </div>
    </div>
  )
}
