# Basketball Tracker — Project Summary

This document describes the current local implementation of the Android app, server/API, and website. It explains the user experience and the flow of recorded data between the three parts. Deployed services were not tested for this document.

## 1. Project overview

Basketball Tracker is a basketball recording and statistics system centered on Afeka's team. A recorder uses the Android app to manage players and record a game as it happens. The server stores shared records and provides statistics through an HTTP API. The website lets viewers follow live games and explore results, players, and season performance.

| Part | Role | Main technologies |
| --- | --- | --- |
| Android app | Team management, game setup, live recording, and local statistics | Kotlin, Jetpack Compose, Room, Retrofit, WorkManager |
| Server and API | Shared storage, synchronization, game data, and statistical responses | Node.js, Express, PostgreSQL |
| Website | Live viewing, schedules, results, and statistical analysis | React, React Router, TanStack Query |

The diagram shows the system components and the data passed between them. Solid arrows carry actions, requests, and writes. Dotted arrows carry returned data and displayed results. Short labels and explicit line breaks keep the diagram readable in narrow document views.

```mermaid
%%{init: {"themeVariables": {"fontSize": "14px"}, "flowchart": {"htmlLabels": false, "useMaxWidth": true, "nodeSpacing": 30, "rankSpacing": 45, "diagramPadding": 24, "padding": 18}}}%%
flowchart TB
    Recorder["Game recorder"]

    subgraph Android["Android app"]
        UI["Recording UI<br/>and game logic"]
        Save["Ordered<br/>save queue"]
        Room[("Room<br/>local database")]
        Stats["Local statistics<br/>and summaries"]
        Worker["WorkManager<br/>sync scheduling"]
        Sync["Sync manager<br/>and API clients"]

        UI -->|"Events and drafts"| Save
        Save -->|"Local writes"| Room
        Room -.->|"Stored game data"| Stats
        Stats -.->|"Scores and stats"| UI
        Worker -->|"Run or retry sync"| Sync
        Room -.->|"Pending changes<br/>and live state"| Sync
        Sync -->|"IDs, receipts,<br/>and snapshot"| Room
    end

    subgraph Server["Server"]
        API["Express API<br/>validation and statistics"]
        DB[("PostgreSQL<br/>shared database")]

        API -->|"Writes and queries"| DB
        DB -.->|"Rows and receipts"| API
    end

    subgraph Website["Website in the browser"]
        Client["HTTP client<br/>and query cache"]
        Pages["React pages<br/>and charts"]
        League["Bundled league<br/>snapshot"]

        Pages -->|"Page data requests"| Client
        Client -.->|"JSON data"| Pages
        League -.->|"Standings<br/>and fixtures"| Pages
    end

    Viewer["Fans, players,<br/>and coaches"]

    Recorder -->|"Record actions"| UI
    UI -.->|"Live game view"| Recorder
    Sync -->|"Uploads, deletes,<br/>heartbeats and reads"| API
    API -.->|"Acknowledgements<br/>and full snapshot"| Sync
    Client -->|"GET requests<br/>and live polling"| API
    API -.->|"Games, players,<br/>events and stats"| Client
    Viewer -->|"Open pages"| Pages
    Pages -.->|"Results and<br/>live updates"| Viewer
```

**Recording:** actions pass through the save queue into Room. Stored events feed local statistics. This path works offline; the interface can preview actions while saving is still pending.

**Synchronization:** the sync manager reads persisted pending changes and uploads players/games before roster links and events. Server acknowledgements update local IDs and synchronization state. A full sync then downloads a snapshot and applies it to Room in one transaction, provided uploads succeeded and no local changes remain pending. Live recording uploads pending changes and sends eligible heartbeats without pulling a full snapshot. WorkManager supplies network-constrained background scheduling and retries.

**Website:** the browser requests shared data from the API and refreshes live views through polling, normally every three seconds. The server reads PostgreSQL and returns JSON; the website does not read Room or receive direct pushes from the recorder. League standings and league matches follow the separate bundled-snapshot arrow.

The app supports recording without an internet connection once the necessary information is available on the device. Sharing that information with the server and website requires a successful connection and synchronization.

## 2. What users can do in the Android app

The screenshots in this document were captured on the connected Samsung tablet using the real app screens with an isolated **Falcons (Demo)** game. The demonstration uses six fictional players and an in-memory database; its events are not uploaded to the server. The offline sync message visible in the free-throw screenshot is expected for this demonstration.

![App home showing the demo game, resume control, schedule, and season overview](docs/images/project-summary/01-home.png)

*Figure 1 — Home: resume the demo game, open the team schedule, or review the season overview.*

- **Manage the team:** add and edit players, maintain names and jersey numbers, select local player photos, and manage season membership. Players can be marked as having left a team and restored to eligibility while retaining their historical records. A photo selected on the device should not be assumed to be uploaded to the website.
- **Prepare games:** create a game or start a scheduled fixture, choose the available roster, and select the starting five. Game details distinguish the opponent, home/away setting, round, and playoff information where applicable.
- **Record games:** operate the clock, manage the lineup and possession, record shots and other actions, and follow guided prompts for related events.
- **Review and correct recording:** inspect the live action feed and statistics, undo the last action, or edit/delete a recorded action through the event editor.
- **Explore performance:** browse game history and summaries, player details, shooting maps, and season statistics using season filters.
- **Continue after interruptions:** resume persisted game state and unfinished recording prompts. Local saving and cloud synchronization have separate failure handling.

The detailed statistics depend on what the recorder enters. Accurate shot locations, substitutions, clock operation, and event attribution are necessary for reliable maps, minutes, and plus/minus.

## 3. A complete game flow

### 3.1 Before tip-off

1. **Review the season team.** Resolve any required membership review so that eligible players can be selected for the game.
2. **Open a scheduled fixture or create a new game.** A new game's setup collects the opponent, home/away setting, round, and relevant playoff details. Scheduled fixtures supply their existing game details.
3. **Choose the roster.** Select at least five eligible players from the team directory. The game roster identifies the players available for this specific game.
4. **Choose exactly five starters.** These must come from the selected roster. Starting-lineup records provide the basis for tracking who is on court.
5. **Start the game.** The app opens the live recording screen with the game clock initially paused. Record the opening jump-ball winner when prompted and start the clock when play begins.

![Scheduled game setup with six demo players selected for the game roster](docs/images/project-summary/02-roster.png)

*Figure 2 — Select the available roster. This example uses the scheduled-fixture setup; the player list scrolls to show the remaining players.*

![Starting lineup selection with Alex, Ben, Chris, Dan, and Eli selected and Finn on the bench](docs/images/project-summary/03-starters.png)

*Figure 3 — Choose five starters from the roster, then select Start game.*

The live screen brings together the score, period, clock, possession, players, court, action controls, and event feed. The recorder selects one of the team's players when an action requires individual attribution. Opponent actions are recorded at team level rather than against a separate opponent player roster.

![Live demo game showing a 5–3 score, shot locations, player statistics, action buttons, and linked event cards](docs/images/project-summary/04-live.png)

*Figure 4 — The populated live screen: select a player on the left, record shots on the court, use action controls below, and review the event feed on the right. The feed and player list scroll independently.*

### 3.2 Clock, periods, and possession

The recorder starts and pauses the clock and can correct the remaining time or period. Events retain their period and clock time, allowing the system to reconstruct the order of play and calculate statistics.

Personal-foul recording pauses the clock. Out-of-bounds controls allow play to be paused and possession awarded to either team. The app also records jump-ball winners and possession awards; possession is derived from the recorded sequence of actions.

Use the next-period control while the clock is stopped and any unfinished action has been resolved. It records the period transition and resets the clock for the new period. At an automatic period ending, the app closes the current players' on-court stints, so the recorder must establish the next lineup. The system also supports periods beyond regulation, shown as overtime on the website.

### 3.3 Recording reference

| Action | What the recorder does | Follow-up and recorded result |
| --- | --- | --- |
| Team field goal | Select the shooter and use the team's side of the court at the shot location. Tap and release for a miss; hold for approximately half a second for a make. | The court determines two or three points and stores coordinates and distance. A make opens the assist choice; a miss opens the rebound flow. |
| Opponent field goal | Use the opponent's side of the court with the same miss/make gestures. | Stores an opponent shot and its location. A made shot can be marked assisted; a miss opens the rebound flow. No opponent player identity is required. |
| Assist | After a team basket, select the assisting teammate or choose no assist. | Links the assist to the basket. Eligible teammates exclude the shooter. Opponent assists are recorded at team level. |
| Rebound | In the prompt after a miss, choose one of the team's on-court players or the opponent rebound option. | The app identifies offensive versus defensive rebound from which team missed and which team recovered the ball. |
| Block | Choose Block from the missed-field-goal follow-up. Select the blocker for a block by the team. | Records a block linked to the missed shot. An opponent block is recorded without an opponent player identity; the rebound decision follows. |
| Ball goes out after a miss | Choose Out of bounds in the rebound prompt and use possession controls as needed. | Pauses the clock without inventing a rebound. The prompt also allows closing without a rebound. |
| Team turnover | Select the responsible player, choose Turnover, and choose Steal, Out of bounds, or Other. | Records the turnover cause. Choosing Steal also records an opponent steal. |
| Opponent turnover / team steal | Choose Opponent Turnover and its cause. If caused by a steal, select the team's stealer. | Records the opponent turnover and, where applicable, the linked player's steal together. |
| Personal foul | Select the team's player and choose Personal Foul, or choose Opponent Foul for the other side. | Pauses the clock and opens a shooting/non-shooting foul flow, with free-throw choices. |
| Foul drawn | During an opponent-foul flow, select the team's player who drew the foul, or leave the player unspecified where offered. | Attributes the foul drawn and normally supplies the initial free-throw shooter. |
| Free throws | Choose the number of attempts, confirm/select the team's shooter where needed, then mark each attempt made or missed. | Stores individual attempts with their sequence number and total. A missed final non-technical free throw opens the rebound prompt. |
| Technical foul | Choose the team's or opponent's technical-foul control, then identify a player, bench, or coach as applicable. | Records the recipient category and guides the recorder through the technical free-throw flow. |
| Substitution | Choose an outgoing on-court player and an incoming roster player. | Records linked substitution-out and substitution-in events at the current game time. Individual in/out operations are also supported. |
| Jump ball / possession award | Choose the team that wins the jump ball or receives possession. | Records an explicit possession event. |
| Period transition | Stop the clock, resolve pending prompts, and advance the period. | Records the period end/start and initializes the next period's clock. |

The app limits the lineup to five players and prevents a player with five counted personal fouls from being substituted back in. Guided choices use the eligible on-court players. Pending recording flows must be resolved before conflicting operations such as substitutions, editing, undo, or ending the game.

The recorder chooses the number of free throws; this is not a fully automatic rules-officiating system. Personal-foul flows distinguish shooting from non-shooting fouls, and technical flows use their own attempt choices.

### 3.4 Example possession sequence

The following tablet screenshots show the actual guided recording prompts. They come from one short demonstration game; the illustrative sequence below explains the same kinds of decisions.

![Assist selection after Alex's made basket, offering eligible teammates or no assist](docs/images/project-summary/05-assist.png)

*Figure 5 — After Alex's made shot, choose Ben as the assister or select No assist. The basket is confirmed with the assist choice.*

![Rebound prompt after Chris misses, with block, player rebound, opponent rebound, and out-of-bounds options](docs/images/project-summary/06-rebound.png)

*Figure 6 — After a miss, attribute the rebound, record a block first if needed, or choose Out of bounds. The app classifies a team rebound here as offensive.*

![Turnover cause dialog offering Steal, Out of bounds, and Other](docs/images/project-summary/07-turnover.png)

*Figure 7 — Select the turnover cause. For an opponent turnover caused by a steal, the next choice identifies the team's stealer.*

![Second free-throw attempt for Ben with Made and Missed controls and the local-only sync message](docs/images/project-summary/08-free-throws.png)

*Figure 8 — Record each free throw separately. Ben has made the first attempt; the recorder now marks attempt two as made or missed. A final miss can lead to a rebound prompt.*

The following example illustrates the workflow rather than an existing game:

1. At **Q1, 9:40**, Player A makes a two-point shot. Select A and hold the shot location on the team's court. Choose Player B in the assist prompt. The system records A's basket and B's assist, adds two points, and retains the shot location and game time.
2. At **9:18**, the opponent misses. Tap the opponent's shot location and choose Player C in the rebound prompt. C receives a defensive rebound. If the shot was blocked, record the team's blocker before choosing the rebounder.
3. At **9:05**, Player A loses the ball to a steal. Select A, choose Turnover, then Steal. A receives a turnover and the opponent receives a steal. Conversely, an opponent turnover caused by a steal prompts for the team's stealer.
4. At **8:47**, the opponent fouls Player B while shooting. Choose Opponent Foul, mark it as shooting, select B as the player fouled, and choose two free throws. Record the first as made and the second as missed. The made attempt adds one point; the final miss opens a rebound choice.
5. Choose Player C for the rebound. C receives an offensive rebound because the team's free throw was the missed shot. Continue clock operation and recording as play resumes.

These linked actions supply more than the score: they support individual box scores, shooting percentages, rebounds, assists, steals, fouls drawn, the play-by-play, and possession tracking.

### 3.5 Correcting mistakes and recovering interrupted work

Use **Undo** to remove the latest logical action, or select an action from the event feed to edit or delete it. Related events can share an action group, so corrections operate on connected basketball actions rather than treating every row as unrelated.

The event editor exposes supported corrections such as the player, assist attribution, shot location, and possession-award team. Shot location changes can also change the two/three-point classification. Available edits depend on event type; the editor validates changes before saving.

![Production event editor for Alex's made basket with shooter and shot-location controls](docs/images/project-summary/09-edit.png)

*Figure 9 — Review and correct a recorded action. This scrollable editor shows the shooter and shot location, with the linked assist further down; Save changes activates after a valid change.*

Recorded data is persisted through an ordered local save queue. Some interface feedback is shown before the disk write finishes, so a visible preview is not itself confirmation of durable storage. If local saving fails, the app reports that actions are waiting to save and provides a retry path before continuing. Unfinished choices, including assist, turnover, foul/free-throw, and rebound flows, have persisted drafts that can be restored after reopening the game.

### 3.6 Ending the game and reviewing performance

Resolve unfinished prompts and use the end-game action. The app stops the clock, closes remaining on-court stints with substitution-out records, calculates the recorded score, and marks the game finished in a local transaction. This also supports a manual early ending at the current clock time.

The summary provides the result, period scoring, sortable player box scores, shooting information, and player-level game details. Recorded substitutions and scoring events produce playing time and plus/minus. Shooting events produce makes, attempts, percentages, and shot maps; other events produce rebounds, assists, turnovers, steals, blocks, fouls, and related performance measures such as PIR (Performance Index Rating).

Finished games remain available in history and contribute to the applicable season statistics. Finishing locally and publishing the final result to the server are separate steps.

![Completed demo game showing Afeka's 6–3 win, quarter scores, team totals, and shooting](docs/images/project-summary/10-summary.png)

*Figure 10 — The short demo ends early with a 6–3 result. The summary combines the final score, period scoring, team totals, and shot map.*

![Player box score for the completed demo game showing individual performance columns](docs/images/project-summary/11-box-score.png)

*Figure 11 — Scroll down in the same summary to compare the players' recorded statistics. Column headers support sorting, and player rows open individual game details.*

## 4. How the app works with the server and API

### 4.1 Data and responsibilities

Room is the Android app's persistent local database. Repositories and view models use it to store game state and events and to update the interface. Retrofit API clients exchange records with the Express server, which stores shared data in PostgreSQL and exposes game and statistical responses to both clients.

| Entity | Information it represents |
| --- | --- |
| Player | Player identity, jersey number, and season membership |
| Game | Opponent, date, season, home/away and round/playoff details, score, status, period, and clock state |
| Game roster | The relationship between a game and each participating team player |
| Event | A recorded basketball action, associated game/player, period, time, and relevant metadata |

Event metadata can include an assisting player, shot coordinates and distance, turnover cause, possession team, free-throw attempt number, foul information, and score at the event. Substitution records establish who is on court. Scores and statistical views are derived from these records, with game rows also holding summary and live state.

### 4.2 Main API areas

| API area | Examples | Purpose |
| --- | --- | --- |
| Games | `GET /games`, `GET /games/:gameId`, `GET /games/live`, game create/update/delete routes | Fixtures, game details/statistics, live game discovery, and shared game management |
| Live contact | `POST /games/:gameId/heartbeat` | Publish recorder contact and eligible live clock/possession/foul state |
| Players | `GET /players`, `GET /players/:playerId`, player create/update/delete routes | Directory, player statistics, and shared player management |
| Roster | `GET /roster`, `POST /roster` | Connect participating players to games |
| Events | `POST /events/batch`, `POST /events/delete`, `POST /events/acknowledgements`, `GET /events` | Upload actions, propagate deletions, recover uncertain uploads, and read events |
| Statistics | `GET /stats/season`, `POST /stats/season/refresh` | Retrieve season statistics and request their refresh |
| Sync protocol | `GET /sync/capabilities`, `GET /sync/snapshot`, `POST /sync/mutation-acknowledgements` | Compatibility checks, complete shared snapshots, and recovery of game/player mutation receipts |

These are representative existing interfaces, not a complete endpoint specification. The website reads the server's data; it does not read the device's Room database directly.

### 4.3 Synchronization, step by step

1. **Persist locally.** A recorded action is written on the device, with pending synchronization state. Local identifiers connect games, players, rosters, and events before server identifiers exist.
2. **Check compatibility and serialize synchronization.** The sync manager checks the server's capabilities and requires protocol version 3 or later. A shared lock prevents overlapping sync passes from racing each other.
3. **Recover uncertain previous requests.** Before sending new dependent changes, the app checks event acknowledgements and game/player mutation receipts. If the server committed a request but the response was lost, these receipts allow the device to recognize the successful operation.
4. **Upload players and games.** These parent records must exist remotely before their roster links and events can be uploaded. Returned remote IDs are mapped to local records. If a game update fails, dependent uploads for that game are blocked for that pass.
5. **Upload roster relationships.** Each relationship uses the resolved server game and player IDs.
6. **Upload pending events.** Events are grouped by logical action where an action-group ID exists and otherwise by their stable synchronization key. Each upload includes the relevant server references and expected game version. The app marks events as uploading and only marks them synchronized after validating their acknowledgements.
7. **Propagate edits and deletions.** Edits produce replacement event records and mark the previous records for deletion. For linked actions, the previous cloud action is retained until its pending replacement is acknowledged. Undo/deletion is propagated through the same synchronization mechanism.
8. **Publish completion after event work.** For an existing remote game, a finished-state update is deferred while its event uploads or deletions remain pending. This helps the final published game include its last recorded actions.
9. **Download a complete snapshot.** A full synchronization uploads first, then downloads players, games, rosters, and events together. If uploads fail or new local changes remain pending, the pull does not proceed and overwrite them.
10. **Apply the snapshot transactionally.** The app resolves server IDs back to local IDs and applies the import in a Room transaction. Server deletions are reflected locally, including handling missing previously synchronized game/roster/event records from older server behavior. A failed import rolls back instead of leaving a partially imported database.

There are two important paths: **full synchronization** uploads and downloads, while the **live upload path** sends pending changes and then attempts a heartbeat. A heartbeat requires an eligible synchronized live game and does not substitute for uploading its events.

### 4.4 Reliability and conflict handling

- **Duplicate prevention:** stable synchronization keys identify records across retries. Mutation keys and server receipts help recognize game/player updates that already committed.
- **Safe acknowledgement:** local revisions distinguish the version that was uploaded from newer edits made during an in-flight request. New work remains pending rather than being accidentally marked uploaded.
- **Version conflicts:** server-version checks can reject stale writes with HTTP 409. The app preserves local changes and reports that the conflict needs review. This is not an automatic merge of competing recorders' changes.
- **Deletion tracking:** pending deletions and server deletion markers let removals reach other clients instead of silently reappearing on the next download.
- **Offline retry:** cloud failures leave locally saved work pending. WorkManager requests require network connectivity and retry failures with exponential backoff, starting from a configured ten-second delay.
- **Background maintenance:** initialization requests an immediate sync and registers periodic work at a fifteen-minute interval. Android controls actual execution timing; it is not an exact fifteen-minute delivery guarantee.
- **Live publication:** saved live actions trigger uploads, with a short debounce to combine closely spaced changes. Clock publication also uses a throttled path of roughly five seconds unless an immediate update is requested.
- **Compatibility failure:** an absent/unsupported sync protocol reports that a server upgrade is needed. Rapid automatic retries cannot fix an incompatible backend; later scheduled or manual synchronization can check again.

For example, if the recorder loses connectivity during Q2, locally saved events remain available in the app. The website can only show the last shared state. When connectivity returns and synchronization succeeds, pending events and corrections upload, acknowledgements update local state, and a full sync can import the shared snapshot. The website sees the new state on subsequent successful reads.

## 5. What users can see on the website

### 5.1 Home, schedule, and results

The home page presents the team's season overview, recent completed results, and performance context. Live game cards surface active games with scores, period, and confirmed clock state and link directly to their game pages.

The Games page combines scheduled, live, and finished fixtures, with season selection and an all-seasons view. Rows show opponents, home/away ordering, round information, dates, available start times, status, and final win/loss/draw indicators.

A finished result can exist without recorded events. Such a result is shown as having no statistics available rather than offering an empty statistical summary. Scheduled fixtures likewise do not imply that a game has already been recorded.

### 5.2 Game pages and live viewing

For games with recorded data, viewers can explore:

- **Scoreboard and period scores:** game identity, teams, result or live score, period, and score by period.
- **Box score:** each team player's recorded performance, including scoring, shooting, rebounds, assists, and other tracked statistics.
- **Play-by-play:** the sequence of game actions with time and player/team context.
- **Team statistics:** side-by-side comparison of the two teams' recorded totals and shooting.
- **Shot map:** recorded locations and outcomes for both teams' field goals.
- **Momentum chart:** how the score difference changes as scoring events occur.
- **Live court presentation:** a visual presentation of incoming live actions and game state.

The layout adapts to screen width. On wide screens, play-by-play can appear beside the main statistics; smaller screens expose it as a tab alongside Box Score, Team Stats, and Shot map.

Live game discovery and live game details normally poll the API every three seconds. The schedule also refreshes on a three-second interval. The live clock shows the **last confirmed game time**, rather than inventing a countdown between snapshots. Recorder contact is used to detect interruption, with a fifteen-second threshold in the current client logic.

Consequently, live viewing is near real time, with delay determined by device saving, upload success, server response, and website polling. A successful browser refresh cannot recover actions still pending on an offline recorder.

### 5.3 Players and season analysis

The Players page lists the team's players with season-based membership filtering. Individual player pages combine a profile with season averages, a season shot map, detailed statistical information, and a game log linking performance back to individual games.

The Season Statistics page provides player season statistics and shooting information, allowing viewers to compare contributions across the selected season. Season selection keeps historical performance separate from the current team's membership and results.

### 5.4 League information and display preferences

The League page shows published standings and league matches. Viewers can filter matches by team, stage, round, and status. Its source is a bundled league snapshot, including its update information and published standings; it is separate from the app-to-server event synchronization flow. Publishing a newer league snapshot requires updating that supplied data.

The website supports Hebrew and English, adjusts text direction accordingly, and offers light/dark display preferences. Its responsive layout supports viewing on phones as well as larger screens.

## 6. Source references

The descriptions above were checked against the local source. These entry points help maintainers follow the implementation:

- **App setup and recording:** [game setup](<app/src/main/java/com/example/basketballtracker/features/newgame/ui/NewGameSetup.kt>), [live recording view model](<app/src/main/java/com/example/basketballtracker/features/livegame/ui/LiveGameViewModel.kt>), [court gestures](<app/src/main/java/com/example/basketballtracker/features/livegame/ui/panels/FullCourtPanel.kt>), and [recording repository](<app/src/main/java/com/example/basketballtracker/features/livegame/data/LiveGameRepository.kt>).
- **App synchronization:** [sync manager](<app/src/main/java/com/example/basketballtracker/core/data/db/SyncManager.kt>), [background scheduler](<app/src/main/java/com/example/basketballtracker/core/data/db/SyncScheduler.kt>), and [worker](<app/src/main/java/com/example/basketballtracker/core/data/db/SyncWorker.kt>).
- **Server:** [API setup](<../Basketball Tracker API/basketball-backend/src/app.js>), [sync storage](<../Basketball Tracker API/basketball-backend/src/syncStore.js>), and [snapshot implementation](<../Basketball Tracker API/basketball-backend/src/syncSnapshot.js>).
- **Website:** [routes](<../Basketball-Tracker-Web/basketball-stats-web/src/App.jsx>), [game view](<../Basketball-Tracker-Web/basketball-stats-web/src/components/GameDetails.jsx>), [live game cards](<../Basketball-Tracker-Web/basketball-stats-web/src/components/LiveGames.jsx>), [confirmed clock logic](<../Basketball-Tracker-Web/basketball-stats-web/src/utils/liveClock.js>), and [league snapshot integration](<../Basketball-Tracker-Web/basketball-stats-web/src/data/leagueStandings.js>).
