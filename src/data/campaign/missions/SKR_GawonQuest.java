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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Branching 2-stage vanilla questline for SKR_gawon (Part 2 after SKR_balisong):
 * Stage 1: Hunt the networked Remnant SKR_gawon_totem.
 * Stage 2: Delayed Luddic Church Intelligence patrol tracks the rogue official's proxy payout;
 *   hand over the trail & AI cradle scan OR fight them off and keep the outer-rim AI telemetry.
 */
public class SKR_GawonQuest extends HubMissionWithSearch implements FleetEventListener, ShipRecoveryListener {

    public static final String ID = "SKR_gawon";
    public static final String REF_KEY = "$SKR_gawon_quest_ref";

    public enum Stage {
        HUNT_GAWON,
        CHURCH_INQUIRY,
        COMPLETED_CHURCH,
        COMPLETED_DEFIANT,
        EXPIRED
    }

    protected CampaignFleetAPI gawonFleet;
    protected CampaignFleetAPI inquiryFleet;
    protected SectorEntityToken spawnLocation;
    protected PersonAPI gawonCaptain;
    protected String flagshipId;
    protected int initialFP;
    protected int creditReward = 200000;
    protected boolean salvagedHull = false;
    protected boolean resolved = false;
    protected boolean pendingRecoveryCheck = false;
    protected Long presetSeed = null;

    public void setBountySeed(long seed) {
        this.presetSeed = seed;
    }

    private static class AttachInquiryListenerAction implements TriggerAction {
        private final SKR_GawonQuest questRef;

        AttachInquiryListenerAction(SKR_GawonQuest questRef) {
            this.questRef = questRef;
        }

        @Override
        public void doAction(TriggerActionContext context) {
            if (context != null && context.fleet != null && questRef != null) {
                questRef.inquiryFleet = context.fleet;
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

        this.gawonFleet = sr.fleet;
        this.gawonCaptain = sr.captain;
        this.flagshipId = sr.flagshipId;
        this.initialFP = sr.initialFP;
        this.creditReward = SKR_BountyUtil.calculateReward(spec, sr.initialFP);

        setMissionId("SKR_quest_gawon");
        setName("A Worse Evil: The Gawon Cradle");
        setStartingStage(Stage.HUNT_GAWON);
        addSuccessStages(Stage.COMPLETED_CHURCH, Stage.COMPLETED_DEFIANT);
        addFailureStages(Stage.EXPIRED);
        setNoAbandon();
        setTimeLimit(Stage.EXPIRED, spec.jobDeadline > 0 ? spec.jobDeadline : 360, null, Stage.CHURCH_INQUIRY);
        return true;
    }

    @Override
    public void acceptImpl(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        SKR_BountySpec spec = SKR_BountySpec.get(ID);
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.set(SKR_BountyUtil.activeFlag(ID), true);
        sectorMem.set("$SKR_gawon", false);
        sectorMem.set(REF_KEY, this);

        if (gawonFleet != null) {
            makeImportant(gawonFleet, "$SKR_gawon_target", Stage.HUNT_GAWON);
            gawonFleet.addEventListener(this);
            if (spec != null && spec.jobCommReply != null && !spec.jobCommReply.isEmpty()) {
                String hail = SKR_BountyUtil.formatText(spec.jobCommReply, gawonFleet, gawonCaptain, spawnLocation, null, creditReward);
                MemoryAPI fm = gawonFleet.getMemoryWithoutUpdate();
                fm.set("$genericHail", true);
                fm.set("$genericHail_openComms", "SKR_bountyGenericHail");
                fm.set("$SKR_bountyHailText", hail);
            }
        }
    }

    public static SKR_GawonQuest getActive() {
        Object o = Global.getSector().getMemoryWithoutUpdate().get(REF_KEY);
        return (o instanceof SKR_GawonQuest) ? (SKR_GawonQuest) o : null;
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI fleet, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (resolved) return;
        if (getCurrentStage() == Stage.HUNT_GAWON && !pendingRecoveryCheck && fleet == gawonFleet) {
            SKR_BountyUtil.Outcome out = SKR_BountyUtil.checkBattleOutcome(gawonFleet, flagshipId, "destruction", initialFP);
            if (out == SKR_BountyUtil.Outcome.ONGOING) return;
            if (out == SKR_BountyUtil.Outcome.FAILED_SALVAGED_FLAGSHIP) {
                enterChurchInquiry(true);
            } else if (flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                enterChurchInquiry(false);
            }
        } else if (getCurrentStage() == Stage.CHURCH_INQUIRY && fleet == inquiryFleet) {
            if (!inquiryFleet.isAlive() || inquiryFleet.getFleetPoints() <= 15) {
                finish(Stage.COMPLETED_DEFIANT, null);
            }
        }
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet, CampaignEventListener.FleetDespawnReason reason, Object param) {
        if (resolved) return;
        if (getCurrentStage() == Stage.HUNT_GAWON && !pendingRecoveryCheck && fleet == gawonFleet) {
            if (SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId)) {
                enterChurchInquiry(true);
            } else if (flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                enterChurchInquiry(false);
            }
        } else if (getCurrentStage() == Stage.CHURCH_INQUIRY && fleet == inquiryFleet) {
            finish(Stage.COMPLETED_DEFIANT, null);
        }
    }

    @Override
    public void reportShipsRecovered(List<FleetMemberAPI> ships, InteractionDialogAPI dialog) {
        if (resolved || !pendingRecoveryCheck || getCurrentStage() != Stage.HUNT_GAWON) return;
        if (SKR_BountyUtil.containsMemberId(ships, flagshipId)) {
            enterChurchInquiry(true);
        }
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!resolved && pendingRecoveryCheck && getCurrentStage() == Stage.HUNT_GAWON) {
            if (Global.getSector().getCampaignUI() == null || Global.getSector().getCampaignUI().getCurrentInteractionDialog() == null) {
                enterChurchInquiry(SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId));
            }
            return;
        }
        // Prevent permanent soft-lock if the delayed inquiry patrol never spawns or loses track for > 60 days
        if (!resolved && getCurrentStage() == Stage.CHURCH_INQUIRY && getElapsedInCurrentStage() > 60f) {
            finish(Stage.COMPLETED_DEFIANT, null);
        }
    }

    private void enterChurchInquiry(boolean salvaged) {
        pendingRecoveryCheck = false;
        Global.getSector().getListenerManager().removeListener(this);
        this.salvagedHull = salvaged;
        if (gawonFleet != null) {
            gawonFleet.removeEventListener(this);
            if (gawonFleet.isAlive()) {
                SKR_BountyUtil.sendFleetAway(gawonFleet, spawnLocation);
            }
        }

        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.GAWON);

        // Pay Stage 1 proxy reward if flagship was destroyed (not salvaged)
        if (!salvaged) {
            SKR_BountyUtil.awardRewards(creditReward, null, null, 0f, null);
        }

        // Schedule Stage 2 Church Intelligence inquiry via native vanilla DelayedFleetEncounter
        DelayedFleetEncounter e = new DelayedFleetEncounter(genRandom != null ? genRandom : Misc.random, "SKR_gawon_church");
        e.setDelay(8f, 16f);
        e.setEncounterInHyper();
        e.setLocationAnywhere(true, Factions.LUDDIC_CHURCH);
        e.beginCreate();
        e.triggerCreateFleet(FleetSize.MEDIUM, FleetQuality.DEFAULT, Factions.LUDDIC_CHURCH, FleetTypes.PATROL_MEDIUM,
                Global.getSector().getPlayerFleet().getLocationInHyperspace());
        e.triggerFleetSetName("Ministry Inquiry Patrol");
        e.triggerFleetSetNoFactionInName();
        e.triggerMakeNonHostile();
        e.triggerMakeLowRepImpact();
        e.triggerSetFleetAlwaysPursue();
        e.triggerSetFleetMemoryValue("$SKR_gawonInquiryFleet", true);
        e.triggerSetFleetGenericHailPermanent("SKR_gawon_churchHail");
        e.triggerCustomAction(new AttachInquiryListenerAction(this));
        e.triggerOrderFleetInterceptPlayer();
        e.endCreate();

        setCurrentStage(Stage.CHURCH_INQUIRY, null, null);
    }

    public void chooseHandOverTrail(CampaignFleetAPI inquiryFleet, TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.CHURCH_INQUIRY) return;
        if (inquiryFleet != null) {
            SKR_BountyUtil.sendFleetAway(inquiryFleet, null);
        }
        finish(Stage.COMPLETED_CHURCH, text);
    }

    public void chooseDefyChurch(CampaignFleetAPI inquiryFleet, TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.CHURCH_INQUIRY) return;
        if (inquiryFleet != null) {
            MemoryAPI fm = inquiryFleet.getMemoryWithoutUpdate();
            Misc.clearFlag(fm, MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
            Misc.setFlagWithReason(fm, MemFlags.MEMORY_KEY_MAKE_HOSTILE, "SKR_defy", true, -1f);
            fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
            fm.unset("$genericHail");
            if (this.inquiryFleet == null) {
                this.inquiryFleet = inquiryFleet;
                inquiryFleet.addEventListener(this);
            }
        }
        if (text != null) {
            text.addPara("The Ministry commander denounces you as an accomplice to AI heresy and orders weapons free.", Misc.getNegativeHighlightColor());
        }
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
        pendingRecoveryCheck = false;
        Global.getSector().getListenerManager().removeListener(this);

        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.unset(SKR_BountyUtil.activeFlag(ID));
        sectorMem.unset(REF_KEY);
        sectorMem.set(SKR_BountyUtil.completedFlag(ID), true);
        sectorMem.set("$SKR_gawon", true);

        if (next == Stage.COMPLETED_CHURCH) {
            sectorMem.set(salvagedHull ? "$SKR_gawon_failed" : "$SKR_gawon_succeeded", true);
            SKR_BountyUtil.adjustRep(Factions.LUDDIC_CHURCH, 0.10f, text);
            SKR_BountyUtil.logChronicle("Turned over the excommunicated Church official's proxy trail and Gawon cradle scans to a Luddic Ministry inquiry patrol.");
        } else if (next == Stage.COMPLETED_DEFIANT) {
            sectorMem.set(salvagedHull ? "$SKR_gawon_failed" : "$SKR_gawon_succeeded", true);
            if (Global.getSector().getPlayerStats() != null) {
                Global.getSector().getPlayerStats().addXP(15000L, text);
            }
            SKR_BountyUtil.logChronicle("Refused to surrender the Gawon cradle telemetry — archived evidence linking Balisong's warning ('do not wake the shadow') to an absent outer-rim AI intellect.");
        } else {
            sectorMem.set("$SKR_gawon_expired", true);
        }

        if (gawonFleet != null) gawonFleet.removeEventListener(this);
        if (inquiryFleet != null) inquiryFleet.removeEventListener(this);
    }

    @Override
    public String getBaseName() {
        return "A Worse Evil: The Gawon Cradle";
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
        tags.add(Factions.LUDDIC_CHURCH);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map, Object currentStage) {
        if (currentStage == Stage.HUNT_GAWON && gawonFleet != null && gawonFleet.getStarSystem() != null) {
            return gawonFleet.getStarSystem().getCenter();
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
        if (st == Stage.HUNT_GAWON) {
            info.addPara("Another anonymous posting from the disgraced Luddic Church official offers %s to destroy an AI-networked Gawon-class Remnant flagship.", opad, tc, h, Misc.getDGSCredits(creditReward));
            if (gawonFleet != null && gawonFleet.getStarSystem() != null) {
                info.addPara("Target last triangulated near the %s.", opad, tc, h, gawonFleet.getStarSystem().getNameWithLowercaseType());
            }
        } else if (st == Stage.CHURCH_INQUIRY) {
            if (salvagedHull) {
                info.addPara("You salvaged the modified Gawon hull instead of scrapping it — uncovering an empty neural cradle wired for an absent atypical AI. Watch your sensors: the Luddic Church's Intelligence Services embedded a tracker in the disgraced official's proxy network.", opad, tc, h);
            } else {
                info.addPara("You destroyed the Gawon and collected %s via proxy, but your comm officer caught a Luddic Church Intelligence tracker buried in a duplicate payout packet. Expect a Ministry inquiry patrol to intercept you soon.", opad, tc, h, Misc.getDGSCredits(creditReward));
            }
        } else if (st == Stage.COMPLETED_CHURCH) {
            info.addPara("You handed the excommunicated official's proxy trail and cradle telemetry over to the Ministry inquiry patrol, clearing your name and earning Luddic Church standing.", opad, g);
        } else if (st == Stage.COMPLETED_DEFIANT) {
            info.addPara("You defied the Ministry patrol and kept the Gawon's neural cradle telemetry — confirming the vessel's missing AI echoes the Balisong's warning: 'do not wake the shadow.'", opad, g);
        } else {
            info.addPara("The Gawon anomaly went dark before it could be intercepted.", opad, b);
        }
    }

    @Override
    public boolean addNextStepText(TooltipMakerAPI info, Color tc, float pad) {
        if (getCurrentStage() == Stage.HUNT_GAWON && gawonFleet != null && gawonFleet.getStarSystem() != null) {
            info.addPara("Locate and engage the Gawon near the " + gawonFleet.getStarSystem().getNameWithLowercaseType() + ".", tc, pad);
            return true;
        }
        if (getCurrentStage() == Stage.CHURCH_INQUIRY) {
            info.addPara("Await the Luddic Church Intelligence inquiry patrol in hyperspace.", tc, pad);
            return true;
        }
        return false;
    }
}
