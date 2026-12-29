package data.shipsystems.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.DamageType;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipSystemAPI;
import com.fs.starfarer.api.impl.combat.BaseShipSystemScript;
import com.fs.starfarer.api.loading.WeaponSlotAPI;
import org.lazywizard.lazylib.MathUtils;
import org.lazywizard.lazylib.VectorUtils;
import static data.scripts.util.SKR_txt.txt;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

public class SKR_empStats extends BaseShipSystemScript {
    
    private final float RANGE=750, DMG=40, EMP=200;
    private static final String FIRED_KEY_PREFIX = "SKR_emp_fired_";
    private final String ACTIVE = txt("emp");
    
    @Override
    public void apply(MutableShipStatsAPI stats, String id, State state, float effectLevel) {
        
        if (!(stats.getEntity() instanceof ShipAPI) || Global.getCombatEngine() == null) {
            return;
        }
        
        ShipAPI source = (ShipAPI)stats.getEntity();
        String key = FIRED_KEY_PREFIX + source.getId() + "_" + id;
        
        if(effectLevel==1 && !Boolean.TRUE.equals(Global.getCombatEngine().getCustomData().get(key))){
            
            Global.getCombatEngine().getCustomData().put(key, Boolean.TRUE);
            
            ShipAPI target = findTarget(source);
            
            if(target==null){
                return;
            }
            
            List <WeaponSlotAPI> emitters = new ArrayList<>();
            for(WeaponSlotAPI s : source.getHullSpec().getAllWeaponSlotsCopy()){
                if(s.isSystemSlot()){
                    emitters.add(s);
                }
            }
            
            for (int i=0; i<emitters.size(); i++){
                if(Math.random()<target.getHardFluxLevel()){
                    Global.getCombatEngine().spawnEmpArcPierceShields(
                            source,
                            emitters.get(i).computePosition(source),
                            null,
                            target,
                            DamageType.ENERGY,
                            DMG,
                            EMP,
                            10000,
                            "system_emp_emitter_impact",
                            MathUtils.getRandomNumberInRange(2, 12),
                            new Color (
                                    MathUtils.getRandomNumberInRange(75, 100),
                                    MathUtils.getRandomNumberInRange(10, 30),
                                    MathUtils.getRandomNumberInRange(150, 200),
                                    200
                            ),
                            new Color (240,200,255,200)
                    );
                } else {
                    Global.getCombatEngine().spawnEmpArc(
                            source,
                            emitters.get(i).computePosition(source),
                            null,
                            target,
                            DamageType.ENERGY,
                            DMG,
                            EMP,
                            10000,
                            "system_emp_emitter_impact",
                            MathUtils.getRandomNumberInRange(2, 12),
                            new Color (
                                    MathUtils.getRandomNumberInRange(75, 100),
                                    MathUtils.getRandomNumberInRange(10, 30),
                                    MathUtils.getRandomNumberInRange(150, 200),
                                    200
                            ),
                            new Color (240,200,255,200)
                    );
                }
                
            }
        } 
    }

    @Override
    public void unapply(MutableShipStatsAPI stats, String id) {        
        if (stats.getEntity() instanceof ShipAPI && Global.getCombatEngine() != null) {
            ShipAPI source = (ShipAPI)stats.getEntity();
            String key = FIRED_KEY_PREFIX + source.getId() + "_" + id;
            Global.getCombatEngine().getCustomData().remove(key);
        }
    }
    
    @Override
    public StatusData getStatusData(int index, State state, float effectLevel) {
        if (index == 0) {
            return new StatusData(ACTIVE, false);
        }
        return null;
    }

    private final String READY = txt("ready");
    private final String OUTOFRANGE = txt("range");
    private final String TARGET = txt("target");
    @Override
    public String getInfoText(ShipSystemAPI system, ShipAPI ship) {
        if (system.isOutOfAmmo()) return null;
        if (system.getState() != ShipSystemAPI.SystemState.IDLE) return null;

        ShipAPI target = findTarget(ship);
        if (target != null && target != ship) {
            return READY;
        }
        
        if ((target == null || target == ship) && ship.getShipTarget() != null) {
            return OUTOFRANGE;
        }
        return TARGET;
    }
    
    protected ShipAPI findTarget(ShipAPI ship) {
        ShipAPI target = ship.getShipTarget();
        if(
                target!=null 
                &&
                target.getOwner()!=ship.getOwner()
                &&
                target.isAlive()
                &&
                !target.isPhased()
                && 
                (!target.isDrone()&&!target.isFighter()) 
                && 
                MathUtils.isWithinRange(ship, target, RANGE)
                &&
                Math.abs(MathUtils.getShortestRotation(ship.getFacing(), VectorUtils.getAngle(ship.getLocation(), target.getLocation())))<22.5
                ){
            return target;
        } else {
            return null;
        }
    }

    @Override
    public boolean isUsable(ShipSystemAPI system, ShipAPI ship) {
        ShipAPI target = findTarget(ship);
        return target != null && target != ship;
    }
}