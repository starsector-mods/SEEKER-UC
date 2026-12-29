package data.campaign.intel.bar;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Pure vanilla Bar Event serving all 32 SEEKER contracts (27 standard + 5 bespoke branching questlines)
 * with pagination and pre-resolved target/location previews so bar briefings read cleanly before acceptance.
 */
public class SKR_BountyBoardBarEvent extends BaseBarEvent {

    private static final int PAGE_SIZE = 6;

    private enum OptionId {
        BACK,
        PREV_PAGE,
        NEXT_PAGE,
        ACCEPT,
        LEAVE
    }

    private transient List<SKR_BountySpec> offered = new ArrayList<>();
    private transient Map<String, Long> previewSeeds = new HashMap<>();
    private transient SKR_BountySpec selectedSpec = null;
    private transient MarketAPI currentMarket = null;
    private transient int currentPage = 0;

    @Override
    public boolean shouldShowAtMarket(MarketAPI market) {
        if (market == null || market.getFaction() == null || market.getFaction().isHostileTo(Factions.PLAYER)) {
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

        Collections.sort(bespoke, new Comparator<SKR_BountySpec>() {
            @Override
            public int compare(SKR_BountySpec a, SKR_BountySpec b) {
                return a.jobName.compareToIgnoreCase(b.jobName);
            }
        });
        Collections.sort(standard, new Comparator<SKR_BountySpec>() {
            @Override
            public int compare(SKR_BountySpec a, SKR_BountySpec b) {
                int cmp = Float.compare(b.triggerWeightMult, a.triggerWeightMult);
                if (cmp != 0) return cmp;
                return Integer.compare(b.jobCreditReward, a.jobCreditReward);
            }
        });

        List<SKR_BountySpec> result = new ArrayList<>();
        result.addAll(bespoke);
        result.addAll(standard);
        return result;
    }

    private long getPreviewSeed(SKR_BountySpec spec) {
        if (previewSeeds == null) previewSeeds = new HashMap<>();
        Long cached = previewSeeds.get(spec.id);
        if (cached != null) return cached;
        long seed = Global.getSector().getClock().getCycle() * 100003L
                + Global.getSector().getClock().getMonth() * 997L
                + (currentMarket != null ? currentMarket.getId().hashCode() : 0L) * 31L
                + spec.id.hashCode();
        previewSeeds.put(spec.id, seed);
        return seed;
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
        this.currentPage = 0;
        this.previewSeeds = new HashMap<>();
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

        int totalPages = (offered.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        if (currentPage >= totalPages) currentPage = Math.max(0, totalPages - 1);
        int start = currentPage * PAGE_SIZE;
        int end = Math.min(offered.size(), start + PAGE_SIZE);

        text.addPara("Encrypted Outer-Rim Contract Feed — %s active postings available at %s (Page %s/%s):",
                tc, h,
                String.valueOf(offered.size()),
                currentMarket != null ? currentMarket.getName() : "this port",
                String.valueOf(currentPage + 1),
                String.valueOf(totalPages));

        for (int i = start; i < end; i++) {
            SKR_BountySpec spec = offered.get(i);
            String tag = spec.isBespokeQuest() ? "[Priority] " : "";
            String payout = spec.jobCreditReward > 0
                    ? (" — " + Misc.getDGSCredits(spec.jobCreditReward) + "+")
                    : " — Unspecified payout";
            options.addOption(tag + spec.jobName + payout, spec);
        }

        if (currentPage > 0) {
            options.addOption("Previous page", OptionId.PREV_PAGE);
        }
        if (end < offered.size()) {
            options.addOption("Next page", OptionId.NEXT_PAGE);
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

        CampaignFleetAPI previewFleet = null;
        PersonAPI previewCaptain = null;
        SectorEntityToken previewLoc = null;
        FactionAPI givingFaction = spec.jobForFaction != null ? Global.getSector().getFaction(spec.jobForFaction) : null;
        FactionAPI targetFaction = spec.fleetFaction != null ? Global.getSector().getFaction(spec.fleetFaction) : null;

        String flagshipHint = null;
        if (spec.existingTargetMemkey != null) {
            previewFleet = SKR_BountyUtil.findExistingTargetFleet(spec.existingTargetMemkey);
            if (previewFleet != null) {
                previewCaptain = previewFleet.getCommander();
                previewLoc = previewFleet;
                targetFaction = previewFleet.getFaction();
            }
            flagshipHint = resolveFlagshipHint(spec, previewFleet, null);
        } else {
            long seed = getPreviewSeed(spec);
            previewLoc = SKR_BountyUtil.findSpawnLocation(spec, new Random(seed));
            previewCaptain = SKR_BountyUtil.createCaptain(spec, targetFaction, new Random(seed ^ SKR_BountyUtil.CAPTAIN_SEED_XOR));
            flagshipHint = resolveFlagshipHint(spec, null, new Random(seed ^ SKR_BountyUtil.FLAGSHIP_SEED_XOR));
        }

        String preview = SKR_BountyUtil.formatText(
                spec.jobDescription,
                previewFleet,
                spec.jobShowCaptain ? previewCaptain : null,
                previewLoc,
                targetFaction != null ? targetFaction : givingFaction,
                spec.jobCreditReward
        );
        SKR_BountyUtil.addFormattedPara(text, preview, tc, h);

        // Show resolved flagship class & target system summary according to spec display flags
        if (flagshipHint != null && !"none".equalsIgnoreCase(spec.jobShowFleet)) {
            text.addPara("Target flagship: %s", tc, h, flagshipHint);
        }
        if (previewLoc != null && previewLoc.getStarSystem() != null) {
            String sysLabel = "vague".equalsIgnoreCase(spec.jobShowDistance)
                    ? ("Operating near the " + previewLoc.getStarSystem().getNameWithLowercaseType())
                    : ("Reported in the " + previewLoc.getStarSystem().getNameWithLowercaseType());
            text.addPara("Location: %s", tc, h, sysLabel);
        }
        if (spec.jobShowType && spec.jobType != null && !spec.jobType.isEmpty()) {
            text.addPara("Objective type: %s", tc, h, Misc.ucFirst(spec.jobType));
        }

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

    private String resolveFlagshipHint(SKR_BountySpec spec, CampaignFleetAPI existingFleet, Random flagshipRandom) {
        if (existingFleet != null && existingFleet.getFlagship() != null && existingFleet.getFlagship().getHullSpec() != null) {
            return existingFleet.getFlagship().getShipName() + " (" + existingFleet.getFlagship().getHullSpec().getHullNameWithDashClass() + ")";
        }
        if (!spec.fleetFlagshipVariants.isEmpty()) {
            String vid = SKR_BountyUtil.pickFlagshipVariant(spec, flagshipRandom);
            try {
                ShipVariantAPI v = Global.getSettings().getVariant(vid);
                if (v != null && v.getHullSpec() != null) {
                    String cls = v.getHullSpec().getHullNameWithDashClass();
                    return spec.fleetFlagshipName != null ? (spec.fleetFlagshipName + " (" + cls + ")") : cls;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (optionData instanceof SKR_BountySpec) {
            showSpecDetails((SKR_BountySpec) optionData);
            return;
        }
        if (optionData == OptionId.PREV_PAGE) {
            if (currentPage > 0) currentPage--;
            showBoardList();
            return;
        }
        if (optionData == OptionId.NEXT_PAGE) {
            currentPage++;
            showBoardList();
            return;
        }
        if (optionData == OptionId.BACK) {
            selectedSpec = null;
            showBoardList();
            return;
        }
        if (optionData == OptionId.ACCEPT && selectedSpec != null) {
            long seed = getPreviewSeed(selectedSpec);
            BaseHubMission mission = instantiateMission(selectedSpec, seed);
            // Reuse the exact preview seed so the spawned target matches the briefing (location, captain, flagship variant)
            mission.setGenRandom(new Random(seed));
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

    private BaseHubMission instantiateMission(SKR_BountySpec spec, long seed) {
        if ("SKR_demeter".equals(spec.id)) return new SKR_DemeterQuest();
        if ("SKR_siegfried".equals(spec.id)) {
            SKR_SiegfriedQuest q = new SKR_SiegfriedQuest();
            q.setBountySeed(seed);
            return q;
        }
        if ("SKR_dawn".equals(spec.id)) {
            SKR_DawnQuest q = new SKR_DawnQuest();
            q.setBountySeed(seed);
            return q;
        }
        if ("SKR_gawon".equals(spec.id)) {
            SKR_GawonQuest q = new SKR_GawonQuest();
            q.setBountySeed(seed);
            return q;
        }
        if ("SKR_quicksilver".equals(spec.id)) {
            SKR_QuicksilverQuest q = new SKR_QuicksilverQuest();
            q.setBountySeed(seed);
            return q;
        }
        SKR_VanillaBountyMission m = new SKR_VanillaBountyMission(spec.id);
        m.setBountySeed(seed);
        return m;
    }
}
