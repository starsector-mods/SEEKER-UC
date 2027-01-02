package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.scripts.util.SKR_plagueEffect;
import static data.scripts.util.SKR_txt.txt;
import java.awt.Color;

public class SKR_plagueLPC extends BaseHullMod {    

    private final float REFIT_BONUS=0.05f;
    
    private float getCrLoss() {
        if (SKR_plagueEffect.RATES.isEmpty()) {
            SKR_plagueEffect.loadPlagueData();
        }
        Float rate = SKR_plagueEffect.RATES.get("STRONG");
        return rate != null ? rate : 12f;
    }
    
    private final String DESC3=Global.getSettings().getHullModSpec("hardened_subsystems").getDisplayName();
    
    @Override
    public String getDescriptionParam(int index, ShipAPI.HullSize hullSize) {
        if (index == 0) return txt("plagueWarning");
        if (index == 1) return "" + (int)getCrLoss();
        if (index == 2) return Math.round(100*(1-SKR_plagueEffect.HSS))+txt("%");
        if (index == 3) return DESC3;
        if (index == 4) return txt("plagueLPCrequirement");
        return null;
    }
    
    private final String POST0=txt("plagueLPC_0");
    private final String POST1=txt("plagueLPC_1");
    private final String POST2=txt("plagueLPC_2");
    private final String POST3=txt("plagueLPC_3");
    private final String POST4=txt("plagueLPC_4");
    private final String POST5=txt("plagueLPC_5");
    private final String POST6=txt("plagueLPC_6");
    private final String POST7=txt("plagueLPC_7");
    private final String POST8=txt("plagueLPC_8");
    
    private final String POST_reduced1=txt("plagueLPCreduced_1");
    private final String POST_reduced2=txt("plagueLPCreduced_2");
    private final String POST_reduced3=txt("plagueLPCreduced_3");
    
    private final String POST_noeffect=txt("plagueLPCnoEffect");
    
    private final Color HL=Global.getSettings().getColor("hColor");
    private final Color BAD=Misc.getNegativeHighlightColor();
    
    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipAPI.HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
        if (isForModSpec || ship == null || ship.getVariant() == null) return;

        //title
        tooltip.addSectionHeading(POST0, Alignment.MID, 15);        
        
        int plagueCount = countPlagueWings(ship.getVariant());
        if(ship.getVariant().getNonBuiltInWings().isEmpty()){
            //no wing fitted
            tooltip.addPara(
                    POST1
                    ,10
                    ,HL
            );
        } else if(plagueCount == 0){
            //no plague wings installed
            tooltip.addPara(
                    POST2
                    ,10
                    ,HL
            );
        } else {
            //effect applied

            //plague bearers have no negative effect but still require the hullmod
            if(ship.getVariant().getHullMods().contains("SKR_plagueBearer")){
                tooltip.addPara(
                        POST_noeffect
                        ,10
                        ,BAD
                );
            } else {

                float crLossRate = getCrLoss();
                float total = crLossRate * plagueCount;

                boolean reduced=false;
                float mult=1;
                if(ship.getVariant().getHullMods().contains("hardened_subsystems")){
                    reduced=true;
                    mult=SKR_plagueEffect.HSS;
                }


                String crLoss = String.valueOf((int)total);
                String wings = String.valueOf(plagueCount);

                tooltip.addPara(
                        POST3
                        + crLoss
                        + POST4
                        + wings
                        + POST5
                        ,10
                        ,BAD
                        ,crLoss
                        ,wings
                );

                //Hardened subsystems installed
                if(reduced){
                    LabelAPI hullmod = tooltip.addPara(
                            POST_reduced1
                            + Math.round(total*mult)
                            + POST_reduced2
                            + DESC3
                            + POST_reduced3,
                            10
                    );
                    hullmod.setHighlightColors(BAD,HL);
                    hullmod.setHighlight(""+Math.round(total*mult),DESC3);
                }

                //list plague wings
                tooltip.addPara(
                        POST6
                        ,10
                        ,HL
                );

                tooltip.setBulletedListMode("    - ");  

                for(String w : ship.getVariant().getNonBuiltInWings()){
                    if (w == null || w.isEmpty() || !SKR_plagueEffect.LPC.contains(w)) continue;
                    String wingName = Global.getSettings().getFighterWingSpec(w).getWingName();

                    tooltip.addPara(
                            wingName
                            + POST7
                            + Math.round(-crLossRate*mult)
                            + POST8
                            ,3
                            ,HL
                            ,""+Math.round(-crLossRate*mult)
                    );
                }
                tooltip.setBulletedListMode(null);
            }
        }
        
    }
    
    private final String EFFECT=txt("plagueLPCEffect");
    @Override
    public void applyEffectsBeforeShipCreation(ShipAPI.HullSize hullSize, MutableShipStatsAPI stats, String id) {
        if (stats == null || stats.getVariant() == null) return;
        int plagueCount = countPlagueWings(stats.getVariant());
        if(plagueCount > 0){
            
            //faster repairs
            stats.getFighterRefitTimeMult().modifyMult(id, REFIT_BONUS, "Plague Contamination protocols");
            
            //CR loss
            float debuff = getCrLoss() * plagueCount;
            if(stats.getVariant().getHullMods().contains("hardened_subsystems")){
                debuff*=SKR_plagueEffect.HSS;
            }
            float maxCR = 0.7f*stats.getMaxCombatReadiness().computeMultMod();
            stats.getMaxCombatReadiness().modifyFlat(id, Math.max(-debuff*0.01f,-maxCR), EFFECT);
        }
    }
    
    @Override
    public boolean isApplicableToShip(ShipAPI ship) {
        if(ship==null) return false;
        if(ship.getVariant().getHullMods().contains("SKR_plagueBearer")) return false;
        int bays = (int) ship.getMutableStats().getNumFighterBays().getModifiedInt();
        return bays > 0; 
    }

    @Override
    public String getUnapplicableReason(ShipAPI ship) {
        if (ship != null && ship.getVariant() != null && ship.getVariant().getHullMods().contains("SKR_plagueBearer")) {
            return "Cannot be installed on Plague-Bearer ships.";
        }
        return txt("plagueLPCnodeck");
    }

    private int countPlagueWings(ShipVariantAPI v){
        if (v == null) return 0;
        if (SKR_plagueEffect.RATES.isEmpty()) {
            SKR_plagueEffect.loadPlagueData();
        }
        int count = 0;
        for(String w : v.getNonBuiltInWings()){
            if (w != null && !w.isEmpty() && w.startsWith("SKR") && SKR_plagueEffect.LPC.contains(w)){
                count++;
            }
        }
        return count;
    }
}

