import { ChevronRight, CornerDownRight, ListFilter, Lock } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import {
  ago,
  categories,
  incidentStatusTag,
  reportsLabel,
  type Incident,
  type IncidentCategory,
} from '../../data/organizer'
import {
  AiTag,
  Button,
  Chip,
  ConfidenceBadge,
  IconTile,
  Metric,
  PageHeader,
  Panel,
  Tag,
} from '../../ui/components'
import { categoryIcon, categoryTile } from '../../ui/categories'
import { Select } from '../../ui/forms'

type Filter = 'open' | 'in-progress' | 'resolved'

const matches = (i: Incident, f: Filter) =>
  f === 'open' ? i.status !== 'resolved' : i.status === f

/** O8 · Incidentes agrupados por IA. `incidents` is undefined while they load. */
export function IncidentsPage({
  incidents,
  failed,
  onRetry,
  now,
}: {
  incidents?: Incident[]
  failed: boolean
  onRetry: () => void
  now: Date
}) {
  const [filter, setFilter] = useState<Filter>('open')
  const [category, setCategory] = useState<IncidentCategory | 'all'>('all')
  const [selectedId, setSelectedId] = useState<string>()
  const navigate = useNavigate()

  const all = incidents ?? []
  const visible = all.filter(
    (i) => matches(i, filter) && (category === 'all' || i.category === category),
  )
  const selected = visible.find((i) => i.id === selectedId) ?? visible[0]
  const count = (f: Filter) => all.filter((i) => matches(i, f)).length

  return (
    <div className="flex flex-col gap-4 lg:gap-5">
      <PageHeader title="Incidentes" />

      <div className="flex flex-wrap items-center gap-3">
        <div className="flex gap-2 overflow-x-auto" role="group" aria-label="Filtrar incidentes">
          <Chip selected={filter === 'open'} onClick={() => setFilter('open')}>
            Abertos · {count('open')}
          </Chip>
          <Chip selected={filter === 'in-progress'} onClick={() => setFilter('in-progress')}>
            Em curso · {count('in-progress')}
          </Chip>
          <Chip selected={filter === 'resolved'} onClick={() => setFilter('resolved')}>
            Resolvidos · {count('resolved')}
          </Chip>
        </div>
        <span className="flex-1" />
        <Select
          aria-label="Categoria"
          icon={ListFilter}
          size="sm"
          className="max-sm:hidden"
          value={category}
          onChange={(e) => setCategory(e.target.value as IncidentCategory | 'all')}
          options={[
            { value: 'all', label: 'Todas as categorias' },
            ...(Object.keys(categories) as IncidentCategory[]).map((value) => ({
              value,
              label: categories[value].label,
            })),
          ]}
        />
      </div>

      {failed ? (
        <div role="alert" className="flex flex-col items-start gap-3">
          <p className="text-sm text-danger">
            Não foi possível carregar os incidentes. Verifica a ligação e tenta novamente.
          </p>
          <Button variant="secondary" onClick={onRetry}>
            Tentar novamente
          </Button>
        </div>
      ) : !incidents ? (
        <p role="status" className="text-sm text-ink-secondary">
          A carregar os incidentes…
        </p>
      ) : (
        <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:gap-6">
          <ul
            aria-label="Grupos de reportes"
            className="flex min-w-0 flex-1 flex-col gap-1.5 rounded-[14px] bg-surface p-2.5"
          >
            {visible.length === 0 && (
              <li className="p-3 text-sm text-ink-secondary">Sem incidentes nesta lista.</li>
            )}
            {visible.map((i) => {
              const isSelected = selected?.id === i.id
              const row = 'flex w-full items-center gap-3 rounded-xl border px-4 py-3.5 text-left'
              return (
                <li key={i.id}>
                  {/* Desktop: select to preview on the right. Phones: open it. */}
                  <button
                    type="button"
                    aria-pressed={isSelected}
                    onClick={() => setSelectedId(i.id)}
                    className={`${row} max-lg:hidden ${
                      isSelected
                        ? 'border-primary-border bg-primary-soft'
                        : 'border-transparent hover:bg-background'
                    }`}
                  >
                    <IncidentSummary incident={i} now={now} />
                  </button>
                  <Link
                    to={`/organization/incidents/${i.id}`}
                    className={`${row} border-transparent lg:hidden`}
                  >
                    <IncidentSummary incident={i} now={now} />
                  </Link>
                </li>
              )
            })}
          </ul>

          {selected && (
            <Panel
              title={selected.title}
              titleClassName="text-[17px]"
              className="gap-3.5 max-lg:hidden lg:w-[420px] lg:shrink-0"
              action={
                <Tag tone={incidentStatusTag[selected.status].tone}>
                  {incidentStatusTag[selected.status].label}
                </Tag>
              }
            >
              <div className="flex flex-wrap items-center gap-1.5">
                <Tag>{categories[selected.category].label}</Tag>
                {selected.aiSummary && <AiTag>Gerado por IA</AiTag>}
                {selected.confidence && <ConfidenceBadge level={selected.confidence} />}
              </div>
              <div className="flex gap-2.5">
                <Metric value={selected.reports.length} label="reportes" />
                <Metric value={ago(selected.createdAt, now)} label="aberto" />
              </div>
              <Button onClick={() => navigate(`/organization/incidents/${selected.id}`)}>
                Abrir incidente
              </Button>
              {selected.reports.length > 1 && selected.status !== 'resolved' && (
                <Button
                  variant="secondary"
                  icon={CornerDownRight}
                  onClick={() => navigate(`/organization/incidents/${selected.id}#reports`)}
                >
                  Separar grupo
                </Button>
              )}
            </Panel>
          )}
        </div>
      )}
    </div>
  )
}

function IncidentSummary({ incident: i, now }: { incident: Incident; now: Date }) {
  const tag = incidentStatusTag[i.status]
  const category = categories[i.category]
  return (
    <>
      <IconTile icon={categoryIcon[i.category]} className={categoryTile[i.category]} />
      <span className="min-w-0 flex-1">
        <span className="block text-[15px] font-semibold">{i.title}</span>
        <span className="mt-1 flex flex-wrap items-center gap-1.5 text-xs text-ink-secondary">
          {category.label} · {reportsLabel(i.reports.length)} · {ago(i.createdAt, now)}
          {category.personal ? (
            <Tag icon={Lock}>Pessoal · não público</Tag>
          ) : (
            i.confidence && <ConfidenceBadge level={i.confidence} />
          )}
        </span>
      </span>
      <Tag tone={tag.tone}>{tag.label}</Tag>
      <ChevronRight size={16} className="shrink-0 text-ink-secondary max-sm:hidden" aria-hidden />
    </>
  )
}
