package data.campaign.intel.bar;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEvent;
import com.fs.starfarer.api.impl.campaign.missions.hub.BaseHubMission;
import com.fs.starfarer.api.util.Misc;
import data.campaign.missions.SKR_BountySpec;
import data.campaign.missions.SKR_BountyUtil;
import data.campaign.missions.SKR_DawnQuest;
import data.campaign.missions.SKR_DemeterQuest;
import data.campaign.missions.SKR_GawonQuest;
import data.campaign.missions.SKR_QuicksilverQuest;
import data.campaign.missions.SKR_SiegfriedQuest;
import data.campaign.missions.SKR_VanillaBountyMission;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Pure vanilla Bar Event serving all 32 SEEKER contracts (27 standard + 5 bespoke branching questlines)
 * without flooding the bar or depending on MagicBounty.
 */
public class SKR_BountyBoardBarEvent extends BaseBarEvent {

    private static final int MAX_SHOWN = 5;

    private enum OptionId {
        BACK,
        ACCEPT,
        LEAVE
    }

    private transient List<SKR_BountySpec> offered = new ArrayList<>();
    private transient SKR_BountySpec selectedSpec = null;
    private transient MarketAPI currentMarket = null;

    @Override
    public boolean shouldShowAtMarket(MarketAPI market) {
        if (market == null || market.getFaction() == null || market.getFaction().isHostileTo(com.fs.starfarer.api.impl.campaign.ids.Factions.PLAYER)) {
            return false;
        }
        return !collectEligible(market).isEmpty();
    }

    private List<SKR_BountySpec> collectEligible(MarketAPI market) {
        List<SKR_BountySpec> bespoke = new ArrayList<>();
        List<SKR_BountySpec> standard = new ArrayList<>();
        for (SKR_BountySpec spec : SKR_BountySpec.getAll().values()) {
            if (SKR_BountyUtil.isEligibleAtMarket(spec, market)) {
                if (spec.isBespokeQuest()) {
                    bespoke.add(spec);
                } else {
                    standard.add(spec);
                }
            }
        }
        long seed = Global.getSector().getClock().getCycle() * 1000L
                + Global.getSector().getClock().getMonth() * 31L
                + market.getId().hashCode();
        Random rng = new Random(seed);
        Collections.shuffle(bespoke, rng);
        Collections.shuffle(standard, rng);

        // Sort standard slightly by weight desc while preserving variety
        Collections.sort(standard, new Comparator<SKR_BountySpec>() {
            @Override
            public int compare(SKR_BountySpec a, SKR_BountySpec b) {
                return Float.compare(b.triggerWeightMult, a.triggerWeightMult);
            }
        });

        List<SKR_BountySpec> result = new ArrayList<>();
        for (SKR_BountySpec s : bespoke) {
            if (result.size() < MAX_SHOWN) result.add(s);
        }
        for (SKR_BountySpec s : standard) {
            if (result.size() < MAX_SHOWN) result.add(s);
        }
        return result;
    }

    @Override
    public void addPromptAndOption(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.addPromptAndOption(dialog, memoryMap);
        dialog.getTextPanel().addPara(
                "A chipped TriPad terminal in the back booth blinks with an encrypted outer-rim broker feed — "
                + "unofficial contracts, unusual ship sightings, and deniable salvage leads."
        );
        dialog.getOptionPanel().addOption("Check the outer-rim encrypted contract feed", this);
    }

    @Override
    public void init(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.init(dialog, memoryMap);
        this.currentMarket = dialog.getInteractionTarget() != null ? dialog.getInteractionTarget().getMarket() : null;
        this.selectedSpec = null;
        this.offered = currentMarket != null ? collectEligible(currentMarket) : new ArrayList<SKR_BountySpec>();
        showBoardList();
    }

    private void showBoardList() {
        options.clearOptions();
        Color h = Misc.getHighlightColor();
        Color tc = Misc.getTextColor();

        if (offered.isEmpty()) {
            text.addPara("The feed flickers empty — no active outer-rim postings match your clearance here.", Misc.getGrayColor());
            options.addOption("Disconnect and leave", OptionId.LEAVE);
            return;
        }

        text.addPara("Encrypted Outer-Rim Contract Feed — %s active postings available at %s:",
                tc, h, String.valueOf(offered.size()), currentMarket != null ? currentMarket.getName() : "this port");

        for (SKR_BountySpec spec : offered) {
            String tag = spec.isBespokeQuest() ? "[Priority] " : "";
            String payout = spec.jobCreditReward > 0 ? (" — " + Misc.getDGSCredits(spec.jobCreditReward) + "+") : " — Unspecified payout";
            options.addOption(tag + spec.jobName + payout, spec);
        }
        options.addOption("Disconnect and step away", OptionId.LEAVE);
    }

    private void showSpecDetails(SKR_BountySpec spec) {
        this.selectedSpec = spec;
        options.clearOptions();
        Color tc = Misc.getTextColor();
        Color h = Misc.getHighlightColor();
        Color gray = Misc.getGrayColor();

        text.addPara("==================================================", gray);
        text.addPara(spec.jobName.toUpperCase(), h);
        text.addPara("==================================================", gray);

        // Preview description (unresolved tokens replaced cleanly with placeholders where fleet isn't spawned yet)
        String preview = SKR_BountyUtil.formatText(spec.jobDescription, null, null, null, null, spec.jobCreditReward);
        SKR_BountyUtil.addFormattedPara(text, preview, tc, h);

        if (spec.jobCreditReward > 0) {
            text.addPara("Base reward: %s | Deadline: %s days", tc, h,
                    Misc.getDGSCredits(spec.jobCreditReward), String.valueOf(spec.jobDeadline));
        } else {
            text.addPara("Deadline: %s days", tc, h, String.valueOf(spec.jobDeadline));
        }
        if (spec.jobDifficultyDescription != null && !"auto".equalsIgnoreCase(spec.jobDifficultyDescription)
                && !spec.jobDifficultyDescription.isEmpty()) {
            text.addPara("Intel assessment: " + spec.jobDifficultyDescription, gray);
        }

        String acceptLabel = spec.jobPickOption != null ? spec.jobPickOption : "Accept contract";
        options.addOption(acceptLabel, OptionId.ACCEPT);
        options.addOption("Return to contract feed", OptionId.BACK);
        options.addOption("Disconnect and leave", OptionId.LEAVE);
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (optionData instanceof SKR_BountySpec) {
            showSpecDetails((SKR_BountySpec) optionData);
            return;
        }
        if (optionData == OptionId.BACK) {
            selectedSpec = null;
            showBoardList();
            return;
        }
        if (optionData == OptionId.ACCEPT && selectedSpec != null) {
            BaseHubMission mission = instantiateMission(selectedSpec);
            mission.setGenRandom(new Random());
            mission.createAndAbortIfFailed(currentMarket, true);
            if (mission.isMissionCreationAborted()) {
                text.addPara("The relay packet failed checksum verification — the target signal could not be locked right now.", Misc.getNegativeHighlightColor());
                options.clearOptions();
                options.addOption("Return to contract feed", OptionId.BACK);
                options.addOption("Disconnect and leave", OptionId.LEAVE);
                return;
            }
            mission.accept(dialog, memoryMap);
            offered.remove(selectedSpec);
            selectedSpec = null;
            text.addPara("Contract data uploaded to your TriPad Intel feed.", Misc.getPositiveHighlightColor());
            options.clearOptions();
            if (!offered.isEmpty()) {
                options.addOption("Return to contract feed", OptionId.BACK);
            }
            options.addOption("Disconnect and leave", OptionId.LEAVE);
            return;
        }
        if (optionData == OptionId.LEAVE) {
            noContinue = true;
            done = true;
        }
    }

    private BaseHubMission instantiateMission(SKR_BountySpec spec) {
        if ("SKR_demeter".equals(spec.id)) return new SKR_DemeterQuest();
        if ("SKR_siegfried".equals(spec.id)) return new SKR_SiegfriedQuest();
        if ("SKR_dawn".equals(spec.id)) return new SKR_DawnQuest();
        if ("SKR_gawon".equals(spec.id)) return new SKR_GawonQuest();
        if ("SKR_quicksilver".equals(spec.id)) return new SKR_QuicksilverQuest();
        return new SKR_VanillaBountyMission(spec.id);
    }
}
