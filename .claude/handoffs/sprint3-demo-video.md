# Handoff: vídeo de demonstração do Crowded (apresentação final, Sprint 3)

## Objetivo

Fazer um vídeo de cerca de 6 minutos (7 no máximo) que mostre o Crowded a funcionar de uma ponta à outra. Passa a meio da apresentação final, que é um *sales pitch* de 30 minutos a investidores. Não é um relatório do Sprint 3: mostra o produto todo, venha a funcionalidade do sprint que vier.

O vídeo conta uma só história, a de um festival, pelos olhos das três personas. Segue os cinco *user journeys* de `docs/deliverables/product-vision.md` (Principal User Journeys) e mistura cenas animadas com gravações reais da aplicação, como o vídeo do Sprint 2.

Resultado, em `docs/presentations/Sprint3/`:

- `sprint3-video-demo.mp4`: 1080p, H.264, narração em português europeu e legendas gravadas na imagem.
- `sprint3-video-demo.srt`: as mesmas legendas.

Não faças *commit*, *push* nem publiques nada. Os ficheiros de trabalho (gravações, áudio, *scripts*, texto da narração) ficam fora do repositório.

## O lugar do vídeo nos 30 minutos

O vídeo entra a seguir ao slide 7 (separador "Demonstração") de `Sprint3_LABDSOF_groupA2.pptx`. O slide 8 fica como resumo do que se viu: Entrar, Saber, Confirmar, Agir. Proposta de tempos, para a equipa ajustar:

| Parte | Slides | Minutos |
|---|---|---|
| De onde viemos | 1 a 6 | 5 |
| **Vídeo** | 7 | **6** |
| Resumo da demonstração | 8 | 0,5 |
| Como funciona | 9 a 13 | 6 |
| Onde estamos | 14 a 20 | 7 |
| Próxima paragem | 21 a 24 | 3 |
| Folga | | 2,5 |

Se as perguntas contarem para os 30 minutos, a folga não chega: nesse caso, o vídeo desce para 5 minutos (ver "Se for preciso cortar").

O vídeo não repete os slides: nada de arquitetura, números da avaliação da IA, *burndown*, equipa ou planeamento. Não alteres o PowerPoint.

## Fontes que tens de ler primeiro

- `docs/deliverables/product-vision.md`: Personas e Principal User Journeys.
- `docs/presentations/Sprint2/sprint2-video-narracao.mp4` e `.srt`: a referência de estilo, de voz e de ritmo (5:43).
- `docs/presentations/Sprint3/Sprint3_LABDSOF_groupA2.pptx`: o que já é dito nos slides.
- `AGENTS.md` (Live pass), `README.md` (Getting Started) e `scripts/demo/run-demo.mjs`: mostra como criar um evento a decorrer, reportar e confirmar pela API pública.
- `database/README.md` (Demo Accounts), `database/seed/R__demo_data.sql` e `participant-app/README.md` (emulador Android, *push* e modo sem rede).

## Regras

- Mostra só o que existe e funciona. Se algo não correr como o guião diz, não o simules: diz o que é e pergunta ao André.
- Não fales de sprints, *user stories*, requisitos, trabalho futuro nem tecnologia. É um vídeo para quem compra o produto.
- Cada cena mostra um benefício, não um formulário. Corta ou acelera a escrita de campos e as esperas, mas nunca uma espera que faça o produto parecer mais rápido do que é nas atualizações em direto.
- Narração e legendas em português europeu, com frases curtas e palavras simples. Os termos em inglês vão em itálico nas legendas.
- Sem marcas reais de terceiros nas animações. Na narração diz "a plataforma de bilhetes" e "as redes sociais". O IPMA pode aparecer, porque é a fonte que a app mostra.
- Só dados inventados: bilhetes, contas e pessoas. Nunca mostres nem escrevas chaves ou segredos.
- Não alteres código da aplicação. Trabalha só no ambiente local, nunca no partilhado.

## O que não podes mostrar

Verificado no código, na documentação e no GitHub a 29 de dezembro de 2026. Os números são só para tua orientação.

| Não mostres | Porquê | O que fazer |
|---|---|---|
| Alerta enviado a partir de um incidente | Ainda não existe (#257) | A Rita vai ao painel "Ao vivo" e carrega em "Enviar alerta" |
| Alerta marcado como resolvido | Ainda não existe (#275) | O que se resolve é o incidente |
| Horas de autocarros ou metro | Só há dados da Carris Metropolitana, na zona de Lisboa (ADR 0023), e a história é no Porto | Mostra o mapa e o percurso a pé e de carro |
| Código de entrada sem rede no *browser* | O *site* nunca o guarda no dispositivo | Grava essa cena no emulador Android |
| Abrir a app já sem rede | Ainda pede para entrar (#258) | Abre a app com rede e só depois corta a ligação |
| Inquéritos | Um novo só aparece ao reabrir a página (#259), e não há tempo | Ficam fora |
| Número de pessoas ligadas a mudar em direto | Ainda não acontece (#262) | Não chames a atenção para ele |

## Personagens

- Inês, 24 anos, estudante no Porto e participante. Conta nova, criada antes de gravar.
- Miguel Sousa, 35 anos, diretor de produção (`equipa@ribeira-live.test`).
- Rita Ferreira, 29 anos, responsável de *front-of-house* (`novo@ribeira-live.test`). Troca-lhe a palavra-passe temporária antes de gravar.
- Bruno e Carla, participantes (`bruno@crowded.test`, `carla@crowded.test`). O Bruno aparece a confirmar um reporte. A Carla só ajuda a formar o incidente, fora de câmara.

## Guião

Um só evento, o Festival Margens do Douro, no Cais da Ribeira. O alvo é 6:00.

| Tempo | Cena | O que se vê | *User journey* |
|---|---|---|---|
| 0:00–0:30 | **O problema** (animação) | A Inês chega a uma sala com um papel na porta: "Cancelado". O Miguel publica a mesma mensagem em três sítios e não sabe quem a viu. "O Crowded junta tudo num só sítio." | — |
| 0:30–1:05 | **Preparar** | O Miguel cria o festival no *backoffice*: nome, horas, local no mapa, entradas e o código impresso nos bilhetes. Acelerado, com pausa no evento publicado | 1 |
| 1:05–1:45 | **Ligar-se** | A Inês importa a imagem do bilhete. A IA lê o código e o festival aparece nos eventos dela. Num corte rápido, escreve o código de acesso de um evento público | 2 |
| 1:45–2:20 | **Saber** | Ecrã dividido. O Miguel muda a hora de início. A Inês recebe a notificação no telemóvel, abre-a e vê o que mudou, quem publicou e quando | 3 |
| 2:20–2:50 | **Decidir** | Antes de sair de casa, a Inês vê a previsão do IPMA e abre "Como chegar", com o mapa e o percurso a pé | 4 |
| 2:50–3:10 | **Sem rede** | À porta, a rede falha. A app diz "Sem rede", mas o código de entrada continua no telemóvel. A rede volta | 2 e 4 |
| 3:10–4:00 | **Reportar e confirmar** | A Entrada Sul está cheia. A Inês reporta. O Bruno recebe a pergunta "Confirmas isto?" e responde "Sim". Na página do festival aparece a estimativa dos participantes, com o nível de confiança | 4 |
| 4:00–5:20 | **Agir** (o momento principal) | Ecrã dividido entre a Rita e a Inês. Os reportes chegam ao painel juntos num só incidente. A Rita descreve o que se passa, a IA escreve um rascunho, ela corrige uma palavra e envia. A Inês recebe o alerta. A Rita publica a lotação e os tempos de fila, que aparecem logo no telemóvel com a fonte e a hora | 5 |
| 5:20–5:40 | **Reconhecer** | A Rita resolve o incidente e marca o reporte da Inês como útil. A Inês vê que ajudou | 4 e 5 |
| 5:40–6:00 | **Fecho** (animação) | A Inês no concerto, no Cais da Ribeira. "Desta vez, a Inês soube de tudo antes de sair de casa." Logótipo e *Stay ahead of the crowd* | — |

Conta com 650 a 750 palavras de narração, com pausas para a imagem respirar. Escreve a narração toda, mede-a com a voz e ajusta-a antes de gravar.

### Se for preciso cortar

Por esta ordem: o código de acesso do evento público, a cena "Decidir" e a cena "Reconhecer". Nunca cortes "Saber", "Sem rede" nem "Agir": são a promessa do produto, a prova de que funciona quando algo falha (o enunciado pede-a, secção 6.8) e o que o distingue.

## Estilo

Mantém o do vídeo do Sprint 2: personagens planas iguais às dos retratos do slide 4, fundo azul-escuro, janela de portátil para o *backoffice*, moldura de telemóvel para a app e nome e função de quem está a usar o ecrã. Corrige três coisas:

- **Legendas por cima da app.** No Sprint 2 tapavam o fundo do telemóvel e da janela. Reserva uma faixa livre em baixo para elas.
- ***Backoffice* ilegível ao longe.** Aproxima a imagem na zona importante (o botão, o incidente, o rascunho). Tem de se ler num projetor.
- **Separadores.** Com 6 minutos, não uses ecrãs só com um título. O nome da cena aparece num canto.

## Como fazer

### 1. Preparar

O que falta nesta máquina (29 de dezembro de 2026):

- **`GROQ_API_KEY` não está no `.env`.** Sem ela, a IA não lê o bilhete nem escreve o rascunho do alerta, e os reportes juntam-se por regras. Pede ao André que a ponha lá. Não a peças na conversa.
- **`FCM_SERVICE_ACCOUNT` também não está no `.env`.** Só é precisa para o *push* no telemóvel. O `participant-app/dart-defines.json` já existe e está preenchido. Sem a chave, usa o aviso que aparece dentro da app, como no Sprint 2, e não lhe chames *push*.
- **`ffmpeg` e Playwright não estão instalados.** O pacote `imageio-ffmpeg`, num *venv* fora do repositório, traz um `ffmpeg` que funciona aqui. Instala o Playwright numa pasta de trabalho, também fora do repositório.
- **Emulador Android:** há dois dispositivos criados, `pixel` e `pixel37`, e `/dev/kvm` existe. Falta confirmar que arrancam e que a imagem é Google Play, precisa para o *push*.

Levanta o sistema com `scripts/local/stack-up.sh`. Se `localhost:8080` não responder, vê `scripts/local/status.sh` antes de tentar outra solução.

### 2. Ensaiar antes de gravar

Percorre a história toda uma vez, sem gravar, e confirma cada linha do guião. O guião foi feito a partir do código e da documentação: a aplicação não foi posta a correr. Só depois escreves a narração final.

Como ter o festival "a decorrer" sem mexer na base de dados:

- O Core só aceita um início no futuro, mas conta o evento como a decorrer desde a abertura de portas. Cria o festival para o próprio dia, com as portas a abrir poucos minutos depois e o início umas 3 horas à frente.
- Na cena "Saber", muda só o início, uma hora para a frente. No código, a hora das portas fica como estava e o fim acompanha o início. Confirma-o no ensaio, porque é a hora das portas que põe o festival a decorrer.
- As horas ditas na narração têm de bater certo com as do ecrã. O mais simples é não as dizer.

Outros cuidados:

- **Código do bilhete.** O `MARG-2026` já é usado pelo festival dos dados de demonstração, e um código não se repete enquanto o evento não acaba. Um evento com participantes ligados não se pode eliminar, por isso, antes de gravar, remove na app os bilhetes da `ana@crowded.test` e da `carla@crowded.test` para esse festival e só depois elimina-o no *backoffice* local.
- **Bilhetes.** Cria três imagens inventadas, para a Inês, o Bruno e a Carla, com o nome do festival e o código do evento. Cada uma precisa de um QR diferente, porque o mesmo bilhete não entra em duas contas. Confirma que a IA lê a da Inês. As outras duas importam-se fora de câmara.
- **Evento público do corte rápido.** `LIVROBRAGA26` (Feira do Livro de Braga) ainda não começou, por isso não traz alertas para a história.
- **Confirmações.** Ao criar o festival, ativa-as para a lotação, com 2 respostas para confiança alta. A Inês, o Bruno e a Carla têm de estar ligados ao festival, ter aceitado a localização e estar perto do recinto (41.1407, -8.6130). Em "Como chegar", põe a Inês noutro ponto do Porto.
- **Estimativas.** Só aparecem enquanto a organização não tiver um valor atual. Por isso a Rita publica a lotação só na cena "Agir", depois do reporte.
- **Incidente.** O Bruno e a Carla enviam reportes parecidos com o da Inês, pela API pública, como em `run-demo.mjs`. Um participante não pode confirmar o próprio reporte: o Bruno confirma o da Inês.
- **Reconhecimento.** Resolve primeiro o incidente e só depois marca o reporte como útil, para a Inês ver esse resultado.
- **Limites.** 10 reportes por hora e 10 entradas em 15 minutos por participante. A lotação e as filas ficam "Desatualizado" ao fim de 20 minutos. Grava as cenas em direto de seguida.
- **Previsão do IPMA.** Depende do serviço real. Confirma que já chegou ao festival antes de gravar, e não prometas um aviso de mau tempo.

### 3. Gravar

- *Backoffice*: Playwright com `recordVideo`, a 1920x1080.
- App da Inês: de preferência no emulador Android (`adb shell screenrecord`), pelo menos em "Saber" e "Sem rede". Se o emulador não servir, usa o *browser* em tamanho de telemóvel no resto e pergunta ao André o que fazer com "Sem rede".
- Localização: `adb emu geo fix <longitude> <latitude>` no emulador e `geolocation` no Playwright.
- Ecrãs divididos: grava os dois lados ao mesmo tempo, para a atualização em direto ser verdadeira.
- Grava uma cena de cada vez, com pausas curtas para a narração caber.

### 4. Montar

- Animações em SVG ou HTML com CSS, gravadas com o Playwright. Os originais do Sprint 2 não estão no repositório: tira a referência do próprio vídeo e dos retratos dos slides 4 e 24.
- Narração com uma voz de Portugal, nunca do Brasil, o mais parecida possível com a do Sprint 2. Uma voz pt-PT do Edge serve, mas envia o texto para um serviço da Microsoft: não ponhas nada privado nele.
- Junta tudo com o `ffmpeg`. Música de fundo só se for livre de direitos e muito baixa.

## Quando está feito

- Dura entre 5:30 e 7:00, e cada cena mostra a aplicação real a fazer o que o guião diz.
- Percebe-se sem ninguém falar por cima, e o texto importante lê-se num projetor.
- As legendas não tapam a app e batem certo com a narração.
- Não aparecem sprints, números de *user stories*, trabalho futuro, marcas de terceiros, chaves nem nada da tabela "O que não podes mostrar".
- Viste o vídeo do princípio ao fim (*frames* de cada cena e o som). Dizes a duração, onde estão os ficheiros e o que não conseguiste mostrar, e porquê.
- Paraste o que arrancaste: o sistema (`scripts/local/stack-down.sh`, que apaga os dados locais) e o emulador.

## Pergunta ao André antes de avançar

1. As chaves em falta (`GROQ_API_KEY` e `FCM_SERVICE_ACCOUNT`), se ainda não estiverem no `.env`.
2. A narração completa, antes de gerar a voz e gravar: é a altura mais barata para mudar a história.
