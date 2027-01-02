package data.campaign.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.campaign.listeners.ShipRecoveryListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Branching vanilla questline for CIV_demeter:
 * Enforce the Tri-Tachyon board warrant OR back the Chief Architect against a Tri-Tachyon black-ops hit squad.
 */
public class SKR_DemeterQuest extends HubMissionWithSearch implements FleetEventListener, ShipRecoveryListener {

    public static final String ID = "SKR_demeter";
    public static final String REF_KEY = "$SKR_demeter_quest_ref";

    public enum Stage {
        HUNT_OR_PARLEY,
        PROTECT_DEMETER,
        COMPLETED_TT,
        COMPLETED_ARCHITECT,
        FAILED_SALVAGED,
        EXPIRED
    }

    protected CampaignFleetAPI demeterFleet;
    protected CampaignFleetAPI hitSquadFleet;
    protected String flagshipId;
    protected int creditReward = 90000;
    protected boolean resolved = false;
    protected boolean pendingRecoveryCheck = false;

    @Override
    protected boolean create(MarketAPI createdAt, boolean barEvent) {
        SKR_BountySpec spec = SKR_BountySpec.get(ID);
        this.demeterFleet = SKR_BountyUtil.findExistingTargetFleet("$SKR_demeter");
        if (this.demeterFleet == null) return false;

        setMissionId("SKR_quest_demeter");
        setName(spec != null ? spec.jobName : "Eliminate a corrupt magnate");
        setStartingStage(Stage.HUNT_OR_PARLEY);
        addSuccessStages(Stage.COMPLETED_TT, Stage.COMPLETED_ARCHITECT);
        addFailureStages(Stage.FAILED_SALVAGED, Stage.EXPIRED);
        setNoAbandon();

        this.flagshipId = demeterFleet.getFlagship() != null ? demeterFleet.getFlagship().getId() : null;
        this.creditReward = spec != null ? spec.jobCreditReward : 90000;
        setTimeLimit(Stage.EXPIRED, spec != null ? spec.jobDeadline : 360, null);
        return true;
    }

    @Override
    public void acceptImpl(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.set(SKR_BountyUtil.activeFlag(ID), true);
        sectorMem.set("$SKR_demeter", false);
        sectorMem.set(REF_KEY, this);

        if (demeterFleet != null) {
            makeImportant(demeterFleet, "$SKR_demeter_questActive", Stage.HUNT_OR_PARLEY);
            demeterFleet.getMemoryWithoutUpdate().set("$SKR_demeter_questActive", true);
            demeterFleet.addEventListener(this);
        }
    }

    public static SKR_DemeterQuest getActive() {
        Object o = Global.getSector().getMemoryWithoutUpdate().get(REF_KEY);
        return (o instanceof SKR_DemeterQuest) ? (SKR_DemeterQuest) o : null;
    }

    public void chooseEnforceWarrant(TextPanelAPI text) {
        if (getCurrentStage() != Stage.HUNT_OR_PARLEY || demeterFleet == null) return;
        MemoryAPI fm = demeterFleet.getMemoryWithoutUpdate();
        fm.unset("$SKR_demeter_questActive");
        fm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
        fm.set(MemFlags.FLEET_DO_NOT_IGNORE_PLAYER, true);
        if (text != null) {
            text.addPara("The Chief Architect cuts the channel as the Demeter's radiation shields flare to full combat harmonics.", Misc.getNegativeHighlightColor());
        }
    }

    public void chooseSideWithArchitect(TextPanelAPI text) {
        if (getCurrentStage() != Stage.HUNT_OR_PARLEY || demeterFleet == null) return;
        MemoryAPI fm = demeterFleet.getMemoryWithoutUpdate();
        fm.unset("$SKR_demeter_questActive");
        fm.set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_HOSTILE);

        // Unlock Demeter Codex entry immediately on parley
        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.DEMETER);

        // Spawn Tri-Tachyon black-ops retrieval squad nearby in-system
        if (demeterFleet.getContainingLocation() != null) {
            FleetParamsV3 params = new FleetParamsV3(
                    null,
                    demeterFleet.getLocationInHyperspace(),
                    Factions.TRITACHYON,
                    1.25f,
                    FleetTypes.MERC_BOUNTY_HUNTER,
                    140f,
                    0f, 0f, 0f, 0f, 0f,
                    0f
            );
            params.withOfficers = true;
            CampaignFleetAPI squad = FleetFactoryV3.createFleet(params);
            if (squad != null) {
                squad.setFaction(Factions.MERCENARY, true);
                squad.setName("Board Asset-Recovery Detachment");
                squad.setNoFactionInName(true);
                demeterFleet.getContainingLocation().addEntity(squad);
                squad.setLocation(demeterFleet.getLocation().x + 900f, demeterFleet.getLocation().y + 600f);
                squad.addAssignment(FleetAssignment.INTERCEPT, Global.getSector().getPlayerFleet(), 1000f);
                MemoryAPI sm = squad.getMemoryWithoutUpdate();
                sm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
                sm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
                sm.set(MemFlags.FLEET_DO_NOT_IGNORE_PLAYER, true);
                sm.set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
                sm.set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);

                this.hitSquadFleet = squad;
                makeImportant(squad, "$SKR_demeter_hitSquad", Stage.PROTECT_DEMETER);
                squad.addEventListener(this);
            }
        }

        if (text != null) {
            text.addPara("Proximity alarms shriek — a deniable Tri-Tachyon asset-recovery detachment has dropped out of stealth to silence both you and the Demeter!", Misc.getNegativeHighlightColor());
        }
        setCurrentStage(Stage.PROTECT_DEMETER, null, null);
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI fleet, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (resolved) return;

        if (getCurrentStage() == Stage.HUNT_OR_PARLEY && !pendingRecoveryCheck && fleet == demeterFleet) {
            SKR_BountyUtil.Outcome out = SKR_BountyUtil.checkBattleOutcome(demeterFleet, flagshipId, "destruction", 100);
            if (out == SKR_BountyUtil.Outcome.ONGOING) return;
            SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.DEMETER);
            if (out == SKR_BountyUtil.Outcome.FAILED_SALVAGED_FLAGSHIP) {
                finish(Stage.FAILED_SALVAGED);
            } else if (flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                finish(Stage.COMPLETED_TT);
            }
        } else if (getCurrentStage() == Stage.PROTECT_DEMETER && fleet == hitSquadFleet) {
            if (!hitSquadFleet.isAlive() || hitSquadFleet.getFleetPoints() <= 20) {
                finish(Stage.COMPLETED_ARCHITECT);
            }
        }
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet, CampaignEventListener.FleetDespawnReason reason, Object param) {
        if (resolved) return;
        if (getCurrentStage() == Stage.PROTECT_DEMETER && fleet == hitSquadFleet) {
            finish(Stage.COMPLETED_ARCHITECT);
        } else if (getCurrentStage() == Stage.HUNT_OR_PARLEY && !pendingRecoveryCheck && fleet == demeterFleet) {
            SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.DEMETER);
            if (SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId)) {
                finish(Stage.FAILED_SALVAGED);
            } else if (flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                finish(Stage.COMPLETED_TT);
            }
        }
    }

    @Override
    public void reportShipsRecovered(List<FleetMemberAPI> ships, InteractionDialogAPI dialog) {
        if (resolved || !pendingRecoveryCheck || getCurrentStage() != Stage.HUNT_OR_PARLEY) return;
        if (SKR_BountyUtil.containsMemberId(ships, flagshipId)) {
            finish(Stage.FAILED_SALVAGED);
        }
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!resolved && pendingRecoveryCheck && getCurrentStage() == Stage.HUNT_OR_PARLEY) {
            if (Global.getSector().getCampaignUI() == null || Global.getSector().getCampaignUI().getCurrentInteractionDialog() == null) {
                if (SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId)) {
                    finish(Stage.FAILED_SALVAGED);
                } else {
                    finish(Stage.COMPLETED_TT);
                }
            }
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
        sectorMem.set("$SKR_demeter", true);

        if (next == Stage.COMPLETED_TT) {
            sectorMem.set("$SKR_demeter_succeeded", true);
            SKR_BountyUtil.awardRewards(creditReward, null, Factions.TRITACHYON, 0.15f, null);
        } else if (next == Stage.COMPLETED_ARCHITECT) {
            sectorMem.set("$SKR_demeter_succeeded", true);
            Map<String, Integer> gifts = new LinkedHashMap<>();
            gifts.put(Commodities.FOOD, 200);
            gifts.put(Commodities.LUXURY_GOODS, 40);
            SKR_BountyUtil.awardRewards(50000, gifts, Factions.INDEPENDENT, 0.08f, null);
            SKR_BountyUtil.adjustRep(Factions.TRITACHYON, -0.05f, null);
            SKR_BountyUtil.addBenefactorClue("demeter");
            SKR_BountyUtil.logChronicle("Exposed an unsigned Tri-Tachyon board coup against the Demeter biosphere citadel and repelled its deniable recovery squad.");
        } else if (next == Stage.FAILED_SALVAGED) {
            sectorMem.set("$SKR_demeter_failed", true);
            SKR_BountyUtil.adjustRep(Factions.TRITACHYON, -0.05f, null);
        } else {
            sectorMem.set("$SKR_demeter_expired", true);
        }

        if (demeterFleet != null) {
            demeterFleet.removeEventListener(this);
            demeterFleet.getMemoryWithoutUpdate().unset("$SKR_demeter_questActive");
        }
        if (hitSquadFleet != null) {
            hitSquadFleet.removeEventListener(this);
            if (hitSquadFleet.isAlive()) {
                SKR_BountyUtil.sendFleetAway(hitSquadFleet, demeterFleet);
            }
        }
    }

    @Override
    public String getBaseName() {
        return "The Demeter Warrant";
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
        tags.add(Factions.TRITACHYON);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map, Object currentStage) {
        if (currentStage == Stage.HUNT_OR_PARLEY && demeterFleet != null && demeterFleet.getStarSystem() != null) {
            return demeterFleet.getStarSystem().getCenter();
        }
        if (currentStage == Stage.PROTECT_DEMETER && hitSquadFleet != null && hitSquadFleet.getStarSystem() != null) {
            return hitSquadFleet.getStarSystem().getCenter();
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
        if (st == Stage.HUNT_OR_PARLEY) {
            info.addPara("An anonymous Tri-Tachyon board recording has mandated you to arrest the Chief Architect aboard the mobile biosphere fortress Demeter and destroy or deliver the hull for %s.", opad, tc, h, Misc.getDGSCredits(creditReward));
            if (demeterFleet != null && demeterFleet.getStarSystem() != null) {
                info.addPara("The Demeter is currently orbiting peacefully in the %s. You may open a comm link to confront or parley with the Chief Architect before engaging.", opad, tc, h, demeterFleet.getStarSystem().getNameWithLowercaseType());
            }
        } else if (st == Stage.PROTECT_DEMETER) {
            info.addPara("You sided with the Chief Architect against the unsigned corporate warrant. Destroy the deniable Tri-Tachyon asset-recovery detachment sent to silence you both.", opad, tc, b);
        } else if (st == Stage.COMPLETED_TT) {
            info.addPara("You enforced the corporate warrant and delivered the Chief Architect's escape shuttle. Tri-Tachyon transferred %s to your account.", opad, g, h, Misc.getDGSCredits(creditReward));
        } else if (st == Stage.COMPLETED_ARCHITECT) {
            info.addPara("With the recovery detachment shattered, the Chief Architect remains free in his floating garden. He transferred %s, 200 units of fresh food, 40 luxury goods, and encrypted routing logs pointing to a shadow Tri-Tachyon syndicate funding rogue prototypes across the Sector.", opad, g, h, Misc.getDGSCredits(50000));
        } else if (st == Stage.FAILED_SALVAGED) {
            info.addPara("You commandeered the Demeter for yourself instead of turning it over. Your corporate client withheld the payout.", opad, b);
        } else {
            info.addPara("The warrant deadline expired.", opad, b);
        }
    }

    @Override
    public boolean addNextStepText(TooltipMakerAPI info, Color tc, float pad) {
        if (getCurrentStage() == Stage.HUNT_OR_PARLEY && demeterFleet != null && demeterFleet.getStarSystem() != null) {
            info.addPara("Confront or parley with the Demeter in the " + demeterFleet.getStarSystem().getNameWithLowercaseType() + ".", tc, pad);
            return true;
        }
        if (getCurrentStage() == Stage.PROTECT_DEMETER) {
            info.addPara("Defeat the Board Asset-Recovery Detachment.", tc, pad);
            return true;
        }
        return false;
    }
}
