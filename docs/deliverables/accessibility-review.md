# Accessibility Review

The review of the principal user journeys against [WCAG 2.1](https://www.w3.org/TR/WCAG21/) level AA on mobile (NFR-018, DoD-14), made on 25 December 2026 on the local stack. It records what was found, what was fixed and what is still open.

**Result:** every blocking issue found was fixed. A pass with a real screen reader on a phone is [still to do](#not-verified).

## Scope and Method

| Journey ([Product Vision](product-vision.md#principal-user-workflows)) | Pages |
|---|---|
| Sign in and connect to an event | Participant app: sign-in, events, ticket import and its results, access code |
| Get notified of changes | Participant app: notifications and their settings, history, change |
| Check conditions and decide | Participant app: event, estimates, directions, entry code, requests |
| Report and be recognized | Participant app: report, its result, recognition, account |
| Manage an event | Backoffice: events, event, new event, live, crowd and queues, incidents, alert, requests |

| Check | How |
|---|---|
| Automated, participant app | `participant-app/test/screens/principal_journeys_accessibility_test.dart`, in CI: 32 pages at 375 px, at 375 px with text at 200% and at 320 px. Nothing is cut, contrast is enough, every page has a heading, every field a name, and every button and link can be activated and focused |
| Automated, in the browser | [axe-core](https://github.com/dequelabs/axe-core) 4.14 with its WCAG 2.1 A and AA rules at 375 px, on both apps with the demo data. It cannot measure contrast in the participant app, which draws on a canvas: the tests above do |
| Automated, backoffice | The axe tests of its pages, in CI |
| By hand | Keyboard on the main pages, and what each page exposes to a screen reader (its accessibility tree) |

**Blocking** means that someone could not finish the journey.

## Issues Found

### Blocking, all fixed

| # | App | Issue | Criterion | Fix |
|---|---|---|---|---|
| 1 | Participant | A screen reader found only a button in English, "Enable accessibility", and no page | 4.1.2, 1.3.1 | The accessibility tree is on from the start on the web |
| 2 | Participant | "Reportar", "Adicionar evento", "Notificações", "Mais opções", the event cards and the entry code button were announced but could not be activated | 4.1.2 | They expose their action |
| 3 | Participant | Text fields had no name: email and password were read as "text field" | 4.1.2, 3.3.2 | Each field is named after its label |
| 4 | Participant | "Entrar" and "Criar conta" on the sign-in page, and the map's credit, could not be reached with the keyboard | 2.1.1 | They take the focus |
| 5 | Participant | Text at 200% was cut on the event cards, the tab bar, the sign-in page and the error message | 1.4.4 | They grow with the text |

### Not blocking, fixed

| # | App | Issue | Criterion | Fix |
|---|---|---|---|---|
| 6 | Participant | The keyboard focus could not be seen on dark buttons and cards | 2.4.7 | A blue and white ring around the focused control |
| 7 | Participant | The titles of the main pages were not headings | 1.3.1, 2.4.6 | They are |
| 8 | Participant | The installed app was locked to portrait | 1.3.4 | Any orientation |
| 9 | Participant | The source of an event's information was not read on its card | 1.3.1 | It is part of the card's text |
| 10 | Both | Initials of the avatar: contrast of 4.25:1, below 4.5:1 | 1.4.3 | Lighter background, 4.57:1 |
| 11 | Both | Switches were hard to tell from the background, on and off (as low as 1.4:1; 3:1 is needed) | 1.4.11 | Darker track, at least 3:1 on white |
| 12 | Backoffice | The event selector's name left out the text it shows | 2.5.3 | Its name contains it |
| 13 | Backoffice | Phones had no main heading, and every page the same title in the browser | 1.3.1, 2.4.2 | One main heading, and a title per page |

### Open

| # | App | Issue | Criterion | Why it does not block |
|---|---|---|---|---|
| 14 | Participant | Every page has the title "Crowded" in the browser | 2.4.2 | The title names the app, and each page's heading names the page |
| 15 | Backoffice | "New event" and an incident's page share the title of their list | 2.4.2 | Their content names them |
| 16 | Participant | A long event name is cut with "…" on its card on narrow phones, the event's own page included | 1.4.10 | A screen reader reads it whole, and it is shown whole above 130% text; the card could give it a second line |

## Never by Colour Alone

Crowd levels show their name and the number of bars filled ("Lotado", 4 of 4). Alerts, changes and statuses show an icon and a text, and unread notifications are announced as "Não lida". The colours of the "moderate" and "high" bars are below 3:1 on white, which is allowed because the level is written next to them.

## Not Verified

- **A real screen reader.** The accessibility tree was read, not listened to. VoiceOver on iPhone and TalkBack on Android must be tried by a person: sign in, open an event, read its alerts and send a report.
- **Notifications and camera of the phone:** reading a QR code with the camera, and push notifications, need a device.
- **Platform administration** (organizations and members) is not a principal journey.
- **People with disabilities** did not take part in this review.
