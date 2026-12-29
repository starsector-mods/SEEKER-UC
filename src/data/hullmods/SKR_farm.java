package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.util.Misc;
import static data.scripts.util.SKR_txt.txt;
import org.lazywizard.lazylib.MathUtils;

public class SKR_farm extends BaseHullMod {    
    private final float REVENUE_STREAM=1000;
    private final float REVENUE_INTERVAL=10f;
    private final String CREDITS= txt("farm");
    
    @Override
    public void advanceInCampaign(FleetMemberAPI member, float amount) {
        //skip if mothballed
        if(member.isMothballed())return;
        if (
                member.getFleetData() == null
                || member.getFleetData().getFleet() == null
                || member.getFleetCommander() == null
                || !member.getFleetCommander().isPlayer()
                ){
            return;
        }
        
        String key = "$SKR_farm_tic_" + member.getId();
        MemoryAPI mem = member.getFleetData().getFleet().getMemoryWithoutUpdate();
        float timer = mem.getFloat(key) + amount;
        if(timer >= REVENUE_INTERVAL){
            mem.set(key, 0f);

            //nothing in hyperspace
            if(member.getFleetData().getFleet().isInHyperspace())return;
            
            int light=0;
            int population=0;
            for (PlanetAPI p : member.getFleetData().getFleet().getContainingLocation().getPlanets()){
                if(p.isStar() && !p.getSpec().isBlackHole() && !p.getSpec().isPulsar()){
                    light++;
                    continue;
                }
                if(p.getMarket()!=null && !p.getMarket().getFaction().isHostileTo(Factions.PLAYER)){
                    population+=Math.max(p.getMarket().getSize()-4,0);
                }
            }

            if(light>0 && population>0){
//                Global.getSector().getPlayerFleet().getCargo().getCredits().add(Math.min(population*REVENUE_STREAM,2500));
                float credits= population*REVENUE_STREAM*MathUtils.getRandomNumberInRange(0.8f,1.1f);
                Global.getSector().getPlayerFleet().getCargo().getCredits().add(credits);
                member.getFleetData().getFleet().addFloatingText((int)credits+CREDITS, Misc.getTextColor(), 0.5f);
            }
        } else {
            mem.set(key, timer);
        }
    }
}
