package data.shipsystems.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import static data.scripts.util.SKR_txt.txt;
import java.awt.Color;

public class SKR_timeSplitterStats extends BaseShipSystemScript {
    public final float MAX_TIME_MULT = 10f;

    public final Color JITTER_COLOR = new Color(90,165,255,55);
    public final Color JITTER_UNDER_COLOR = new Color(90,165,255,155);

    @Override
    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        
        ShipAPI ship = null;
        boolean player = false;
        if (stats.getEntity() instanceof ShipAPI) {
            ship = (ShipAPI) stats.getEntity();
            player = Global.getCombatEngine() != null && ship == Global.getCombatEngine().getPlayerShip();
            id = id + "_" + ship.getId();
        } else {
            return;
        }
        
        float jitterLevel = effectLevel;
        float jitterRangeBonus = 0;
        float maxRangeBonus = 10f;
        if (state == State.IN) {
            jitterLevel = effectLevel / (1f / ship.getSystem().getChargeUpDur());
            if (jitterLevel > 1) {
                jitterLevel = 1f;
            }
            jitterRangeBonus = jitterLevel * maxRangeBonus;
        } else if (state == State.ACTIVE) {
            jitterLevel = 1f;
            jitterRangeBonus = maxRangeBonus;
        } else if (state == State.OUT) {
            jitterRangeBonus = jitterLevel * maxRangeBonus;
        }
        jitterLevel = (float) Math.sqrt(jitterLevel);
        effectLevel *= effectLevel;

        ship.setJitter(this, JITTER_COLOR, jitterLevel, 3, 0, 0 + jitterRangeBonus);
        ship.setJitterUnder(this, JITTER_UNDER_COLOR, jitterLevel, 25, 0f, 7f + jitterRangeBonus);

        
        
        float maxShipTimeMult = MAX_TIME_MULT * ship.getMutableStats().getSystemRegenBonus().getBonusMult();
        float shipTimeMult = 1f + (maxShipTimeMult - 1f) * effectLevel;
        float playerTimeMult = 1f + ((maxShipTimeMult / 2f) - 1f) * effectLevel;
        
        //ship go faster
        stats.getTimeMult().modifyMult(id, shipTimeMult);
        
        if (Global.getCombatEngine() != null) {
            if (player) {
                //player go half speed
                Global.getCombatEngine().getTimeMult().modifyMult(id, 1f / playerTimeMult);
            } else {
                Global.getCombatEngine().getTimeMult().unmodify(id);
            }
        }

        if (ship.getEngineController() != null) {
            ship.getEngineController().fadeToOtherColor(this, JITTER_COLOR, new Color(0,0,0,0), effectLevel, 0.5f);
            ship.getEngineController().extendFlame(this, -0.25f, -0.25f, -0.25f);
        }
    }


    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        ShipAPI ship = null;
//        boolean player = false;
        if (stats.getEntity() instanceof ShipAPI) {
            ship = (ShipAPI) stats.getEntity();
//            player = ship == Global.getCombatEngine().getPlayerShip();
            id = id + "_" + ship.getId();
        } else {
            return;
        }
        if (Global.getCombatEngine() != null) {
            Global.getCombatEngine().getTimeMult().unmodify(id);
        }
        stats.getTimeMult().unmodify(id);
    }

    private final String TIME = txt("timeStop");
    @Override
    public StatusData getStatusData(int index, State state, float effectLevel) {
//        float shipTimeMult = 1f + (MAX_TIME_MULT - 1f) * effectLevel;
        if (index == 0) {
            return new StatusData(TIME, false);
        }
        return null;
    }
}