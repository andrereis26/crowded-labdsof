import { CircleCheck, Clock, Lightbulb, Plus, Send, TriangleAlert, X } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { eventErrorMessage, EventsApiError, instantOf, localDate } from '../../data/eventsApi'
import {
  ago,
  confirmationAnswers,
  formatTime,
  MAX_OPTIONS,
  MIN_OPTIONS,
  requestTypes,
  type NewSurvey,
  type OrgEvent,
  type RequestType,
  type Survey,
} from '../../data/organizer'
import {
  Button,
  PageHeader,
  Panel,
  ProgressBar,
  SuccessBanner,
  Tag,
  type Icon,
} from '../../ui/components'
import { Field, RadioDot, RadioOption, Select, TextInput, ToggleRow } from '../../ui/forms'
import { PollIcon } from '../../ui/icons'

const typeIcon: Record<RequestType, Icon> = {
  confirmation: CircleCheck,
  choice: PollIcon,
  idea: Lightbulb,
}

type Errors = { question?: string; options?: string; deadline?: string }

/** The form field a refusal from Core is about, to show it there. */
function fieldOf(code: string): keyof Errors | undefined {
  if (code.startsWith('SURVEY_TEXT_')) return 'question'
  if (code.startsWith('SURVEY_OPTION')) return 'options'
  if (code === 'SURVEY_CLOSES_IN_PAST') return 'deadline'
  return undefined
}

/** O12 · Publicar pedido: the member asks the connected participants a
 * question on the event page, and notifies them when it is urgent. Below the
 * form, the requests already published with their answers. */
export function RequestPage({
  event,
  now,
  onLoad,
  onPublish,
}: {
  event: OrgEvent
  now: Date
  /** The event's requests, the newest first; a stable function, as the page
   * loads them again whenever it changes. */
  onLoad: (eventId: string) => Promise<Survey[]>
  onPublish: (survey: NewSurvey) => Promise<Survey>
}) {
  const [type, setType] = useState<RequestType>('confirmation')
  const [question, setQuestion] = useState('')
  const [deadline, setDeadline] = useState('')
  const [answers, setAnswers] = useState(confirmationAnswers[0])
  const [options, setOptions] = useState(['', ''])
  const [urgent, setUrgent] = useState(false)
  const [errors, setErrors] = useState<Errors>({})
  const [message, setMessage] = useState('')
  const [failure, setFailure] = useState('')
  const [publishing, setPublishing] = useState(false)
  const [surveys, setSurveys] = useState<Survey[]>()
  const [loadFailed, setLoadFailed] = useState(false)
  const [attempt, setAttempt] = useState(0)
  const shortName = event.name.replace(/\s\d{4}$/, '')

  useEffect(() => {
    let current = true
    onLoad(event.id).then(
      (list) => current && setSurveys(list),
      () => current && setLoadFailed(true),
    )
    return () => {
      current = false
    }
  }, [onLoad, event.id, attempt])

  const retry = () => {
    setLoadFailed(false)
    setAttempt((n) => n + 1)
  }

  const labels =
    type === 'confirmation'
      ? answers.split(' / ')
      : type === 'choice'
        ? options.map((o) => o.trim()).filter(Boolean)
        : []

  const publish = async (e: FormEvent) => {
    e.preventDefault()
    const text = question.trim()
    const closesAt = deadline ? instantOf(localDate(now), deadline) : undefined
    const found: Errors = {
      question: text ? undefined : 'Escreve a pergunta.',
      options:
        type === 'choice' && labels.length < MIN_OPTIONS
          ? 'Escreve pelo menos 2 opções.'
          : undefined,
      deadline:
        closesAt && closesAt <= now
          ? 'Esta hora já passou. Escolhe uma hora mais tarde, ou nenhuma.'
          : undefined,
    }
    setErrors(found)
    setMessage('')
    setFailure('')
    if (found.question || found.options || found.deadline) return
    setPublishing(true)
    try {
      const published = await onPublish({ type, text, options: labels, urgent, closesAt })
      setSurveys((all) => [published, ...(all ?? [])])
      setMessage(
        urgent
          ? 'Pedido publicado e notificação enviada.'
          : 'Pedido publicado na página do evento.',
      )
      setQuestion('')
      setDeadline('')
      setOptions(['', ''])
      setUrgent(false)
    } catch (error) {
      const code = error instanceof EventsApiError ? error.code : 'UNKNOWN'
      const field = fieldOf(code)
      if (field) setErrors({ [field]: eventErrorMessage(code) })
      else setFailure(eventErrorMessage(code))
    } finally {
      setPublishing(false)
    }
  }

  const answerButtons =
    type === 'confirmation' ? [...labels].reverse() : type === 'choice' ? ['Responder'] : []
  const active = surveys?.filter((s) => s.open).length ?? 0
  const ideas = surveys?.reduce((n, s) => n + s.results.ideas.length, 0) ?? 0

  return (
    <div className="flex flex-col gap-4 lg:gap-5">
      <form onSubmit={publish} noValidate className="flex flex-col gap-4 lg:gap-5">
        <div className="-mx-4 -mt-4 grid grid-cols-[1fr_auto_1fr] items-center border-b border-border bg-surface px-4 py-3 lg:hidden">
          <Link to="/organization/more" className="justify-self-start text-[17px] text-primary">
            Cancelar
          </Link>
          <p className="text-[17px] font-semibold">Novo pedido</p>
        </div>
        <PageHeader
          title="Novo pedido"
          description={`Aparece na página do ${shortName}. Os pedidos urgentes também enviam notificação.`}
          className="max-lg:hidden"
        />
        <SuccessBanner>{message}</SuccessBanner>

        <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:gap-6">
          <Panel title="Tipo de pedido" titleClassName="text-base" className="min-w-0 flex-1 gap-4">
            <div
              role="radiogroup"
              aria-label="Tipo de pedido"
              className="flex flex-col gap-2.5 sm:flex-row"
            >
              {(Object.keys(requestTypes) as RequestType[]).map((t) => {
                const TypeIcon = typeIcon[t]
                return (
                  <RadioOption
                    key={t}
                    name="request-type"
                    value={t}
                    checked={type === t}
                    onChange={(v) => {
                      setType(v as RequestType)
                      setErrors((found) => ({ ...found, options: undefined }))
                    }}
                    card
                    className="min-w-0 flex-1"
                  >
                    <TypeIcon
                      size={20}
                      className={`shrink-0 ${type === t ? 'text-primary' : ''}`}
                      aria-hidden
                    />
                    <span className="min-w-0 flex-1">
                      <span className="block text-sm font-semibold">{requestTypes[t].label}</span>
                      <span className="block truncate text-xs text-ink-secondary">
                        {requestTypes[t].hint}
                      </span>
                    </span>
                    <RadioDot checked={type === t} />
                  </RadioOption>
                )
              })}
            </div>
            <Field label="Pergunta" error={errors.question}>
              {(p) => (
                <TextInput
                  {...p}
                  maxLength={300}
                  value={question}
                  onChange={(e) => {
                    setQuestion(e.target.value)
                    setErrors((found) => ({ ...found, question: undefined }))
                  }}
                  placeholder={
                    type === 'idea'
                      ? 'Ex.: Que artista gostavas de ver no próximo ano?'
                      : 'Ex.: Vais usar o autocarro especial das 23:30?'
                  }
                />
              )}
            </Field>
            {type === 'choice' && (
              <OptionsEditor
                options={options}
                error={errors.options}
                onChange={(next) => {
                  setOptions(next)
                  setErrors((found) => ({ ...found, options: undefined }))
                }}
              />
            )}
            <div className="grid gap-3.5 sm:grid-cols-2">
              <Field
                label="Prazo"
                optional
                help="Hoje, até esta hora. Sem prazo, fica aberto."
                error={errors.deadline}
              >
                {(p) => (
                  <TextInput
                    {...p}
                    type="time"
                    icon={Clock}
                    value={deadline}
                    onChange={(e) => {
                      setDeadline(e.target.value)
                      setErrors((found) => ({ ...found, deadline: undefined }))
                    }}
                  />
                )}
              </Field>
              {type === 'confirmation' && (
                <Field label="Respostas" className="max-sm:hidden">
                  {(p) => (
                    <Select
                      {...p}
                      value={answers}
                      onChange={(e) => setAnswers(e.target.value)}
                      options={confirmationAnswers}
                    />
                  )}
                </Field>
              )}
            </div>
            <ToggleRow
              title="Marcar como urgente"
              description="Envia uma notificação a quem está ligado ao evento."
              checked={urgent}
              onChange={setUrgent}
            />
            <p className="flex items-center gap-2 rounded-[10px] bg-warning-soft px-3 py-2.5 text-xs font-medium text-warning">
              <TriangleAlert size={16} className="shrink-0" aria-hidden />
              Usa com moderação: os participantes podem desativar os avisos de pedidos.
            </p>
            {failure && (
              <p role="alert" className="text-sm text-danger">
                {failure}
              </p>
            )}
            <div className="flex flex-col gap-3 sm:flex-row">
              <Button type="submit" icon={Send} disabled={publishing}>
                {publishing ? 'A publicar…' : 'Publicar pedido'}
              </Button>
            </div>
          </Panel>

          <aside
            className="flex flex-col gap-3 max-lg:hidden lg:w-[380px] lg:shrink-0"
            aria-label="Pré-visualização"
          >
            <p className="text-[13px] font-semibold text-ink-secondary">
              Como os participantes veem
            </p>
            <div
              className={`flex flex-col gap-2.5 rounded-[14px] border bg-surface p-4 ${urgent ? 'border-danger-border' : 'border-border'}`}
            >
              <div className="flex items-center gap-1.5">
                {urgent && (
                  <Tag tone="danger" icon={TriangleAlert}>
                    URGENTE
                  </Tag>
                )}
                <Tag tone="info">{requestTypes[type].label}</Tag>
                <span className="flex-1" />
                <span className="text-xs text-ink-secondary">agora</span>
              </div>
              <p className="text-base font-semibold">
                {question || 'A tua pergunta aparece aqui.'}
              </p>
              {type === 'choice' &&
                labels.map((label) => (
                  <span
                    key={label}
                    className="rounded-[10px] border border-border px-3.5 py-2 text-[13px]"
                  >
                    {label}
                  </span>
                ))}
              {answerButtons.length > 0 ? (
                <div className="flex gap-2.5">
                  {answerButtons.map((label, n) => (
                    <span
                      key={label}
                      className={`flex flex-1 justify-center rounded-[10px] px-3.5 py-2 text-[13px] font-semibold ${
                        n === answerButtons.length - 1
                          ? 'bg-ink text-white'
                          : 'border border-border'
                      }`}
                    >
                      {label}
                    </span>
                  ))}
                </div>
              ) : (
                <span className="rounded-[10px] border border-border px-3.5 py-2 text-[13px] text-ink-secondary">
                  Escreve a tua ideia…
                </span>
              )}
            </div>
            {surveys && (
              <p className="text-xs text-ink-secondary">
                Pedidos ativos: {active} · Ideias recebidas: {ideas}
              </p>
            )}
          </aside>
        </div>
      </form>

      <Panel title="Pedidos publicados" titleClassName="text-base" className="gap-3">
        {loadFailed ? (
          <div className="flex flex-col items-start gap-3">
            <p className="text-sm text-ink-secondary">Não foi possível carregar os pedidos.</p>
            <Button variant="secondary" onClick={retry}>
              Tentar novamente
            </Button>
          </div>
        ) : !surveys ? (
          <p className="text-sm text-ink-secondary">A carregar os pedidos…</p>
        ) : surveys.length === 0 ? (
          <p className="text-sm text-ink-secondary">Ainda não publicaste pedidos neste evento.</p>
        ) : (
          <ul aria-label="Pedidos publicados" className="flex flex-col divide-y divide-border">
            {surveys.map((survey) => (
              <SurveyResults key={survey.id} survey={survey} now={now} />
            ))}
          </ul>
        )}
      </Panel>
    </div>
  )
}

/** The answers of a multiple choice request: 2 to 6, each with its own field. */
function OptionsEditor({
  options,
  error,
  onChange,
}: {
  options: string[]
  error?: string
  onChange: (options: string[]) => void
}) {
  return (
    <fieldset className="flex min-w-0 flex-col gap-2" aria-describedby="survey-options-error">
      <legend className="mb-1.5 text-[13px] font-medium">Opções</legend>
      {options.map((option, n) => (
        <div key={n} className="flex items-center gap-2">
          <TextInput
            aria-label={`Opção ${n + 1}`}
            aria-invalid={error ? true : undefined}
            maxLength={80}
            value={option}
            onChange={(e) => onChange(options.map((o, i) => (i === n ? e.target.value : o)))}
            className="min-w-0 flex-1"
          />
          {options.length > MIN_OPTIONS && (
            <Button
              variant="secondary"
              icon={X}
              aria-label={`Remover a opção ${n + 1}`}
              onClick={() => onChange(options.filter((_, i) => i !== n))}
            />
          )}
        </div>
      ))}
      {error && (
        <p id="survey-options-error" className="text-xs text-danger">
          {error}
        </p>
      )}
      {options.length < MAX_OPTIONS && (
        <div>
          <Button variant="secondary" icon={Plus} onClick={() => onChange([...options, ''])}>
            Adicionar opção
          </Button>
        </div>
      )}
    </fieldset>
  )
}

/** One published request with its answers, never who gave them. */
function SurveyResults({ survey, now }: { survey: Survey; now: Date }) {
  const { responses, counts, ideas } = survey.results
  const state = !survey.open
    ? 'Terminado'
    : survey.closesAt
      ? `Até às ${formatTime(survey.closesAt)}`
      : 'Aberto'
  return (
    <li className="flex flex-col gap-2.5 py-3 first:pt-0 last:pb-0">
      <div className="flex flex-wrap items-center gap-1.5">
        {survey.urgent && (
          <Tag tone="danger" icon={TriangleAlert}>
            URGENTE
          </Tag>
        )}
        <Tag tone="info">{requestTypes[survey.type].label}</Tag>
        <span className="text-xs text-ink-secondary">
          {state} · publicado {ago(survey.publishedAt, now)}
        </span>
      </div>
      <p className="text-[15px] font-semibold">{survey.text}</p>
      <p className="text-xs text-ink-secondary">
        {responses} {responses === 1 ? 'resposta' : 'respostas'}
      </p>
      {survey.options.length > 0 ? (
        <ul className="flex flex-col gap-2">
          {survey.options.map((option, n) => {
            const count = counts[n] ?? 0
            const share = responses ? count / responses : 0
            return (
              <li key={option} className="flex flex-col gap-1">
                <span className="flex justify-between gap-3 text-[13px]">
                  <span className="min-w-0 break-words">{option}</span>
                  <span className="shrink-0 tabular-nums text-ink-secondary">
                    {count} · {Math.round(share * 100)}%
                  </span>
                </span>
                <ProgressBar value={share} />
              </li>
            )
          })}
        </ul>
      ) : ideas.length > 0 ? (
        <ul className="flex flex-col gap-1.5">
          {ideas.map((idea, n) => (
            <li key={n} className="rounded-[10px] bg-background px-3 py-2 text-[13px] break-words">
              {idea}
            </li>
          ))}
        </ul>
      ) : (
        <p className="text-[13px] text-ink-secondary">Ainda sem ideias.</p>
      )}
    </li>
  )
}
