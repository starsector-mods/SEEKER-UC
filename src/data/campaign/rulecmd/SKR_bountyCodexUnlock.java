package data.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import data.campaign.intel.SKR_derelictCodexIntel;
import java.util.List;
import java.util.Map;

/**
 * Invoked from MagicBounty job_conclusion_script rules.
 * Unlocks the matching Derelict Codex entry when the player actually completed
 * or salvaged the bounty flagship (i.e. _succeeded or _failed), ignoring expirations.
 * Safe to run when dialog is null.
 */
public class SKR_bountyCodexUnlock extends BaseCommandPlugin {

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (params == null || params.size() < 2) {
            return false;
        }
        if (Global.getSector() == null) {
            return false;
        }

        String rawKey = params.get(0).getString(memoryMap);
        String codexKey = params.get(1).getString(memoryMap);
        if (rawKey == null || rawKey.isEmpty() || codexKey == null || codexKey.isEmpty()) {
            return false;
        }

        String memKeyBase = rawKey.startsWith("$") ? rawKey : "$" + rawKey;
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        boolean engaged = sectorMem.is(memKeyBase + "_succeeded", true)
                || sectorMem.is(memKeyBase + "_failed", true);
        if (!engaged) {
            return true;
        }

        SKR_derelictCodexIntel.get().unlockEntry(codexKey);
        return true;
    }
}
