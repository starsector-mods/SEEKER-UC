package data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import data.campaign.missions.SKR_DawnQuest;
import data.campaign.missions.SKR_DemeterQuest;
import data.campaign.missions.SKR_GawonQuest;
import data.campaign.missions.SKR_QuicksilverQuest;
import data.campaign.missions.SKR_SiegfriedQuest;
import java.util.List;
import java.util.Map;

/**
 * Native vanilla rule command dispatching choices & condition checks for SEEKER's 5 branching questlines.
 */
public class SKR_questAction extends BaseCommandPlugin {

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (params == null || params.size() < 2) return false;

        String quest = params.get(0).getString(memoryMap);
        String action = params.get(1).getString(memoryMap);
        TextPanelAPI text = dialog != null ? dialog.getTextPanel() : null;
        SectorEntityToken target = dialog != null ? dialog.getInteractionTarget() : null;
        CampaignFleetAPI targetFleet = (target instanceof CampaignFleetAPI) ? (CampaignFleetAPI) target : null;

        if ("demeter".equalsIgnoreCase(quest)) {
            SKR_DemeterQuest q = SKR_DemeterQuest.getActive();
            if (q == null) return false;
            if ("enforce".equalsIgnoreCase(action)) {
                q.chooseEnforceWarrant(text);
                return true;
            }
            if ("sideArchitect".equalsIgnoreCase(action)) {
                q.chooseSideWithArchitect(text);
                return true;
            }
            return false;
        }

        if ("dawn".equalsIgnoreCase(quest)) {
            SKR_DawnQuest q = SKR_DawnQuest.getActive();
            if (q == null) return false;
            if ("engage".equalsIgnoreCase(action)) {
                q.chooseEngageForDiktat(text);
                return true;
            }
            if ("cutDeal".equalsIgnoreCase(action)) {
                q.chooseCutDeal(text);
                return true;
            }
            return false;
        }

        if ("siegfried".equalsIgnoreCase(quest)) {
            SKR_SiegfriedQuest q = SKR_SiegfriedQuest.getActive();
            if (q == null) return false;
            if ("sentinelsCleared".equalsIgnoreCase(action)) {
                return q.areSentinelsCleared();
            }
            if ("sentinelsActive".equalsIgnoreCase(action)) {
                return !q.areSentinelsCleared();
            }
            if ("hasSiegfried".equalsIgnoreCase(action)) {
                return q.playerHasSiegfried();
            }
            if ("validateUnit09".equalsIgnoreCase(action)) {
                q.validateWithSiegfried(text);
                return true;
            }
            if ("claimVault".equalsIgnoreCase(action)) {
                q.claimAbyssVault(text);
                return true;
            }
            return false;
        }

        if ("gawon".equalsIgnoreCase(quest)) {
            SKR_GawonQuest q = SKR_GawonQuest.getActive();
            if (q == null) return false;
            if ("handOver".equalsIgnoreCase(action)) {
                q.chooseHandOverTrail(targetFleet, text);
                return true;
            }
            if ("defy".equalsIgnoreCase(action)) {
                q.chooseDefyChurch(targetFleet, text);
                return true;
            }
            return false;
        }

        if ("quicksilver".equalsIgnoreCase(quest)) {
            SKR_QuicksilverQuest q = SKR_QuicksilverQuest.getActive();
            if (q == null) return false;
            if ("hasLeverage".equalsIgnoreCase(action)) {
                return q.hasSharedPatronLeverage();
            }
            if ("extort".equalsIgnoreCase(action)) {
                q.chooseExtortSyndicate(targetFleet, text);
                return true;
            }
            if ("standDown".equalsIgnoreCase(action)) {
                q.chooseStandDown(targetFleet, text);
                return true;
            }
            if ("defy".equalsIgnoreCase(action)) {
                q.chooseDefyCleanup(targetFleet, text);
                return true;
            }
            return false;
        }

        return false;
    }
}
