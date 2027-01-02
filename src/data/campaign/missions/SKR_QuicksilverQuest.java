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
import com.fs.starfarer.api.campaign.listeners.ShipRecoveryListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.missions.DelayedFleetEncounter;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithSearch;
import com.fs.starfarer.api.impl.campaign.missions.hub.MissionTrigger.TriggerAction;
import com.fs.starfarer.api.impl.campaign.missions.hub.MissionTrigger.TriggerActionContext;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.campaign.intel.SKR_derelictCodexIntel;
import java.awt.Color;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Branching 2-stage vanilla questline for SKR_quicksilver (Shadow Patron payoff):
 * Stage 1: Ruin the backwater governor's parade featuring a restored Quicksilver prototype.
 * Stage 2: Delayed covert cleanup squad from the mystery backer intercepts you;
 *   if you gathered clues from Dawn and/or Demeter ($SKR_benefactor_clues >= 1), you can expose
 *   the shared Tri-Tachyon shadow syndicate for a hefty hush-money & prototype payoff or crush them for +1 SP.
 */
public class SKR_QuicksilverQuest extends HubMissionWithSearch implements FleetEventListener, ShipRecoveryListener {

    public static final String ID = "SKR_quicksilver";
    public static final String REF_KEY = "$SKR_quicksilver_quest_ref";

    public enum Stage {
        RUIN_PARADE,
        PATRON_FALLOUT,
        COMPLETED_DEAL,
        COMPLETED_DEFIANT,
        EXPIRED
    }

    protected CampaignFleetAPI paradeFleet;
    protected CampaignFleetAPI cleanupFleet;
    protected SectorEntityToken spawnLocation;
    protected PersonAPI paradeAdmiral;
    protected String flagshipId;
    protected int initialFP;
    protected int creditReward = 275000;
    protected boolean salvagedHull = false;
    protected boolean resolved = false;
    protected boolean pendingRecoveryCheck = false;
    protected Long presetSeed = null;

    public void setBountySeed(long seed) {
        this.presetSeed = seed;
    }

    private static class AttachCleanupListenerAction implements TriggerAction {
        private final SKR_QuicksilverQuest questRef;

        AttachCleanupListenerAction(SKR_QuicksilverQuest questRef) {
            this.questRef = questRef;
        }

        @Override
        public void doAction(TriggerActionContext context) {
            if (context != null && context.fleet != null && questRef != null) {
                questRef.cleanupFleet = context.fleet;
                context.fleet.addEventListener(questRef);
            }
        }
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

        this.paradeFleet = sr.fleet;
        this.paradeAdmiral = sr.captain;
        this.flagshipId = sr.flagshipId;
        this.initialFP = sr.initialFP;
        this.creditReward = SKR_BountyUtil.calculateReward(spec, sr.initialFP);

        setMissionId("SKR_quest_quicksilver");
        setName("Ruining the Parade");
        setStartingStage(Stage.RUIN_PARADE);
        addSuccessStages(Stage.COMPLETED_DEAL, Stage.COMPLETED_DEFIANT);
        addFailureStages(Stage.EXPIRED);
        setNoAbandon();
        setTimeLimit(Stage.EXPIRED, spec.jobDeadline > 0 ? spec.jobDeadline : 90, null, Stage.PATRON_FALLOUT);
        return true;
    }

    @Override
    public void acceptImpl(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        SKR_BountySpec spec = SKR_BountySpec.get(ID);
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.set(SKR_BountyUtil.activeFlag(ID), true);
        sectorMem.set("$SKR_quicksilver", false);
        sectorMem.set(REF_KEY, this);

        if (paradeFleet != null) {
            makeImportant(paradeFleet, "$SKR_quicksilver_parade", Stage.RUIN_PARADE);
            paradeFleet.addEventListener(this);
            if (spec != null && spec.jobCommReply != null && !spec.jobCommReply.isEmpty()) {
                String hail = SKR_BountyUtil.formatText(spec.jobCommReply, paradeFleet, paradeAdmiral, spawnLocation,
                        Global.getSector().getFaction(Factions.INDEPENDENT), creditReward);
                MemoryAPI fm = paradeFleet.getMemoryWithoutUpdate();
                fm.set("$genericHail", true);
                fm.set("$genericHail_openComms", "SKR_bountyGenericHail");
                fm.set("$SKR_bountyHailText", hail);
            }
        }
    }

    public static SKR_QuicksilverQuest getActive() {
        Object o = Global.getSector().getMemoryWithoutUpdate().get(REF_KEY);
        return (o instanceof SKR_QuicksilverQuest) ? (SKR_QuicksilverQuest) o : null;
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI fleet, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (resolved) return;
        if (getCurrentStage() == Stage.RUIN_PARADE && !pendingRecoveryCheck && fleet == paradeFleet) {
            SKR_BountyUtil.Outcome out = SKR_BountyUtil.checkBattleOutcome(paradeFleet, flagshipId, "destruction", initialFP);
            if (out == SKR_BountyUtil.Outcome.ONGOING) return;
            if (out == SKR_BountyUtil.Outcome.FAILED_SALVAGED_FLAGSHIP) {
                enterPatronFallout(true);
            } else if (flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                enterPatronFallout(false);
            }
        } else if (getCurrentStage() == Stage.PATRON_FALLOUT && fleet == cleanupFleet) {
            if (!cleanupFleet.isAlive() || cleanupFleet.getFleetPoints() <= 20) {
                awardDefiantRewards(null);
                finish(Stage.COMPLETED_DEFIANT);
            }
        }
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet, CampaignEventListener.FleetDespawnReason reason, Object param) {
        if (resolved) return;
        if (getCurrentStage() == Stage.RUIN_PARADE && !pendingRecoveryCheck && fleet == paradeFleet) {
            if (SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId)) {
                enterPatronFallout(true);
            } else if (flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                enterPatronFallout(false);
            }
        } else if (getCurrentStage() == Stage.PATRON_FALLOUT && fleet == cleanupFleet) {
            awardDefiantRewards(null);
            finish(Stage.COMPLETED_DEFIANT);
        }
    }

    @Override
    public void reportShipsRecovered(List<FleetMemberAPI> ships, InteractionDialogAPI dialog) {
        if (resolved || !pendingRecoveryCheck || getCurrentStage() != Stage.RUIN_PARADE) return;
        if (SKR_BountyUtil.containsMemberId(ships, flagshipId)) {
            enterPatronFallout(true);
        }
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!resolved && pendingRecoveryCheck && getCurrentStage() == Stage.RUIN_PARADE) {
            if (Global.getSector().getCampaignUI() == null || Global.getSector().getCampaignUI().getCurrentInteractionDialog() == null) {
                enterPatronFallout(SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId));
            }
            return;
        }
        // Prevent permanent soft-lock if the delayed cleanup fleet never spawns or loses track for > 60 days
        if (!resolved && getCurrentStage() == Stage.PATRON_FALLOUT && getElapsedInCurrentStage() > 60f) {
            finish(Stage.COMPLETED_DEFIANT);
        }
    }

    private void enterPatronFallout(boolean salvaged) {
        pendingRecoveryCheck = false;
        Global.getSector().getListenerManager().removeListener(this);
        this.salvagedHull = salvaged;
        if (paradeFleet != null) {
            paradeFleet.removeEventListener(this);
            if (paradeFleet.isAlive()) {
                SKR_BountyUtil.sendFleetAway(paradeFleet, spawnLocation);
            }
        }

        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.QUICKSILVER);
        if (!salvaged) {
            SKR_BountyUtil.awardRewards(creditReward, null, Factions.INDEPENDENT, 0.05f, null);
        }

        // Schedule Stage 2 Shadow Patron cleanup encounter via vanilla DelayedFleetEncounter
        DelayedFleetEncounter e = new DelayedFleetEncounter(genRandom != null ? genRandom : Misc.random, "SKR_quicksilver_patron");
        e.setDelay(10f, 20f);
        e.setEncounterInHyper();
        e.setLocationAnywhere(true, Factions.MERCENARY);
        e.beginCreate();
        e.triggerCreateFleet(FleetSize.LARGE, FleetQuality.HIGHER, Factions.MERCENARY, FleetTypes.MERC_BOUNTY_HUNTER,
                Global.getSector().getPlayerFleet().getLocationInHyperspace());
        e.triggerFleetSetName("Unmarked Cleanup Detachment");
        e.triggerFleetSetNoFactionInName();
        e.triggerMakeNonHostile();
        e.triggerMakeNoRepImpact();
        e.triggerSetFleetAlwaysPursue();
        e.triggerSetFleetMemoryValue("$SKR_quicksilverPatronFleet", true);
        e.triggerSetFleetGenericHailPermanent("SKR_quicksilver_patronHail");
        e.triggerCustomAction(new AttachCleanupListenerAction(this));
        e.triggerOrderFleetInterceptPlayer();
        e.endCreate();

        setCurrentStage(Stage.PATRON_FALLOUT, null, null);
    }

    private void awardDefiantRewards(TextPanelAPI text) {
        if (Global.getSector().getPlayerStats() != null) {
            if (hasSharedPatronLeverage()) {
                Global.getSector().getPlayerStats().addStoryPoints(1, text, false);
                Global.getSector().getPlayerStats().addXP(20000L, text);
                SKR_BountyUtil.logChronicle("Confronted and broke the shadow patron's deniable cleanup detachment after tracing their prototype pipeline.");
            } else {
                Global.getSector().getPlayerStats().addXP(15000L, text);
            }
        }
    }

    public boolean hasSharedPatronLeverage() {
        return SKR_BountyUtil.getBenefactorClueCount() >= 1;
    }

    public void chooseExtortSyndicate(CampaignFleetAPI cleanupFleet, TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.PATRON_FALLOUT) return;
        if (cleanupFleet != null) {
            SKR_BountyUtil.sendFleetAway(cleanupFleet, null);
        }
        Map<String, Integer> cache = new LinkedHashMap<>();
        cache.put("SKR_gatlingLance", 1);
        cache.put("SKR_glare", 1);
        SKR_BountyUtil.awardRewards(120000, cache, null, 0f, text);
        SKR_BountyUtil.logChronicle("Exposed the shadow Tri-Tachyon syndicate bankrolling rogue prototypes across the Sector and collected their hush-money cache.");
        finish(Stage.COMPLETED_DEAL);
    }

    public void chooseStandDown(CampaignFleetAPI cleanupFleet, TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.PATRON_FALLOUT) return;
        if (cleanupFleet != null) {
            SKR_BountyUtil.sendFleetAway(cleanupFleet, null);
        }
        SKR_BountyUtil.awardRewards(25000, null, null, 0f, text);
        finish(Stage.COMPLETED_DEAL);
    }

    public void chooseDefyCleanup(CampaignFleetAPI cleanupFleet, TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.PATRON_FALLOUT) return;
        if (cleanupFleet != null) {
            MemoryAPI fm = cleanupFleet.getMemoryWithoutUpdate();
            Misc.clearFlag(fm, MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
            Misc.setFlagWithReason(fm, MemFlags.MEMORY_KEY_MAKE_HOSTILE, "SKR_defy", true, -1f);
            fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
            fm.unset("$genericHail");
            if (this.cleanupFleet == null) {
                this.cleanupFleet = cleanupFleet;
                cleanupFleet.addEventListener(this);
            }
        }
        if (text != null) {
            text.addPara("The unmarked broker snaps the channel shut — their strike detachment locks weapons on your fleet!", Misc.getNegativeHighlightColor());
        }
    }

    @Override
    protected void notifyEnding() {
        super.notifyEnding();
        if (!resolved && getCurrentStage() == Stage.EXPIRED) {
            cleanupFlags(Stage.EXPIRED);
        }
    }

    private void finish(Stage next) {
        if (resolved) return;
        cleanupFlags(next);
        setCurrentStage(next, null, null);
    }

    private void cleanupFlags(Stage next) {
        if (resolved) return;
        resolved = true;
        pendingRecoveryCheck = false;
        Global.getSector().getListenerManager().removeListener(this);

        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.unset(SKR_BountyUtil.activeFlag(ID));
        sectorMem.unset(REF_KEY);
        sectorMem.set(SKR_BountyUtil.completedFlag(ID), true);
        sectorMem.set("$SKR_quicksilver", true);

        if (next == Stage.COMPLETED_DEAL || next == Stage.COMPLETED_DEFIANT) {
            sectorMem.set(salvagedHull ? "$SKR_quicksilver_failed" : "$SKR_quicksilver_succeeded", true);
        } else {
            sectorMem.set("$SKR_quicksilver_expired", true);
        }

        if (paradeFleet != null) paradeFleet.removeEventListener(this);
        if (cleanupFleet != null) cleanupFleet.removeEventListener(this);
    }

    @Override
    public String getBaseName() {
        return "Ruining the Parade";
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
        tags.add(Factions.INDEPENDENT);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map, Object currentStage) {
        if (currentStage == Stage.RUIN_PARADE && paradeFleet != null && paradeFleet.getStarSystem() != null) {
            return paradeFleet.getStarSystem().getCenter();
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
        if (st == Stage.RUIN_PARADE) {
            info.addPara("Anxious independent governments have pooled %s to destroy a restored Quicksilver-class battlecruiser being paraded by a backwater governor — clearly funded by an undisclosed third party.", opad, tc, h, Misc.getDGSCredits(creditReward));
            if (paradeFleet != null && paradeFleet.getStarSystem() != null) {
                info.addPara("Military parade touring the %s.", opad, tc, h, paradeFleet.getStarSystem().getNameWithLowercaseType());
            }
        } else if (st == Stage.PATRON_FALLOUT) {
            info.addPara("The Quicksilver parade is over, but whoever bankrolled the governor's little vanity project is almost certainly sending a cleanup crew. Keep an eye on hyperspace sensors.", opad, tc, h);
            if (hasSharedPatronLeverage()) {
                info.addPara("Intelligence cross-reference: Your prior logs from the Dawn/Demeter affairs match the governor's secret financier — you have leverage if their fixer hails you.", opad, g);
            }
        } else if (st == Stage.COMPLETED_DEAL) {
            info.addPara("You settled accounts with the mystery patron's fixer without firing a shot.", opad, g);
        } else if (st == Stage.COMPLETED_DEFIANT) {
            info.addPara("You refused to play along with the mystery patron's cleanup detachment and answered with gunfire.", opad, g);
        } else {
            info.addPara("The parade concluded before you could strike.", opad, b);
        }
    }

    @Override
    public boolean addNextStepText(TooltipMakerAPI info, Color tc, float pad) {
        if (getCurrentStage() == Stage.RUIN_PARADE && paradeFleet != null && paradeFleet.getStarSystem() != null) {
            info.addPara("Intercept the Quicksilver parade in the " + paradeFleet.getStarSystem().getNameWithLowercaseType() + ".", tc, pad);
            return true;
        }
        if (getCurrentStage() == Stage.PATRON_FALLOUT) {
            info.addPara("Watch for the mystery backer's cleanup detachment in hyperspace.", tc, pad);
            return true;
        }
        return false;
    }
}
