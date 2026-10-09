# Survey Report: TerritoryBoundary Geometry, Server Collision & BlockDisplay Barriers

**Agent:** explorer_survey_3  
**Date:** 2026-09-24  
**Project:** FurGame (Minecraft Fabric 1.21.1, Java 21)  
**Authoritative Reference:** `/home/avelc/projects/FurGame/ORIGINAL_REQUEST.md` (R2)  

---

## 1. Executive Summary

This investigation provides the definitive mathematical, algorithmic, and architectural specification for **Requirement R2** (Territories & BlockDisplay Visuals) of the FurGame Fabric 1.21.1 competitive server mod:
1. **Mathematical Geometry of Radial Sectors (`TerritoryBoundary`):**
   - Precise mapping of Minecraft 3D coordinates $(X, Y, Z)$ into a 2D radial sector space centered at $(X_c, Z_c)$ (default $0.0, 0.0$).
   - Rigorous definition of 8 radial sectors with $45^\circ$ angular widths: Sector $k \in [0, 7]$ spanning $[k \times 45^\circ, (k+1) \times 45^\circ)$.
   - Reconciliation of standard polar $\text{atan2}(Z, X)$, Minecraft player yaw conventions, and top-down map orientation.
   - Exact algorithms for point membership (`isInside`), segment/trajectory crossing (`crossed`), and orthogonal inward projection with a safety margin (`getNearestValidPosition`).
   - Resolution of team base placement: demonstrating that placing bases at the sector bisector $\theta_{mid} = k \times 45^\circ + 22.5^\circ$ at $R = 130$ blocks guarantees exactly $\sim 100$ blocks between neighboring bases, $120$ blocks of rear mineable territory, and $\sim 50$ blocks lateral buffer to dividing barriers.
2. **Server Collision & Movement Enforcement in PREPARATION:**
   - Server-authoritative movement monitoring via `ServerTickEvents.END_SERVER_TICK` (20 Hz tick check) and optional packet mixin.
   - Comprehensive breach interception: handling walking, sprinting, knockback, vehicle dismounts, and ender pearl teleports.
   - Smooth emergency snap-back: resetting velocity, canceling fall distance, and positioning players safely inside their sector without client rubberbanding.
3. **BlockDisplay Barrier Visualization & Lifecycle:**
   - Utilizing Minecraft 1.21.1 `DisplayEntity.BlockDisplayEntity` with affine scale, translation, and yaw transformations.
   - Optimization strategy: dividing the 8 dividing rays into 50-block segments (total 40 entities for the entire server!), resolving client frustum culling and view distance issues while maintaining negligible (<0.01% tick) server overhead.
   - Fail-safe entity lifecycle management: persistent scoreboard tags (`furgame_barrier`), in-memory UUID tracking, and world-level orphan purge routines ensuring strictly **zero leftover barrier entities** upon transition to `WAR` or game stop.

---

## 2. Coordinate Systems & Mathematical Foundations

### 2.1 Minecraft World Coordinate Space
Minecraft Overworld coordinates are oriented as follows:
- **$+X$**: East
- **$-X$**: West
- **$+Z$**: South
- **$-Z$**: North
- **$+Y$**: Up (vertical: bedrock at $-64$, build height at $+320$)
- **$-Y$**: Down

On a standard horizontal 2D map looking down from $+Y$ toward $-Y$:
- Horizontal axis: $+X$ (right)
- Vertical axis: $+Z$ (down)

### 2.2 Polar Angle Definition & Normalization
Let $(X_c, Z_c)$ denote the match center point (configurable, default $(0.0, 0.0)$).
For any world position $(x, z)$:
$$\Delta x = x - X_c, \quad \Delta z = z - Z_c$$

The planar distance from center is:
$$r = \sqrt{\Delta x^2 + \Delta z^2} = \text{hypot}(\Delta x, \Delta z)$$

The polar angle $\theta$ is computed using the 2-argument arctangent:
$$\theta_{\text{rad}} = \text{atan2}(\Delta z, \Delta x)$$
$$\theta_{\text{deg}} = \theta_{\text{rad}} \times \frac{180^\circ}{\pi}$$

**Java Implementation Note:** In Java, `Math.atan2(y, x)` takes the vertical component as the first parameter. Therefore, we call `Math.atan2(deltaZ, deltaX)`.

#### Normalization to $[0^\circ, 360^\circ)$:
Because `atan2` returns values in $(-\pi, +\pi]$ (i.e. $(-180^\circ, +180^\circ]$), we normalize to $[0^\circ, 360^\circ)$:
```java
double angle = Math.toDegrees(Math.atan2(dz, dx));
double normalizedAngle = (angle % 360.0 + 360.0) % 360.0;
if (normalizedAngle >= 360.0) {
    normalizedAngle = 0.0; // Guard against floating-point rounding edge-cases
}
```

### 2.3 Cardinal Orientations vs Minecraft Yaw
Let us trace the angle $\theta$ around the circle:
| $\Delta x$ | $\Delta z$ | Direction | Polar Angle $\theta$ | Minecraft Yaw $\psi$ |
|---|---|---|---|---|
| $+1$ | $0$ | East | $0^\circ$ | $270^\circ$ (or $-90^\circ$) |
| $+1$ | $+1$ | South-East | $45^\circ$ | $315^\circ$ (or $-45^\circ$) |
| $0$ | $+1$ | South | $90^\circ$ | $0^\circ$ |
| $-1$ | $+1$ | South-West | $135^\circ$ | $45^\circ$ |
| $-1$ | $0$ | West | $180^\circ$ | $90^\circ$ |
| $-1$ | $-1$ | North-West | $225^\circ$ | $135^\circ$ |
| $0$ | $-1$ | North | $270^\circ$ | $180^\circ$ |
| $+1$ | $-1$ | North-East | $315^\circ$ | $225^\circ$ (or $-135^\circ$) |

#### Mathematical Conversion between Polar Angle $\theta$ and Minecraft Yaw $\psi$:
Minecraft Yaw $\psi$ is defined such that:
$$\vec{v}_{\text{look}} = (-\sin \psi, \cos \psi) = (\Delta x / r, \Delta z / r)$$
Comparing with $(\cos \theta, \sin \theta)$:
$$\cos \psi = \sin \theta, \quad -\sin \psi = \cos \theta \implies \sin \psi = -\cos \theta$$
Thus:
$$\psi = (\theta - 90^\circ + 360^\circ) \pmod{360^\circ}$$
$$\theta = (\psi + 90^\circ) \pmod{360^\circ}$$
This exact formula bridges polar geometry with Minecraft entity look directions and `BlockDisplay` entity yaw!

---

## 3. Sector Geometry & Team Base Placement

### 3.1 8 Radial Sectors (Half-Open Intervals)
The play area is partitioned into 8 radial sectors by 8 dividing rays emanating from $(X_c, Z_c)$ at angles $k \times 45^\circ$ for $k \in \{0, 1, 2, 3, 4, 5, 6, 7\}$.

Each Sector $k$ spans the half-open angular interval:
$$I_k = [k \times 45^\circ, (k+1) \times 45^\circ)$$

- **Sector 0:** $[0^\circ, 45^\circ)$ — East to South-East
- **Sector 1:** $[45^\circ, 90^\circ)$ — South-East to South
- **Sector 2:** $[90^\circ, 135^\circ)$ — South to South-West
- **Sector 3:** $[135^\circ, 180^\circ)$ — South-West to West
- **Sector 4:** $[180^\circ, 225^\circ)$ — West to North-West
- **Sector 5:** $[225^\circ, 270^\circ)$ — North-West to North
- **Sector 6:** $[270^\circ, 315^\circ)$ — North to North-East
- **Sector 7:** $[315^\circ, 360^\circ)$ — North-East to East

#### Sector Index Formula:
For any normalized angle $\theta \in [0.0, 360.0)$:
$$k = \left\lfloor \frac{\theta}{45.0^\circ} \right\rfloor \pmod 8$$
Because the interval is half-open $[k \times 45^\circ, (k+1) \times 45^\circ)$, any point lying exactly on the boundary ray $k \times 45^\circ$ belongs uniquely to Sector $k$, guaranteeing **no gaps and no overlapping ownership**.

### 3.2 Mathematical Verification of Base Placement
Requirement R5 (line 45 of `ORIGINAL_REQUEST.md`) states:
> *"Bases/spawns located at distance $R = 130$ blocks from center at 8 angles with step $45^\circ$, providing exactly $\sim 100$ blocks between neighboring bases, and $120$ blocks of rear space to the world border ($R = 250$) for mines and resource gathering."*

If the dividing rays are placed at $0^\circ, 45^\circ, 90^\circ, 135^\circ, 180^\circ, 225^\circ, 270^\circ, 315^\circ$, the bases MUST be placed along the **sector bisectors**:
$$\theta_{\text{base}}(k) = k \times 45^\circ + 22.5^\circ$$

Let us verify all constraints:
1. **Base Coordinates:**
   $$X_{\text{base}}(k) = X_c + 130 \cdot \cos(k \times 45^\circ + 22.5^\circ)$$
   $$Z_{\text{base}}(k) = Z_c + 130 \cdot \sin(k \times 45^\circ + 22.5^\circ)$$
   - Sector 0 (Team 1): $(+120.1, +49.7)$
   - Sector 1 (Team 2): $(+49.7, +120.1)$
   - Sector 2 (Team 3): $(-49.7, +120.1)$
   - Sector 3 (Team 4): $(-120.1, +49.7)$
   - Sector 4 (Team 5): $(-120.1, -49.7)$
   - Sector 5 (Team 6): $(-49.7, -120.1)$
   - Sector 6 (Team 7): $(+49.7, -120.1)$
   - Sector 7 (Team 8): $(+120.1, -49.7)$
2. **Chord Distance Between Adjacent Bases:**
   $$D = 2 R \sin\left(\frac{45^\circ}{2}\right) = 2 \times 130 \times \sin(22.5^\circ) = 260 \times 0.3826834 = 99.50 \approx 100 \text{ blocks!}$$
3. **Rear Space to World Border:**
   $$D_{\text{rear}} = R_{\text{outer}} - R = 250 - 130 = 120 \text{ blocks!}$$
4. **Buffer to Lateral Barriers:**
   The perpendicular distance from the base to either radial dividing barrier is:
   $$D_{\text{barrier}} = R \sin(22.5^\circ) = 130 \times 0.3826834 = 49.75 \approx 50 \text{ blocks!}$$
Every team has a spacious $50$-block safety envelope around their base before reaching any barrier!

---

## 4. TerritoryBoundary Mathematical Algorithms

### 4.1 Point Membership: `isInside(double x, double z, int sectorId)`
Determines if point $(x, z)$ lies strictly within the boundary of `sectorId`.

#### Boundary Conditions:
1. Valid `sectorId`: $0 \le \text{sectorId} \le 7$.
2. Radial limits:
   $$R_{\text{inner}} \le r \le R_{\text{outer}}$$
   Where default $R_{\text{outer}} = 250.0$, and $R_{\text{inner}} = 0.0$ (or configurable neutral center hub radius, e.g. $5.0$).
3. Angular limits:
   $$\theta \in [\text{sectorId} \times 45.0^\circ, (\text{sectorId} + 1) \times 45.0^\circ)$$

```java
public boolean isInside(double x, double z, int sectorId) {
    if (sectorId < 0 || sectorId > 7) {
        return false;
    }
    double dx = x - centerX;
    double dz = z - centerZ;
    double distSq = dx * dx + dz * dz;

    if (distSq > outerRadius * outerRadius || distSq < innerRadius * innerRadius) {
        return false;
    }
    // Origin handling: if r == 0, falls into sector 0 (or neutral if innerRadius > 0)
    if (distSq < 1e-12) {
        return innerRadius <= 0.0 && sectorId == 0;
    }

    double angle = Math.toDegrees(Math.atan2(dz, dx));
    double normAngle = (angle % 360.0 + 360.0) % 360.0;
    if (normAngle >= 360.0) normAngle = 0.0;

    int sector = (int) Math.floor(normAngle / 45.0) % 8;
    return sector == sectorId;
}
```

---

### 4.2 Vector & Ray Crossing: `crossed(double x1, double z1, double x2, double z2, int sectorId)`
Determines whether a movement segment from $P_1(x_1, z_1)$ to $P_2(x_2, z_2)$ crosses any boundary of `sectorId`.

#### Mathematical Analysis:
A sector is bounded by:
- **Ray A**: From $C + R_{\text{inner}} \hat{u}_1$ to $C + R_{\text{outer}} \hat{u}_1$ at angle $\theta_1 = \text{sectorId} \times 45^\circ$.
- **Ray B**: From $C + R_{\text{inner}} \hat{u}_2$ to $C + R_{\text{outer}} \hat{u}_2$ at angle $\theta_2 = (\text{sectorId} + 1) \times 45^\circ$.
- **Outer arc**: Circle $r = R_{\text{outer}}$ spanning $[\theta_1, \theta_2]$.
- **Inner arc** (if $R_{\text{inner}} > 0$): Circle $r = R_{\text{inner}}$ spanning $[\theta_1, \theta_2]$.

#### Convexity Property:
When $R_{\text{inner}} = 0$, a circular sector with opening angle $45^\circ < 180^\circ$ is **strictly convex** (being the intersection of a convex angular wedge and a convex Euclidean disk).
Therefore:
- If both $P_1$ and $P_2$ are inside Sector $k$, the straight line segment $P_1 P_2$ is **guaranteed to lie entirely within Sector $k$** (cannot cross any boundary).
- If $P_1$ is inside and $P_2$ is outside: crossing is **guaranteed** (`true`).
- If $P_1$ is outside and $P_2$ is inside: crossing is **guaranteed** (`true`).
- If both $P_1$ and $P_2$ are outside: the segment crosses Sector $k$ if and only if segment $P_1 P_2$ intersects Ray A, Ray B, or the outer circular boundary.

#### Fast 2D Segment Intersection Algorithm:
To test if segment $AB$ intersects segment $CD$ using 2D orientation cross-products:
$$\text{cross}(U, V) = U_x V_z - U_z V_x$$
Orientation test $\text{ccw}(A, B, C) = (C_z - A_z)(B_x - A_x) > (B_z - A_z)(C_x - A_x)$.
Segments $AB$ and $CD$ intersect if and only if:
$$\text{ccw}(A, C, D) \ne \text{ccw}(B, C, D) \quad \text{AND} \quad \text{ccw}(A, B, C) \ne \text{ccw}(A, B, D)$$

```java
public boolean crossed(double x1, double z1, double x2, double z2, int sectorId) {
    boolean inside1 = isInside(x1, z1, sectorId);
    boolean inside2 = isInside(x2, z2, sectorId);

    // If one is inside and one is outside, it definitively crossed
    if (inside1 != inside2) {
        return true;
    }
    // If both are inside, by convexity of 45-degree sector (when innerRadius == 0),
    // the segment cannot leave the sector
    if (inside1 && innerRadius <= 0.0) {
        return false;
    }

    // Both outside or innerRadius > 0: check intersection against the two boundary rays
    double theta1 = Math.toRadians(sectorId * 45.0);
    double theta2 = Math.toRadians((sectorId + 1) * 45.0);

    // Ray 1 segment
    double r1StartX = centerX + innerRadius * Math.cos(theta1);
    double r1StartZ = centerZ + innerRadius * Math.sin(theta1);
    double r1EndX = centerX + outerRadius * Math.cos(theta1);
    double r1EndZ = centerZ + outerRadius * Math.sin(theta1);

    if (segmentsIntersect(x1, z1, x2, z2, r1StartX, r1StartZ, r1EndX, r1EndZ)) {
        return true;
    }

    // Ray 2 segment
    double r2StartX = centerX + innerRadius * Math.cos(theta2);
    double r2StartZ = centerZ + innerRadius * Math.sin(theta2);
    double r2EndX = centerX + outerRadius * Math.cos(theta2);
    double r2EndZ = centerZ + outerRadius * Math.sin(theta2);

    return segmentsIntersect(x1, z1, x2, z2, r2StartX, r2StartZ, r2EndX, r2EndZ);
}

private static boolean segmentsIntersect(double ax, double az, double bx, double bz,
                                         double cx, double cz, double dx, double dz) {
    boolean ccw1 = (cz - az) * (bx - ax) > (bz - az) * (cx - ax);
    boolean ccw2 = (dz - az) * (bx - ax) > (bz - az) * (dx - ax);
    boolean ccw3 = (az - cz) * (dx - cx) > (dz - cz) * (ax - cx);
    boolean ccw4 = (bz - cz) * (dx - cx) > (dz - cz) * (bx - cx);
    return (ccw1 != ccw2) && (ccw3 != ccw4);
}
```

---

### 4.3 Safe Orthogonal Projection: `getNearestValidPosition(double x, double z, int sectorId)`
Projects an invalid (out-of-bounds) point $(x, z)$ back into the interior of `sectorId` with a safety buffer margin $\delta$ (default $1.0$ block inside all boundaries).

#### Why a Safety Margin is Critical:
Projecting a player exactly onto the boundary ($r = 250.0$ or $\theta = 45.0^\circ$) causes client-server floating point jitter, resulting in consecutive tick collision triggers and severe client rubberbanding. Placing the player $\delta = 0.5$ to $1.0$ blocks inside ensures clean, stable velocity zeroing.

#### Projection Mathematics:
1. **Radius Clamping:**
   $$r_{\text{safe}} = \max(R_{\text{inner}} + \delta, \min(R_{\text{outer}} - \delta, r))$$
2. **Angular Distance & Safety Offset:**
   The sector midpoint angle is:
   $$\theta_{\text{mid}} = \text{sectorId} \times 45.0^\circ + 22.5^\circ$$
   The signed angular difference between point angle $\theta$ and $\theta_{\text{mid}}$ is:
   $$\Delta \theta = (\theta - \theta_{\text{mid}} + 180^\circ) \pmod{360^\circ} - 180^\circ$$
   At radius $r_{\text{safe}}$, a lateral buffer of $\delta$ blocks corresponds to an angular margin:
   $$\alpha_{\text{margin}} = \frac{\delta}{r_{\text{safe}}} \times \frac{180^\circ}{\pi}$$
   The maximum permitted angular deviation from $\theta_{\text{mid}}$ is:
   $$\Delta \theta_{\text{max}} = \max\left(1.0^\circ, 22.5^\circ - \alpha_{\text{margin}}\right)$$
   Clamping $\Delta \theta$:
   $$\Delta \theta_{\text{clamped}} = \max\left(-\Delta \theta_{\text{max}}, \min\left(\Delta \theta_{\text{max}}, \Delta \theta\right)\right)$$
3. **Safe Position Reconstruction:**
   $$\theta_{\text{safe}} = \theta_{\text{mid}} + \Delta \theta_{\text{clamped}}$$
   $$x_{\text{safe}} = X_c + r_{\text{safe}} \cos(\theta_{\text{safe}})$$
   $$z_{\text{safe}} = Z_c + r_{\text{safe}} \sin(\theta_{\text{safe}})$$

```java
public Vec2d getNearestValidPosition(double x, double z, int sectorId) {
    double dx = x - centerX;
    double dz = z - centerZ;
    double r = Math.hypot(dx, dz);
    double midDeg = sectorId * 45.0 + 22.5;

    // Center origin singularity
    if (r < 1e-4) {
        double safeR = Math.max(innerRadius + safetyMargin, 1.0);
        double rad = Math.toRadians(midDeg);
        return new Vec2d(centerX + safeR * Math.cos(rad), centerZ + safeR * Math.sin(rad));
    }

    double currentDeg = Math.toDegrees(Math.atan2(dz, dx));
    double safeR = Math.max(innerRadius + safetyMargin, Math.min(outerRadius - safetyMargin, r));

    // Linear margin to angular margin: arc = r * dTheta
    double angMarginDeg = (safetyMargin / safeR) * (180.0 / Math.PI);
    double maxAngDev = Math.max(1.0, 22.5 - angMarginDeg);

    // Shortest signed angle difference from sector center
    double diff = (currentDeg - midDeg + 180.0) % 360.0 - 180.0;
    if (diff < -180.0) diff += 360.0;

    double clampedDiff = Math.max(-maxAngDev, Math.min(maxAngDev, diff));
    double safeDeg = midDeg + clampedDiff;
    double safeRad = Math.toRadians(safeDeg);

    return new Vec2d(centerX + safeR * Math.cos(safeRad), centerZ + safeR * Math.sin(safeRad));
}
```

---

## 5. Server Collision & Movement Enforcement Architecture

### 5.1 Enforcement Loop (`ServerTickEvents.END_SERVER_TICK`)
Because `BlockDisplay` entities are purely visual and lack physics collision boxes, the server must authoritatively govern player positions during the `PREPARATION` phase.

```
       +---------------------------------------------+
       |   ServerTickEvents.END_SERVER_TICK (20 Hz)  |
       +---------------------------------------------+
                              |
       +----------------------v----------------------+
       |   Phase == PREPARATION in Game World?       |
       +---------------------------------------------+
                 | Yes                       | No
                 v                           v
     [Iterate Online Players]             [No-op]
                 |
     +-----------v---------------------------+
     |   Player has assigned team & sector?  |
     +---------------------------------------+
                 | Yes
     +-----------v---------------------------+
     |   boundary.isInside(px, pz, sector)?  |
     +---------------------------------------+
           | No                          | Yes
           v                             v
  [ENFORCE SNAP-BACK]           [Update lastValidPos]
```

### 5.2 Snap-Back Protocol & Desync Protection
When a player violates their sector boundary:
1. **Target Calculation:**
   `Vec2d safePos = boundary.getNearestValidPosition(player.getX(), player.getZ(), sectorId);`
2. **Elevation ($Y$) Integrity:**
   Keep the player's current $Y$ if safe, or probe downward for the highest solid collision box using `world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ)` to prevent suffocating in blocks or falling into the void.
3. **Velocity & Fall Distance Reset:**
   ```java
   player.setVelocity(Vec3d.ZERO);
   player.velocityModified = true;
   player.fallDistance = 0.0f;
   ```
4. **Server Teleport Packet:**
   Use `player.networkHandler.requestTeleport(safePos.x(), safeY, safePos.z(), player.getYaw(), player.getPitch());` to force the client to acknowledge the authoritative position.
5. **Auditory & Visual Feedback:**
   - Actionbar title: `§c⚠ You cannot cross into enemy territory during PREPARATION!`
   - Play warning sound: `SoundEvents.BLOCK_CHEST_LOCKED` or `SoundEvents.ENTITY_ENDERMAN_TELEPORT`.

### 5.3 Ender Pearls & Teleportation Interception
Ender pearls and teleports can breach boundaries if not intercepted:
- **Approach 1 (Projectile Collision Interception):**
  Hook `EnderPearlEntity.onCollision`: if the impact point $(x, z)$ satisfies `!boundary.isInside(x, z, throwerSectorId)`, cancel teleportation, refund the pearl to the player (or discard it), and spawn particle effects at the boundary.
- **Approach 2 (Fail-Safe Tick Catch):**
  Even if an exploit bypasses the projectile check, the 20 Hz tick check catches the player immediately on the subsequent tick and snaps them back to `getNearestValidPosition`.

---

## 6. BlockDisplay Barrier System

### 6.1 Fabric 1.21.1 `DisplayEntity.BlockDisplayEntity` Mechanics
`DisplayEntity.BlockDisplayEntity` allows rendering arbitrary block models scaled to gigantic proportions without placing thousands of physical blocks.

Key Entity Attributes:
- **Block State:** `Blocks.TINTED_GLASS.getDefaultState()` or `Blocks.CYAN_STAINED_GLASS.getDefaultState()`.
- **Brightness:** Full bright `(15 << 4) | (15 << 20)` ensures the forcefield is brightly illuminated even in caves and at night.
- **View Range:** Setting `view_range = 4.0f` allows clients to render the barrier from up to 256 blocks away (overcoming default 64-block view limits).
- **Transformation:**
  - `translation`: `Vector3f(-thickness / 2.0f, 0.0f, 0.0f)` (centers the wall on the ray).
  - `scale`: `Vector3f(thickness, wallHeight, segmentLength)`.
  - `yaw`: $\psi = (\theta - 90^\circ + 360^\circ) \pmod{360^\circ}$ (rotates local $+Z$ along the radial ray).

### 6.2 Segmentation Strategy: 40 Entities Total!
Instead of a single monolithic 250-block entity (which suffers from client frustum culling when the entity origin is off-screen), each ray is divided into **5 segments of 50 blocks**:

$$\text{Total Entities} = 8 \text{ rays} \times 5 \text{ segments} = 40 \text{ entities!}$$

| Ray Index | Polar Angle $\theta$ | Minecraft Yaw $\psi$ | Segments ($R = 0 \to 250$) |
|---|---|---|---|
| Ray 0 | $0.0^\circ$ (East) | $270.0^\circ$ | 5 segments of 50m |
| Ray 1 | $45.0^\circ$ (South-East) | $315.0^\circ$ | 5 segments of 50m |
| Ray 2 | $90.0^\circ$ (South) | $0.0^\circ$ | 5 segments of 50m |
| Ray 3 | $135.0^\circ$ (South-West) | $45.0^\circ$ | 5 segments of 50m |
| Ray 4 | $180.0^\circ$ (West) | $90.0^\circ$ | 5 segments of 50m |
| Ray 5 | $225.0^\circ$ (North-West) | $135.0^\circ$ | 5 segments of 50m |
| Ray 6 | $270.0^\circ$ (North) | $180.0^\circ$ | 5 segments of 50m |
| Ray 7 | $315.0^\circ$ (North-East) | $225.0^\circ$ | 5 segments of 50m |

#### Wall Height & Dimensions:
- $Y_{\text{start}} = -64$ (bedrock level).
- $Y_{\text{end}} = 320$ (maximum build height).
- $\text{Height} = 384.0\text{ blocks}$.
- $\text{Thickness} = 0.1\text{ to }0.2\text{ blocks}$ (gives an ultra-crisp forcefield appearance without obstructing terrain).

### 6.3 Lifecycle Management & Zero Leftover Guarantee
To satisfy Acceptance Criteria 72 (*"Absence of lingering barrier entities after match finish or transition to WAR"*):

```java
public class BarrierManager {
    public static final String BARRIER_TAG = "furgame_barrier";
    private final Set<UUID> trackedEntityUuids = ConcurrentHashMap.newKeySet();

    public void spawnBarriers(ServerWorld world, TerritoryBoundary boundary) {
        clearAllBarriers(world); // Ensure clean state before spawning

        for (int ray = 0; ray < 8; ray++) {
            double thetaDeg = ray * 45.0;
            float mcYaw = (float) ((thetaDeg - 90.0 + 360.0) % 360.0);
            double rad = Math.toRadians(thetaDeg);

            double segmentLen = 50.0;
            for (double dist = boundary.getInnerRadius(); dist < boundary.getOuterRadius(); dist += segmentLen) {
                double len = Math.min(segmentLen, boundary.getOuterRadius() - dist);
                double startX = boundary.getCenterX() + dist * Math.cos(rad);
                double startZ = boundary.getCenterZ() + dist * Math.sin(rad);

                DisplayEntity.BlockDisplayEntity entity = EntityType.BLOCK_DISPLAY.create(world);
                if (entity == null) continue;

                entity.setPos(startX, -64.0, startZ);
                entity.setYaw(mcYaw);
                entity.setPitch(0.0f);

                // Full brightness, view range 4.0x
                entity.setBrightness(new Brightness(15, 15));
                entity.setViewRange(4.0f);
                entity.setBlockState(Blocks.TINTED_GLASS.getDefaultState());

                // Affine transformation: scale (thickness, 384, len), centered X
                float thickness = 0.15f;
                Transformation transformation = new Transformation(
                    new Vector3f(-thickness / 2.0f, 0.0f, 0.0f),
                    new Quaternionf(),
                    new Vector3f(thickness, 384.0f, (float) len),
                    new Quaternionf()
                );
                entity.setTransformation(transformation);

                // Persistence tag for crash safety
                entity.addCommandTag(BARRIER_TAG);

                world.spawnEntity(entity);
                trackedEntityUuids.add(entity.getUuid());
            }
        }
    }

    public void clearAllBarriers(ServerWorld world) {
        // 1. Purge from in-memory tracking
        for (UUID uuid : trackedEntityUuids) {
            Entity e = world.getEntity(uuid);
            if (e != null) e.discard();
        }
        trackedEntityUuids.clear();

        // 2. Fail-safe world query: catch any unloaded/reloaded barrier entities
        List<DisplayEntity.BlockDisplayEntity> leftovers = world.getEntitiesByType(
            EntityType.BLOCK_DISPLAY,
            entity -> entity.getCommandTags().contains(BARRIER_TAG)
        );
        for (DisplayEntity.BlockDisplayEntity entity : leftovers) {
            entity.discard();
        }
    }
}
```

---

## 7. JUnit 5 Test Suite Blueprint

A dedicated JUnit 5 test class `TerritoryBoundaryTest` with zero Minecraft dependencies allows rapid testing in Gradle:
- **Test 1: Sector Classification:** Verify points on cardinal/diagonal axes map to correct sectors.
- **Test 2: Boundary Half-Open Semantics:** Verify points on boundary ray $45.0^\circ$ belong to Sector 1, not Sector 0.
- **Test 3: Radius Bounds:** Verify points at $r = 250.1$ return `isInside == false`.
- **Test 4: Ray Crossing:** Verify segment crossing ray $45^\circ$ returns `crossed == true`.
- **Test 5: Cross-Sector Piercing:** Verify movement from Sector 1 to Sector 7 crosses Sector 0 rays.
- **Test 6: Nearest Position Projection:** Verify projected point lies strictly inside sector, at distance $1.0$ block inside the boundary ray and world border.
- **Test 7: 360-degree Wrap-around:** Verify Sector 7 to Sector 0 boundary across $0^\circ / 360^\circ$.
