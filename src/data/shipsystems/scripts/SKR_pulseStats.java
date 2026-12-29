package data.shipsystems.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import com.fs.starfarer.api.plugins.ShipSystemStatsScript;

public class SKR_pulseStats extends BaseShipSystemScript {

    public static final String HIT_SET_KEY_PREFIX = "SKR_pulse_hitTargets_";

    @Override
    public void apply(MutableShipStatsAPI stats, String id, ShipSystemStatsScript.State state, float effectLevel) {
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {
        if (stats.getEntity() instanceof ShipAPI && Global.getCombatEngine() != null) {
            ShipAPI ship = (ShipAPI) stats.getEntity();
            Global.getCombatEngine().getCustomData().remove(HIT_SET_KEY_PREFIX + ship.getId());
        }
    }

    @Override
    public ShipSystemStatsScript.StatusData getStatusData(int index, ShipSystemStatsScript.State state, float effectLevel) {
//        if (index == 0)
//        {
//            return new ShipSystemStatsScript.StatusData("", false);
//        }
        return null;
    }
}