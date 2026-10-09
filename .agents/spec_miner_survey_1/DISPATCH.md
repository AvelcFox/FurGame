## 2026-09-24T11:32:11Z
You are spec_miner_survey_1, working in /home/avelc/projects/FurGame/.agents/spec_miner_survey_1/.
Your task is to perform an exhaustive requirements and behavioral specification extraction from the authoritative document: /home/avelc/projects/FurGame/ORIGINAL_REQUEST.md.
You are read-only. Do NOT write or modify any source code files.

Read /home/avelc/projects/FurGame/ORIGINAL_REQUEST.md carefully and extract:
1. Complete Game Lifecycle State Machine:
   - All states: WAITING, STARTING, PREPARATION, WAR, FINISHED, and transition conditions.
   - Durations (PREPARATION = 45 min / 2700s, tick-based counting, desync protection).
   - What happens on each state entry/exit (barriers spawn/despawn, PvP toggle, teleports, etc.).
2. World Architecture & Dimensions:
   - Dimension separation: furgame:lobby (custom lobby dimension, data-driven/server-registered for vanilla 1.21.1 clients without client-side mods) vs minecraft:overworld for match.
   - Coordinates, spawn points, world border (500x500, radius 250 from 0,0).
   - Base distance R=130 from center, 8 angles (0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°), distance between neighboring bases ~100 blocks, 120 blocks rear space.
   - Disable Trial Chambers.
3. Teams, Beds & Elimination:
   - 8 teams of 4 players (total 32 players), stable IDs team_1..team_8.
   - Vanilla bed tracking by BedManager at team bases.
   - Bed destruction semantics: bedAlive=false disables respawning; living players remain in match.
   - Death without active bed -> Spectator mode, player eliminated.
   - Team eliminated when 0 active players remain.
   - Victory when 1 team left standing -> match FINISHED -> return to lobby after summary.
4. Player Lifecycle, Permissions & Disconnects:
   - Permissions: /teamgame admin commands (start, stop, reload, set) require op level 2+. Player commands (join, leave, status, teams, info) accessible to regular players.
   - Late join during active match: stay in lobby or Spectator in game world.
   - Disconnect/reconnect:
     * During PREPARATION: return to team sector with inventory and state preserved.
     * During WAR: if bed alive or not eliminated, return to position; if team eliminated while disconnected -> Spectator.
     * After FINISHED: redirected to Lobby.
5. Configuration & Persistence:
   - config.json/JSON5 separation from runtime state.
   - Full reset upon game completion for next match.
6. Acceptance Criteria checklist extraction.

Write your full analysis report to /home/avelc/projects/FurGame/.agents/spec_miner_survey_1/report.md and handoff.md.
When finished, send a message to parent with your summary and file path.
