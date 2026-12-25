import {
  Info,
  Megaphone,
  Send,
  Sparkles,
  TriangleAlert,
  Users,
  type LucideIcon,
} from 'lucide-react'
import { useId, useRef, useState, type FormEvent } from 'react'
import { eventErrorMessage, EventsApiError } from '../../data/eventsApi'
import {
  alertLabel,
  alertSeverities,
  alertTypes,
  connected,
  formatNumber,
  formatTime,
  type AlertDraft,
  type AlertSeverity,
  type AlertType,
  type OrgEvent,
  type SentAlert,
} from '../../data/organizer'
import {
  AiTag,
  Button,
  PageHeader,
  Panel,
  SuccessBanner,
  Tag,
  type TagTone,
} from '../../ui/components'
import { Field, RadioDot, RadioOption, TextArea } from '../../ui/forms'
import { crowdLevels } from '../../ui/styles'

/** The longest message Core accepts. */
const MAX_LENGTH = 500

const types = Object.keys(alertTypes) as AlertType[]

/** How each severity shows: a word and an icon, never colour alone. */
const severityStyles: Record<AlertSeverity, { tone: TagTone; icon: LucideIcon; box: string }> = {
  critical: { tone: 'danger', icon: TriangleAlert, box: 'bg-danger-soft text-danger' },
  warning: { tone: 'warning', icon: TriangleAlert, box: 'bg-warning-soft text-warning' },
  info: { tone: 'info', icon: Info, box: 'bg-primary-soft text-primary' },
}

/** Refusals of a draft that say more than "the AI cannot help". */
const draftRefusals = [
  'RATE_LIMITED',
  'EVENT_CLOSED',
  'NETWORK',
  'NOT_EVENT_ORGANIZATION',
  'NOT_ORGANIZATION_MEMBER',
]

/** Why the member writes the alert by hand after asking the AI for a draft. */
function draftFailure(error: unknown): string {
  const code = error instanceof EventsApiError ? error.code : 'UNKNOWN'
  return eventErrorMessage(draftRefusals.includes(code) ? code : 'AI_UNAVAILABLE')
}

/** O6 · Enviar alerta: the member chooses the kind of alert and writes it, by
 * hand or from a draft the AI writes from a short description and the event's
 * current state. A draft is labelled and only sent once the member approves
 * it; when the AI cannot help, the description starts the message. */
export function AlertPage({
  event,
  onDraft,
  onSend,
}: {
  event: OrgEvent
  /** Asks the AI for a draft from the member's description. */
  onDraft: (brief: string) => Promise<AlertDraft>
  /** Sends the alert; resolves with how many people it was sent to. */
  onSend: (type: AlertType, message: string) => Promise<number>
}) {
  const [type, setType] = useState<AlertType>()
  const [brief, setBrief] = useState('')
  const [text, setText] = useState('')
  /** The facts of the AI draft in the message, until it is sent or cleared. */
  const [facts, setFacts] = useState<AlertDraft['facts']>()
  const [errors, setErrors] = useState<{ type?: string; brief?: string; text?: string }>({})
  const [message, setMessage] = useState('')
  const [failure, setFailure] = useState('')
  const [fallback, setFallback] = useState('')
  const [drafting, setDrafting] = useState(false)
  const [sending, setSending] = useState(false)
  const messageField = useRef<HTMLTextAreaElement>(null)
  const typeErrorId = useId()

  const people = connected(event)
  const shortName = event.name.replace(/\s\d{4}$/, '')
  const severity = type ? alertTypes[type].severity : undefined

  const generate = async () => {
    const description = brief.trim()
    setMessage('')
    setFailure('')
    setFallback('')
    if (!description) {
      setErrors((found) => ({ ...found, brief: 'Descreve o que aconteceu para gerar o rascunho.' }))
      return
    }
    setDrafting(true)
    try {
      const draft = await onDraft(description)
      setText(draft.message)
      setFacts(draft.facts)
      setErrors((found) => ({ ...found, text: undefined }))
    } catch (error) {
      setFacts(undefined)
      setText((written) => (written.trim() ? written : description))
      setFallback(draftFailure(error))
    } finally {
      setDrafting(false)
      messageField.current?.focus()
    }
  }

  const send = async (e: FormEvent) => {
    e.preventDefault()
    const found = {
      type: type ? undefined : 'Escolhe o tipo de alerta.',
      text: text.trim() ? undefined : 'Escreve a mensagem.',
    }
    setErrors(found)
    setMessage('')
    setFailure('')
    if (!type || found.text) return
    setSending(true)
    try {
      const sent = await onSend(type, text.trim())
      setMessage(`Alerta enviado a ${formatNumber(sent)} ${sent === 1 ? 'pessoa' : 'pessoas'}.`)
      setType(undefined)
      setBrief('')
      setText('')
      setFacts(undefined)
      setFallback('')
    } catch (error) {
      setFailure(eventErrorMessage(error instanceof EventsApiError ? error.code : 'UNKNOWN'))
    } finally {
      setSending(false)
    }
  }

  return (
    <form onSubmit={send} noValidate className="flex flex-col gap-4 lg:gap-5">
      <PageHeader
        title="Novo alerta"
        description={
          <span className="max-sm:hidden">
            Para as {formatNumber(people)} pessoas ligadas ao {shortName}.
          </span>
        }
      />
      <SuccessBanner>{message}</SuccessBanner>

      <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:gap-6">
        <div className="flex min-w-0 flex-1 flex-col gap-4">
          <Panel
            title={
              <>
                <span className="max-sm:hidden">1. </span>Tipo de alerta
              </>
            }
            titleClassName="text-base"
            className="gap-3"
          >
            <div
              role="radiogroup"
              aria-label="Tipo de alerta"
              aria-invalid={errors.type ? true : undefined}
              aria-describedby={errors.type ? typeErrorId : undefined}
              className="grid gap-2.5 sm:grid-cols-2"
            >
              {types.map((t) => {
                const level = alertTypes[t].severity
                return (
                  <RadioOption
                    key={t}
                    name="alert-type"
                    value={t}
                    checked={type === t}
                    onChange={(v) => {
                      setType(v as AlertType)
                      setErrors((found) => ({ ...found, type: undefined }))
                    }}
                    card
                    className="justify-between"
                  >
                    <span className="text-sm font-semibold">{alertTypes[t].label}</span>
                    <Tag tone={severityStyles[level].tone}>{alertSeverities[level]}</Tag>
                  </RadioOption>
                )
              })}
            </div>
            {errors.type && (
              <p id={typeErrorId} className="text-xs text-danger">
                {errors.type}
              </p>
            )}
          </Panel>

          <Panel
            title={
              <>
                <span className="max-sm:hidden">2. </span>Descreve a situação
              </>
            }
            titleClassName="text-base"
            className="gap-3"
          >
            <Field label="O que aconteceu?" optional error={errors.brief}>
              {(p) => (
                <TextArea
                  {...p}
                  maxLength={MAX_LENGTH}
                  value={brief}
                  onChange={(e) => {
                    setBrief(e.target.value)
                    setErrors((found) => ({ ...found, brief: undefined }))
                  }}
                  placeholder="Ex.: Porta B fechada, usar a C."
                />
              )}
            </Field>
            <div>
              <Button
                variant="ai"
                size="lg"
                icon={Sparkles}
                onClick={generate}
                disabled={drafting}
                className="max-sm:w-full"
              >
                {drafting ? 'A gerar o rascunho…' : 'Gerar rascunho com IA'}
              </Button>
            </div>
          </Panel>

          <Panel
            title={
              <>
                <span className="max-sm:hidden">3. </span>
                {facts ? 'Revê o rascunho' : 'Escreve o alerta'}
              </>
            }
            titleClassName="text-base"
            className={`gap-3 ${facts ? 'border border-ai-border' : ''}`}
            action={facts && <AiTag />}
          >
            {fallback && (
              <p role="status" className="rounded-xl bg-warning-soft px-3 py-2.5 text-[13px]">
                {fallback}
              </p>
            )}
            <Field
              label="Mensagem"
              help={
                facts
                  ? 'Escrita pela IA a partir da tua descrição e dos factos abaixo. Revê-a e edita-a antes de aprovar.'
                  : `O que aconteceu e o que devem fazer. Até ${MAX_LENGTH} caracteres.`
              }
              error={errors.text}
            >
              {(p) => (
                <TextArea
                  {...p}
                  ref={messageField}
                  rows={3}
                  maxLength={MAX_LENGTH}
                  value={text}
                  onChange={(e) => {
                    setText(e.target.value)
                    if (!e.target.value.trim()) setFacts(undefined)
                    setErrors((found) => ({ ...found, text: undefined }))
                  }}
                  placeholder="Ex.: A Porta B está fechada. Usem a Porta C, 200 m à direita."
                />
              )}
            </Field>
            {facts && <FactsUsed facts={facts} />}
          </Panel>

          <Panel
            title={
              <>
                <span className="max-sm:hidden">4. </span>Destinatários
              </>
            }
            titleClassName="text-base"
          >
            <p className="flex items-center gap-2.5 text-sm font-semibold">
              <RadioDot checked />
              Todos os ligados ao evento (bilhete ou código de acesso) · {formatNumber(people)}
            </p>
          </Panel>

          {failure && (
            <p role="alert" className="text-sm text-danger">
              {failure}
            </p>
          )}
          <div className="flex flex-col gap-3 sm:flex-row">
            <Button type="submit" size="lg" icon={Send} disabled={sending}>
              {sending ? 'A enviar…' : facts ? 'Aprovar e enviar' : 'Enviar alerta'}
            </Button>
          </div>
        </div>

        <div className="flex flex-col gap-4 lg:w-[360px] lg:shrink-0">
          <Panel title="Pré-visualização" titleClassName="text-sm" className="gap-3 max-lg:hidden">
            <div className="flex gap-2.5 rounded-2xl bg-background p-3">
              <span className="inline-flex h-fit rounded-lg bg-ink p-1.5 text-white">
                <Users size={16} aria-hidden />
              </span>
              <div className="min-w-0 flex-1">
                <p className="flex text-[11px] text-ink-secondary">
                  <span className="flex-1 font-semibold tracking-[0.44px]">CROWDED</span>
                  agora
                </p>
                <p className="text-[13px] font-semibold">
                  {shortName} · {type ? alertTypes[type].label : 'Tipo de alerta'}
                </p>
                <p className="line-clamp-2 text-xs leading-[1.35]">
                  {text.trim() || 'A mensagem aparece aqui.'}
                </p>
              </div>
            </div>
            {severity ? (
              <p
                className={`flex items-center gap-2.5 rounded-xl px-3 py-2.5 text-[13px] font-semibold ${severityStyles[severity].box}`}
              >
                <TriangleAlert size={18} className="shrink-0" aria-hidden />
                {alertSeverities[severity]} na página do evento.
              </p>
            ) : (
              <p className="rounded-xl bg-background px-3 py-2.5 text-[13px] text-ink-secondary">
                Aviso na página do evento.
              </p>
            )}
          </Panel>

          <Panel title="Alertas ativos" titleClassName="text-sm" className="gap-1">
            <SentAlerts alerts={event.alerts ?? []} />
          </Panel>
        </div>
      </div>
    </form>
  )
}

/** The four alerts sent last, each with its severity in words. */
export function SentAlerts({ alerts }: { alerts: SentAlert[] }) {
  if (alerts.length === 0) {
    return <p className="py-2 text-sm text-ink-secondary">Ainda não enviaste alertas.</p>
  }
  return (
    <ul>
      {alerts.slice(0, 4).map((a) => (
        <li key={a.id} className="flex items-start gap-2.5 py-2.5">
          <Megaphone size={18} className="mt-0.5 shrink-0" aria-hidden />
          <div className="min-w-0">
            <p className="text-sm font-semibold">{alertLabel(a)}</p>
            <p className="line-clamp-2 text-xs">{a.message}</p>
            <p className="text-xs text-ink-secondary">
              {formatTime(a.sentAt)} · {alertSeverities[a.severity]}
            </p>
          </div>
        </li>
      ))}
    </ul>
  )
}

/** The event's state the AI was given, next to its draft, so the member can
 * check that the draft says nothing else. */
function FactsUsed({ facts }: { facts: AlertDraft['facts'] }) {
  const items = [
    ...(facts.crowd
      ? [
          `Lotação ${crowdLevels[facts.crowd.level].label.toLowerCase()} · ${facts.crowd.publishedBy}, ${formatTime(facts.crowd.publishedAt)}`,
        ]
      : []),
    ...facts.queues.map(
      (q) =>
        `Fila em ${q.point}: ${q.minutes} min · ${q.publishedBy}, ${formatTime(q.publishedAt)}`,
    ),
    ...facts.openIncidents.map(
      (i) => `Incidente: ${i.summary} · desde as ${formatTime(i.reportedAt)}`,
    ),
  ]
  return (
    <div className="flex flex-col gap-1 rounded-xl bg-background px-3 py-2.5 text-[13px]">
      <h4 className="font-semibold">Factos usados</h4>
      {items.length > 0 ? (
        <ul className="list-disc pl-4">
          {items.map((item, i) => (
            <li key={i}>{item}</li>
          ))}
        </ul>
      ) : (
        <p className="text-ink-secondary">
          Sem lotação, filas ou incidentes atuais: o rascunho usa só a tua descrição.
        </p>
      )}
    </div>
  )
}
