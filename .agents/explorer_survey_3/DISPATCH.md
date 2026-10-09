## 2026-09-24T11:32:11Z

Task: Investigate the mathematical geometry of radial sectors and the BlockDisplay barrier system.
Authoritative request: /home/avelc/projects/FurGame/ORIGINAL_REQUEST.md.
Read-only: Do NOT modify source code files.

Scope:
1. TerritoryBoundary Mathematics:
   - Center point (centerX, centerZ) (default 0.0, 0.0).
   - 8 sectors with 45° step: Sector 0: [0°, 45°), Sector 1: [45°, 90°), ..., Sector 7: [315°, 360°/0°).
   - Coordinate conventions: Minecraft X (East), Z (South). Note: standard atan2(z, x) vs Minecraft yaw / coordinate angles. Be mathematically precise about angle calculation, normalization to [0, 360), sector indexing, and edge boundaries.
   - isInside(double x, double z, int sectorId): checks if point is within sector angle bounds AND within world border radius (e.g. 250 blocks).
   - crossed(double x1, double z1, double x2, double z2, int sectorId): determines if the movement vector from (x1, z1) to (x2, z2) crosses any sector ray or outer boundary.
   - getNearestValidPosition(double x, double z, int sectorId): projects an invalid (outside) point back into the valid sector interior with a safety margin (e.g., 0.5 - 1.0 block inside the boundary).
2. Server Collision & Enforcement in PREPARATION phase:
   - Server-side tick check on player movement (ServerTickEvents.END_SERVER_TICK or movement listener).
   - Detecting boundary crossing, ender pearls, teleports, or desync.
   - Emergency snap-back / repositioning to nearest valid position.
3. BlockDisplay Barrier Segments:
   - Visualizing the 8 radial dividing rays (at 0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°) from R_inner (or center) to R_outer (250 blocks).
   - Minecraft 1.21.1 Display.BlockDisplay entity capabilities: scale transformation (e.g., stretching a tinted glass block or barrier block into a long wall segment), translation, rotation.
   - Wall height (e.g., Y: -64 to Y: 320 or reasonable player range).
   - How to spawn them efficiently using minimal entity count (stretching block display entities along the 8 radial lines).
   - Entity tracking, lifecycle management, and clean despawn upon transition to WAR (or /teamgame stop) ensuring zero leftover barrier entities.

Write full findings to /home/avelc/projects/FurGame/.agents/explorer_survey_3/report.md and handoff.md.
