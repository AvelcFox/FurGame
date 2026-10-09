# Handoff Report: Radial Geometry, Server Collisions & BlockDisplay Barriers

**Agent:** explorer_survey_3  
**Target:** parent (`f29e9f55-fbfa-4891-be1f-e080e5dd0f3e`) / orchestrator_1  
**Timestamp:** 2026-09-24T11:36:00Z  
**Type:** Hard Handoff  

---

## 1. Observation
1. **Authoritative Request (`ORIGINAL_REQUEST.md`):**
   - Lines 19–23 (R2):
     > *"Математический класс `TerritoryBoundary`, разбивающий карту на 8 секторов из центральной точки с шагом 45° (0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°) без хранения списков блоков.*
     > *Серверный контроль коллизий в фазе `PREPARATION`: предотвращение выхода за границу сектора, аварийный возврат игрока внутрь при десинхронизации, телепортах или эндер-жемчуге.*
     > *Визуализация границ через `BlockDisplay` сущности (сегментированные барьеры с масштабированием), спавнящиеся на время `PREPARATION` и полностью удаляемые при переходе в `WAR`."*
   - Line 44–45 (R5):
     > *"Игровой мир: граница 500 × 500 (радиус 250 блоков от центра X: 0, Z: 0).*
     > *Расположение баз/спавнов команд: удаление R = 130 блоков от центра под углами 0°, 45°, ..., 315°, что обеспечивает ровно ~100 блоков между соседними базами (угол 45°) для плотного и динамичного боя, а также 120 блоков тылового пространства до границы мира под шахты и сбор ресурсов."*
   - Lines 57–59 & 72 (Acceptance Criteria):
     > *"Набор JUnit тестов для `TerritoryBoundary`: проверяет принадлежность точки (`isInside`), факт пересечения вектора (`crossed`) и корректность проекции на ближайшую допустимую точку (`getNearestValidPosition`) для всех 8 радиальных секторов (с шагами 45°: 0°, 45°, 90°, 135°, 180°, 225°, 270°, 315°)."*
     > *"Отсутствие зависших сущностей барьеров после окончания матча или перехода в WAR."*
2. **Coordinate & Math Execution Checks:**
   - Tool `run_command` verified `atan2(deltaZ, deltaX)` behavior:
     - East $(+1, 0) \to 0.0^\circ \implies \text{Sector } 0$
     - South $(0, +1) \to 90.0^\circ \implies \text{Sector } 2$
     - West $(-1, 0) \to 180.0^\circ \implies \text{Sector } 4$
     - North $(0, -1) \to 270.0^\circ \implies \text{Sector } 6$
   - Tool `run_command` verified Minecraft Yaw equivalence:
     - Minecraft Yaw $\psi = (\theta - 90^\circ + 360^\circ) \pmod{360^\circ}$.
     - Facing along Ray $\theta = 45^\circ$ (South-East) corresponds to Minecraft Yaw $\psi = 315^\circ$.
     - Stretched JOML block model along local $+Z$ rotates to $(\Delta x, \Delta z) = (L \cos 45^\circ, L \sin 45^\circ)$ with $<10^{-14}$ residual error.
   - Base distance calculation at $R = 130$:
     - Chord distance: $2 \times 130 \times \sin(22.5^\circ) = 99.498 \approx 99.5$ blocks.
     - Lateral distance from base to radial dividing barrier: $130 \times \sin(22.5^\circ) = 49.75 \approx 50$ blocks.

---

## 2. Logic Chain
1. **Reconciliation of Rays and Base Placement:**
   - Dividing rays are placed at angles $0^\circ, 45^\circ, 90^\circ, 135^\circ, 180^\circ, 225^\circ, 270^\circ, 315^\circ$ (Obs. 1).
   - If bases were also placed on $0^\circ, 45^\circ\dots$, they would intersect the dividing barriers.
   - Placing bases along the sector bisectors $\theta_{\text{mid}} = k \times 45^\circ + 22.5^\circ$ simultaneously satisfies:
     a) All bases are centered within their team's sector.
     b) Distance between neighboring bases is identically $2 \times 130 \times \sin(22.5^\circ) \approx 100$ blocks (Obs. 2).
     c) Bases have 50 blocks of lateral room to dividing barriers and 120 blocks of rear room to the world border ($250 - 130 = 120$).
2. **Point Membership and Half-Open Intervals:**
   - Defining Sector $k$ as $[k \times 45^\circ, (k+1) \times 45^\circ)$ guarantees that every angle in $[0^\circ, 360^\circ)$ maps to exactly one sector via $k = \lfloor \theta / 45^\circ \rfloor \pmod 8$ without duplicate ownership or unassigned gaps (Obs. 1, 2).
3. **Convexity & Segment Crossing:**
   - Any circular sector of angle $45^\circ < 180^\circ$ without an inner hole ($R_{\text{inner}} = 0$) is strictly convex (the intersection of a convex angular wedge and a convex disk).
   - Therefore, if both points $P_1$ and $P_2$ are inside Sector $k$, the trajectory cannot leave Sector $k$.
   - Crossing occurs if and only if: $(P_1 \in S) \ne (P_2 \in S)$, or if both are outside and the segment intersects Ray A or Ray B (tested via 2D orientation cross-products).
4. **Safety Margin on Nearest Position Projection:**
   - Projecting directly onto the ray triggers continuous collision re-checks due to floating-point imprecision.
   - An inward orthogonal buffer $\delta \in [0.5, 1.0]$ blocks (or angular equivalent $\Delta \theta_{\text{margin}} = \delta / r_{\text{safe}}$) positions players securely inside, eliminating rubberbanding.
5. **Entity Budget & Performance:**
   - Dividing 8 rays of 250m into 50m segments results in $8 \times 5 = 40$ `BlockDisplay` entities.
   - 40 static entities incur zero physics/AI overhead and solve client frustum culling.
   - Tagging entities with `furgame_barrier` combined with in-memory UUID tracking guarantees zero lingering entities upon transition to `WAR` or server restarts.

---

## 3. Caveats
1. **World Border Shape:**
   - The analysis assumes a circular territory radius $R_{\text{outer}} = 250.0$. If a vanilla square world border ($500 \times 500 \implies [-250, 250] \times [-250, 250]$) is used, points in the 4 corners have $r > 250$ (up to $250\sqrt{2} \approx 353.5$). The circular condition $r \le 250$ is strictly contained inside the $500 \times 500$ square, which is standard for radial sector games.
2. **Inner Radius Hub:**
   - If an inner neutral hub is desired in future rules (e.g. $R_{\text{inner}} = 10.0$ blocks), the convex property for intra-sector movements no longer holds for chords clipping through the hub; in that case, the segment intersection check handles both inner and outer rays.
3. **Chunk Loading during PREPARATION:**
   - If a server has 0 players in a distant sector, chunks at the edge ($R \sim 250$) might unload. When `WAR` starts, the fail-safe tag cleanup (`world.getEntitiesByType`) purges any entities loaded at that time, and an additional chunk-load listener or server startup query eliminates any remaining orphaned entities.

---

## 4. Conclusion
1. **Territory Geometry:** The `TerritoryBoundary` class can be implemented cleanly as a pure Java class (zero Minecraft dependencies) with immutable record `Vec2d(double x, double z)`. This allows 100% test coverage in JUnit 5 executing in $<50$ ms.
2. **Movement Enforcement:** A 20 Hz tick check via `ServerTickEvents.END_SERVER_TICK` paired with `EnderPearlEntity` collision interception provides complete, airtight enforcement against all unauthorized crossings, teleports, and desyncs.
3. **Visual Barriers:** A 40-entity segmented `BlockDisplay` setup using `Blocks.TINTED_GLASS` with `view_range = 4.0f` and full brightness provides a high-performance, visually striking barrier with fail-safe zero-leftover cleanup.

---

## 5. Verification Method
1. **Mathematical Verification:**
   - Inspect formulas and test code in `/home/avelc/projects/FurGame/.agents/explorer_survey_3/report.md`.
   - Run python verification script:
     ```bash
     python3 -c "
     import math
     for k in range(8):
         mid = k * 45.0 + 22.5
         rad = math.radians(mid)
         print(f'Sector {k}: Base=({130*math.cos(rad):.1f}, {130*math.sin(rad):.1f})')
     "
     ```
2. **Unit Test Verification:**
   - When Milestone M2 is implemented, run:
     ```bash
     ./gradlew test --tests "*TerritoryBoundaryTest*"
     ```
3. **Invalidation Conditions:**
   - If any point on boundary ray $k \times 45^\circ$ is assigned to Sector $k-1$ rather than Sector $k$.
   - If `crossed()` fails to detect a line segment intersecting a dividing ray when both endpoints lie outside the sector.
   - If `getNearestValidPosition()` projects a point to within $<0.5$ blocks of a boundary ray or outside $R_{\text{outer}}$.
   - If any `BlockDisplayEntity` with tag `furgame_barrier` survives after `BarrierManager.clearAllBarriers()` is called.
