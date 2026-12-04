# Handoff: vídeo de aceitação da Sprint 2

## Objetivo

Fazer um vídeo com 15 minutos no máximo (o alvo é cerca de 13) que mostre ao cliente, do ponto de vista funcional, o que a Sprint 2 entregou, para aceitação. O vídeo conta uma história com as personas do produto num mundo real animado, cortada com gravações reais da aplicação.

O resultado é um ficheiro MP4 em 1080p, com narração em português europeu e legendas. Não entra no repositório e não se faz *commit* de nada.

## Fontes que tens de ler primeiro

- Personas: `docs/deliverables/product-vision.md`, secção Personas (Inês, Miguel e Rita).
- Dados de demonstração: `database/seed/R__demo_data.sql`. As contas e palavras-passe estão em `database/README.md`.
- Como pôr o sistema a correr: `AGENTS.md` (Live pass) e `scripts/local/`.
- Histórias da Sprint 2: `gh issue list --milestone "Sprint 2" --state all`. Abre uma história quando precisares de confirmar o que ela faz.

## Regras

- Mostra só o que existe e funciona. As personas também falam de inquéritos, de rascunhos de alertas feitos pela IA e de reportes dos participantes, mas isso não foi feito na Sprint 2 e fica fora.
- Não mostres histórias técnicas (CI/CD, *logs*, infraestrutura, base de dados).
- Não fales do que vem na Sprint 3. O fecho é só um resumo do que se viu.
- Não ponhas números de histórias nem identificadores de requisitos no vídeo.
- A narração e as legendas são em português europeu, com palavras simples. Os termos em inglês vão em itálico nas legendas.
- Não uses marcas reais de terceiros (plataformas de bilhetes, redes sociais) nas imagens. Na narração fala apenas em "a plataforma de bilhetes" ou "as redes sociais".
- Não alteres código da aplicação nem dados reais. Os dados de demonstração podem ser repostos com `scripts/local/reset-db.sh`.

## Personagens

Todas existem nos dados de demonstração, por isso os ecrãs batem certo com a história.

- Inês, 24 anos, estudante universitária no Porto e participante. Usa uma conta de participante da demonstração ou uma conta nova, registada na cena 4.
- Miguel Sousa, 35 anos, diretor de produção do Festival Margens do Douro, da Ribeira Live (`equipa@ribeira-live.test`).
- Rita Ferreira, 29 anos, responsável de *front-of-house* do mesmo festival e membro da Ribeira Live (`novo@ribeira-live.test`). Nos dados ainda tem a palavra-passe temporária.
- A administradora do Crowded, sem nome (`admin@crowded.test`).
- Teresa Gomes, da Associação Sons do Minho, outra organização (`geral@sons-do-minho.test`).

Eventos: o Festival Margens do Douro (com bilhete, código MARG-2026, Cais da Ribeira, Porto) e o Concerto na Avenida (público, código de acesso AVENIDA26, Avenida dos Aliados).

## Guião

| Tempo | Cena | Histórias |
|---|---|---|
| 0:00–0:45 | Abertura. A Inês chega a uma sala com um papel na porta a dizer "Cancelado". O Miguel publica a mesma mensagem em três sítios e nunca sabe se toda a gente a viu | — |
| 0:45–2:00 | A administradora cria a Ribeira Live e as contas do Miguel e da Rita. A Rita entra pela primeira vez e troca a palavra-passe temporária | #140, #141 |
| 2:00–3:30 | O Miguel cria o festival com datas, abertura de portas, local, tipo, distrito e o código impresso no bilhete. Corrige o tipo, que tinha escolhido errado, e junta a imagem do cartaz | #36, #172 |
| 3:30–5:00 | A Inês regista-se, entra e, depois de fechar e reabrir a app, continua com a sessão aberta | #59, #194 |
| 5:00–6:45 | A Inês importa o bilhete do festival em PDF e a IA liga-o pelo código. O bilhete desfocado de um amigo fica pendente até ele escrever o código à mão. Nos Aliados, a Inês lê o QR do cartaz do Concerto na Avenida. O amigo dela escreve o código AVENIDA26 | #20, #23, #22, #145, #139 |
| 6:45–7:30 | Os eventos da Inês, cada um com a última alteração e os alertas ativos | #24 |
| 7:30–10:00 | Ecrã dividido entre a Rita na tenda de produção e a Inês em casa. Primeiro a app diz que ainda não há informação publicada. Depois a Rita publica a lotação Moderada, os tempos de fila e o alerta "Portão B fechado, use o portão C", e por fim a lotação Lotado. Cada valor aparece logo no telemóvel, com a fonte e a hora. Pode passar a meia-noite com o festival ainda ativo | #39, #40, #41, #51, #52 |
| 10:00–11:00 | Nuvens sobre o Douro. No festival aparecem a previsão do IPMA e um aviso para o Porto | #55 |
| 11:00–12:15 | O Miguel adia o segundo dia. A Inês recebe a notificação e abre o centro de notificações e o histórico de alterações | #37, #33, #92, #34 |
| 12:15–12:45 | Um segurança animado barra a Inês à entrada da tenda: um participante não entra no *backoffice*. A Teresa não consegue editar o festival | #60 |
| 12:45–13:15 | Fecho com o concerto no Cais da Ribeira e um resumo do que se viu | — |

Os números das histórias servem só para confirmar o que cada cena mostra.

## Como fazer

1. Põe o sistema a correr com `scripts/local/stack-up.sh` (`.ps1` no Windows), que constrói tudo a partir da cópia de trabalho com os dados de demonstração. Nesta máquina, `localhost:8080` pode não responder a partir do *host*. Se isso acontecer, põe um *proxy* à frente do *gateway* e usa outra porta, ou pergunta como foi feito da última vez.
2. Grava os ecrãs reais com o Playwright e `recordVideo`: o *backoffice* num ecrã de portátil (1920x1080) e a app do participante num ecrã de telemóvel. Grava uma cena de cada vez, com pausas curtas, para a narração caber.
   - Para o QR, o Chromium aceita uma câmara falsa (`--use-fake-device-for-media-stream` com `--use-file-for-fake-video-capture`, a partir de um vídeo `.y4m` do cartaz com o QR do Concerto na Avenida).
   - Para o bilhete, cria dois PDFs falsos do festival com o código MARG-2026: um legível e outro desfocado. Não uses bilhetes reais.
   - A importação usa o Groq (ADR 0020). Se não houver chave configurada, para e pergunta.
   - Antes da cena da Rita, repõe a base de dados para ela ainda ter a palavra-passe temporária. O festival já existe nos dados, por isso grava a criação da cena 3 com uma cópia com outro nome ou numa base de dados sem ele, e usa o festival nas cenas seguintes.
3. Faz as cenas do mundo real como animações simples, em SVG ou HTML com CSS, gravadas com o Playwright: personagens planas e coerentes do princípio ao fim, a Ribeira e o Douro como cenário. Põe as gravações reais dentro de uma moldura de telemóvel ou de portátil desenhada.
4. Gera a narração com uma voz de português europeu (por exemplo, uma voz pt-PT do Windows ou do Edge) e as legendas em SRT. Confirma que a voz é de Portugal e não do Brasil.
5. Junta tudo com o `ffmpeg`: cenas, narração, legendas e uma música de fundo sem direitos (ou nenhuma). Exporta em MP4 H.264 com 1080p.
6. Guarda o MP4, o SRT e o texto da narração numa pasta fora do repositório e diz onde estão.

## Quando está feito

- O vídeo tem 15 minutos no máximo e cada cena mostra o ecrã real a fazer o que o guião diz.
- Não aparecem trabalho futuro, números de histórias nem marcas reais.
- A narração é em português europeu e as legendas batem certo com ela.
- Antes de dar o vídeo como pronto, vê-o do princípio ao fim (*frames* de cada cena) e diz o que não conseguiste mostrar e porquê.

Se alguma funcionalidade não correr como o guião descreve, não a simules: diz qual é e pergunta à Margarida o que fazer.
