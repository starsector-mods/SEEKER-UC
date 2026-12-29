package data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import data.campaign.missions.SKR_BountyUtil;
import java.util.List;
import java.util.Map;

/**
 * Displays formatted bounty hail text stored in $SKR_bountyHailText on the target fleet
 * when invoked via Starsector's native $genericHail mechanism.
 */
public class SKR_bountyHail extends BaseCommandPlugin {

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || dialog.getInteractionTarget() == null) return false;
        SectorEntityToken target = dialog.getInteractionTarget();
        String hailText = target.getMemoryWithoutUpdate().getString("$SKR_bountyHailText");
        if (hailText == null || hailText.isEmpty()) return false;

        SKR_BountyUtil.addFormattedPara(
                dialog.getTextPanel(),
                hailText,
                Misc.getTextColor(),
                Misc.getHighlightColor()
        );
        return true;
    }
}
