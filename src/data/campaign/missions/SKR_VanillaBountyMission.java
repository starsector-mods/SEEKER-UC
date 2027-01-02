package data.campaign.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.campaign.listeners.ShipRecoveryListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithSearch;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure vanilla BaseHubMission implementation powering all 27 standard & boss-lead SEEKER contracts.
 */
public class SKR_VanillaBountyMission extends HubMissionWithSearch implements FleetEventListener, ShipRecoveryListener {

    public enum Stage {
        ACTIVE,
        COMPLETED,
        FAILED_SALVAGED,
        EXPIRED,
        ENDED_OTHER
    }

    protected String bountyId;
    protected CampaignFleetAPI targetFleet;
    protected SectorEntityToken spawnLocation;
    protected PersonAPI targetCaptain;
    protected String flagshipId;
    protected String flagshipName;
    protected int initialFP;
    protected int creditReward;
    protected String rewardFactionId;
    protected float repReward;
    protected boolean existingTarget;
    protected boolean outcomeResolved = false;
    protected boolean pendingRecoveryCheck = false;
    protected Long presetSeed = null;

    public SKR_VanillaBountyMission() {
    }

    public SKR_VanillaBountyMission(String bountyId) {
        this.bountyId = bountyId;
    }

    public void setBountySeed(long seed) {
        this.presetSeed = seed;
    }

    @Override
    protected boolean create(MarketAPI createdAt, boolean barEvent) {
        SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
        if (spec == null) return false;

        setMissionId("SKR_vb_" + bountyId);
        setName(spec.jobName);
        setStartingStage(Stage.ACTIVE);
        addSuccessStages(Stage.COMPLETED);
        addFailureStages(Stage.FAILED_SALVAGED, Stage.EXPIRED, Stage.ENDED_OTHER);
        setNoAbandon();

        this.rewardFactionId = spec.jobForFaction;
        this.repReward = spec.jobReputationReward;

        if (spec.existingTargetMemkey != null) {
            this.existingTarget = true;
            this.targetFleet = SKR_BountyUtil.findExistingTargetFleet(spec.existingTargetMemkey);
            if (this.targetFleet == null) return false;
            this.spawnLocation = this.targetFleet;
            this.targetCaptain = this.targetFleet.getCommander();
            this.flagshipId = this.targetFleet.getFlagship() != null ? this.targetFleet.getFlagship().getId() : null;
            this.flagshipName = this.targetFleet.getFlagship() != null ? this.targetFleet.getFlagship().getShipName() : "target";
            this.initialFP = Math.max(1, this.targetFleet.getFleetPoints());
            this.creditReward = SKR_BountyUtil.calculateReward(spec, this.initialFP);
        } else {
            this.existingTarget = false;
            long baseSeed = presetSeed != null ? presetSeed : (genRandom != null ? genRandom.nextLong() : Misc.random.nextLong());
            this.spawnLocation = SKR_BountyUtil.findSpawnLocation(spec, new java.util.Random(baseSeed));
            if (this.spawnLocation == null) return false;
            SKR_BountyUtil.SpawnResult sr = SKR_BountyUtil.spawnBountyFleet(spec, this.spawnLocation, baseSeed);
            if (sr == null || sr.fleet == null) return false;
            this.targetFleet = sr.fleet;
            this.targetCaptain = sr.captain;
            this.flagshipId = sr.flagshipId;
            this.flagshipName = sr.flagshipName;
            this.initialFP = sr.initialFP;
            this.creditReward = SKR_BountyUtil.calculateReward(spec, this.initialFP);
        }

        if (spec.jobDeadline > 0) {
            setTimeLimit(Stage.EXPIRED, spec.jobDeadline, null);
        }

        return true;
    }

    @Override
    public void acceptImpl(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
        if (spec == null) return;

        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.set(SKR_BountyUtil.activeFlag(bountyId), true);
        if (spec.jobMemKey != null) {
            sectorMem.set(spec.jobMemKey, false);
        }

        if (targetFleet != null) {
            if (spec.jobShowArrow) {
                makeImportant(targetFleet, "$SKR_vb_" + bountyId, Stage.ACTIVE);
            }
            targetFleet.addEventListener(this);

            if (spec.jobCommReply != null && !spec.jobCommReply.isEmpty()) {
                FactionAPI gf = rewardFactionId != null ? Global.getSector().getFaction(rewardFactionId) : null;
                String formattedHail = SKR_BountyUtil.formatText(
                        spec.jobCommReply, targetFleet, targetCaptain, spawnLocation, gf, creditReward
                );
                MemoryAPI fm = targetFleet.getMemoryWithoutUpdate();
                fm.set("$genericHail", true);
                fm.set("$genericHail_openComms", "SKR_bountyGenericHail");
                fm.set("$SKR_bountyHailText", formattedHail);
            }
        }
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI fleet, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (outcomeResolved || pendingRecoveryCheck || getCurrentStage() != Stage.ACTIVE) return;
        SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
        if (spec == null) return;

        SKR_BountyUtil.Outcome outcome = SKR_BountyUtil.checkBattleOutcome(targetFleet, flagshipId, spec.jobType, initialFP);
        if (outcome == SKR_BountyUtil.Outcome.ONGOING) return;

        if (battle != null && !battle.isPlayerInvolved()) {
            resolveStage(Stage.ENDED_OTHER);
            return;
        }

        if (outcome == SKR_BountyUtil.Outcome.FAILED_SALVAGED_FLAGSHIP) {
            resolveStage(Stage.FAILED_SALVAGED);
        } else if ("destruction".equalsIgnoreCase(spec.jobType) && spec.fleetFlagshipRecoverable && flagshipId != null) {
            // Defer resolution until the post-battle ship recovery dialog finishes
            pendingRecoveryCheck = true;
            if (!Global.getSector().getListenerManager().hasListener(this)) {
                Global.getSector().getListenerManager().addListener(this, true);
            }
        } else {
            resolveStage(Stage.COMPLETED);
        }
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet, CampaignEventListener.FleetDespawnReason reason, Object param) {
        if (outcomeResolved || pendingRecoveryCheck || getCurrentStage() != Stage.ACTIVE) return;
        if (reason == CampaignEventListener.FleetDespawnReason.DESTROYED_BY_BATTLE) {
            SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
            if (spec != null && "destruction".equalsIgnoreCase(spec.jobType) && SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId)) {
                resolveStage(Stage.FAILED_SALVAGED);
            } else if (spec != null && "destruction".equalsIgnoreCase(spec.jobType) && spec.fleetFlagshipRecoverable && flagshipId != null) {
                pendingRecoveryCheck = true;
                if (!Global.getSector().getListenerManager().hasListener(this)) {
                    Global.getSector().getListenerManager().addListener(this, true);
                }
            } else {
                resolveStage(Stage.COMPLETED);
            }
        } else {
            resolveStage(Stage.ENDED_OTHER);
        }
    }

    @Override
    public void reportShipsRecovered(List<FleetMemberAPI> ships, InteractionDialogAPI dialog) {
        if (outcomeResolved || !pendingRecoveryCheck || getCurrentStage() != Stage.ACTIVE) return;
        if (SKR_BountyUtil.containsMemberId(ships, flagshipId)) {
            resolveStage(Stage.FAILED_SALVAGED);
        }
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!outcomeResolved && pendingRecoveryCheck && getCurrentStage() == Stage.ACTIVE) {
            if (Global.getSector().getCampaignUI() == null || Global.getSector().getCampaignUI().getCurrentInteractionDialog() == null) {
                if (SKR_BountyUtil.isFlagshipOwnedByPlayer(flagshipId)) {
                    resolveStage(Stage.FAILED_SALVAGED);
                } else {
                    resolveStage(Stage.COMPLETED);
                }
            }
        }
    }

    @Override
    protected void notifyEnding() {
        super.notifyEnding();
        if (!outcomeResolved) {
            Object st = getCurrentStage();
            if (st == Stage.EXPIRED) {
                finalizeOutcome(Stage.EXPIRED);
            }
        }
    }

    private void resolveStage(Stage next) {
        if (outcomeResolved) return;
        finalizeOutcome(next);
        setCurrentStage(next, null, null);
    }

    private void finalizeOutcome(Stage next) {
        if (outcomeResolved) return;
        outcomeResolved = true;
        pendingRecoveryCheck = false;
        Global.getSector().getListenerManager().removeListener(this);

        SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.unset(SKR_BountyUtil.activeFlag(bountyId));
        sectorMem.set(SKR_BountyUtil.completedFlag(bountyId), true);

        if (spec != null && spec.jobMemKey != null) {
            sectorMem.set(spec.jobMemKey, true);
            if (next == Stage.COMPLETED) {
                sectorMem.set(spec.jobMemKey + "_succeeded", true);
            } else if (next == Stage.FAILED_SALVAGED) {
                sectorMem.set(spec.jobMemKey + "_failed", true);
            } else {
                sectorMem.set(spec.jobMemKey + "_expired", true);
            }
        }

        if (spec != null) {
            if (next == Stage.COMPLETED) {
                SKR_BountyUtil.awardRewards(creditReward, spec.jobItemReward, rewardFactionId, repReward, null);
            } else if (next == Stage.FAILED_SALVAGED || next == Stage.EXPIRED) {
                if (rewardFactionId != null && repReward > 0f) {
                    SKR_BountyUtil.adjustRep(rewardFactionId, -Math.min(0.05f, repReward * 0.5f), null);
                }
            }
        }

        if (targetFleet != null) {
            targetFleet.removeEventListener(this);
            if (!existingTarget && targetFleet.isAlive()) {
                SKR_BountyUtil.sendFleetAway(targetFleet, spawnLocation);
            }
        }
    }

    @Override
    public String getBaseName() {
        SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
        return spec != null ? spec.jobName : "Seeker Contract";
    }

    @Override
    public String getIcon() {
        if (targetCaptain != null && targetCaptain.getPortraitSprite() != null) {
            SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
            if (spec != null && spec.jobShowCaptain) {
                return targetCaptain.getPortraitSprite();
            }
        }
        return Global.getSettings().getSpriteName("intel", "bounties");
    }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = new LinkedHashSet<>(super.getIntelTags(map));
        tags.add(Tags.INTEL_BOUNTY);
        if (rewardFactionId != null) tags.add(rewardFactionId);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map, Object currentStage) {
        if (currentStage == Stage.ACTIVE) {
            if (targetFleet != null && targetFleet.isAlive()) {
                StarSystemAPI sys = targetFleet.getStarSystem();
                if (sys != null) return sys.getCenter();
                return targetFleet;
            }
            if (spawnLocation != null && spawnLocation.getStarSystem() != null) {
                return spawnLocation.getStarSystem().getCenter();
            }
        }
        return super.getMapLocation(map, currentStage);
    }

    @Override
    public void addDescriptionForCurrentStage(TooltipMakerAPI info, float width, float height) {
        SKR_BountySpec spec = SKR_BountySpec.get(bountyId);
        if (spec == null) return;

        float opad = 10f;
        Color tc = Misc.getTextColor();
        Color h = Misc.getHighlightColor();
        Color g = Misc.getPositiveHighlightColor();
        Color b = Misc.getNegativeHighlightColor();
        FactionAPI gf = rewardFactionId != null ? Global.getSector().getFaction(rewardFactionId) : null;

        Object stage = getCurrentStage();
        if (stage == Stage.ACTIVE) {
            String desc = SKR_BountyUtil.formatText(spec.jobDescription, targetFleet, targetCaptain, spawnLocation, gf, creditReward);
            SKR_BountyUtil.addFormattedPara(info, desc, tc, h, opad);

            if (targetFleet != null && targetFleet.getStarSystem() != null) {
                String sysName = targetFleet.getStarSystem().getNameWithLowercaseType();
                if ("vague".equalsIgnoreCase(spec.jobShowDistance)) {
                    info.addPara("Target last reported operating near the %s.", opad, tc, h, sysName);
                } else {
                    info.addPara("Target located in the %s.", opad, tc, h, sysName);
                }
            }
            if (creditReward > 0) {
                info.addPara("Contract payout: %s.", opad, tc, h, Misc.getDGSCredits(creditReward));
            }
            if (spec.jobShowType) {
                if ("destruction".equalsIgnoreCase(spec.jobType)) {
                    info.addPara("Condition: The target flagship must be destroyed — salvaging it forfeits the payout.", opad, Misc.getGrayColor(), h);
                } else if ("neutralisation".equalsIgnoreCase(spec.jobType)) {
                    info.addPara("Condition: Cripple or destroy the target fleet.", opad, Misc.getGrayColor(), h);
                } else if ("obliteration".equalsIgnoreCase(spec.jobType)) {
                    info.addPara("Condition: Eliminate the entire target fleet.", opad, Misc.getGrayColor(), h);
                }
            }
        } else if (stage == Stage.COMPLETED) {
            String msg = spec.jobIntelSuccess != null && !spec.jobIntelSuccess.isEmpty()
                    ? SKR_BountyUtil.formatText(spec.jobIntelSuccess, targetFleet, targetCaptain, spawnLocation, gf, creditReward)
                    : "Contract completed successfully.";
            SKR_BountyUtil.addFormattedPara(info, msg, tc, g, opad);
            if (creditReward > 0) {
                info.addPara("Received %s.", opad, g, h, Misc.getDGSCredits(creditReward));
            }
        } else if (stage == Stage.FAILED_SALVAGED) {
            String msg = spec.jobIntelFailure != null && !spec.jobIntelFailure.isEmpty()
                    ? SKR_BountyUtil.formatText(spec.jobIntelFailure, targetFleet, targetCaptain, spawnLocation, gf, creditReward)
                    : "You salvaged the target vessel instead of destroying it, forfeiting the contract payout.";
            SKR_BountyUtil.addFormattedPara(info, msg, tc, b, opad);
        } else if (stage == Stage.EXPIRED) {
            String msg = spec.jobIntelExpired != null && !spec.jobIntelExpired.isEmpty()
                    ? SKR_BountyUtil.formatText(spec.jobIntelExpired, targetFleet, targetCaptain, spawnLocation, gf, creditReward)
                    : "The contract deadline has elapsed.";
            SKR_BountyUtil.addFormattedPara(info, msg, tc, b, opad);
        } else {
            info.addPara("The target was eliminated without your involvement.", opad, Misc.getGrayColor());
        }
    }

    @Override
    public boolean addNextStepText(TooltipMakerAPI info, Color tc, float pad) {
        if (getCurrentStage() == Stage.ACTIVE && targetFleet != null && targetFleet.getStarSystem() != null) {
            info.addPara("Locate and engage target in the " + targetFleet.getStarSystem().getNameWithLowercaseType() + ".", tc, pad);
            return true;
        }
        return false;
    }
}
