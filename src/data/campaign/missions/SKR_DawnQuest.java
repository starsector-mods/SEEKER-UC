package data.campaign.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithSearch;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.campaign.intel.SKR_derelictCodexIntel;
import java.awt.Color;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Branching vanilla questline for SKR_dawn (linked to the Shadow Patron thread):
 * Intercept the Diktat defectors' accidental open-mic feed, then either crush them for Sindria
 * OR cut a deal for their mysterious benefactor's funding ledger.
 */
public class SKR_DawnQuest extends HubMissionWithSearch implements FleetEventListener {

    public static final String ID = "SKR_dawn";
    public static final String REF_KEY = "$SKR_dawn_quest_ref";

    public enum Stage {
        HUNT_DEFECTORS,
        COMPLETED_DIKTAT,
        COMPLETED_DEAL,
        EXPIRED
    }

    protected CampaignFleetAPI defectorFleet;
    protected SectorEntityToken spawnLocation;
    protected PersonAPI defectorCaptain;
    protected String flagshipId;
    protected int initialFP;
    protected int diktatReward = 190000;
    protected boolean resolved = false;
    protected Long presetSeed = null;

    public void setBountySeed(long seed) {
        this.presetSeed = seed;
    }

    @Override
    protected boolean create(MarketAPI createdAt, boolean barEvent) {
        SKR_BountySpec spec = SKR_BountySpec.get(ID);
        if (spec == null) return false;

        long baseSeed = presetSeed != null ? presetSeed : (genRandom != null ? genRandom.nextLong() : Misc.random.nextLong());
        this.spawnLocation = SKR_BountyUtil.findSpawnLocation(spec, new java.util.Random(baseSeed));
        if (this.spawnLocation == null) return false;

        SKR_BountyUtil.SpawnResult sr = SKR_BountyUtil.spawnBountyFleet(spec, this.spawnLocation, baseSeed);
        if (sr == null || sr.fleet == null) return false;

        this.defectorFleet = sr.fleet;
        this.defectorCaptain = sr.captain;
        this.flagshipId = sr.flagshipId;
        this.initialFP = sr.initialFP;
        this.diktatReward = SKR_BountyUtil.calculateReward(spec, sr.initialFP);

        setMissionId("SKR_quest_dawn");
        setName("Traitors Hunt: The Dawn Broadcast");
        setStartingStage(Stage.HUNT_DEFECTORS);
        addSuccessStages(Stage.COMPLETED_DIKTAT, Stage.COMPLETED_DEAL);
        addFailureStages(Stage.EXPIRED);
        setNoAbandon();
        setTimeLimit(Stage.EXPIRED, spec.jobDeadline > 0 ? spec.jobDeadline : 360, null);
        return true;
    }

    @Override
    public void acceptImpl(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.set(SKR_BountyUtil.activeFlag(ID), true);
        sectorMem.set("$SKR_dawn", false);
        sectorMem.set(REF_KEY, this);

        if (defectorFleet != null) {
            makeImportant(defectorFleet, "$SKR_dawn_defectors", Stage.HUNT_DEFECTORS);
            MemoryAPI fm = defectorFleet.getMemoryWithoutUpdate();
            // Let player hail them peacefully before shooting
            fm.unset(MemFlags.MEMORY_KEY_MAKE_HOSTILE);
            fm.set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
            fm.set("$genericHail", true);
            fm.set("$genericHail_openComms", "SKR_dawn_questHail");
            fm.set("$SKR_dawnDefectorFleet", true);
            defectorFleet.addEventListener(this);
        }
    }

    public static SKR_DawnQuest getActive() {
        Object o = Global.getSector().getMemoryWithoutUpdate().get(REF_KEY);
        return (o instanceof SKR_DawnQuest) ? (SKR_DawnQuest) o : null;
    }

    public void chooseEngageForDiktat(TextPanelAPI text) {
        if (defectorFleet == null) return;
        MemoryAPI fm = defectorFleet.getMemoryWithoutUpdate();
        fm.unset(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
        fm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
        fm.unset("$genericHail");
        if (text != null) {
            text.addPara("You cut the open channel and bring weapons hot. The panicked defectors scramble to battle stations.", Misc.getNegativeHighlightColor());
        }
    }

    public void chooseCutDeal(TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.HUNT_DEFECTORS) return;
        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.DAWN);
        finish(Stage.COMPLETED_DEAL, text);
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI fleet, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (resolved || getCurrentStage() != Stage.HUNT_DEFECTORS || fleet != defectorFleet) return;
        SKR_BountyUtil.Outcome out = SKR_BountyUtil.checkBattleOutcome(defectorFleet, flagshipId, "neutralisation", initialFP);
        if (out == SKR_BountyUtil.Outcome.ONGOING) return;
        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.DAWN);
        finish(Stage.COMPLETED_DIKTAT, null);
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet, CampaignEventListener.FleetDespawnReason reason, Object param) {
        if (resolved || getCurrentStage() != Stage.HUNT_DEFECTORS || fleet != defectorFleet) return;
        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.DAWN);
        finish(Stage.COMPLETED_DIKTAT, null);
    }

    @Override
    protected void notifyEnding() {
        super.notifyEnding();
        if (!resolved && getCurrentStage() == Stage.EXPIRED) {
            cleanupFlags(Stage.EXPIRED, null);
        }
    }

    private void finish(Stage next, TextPanelAPI text) {
        if (resolved) return;
        cleanupFlags(next, text);
        setCurrentStage(next, null, null);
    }

    private void cleanupFlags(Stage next, TextPanelAPI text) {
        if (resolved) return;
        resolved = true;

        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.unset(SKR_BountyUtil.activeFlag(ID));
        sectorMem.unset(REF_KEY);
        sectorMem.set(SKR_BountyUtil.completedFlag(ID), true);
        sectorMem.set("$SKR_dawn", true);

        if (next == Stage.COMPLETED_DIKTAT) {
            sectorMem.set("$SKR_dawn_succeeded", true);
            Map<String, Integer> items = new LinkedHashMap<>();
            items.put("SKR_glare", 1);
            SKR_BountyUtil.awardRewards(diktatReward, items, Factions.DIKTAT, 0.10f, text);
            SKR_BountyUtil.addBenefactorClue("dawn");
            SKR_BountyUtil.logChronicle("Crushed the Dawn defectors for the Sindrian Diktat and pulled an anonymous benefactor relay signature from the wreckage.");
        } else if (next == Stage.COMPLETED_DEAL) {
            sectorMem.set("$SKR_dawn_failed", true);
            Map<String, Integer> items = new LinkedHashMap<>();
            items.put("SKR_glare", 1);
            SKR_BountyUtil.awardRewards(75000, items, Factions.INDEPENDENT, 0.05f, text);
            SKR_BountyUtil.adjustRep(Factions.DIKTAT, -0.05f, text);
            SKR_BountyUtil.addBenefactorClue("dawn");
            SKR_BountyUtil.logChronicle("Let the panicked Dawn defectors slip away in exchange for their shadow benefactor's encrypted funding ledger.");
        } else {
            sectorMem.set("$SKR_dawn_expired", true);
        }

        if (defectorFleet != null) {
            defectorFleet.removeEventListener(this);
            if (defectorFleet.isAlive()) {
                SKR_BountyUtil.sendFleetAway(defectorFleet, spawnLocation);
            }
        }
    }

    @Override
    public String getBaseName() {
        return "Traitors Hunt: The Dawn Broadcast";
    }

    @Override
    public String getIcon() {
        return Global.getSettings().getSpriteName("intel", "bounties");
    }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = new LinkedHashSet<>(super.getIntelTags(map));
        tags.add(Tags.INTEL_BOUNTY);
        tags.add(Tags.INTEL_STORY);
        tags.add(Factions.DIKTAT);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map, Object currentStage) {
        if (currentStage == Stage.HUNT_DEFECTORS && defectorFleet != null && defectorFleet.getStarSystem() != null) {
            return defectorFleet.getStarSystem().getCenter();
        }
        return super.getMapLocation(map, currentStage);
    }

    @Override
    public void addDescriptionForCurrentStage(TooltipMakerAPI info, float width, float height) {
        float opad = 10f;
        Color tc = Misc.getTextColor();
        Color h = Misc.getHighlightColor();
        Color g = Misc.getPositiveHighlightColor();
        Color b = Misc.getNegativeHighlightColor();

        Object st = getCurrentStage();
        if (st == Stage.HUNT_DEFECTORS) {
            info.addPara("The Sindrian Diktat Admiralty has put %s and an experimental Glare beam weapon on a group of defectors operating a unique Dawn-class battlecruiser.", opad, tc, h, Misc.getDGSCredits(diktatReward));
            if (defectorFleet != null && defectorFleet.getStarSystem() != null) {
                info.addPara("Their fleet was tracked to the %s. You can hail them before engaging.", opad, tc, h, defectorFleet.getStarSystem().getNameWithLowercaseType());
            }
        } else if (st == Stage.COMPLETED_DIKTAT) {
            info.addPara("You crushed the defector armada for the Lion, earning %s and a Glare projector. Black-box telemetry pulled from the Dawn's comms core revealed a covert third-party funding relay.", opad, g, h, Misc.getDGSCredits(diktatReward));
        } else if (st == Stage.COMPLETED_DEAL) {
            info.addPara("You broke into the defectors' open channel and let them bolt for the fringe in exchange for %s, a spare Glare projector, and their mysterious benefactor's encrypted transfer ledger.", opad, g, h, Misc.getDGSCredits(75000));
        } else {
            info.addPara("The defectors vanished before they could be intercepted.", opad, b);
        }
    }

    @Override
    public boolean addNextStepText(TooltipMakerAPI info, Color tc, float pad) {
        if (getCurrentStage() == Stage.HUNT_DEFECTORS && defectorFleet != null && defectorFleet.getStarSystem() != null) {
            info.addPara("Track down the Dawn defectors in the " + defectorFleet.getStarSystem().getNameWithLowercaseType() + ".", tc, pad);
            return true;
        }
        return false;
    }
}
