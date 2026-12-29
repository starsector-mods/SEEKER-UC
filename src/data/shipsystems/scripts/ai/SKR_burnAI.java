package data.shipsystems.scripts.ai;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.FluxTrackerAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipSystemAIScript;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import com.fs.starfarer.api.combat.ShipwideAIFlags.AIFlags;
import com.fs.starfarer.api.util.IntervalUtil;
import org.lazywizard.lazylib.MathUtils;
import org.lazywizard.lazylib.VectorUtils;
import org.lazywizard.lazylib.combat.AIUtils;
import org.lwjgl.util.vector.Vector2f;

public class SKR_burnAI implements ShipSystemAIScript {

    private static final float ACTIVATE_DIST = 600f;
    private static final float CLOSING_DIST = 400f;
    private static final float DEACTIVATE_DIST = 350f;
    private static final float ACTIVATE_FLUX = 0.5f;
    private static final float DEACTIVATE_FLUX = 0.75f;

    private CombatEngineAPI engine;
    private ShipAPI ship;
    private ShipSystemAPI system;
    private ShipwideAIFlags flags;
    private FluxTrackerAPI flux;
    private final IntervalUtil checkAgain = new IntervalUtil(0.35f, 0.65f);

    @Override
    public void init(ShipAPI ship, ShipSystemAPI system, ShipwideAIFlags flags, CombatEngineAPI engine) {
        this.ship = ship;
        this.system = system;
        this.flags = flags;
        this.engine = engine;
        this.flux = ship.getFluxTracker();
    }

    @Override
    public void advance(float amount, Vector2f missileDangerDir, Vector2f collisionDangerDir, ShipAPI target) {

        if (engine != Global.getCombatEngine()) {
            this.engine = Global.getCombatEngine();
        }

        if (engine == null || engine.isPaused() || ship.getShipAI() == null) {
            return;
        }

        if (flux.isOverloadedOrVenting()) {
            return;
        }

        checkAgain.advance(amount);
        if (!checkAgain.intervalElapsed()) {
            return;
        }

        boolean retreating = ship.isRetreating()
                || (flags != null && (flags.hasFlag(AIFlags.BACKING_OFF) || flags.hasFlag(AIFlags.RUN_QUICKLY)));

        ShipAPI moveTarget = null;
        if (flags != null && flags.getCustom(AIFlags.MANEUVER_TARGET) instanceof ShipAPI) {
            moveTarget = (ShipAPI) flags.getCustom(AIFlags.MANEUVER_TARGET);
        } else if (target != null) {
            moveTarget = target;
        } else if (ship.getShipTarget() != null) {
            moveTarget = ship.getShipTarget();
        }
        if (moveTarget != null && (!moveTarget.isAlive() || moveTarget.isHulk())) {
            moveTarget = null;
        }

        float dist = Float.MAX_VALUE;
        float angleDiff = 180f;
        if (moveTarget != null) {
            dist = MathUtils.getDistance(ship, moveTarget);
            angleDiff = Math.abs(MathUtils.getShortestRotation(
                    ship.getFacing(),
                    VectorUtils.getAngle(ship.getLocation(), moveTarget.getLocation())
            ));
        }

        if (system.isActive()) {
            boolean tooHot = flux.getFluxLevel() >= DEACTIVATE_FLUX;
            boolean tooClose = moveTarget != null && dist < DEACTIVATE_DIST;
            boolean turnedAway = moveTarget != null && angleDiff > 75f && dist < ACTIVATE_DIST;
            if (tooHot || tooClose || turnedAway || retreating) {
                ship.useSystem();
            }
            return;
        }

        if (!AIUtils.canUseSystemThisFrame(ship) || retreating || flux.getFluxLevel() >= ACTIVATE_FLUX) {
            return;
        }

        boolean pursuing = flags != null && flags.hasFlag(AIFlags.PURSUING);
        if (moveTarget != null && moveTarget.getOwner() != ship.getOwner()) {
            if (angleDiff < 45f && (dist > ACTIVATE_DIST || (pursuing && dist > CLOSING_DIST))) {
                ship.useSystem();
            }
        } else if (flags != null && flags.getCustom(AIFlags.MOVEMENT_DEST) instanceof Vector2f) {
            Vector2f dest = (Vector2f) flags.getCustom(AIFlags.MOVEMENT_DEST);
            float destDist = MathUtils.getDistance(ship.getLocation(), dest);
            float destAngleDiff = Math.abs(MathUtils.getShortestRotation(
                    ship.getFacing(),
                    VectorUtils.getAngle(ship.getLocation(), dest)
            ));
            if (destDist > ACTIVATE_DIST && destAngleDiff < 45f) {
                ship.useSystem();
            }
        }
    }
}
