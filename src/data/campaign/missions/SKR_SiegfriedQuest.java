package data.campaign.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignEventListener;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.StarTypes;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithSearch;
import com.fs.starfarer.api.ui.IntelUIAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.campaign.intel.SKR_derelictCodexIntel;
import java.awt.Color;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.lwjgl.util.vector.Vector2f;

/**
 * Branching 3-stage vanilla questline for SKR_siegfried:
 * Stage 1: Defeat pirate warlord Jessica Tazerface and recover the armored bridge server.
 * Stage 2: Intel decision — transmit vault sealed to Hegemony contractor OR crack it open.
 * Stage 3 (Abyss Finale): Dive into the Orion-Perseus Abyss to Gate-Keeper Validation Site 09
 *   (bringing SKR_siegfried validates Unit 09's transponder to stand down the automated sentinels).
 */
public class SKR_SiegfriedQuest extends HubMissionWithSearch implements FleetEventListener {

    public static final String ID = "SKR_siegfried";
    public static final String REF_KEY = "$SKR_siegfried_quest_ref";
    private static final String BTN_TRANSMIT_SEALED = "SKR_siegfried_transmit_sealed";
    private static final String BTN_CRACK_VAULT = "SKR_siegfried_crack_vault";

    public enum Stage {
        HUNT_WARLORD,
        VAULT_DECISION,
        ABYSS_FINALE,
        COMPLETED_SEALED,
        COMPLETED_ABYSS,
        EXPIRED
    }

    protected CampaignFleetAPI warlordFleet;
    protected SectorEntityToken spawnLocation;
    protected PersonAPI warlordCaptain;
    protected String flagshipId;
    protected int initialFP;
    protected int baseReward = 50000;

    // Abyss finale references
    protected StarSystemAPI abyssSystem;
    protected SectorEntityToken abyssRelay;
    protected CampaignFleetAPI sentinelFleet;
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
        this.spawnLocation = SKR_BountyUtil.findSpawnLocation(spec, new Random(baseSeed));
        if (this.spawnLocation == null) return false;

        SKR_BountyUtil.SpawnResult sr = SKR_BountyUtil.spawnBountyFleet(spec, this.spawnLocation, baseSeed);
        if (sr == null || sr.fleet == null) return false;

        this.warlordFleet = sr.fleet;
        this.warlordCaptain = sr.captain;
        this.flagshipId = sr.flagshipId;
        this.initialFP = sr.initialFP;
        this.baseReward = SKR_BountyUtil.calculateReward(spec, sr.initialFP);

        setMissionId("SKR_quest_siegfried");
        setName("Gate-Keeper of the Outer Dark");
        setStartingStage(Stage.HUNT_WARLORD);
        addSuccessStages(Stage.COMPLETED_SEALED, Stage.COMPLETED_ABYSS);
        addFailureStages(Stage.EXPIRED);
        setNoAbandon();
        setTimeLimit(Stage.EXPIRED, spec.jobDeadline > 0 ? spec.jobDeadline : 180, null, Stage.VAULT_DECISION, Stage.ABYSS_FINALE);
        return true;
    }

    @Override
    public void acceptImpl(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        SKR_BountySpec spec = SKR_BountySpec.get(ID);
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        sectorMem.set(SKR_BountyUtil.activeFlag(ID), true);
        sectorMem.set("$SKR_siegfried", false);
        sectorMem.set(REF_KEY, this);

        if (warlordFleet != null) {
            makeImportant(warlordFleet, "$SKR_siegfried_warlord", Stage.HUNT_WARLORD);
            warlordFleet.addEventListener(this);
            if (spec != null && spec.jobCommReply != null && !spec.jobCommReply.isEmpty()) {
                String hail = SKR_BountyUtil.formatText(spec.jobCommReply, warlordFleet, warlordCaptain, spawnLocation,
                        Global.getSector().getFaction(Factions.HEGEMONY), baseReward);
                MemoryAPI fm = warlordFleet.getMemoryWithoutUpdate();
                fm.set("$genericHail", true);
                fm.set("$genericHail_openComms", "SKR_bountyGenericHail");
                fm.set("$SKR_bountyHailText", hail);
            }
        }
    }

    public static SKR_SiegfriedQuest getActive() {
        Object o = Global.getSector().getMemoryWithoutUpdate().get(REF_KEY);
        return (o instanceof SKR_SiegfriedQuest) ? (SKR_SiegfriedQuest) o : null;
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI fleet, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (resolved) return;

        if (getCurrentStage() == Stage.HUNT_WARLORD && fleet == warlordFleet) {
            SKR_BountyUtil.Outcome out = SKR_BountyUtil.checkBattleOutcome(warlordFleet, flagshipId, "assassination", initialFP);
            if (out == SKR_BountyUtil.Outcome.ONGOING) return;
            enterVaultDecision();
        } else if (getCurrentStage() == Stage.ABYSS_FINALE && fleet == sentinelFleet) {
            if (sentinelFleet == null || !sentinelFleet.isAlive() || sentinelFleet.getFleetPoints() <= 15) {
                if (abyssRelay != null) {
                    abyssRelay.getMemoryWithoutUpdate().set("$SKR_siegfriedSentinelsCleared", true);
                }
            }
        }
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet, CampaignEventListener.FleetDespawnReason reason, Object param) {
        if (resolved) return;
        if (getCurrentStage() == Stage.HUNT_WARLORD && fleet == warlordFleet) {
            enterVaultDecision();
        } else if (getCurrentStage() == Stage.ABYSS_FINALE && fleet == sentinelFleet) {
            if (abyssRelay != null) {
                abyssRelay.getMemoryWithoutUpdate().set("$SKR_siegfriedSentinelsCleared", true);
            }
        }
    }

    private void enterVaultDecision() {
        if (warlordFleet != null) {
            warlordFleet.removeEventListener(this);
            if (warlordFleet.isAlive()) {
                SKR_BountyUtil.sendFleetAway(warlordFleet, spawnLocation);
            }
        }
        SKR_derelictCodexIntel.get().unlockEntry(SKR_derelictCodexIntel.SIEGFRIED);
        setCurrentStage(Stage.VAULT_DECISION, null, null);
    }

    @Override
    public boolean doesButtonHaveConfirmDialog(Object buttonId) {
        return BTN_TRANSMIT_SEALED.equals(buttonId) || BTN_CRACK_VAULT.equals(buttonId);
    }

    @Override
    public void createConfirmationPrompt(Object buttonId, TooltipMakerAPI prompt) {
        if (BTN_TRANSMIT_SEALED.equals(buttonId)) {
            prompt.addPara("Transmit the bridge data server sealed to the Hegemony contractor for %s and reputation? This concludes the contract.", 0f,
                    Misc.getTextColor(), Misc.getHighlightColor(), Misc.getDGSCredits(baseReward + 25000));
        } else if (BTN_CRACK_VAULT.equals(buttonId)) {
            prompt.addPara("Crack the Domain encryption yourself? This forfeits the contractor's fee, reveals Unit 09's stasis telemetry, and plots deep-space coordinates inside the Orion-Perseus Abyss.", 0f,
                    Misc.getTextColor(), Misc.getHighlightColor());
        }
    }

    @Override
    public void buttonPressConfirmed(Object buttonId, IntelUIAPI ui) {
        if (getCurrentStage() != Stage.VAULT_DECISION || resolved) {
            super.buttonPressConfirmed(buttonId, ui);
            return;
        }

        if (BTN_TRANSMIT_SEALED.equals(buttonId)) {
            finish(Stage.COMPLETED_SEALED, null);
            if (ui != null) ui.updateUIForItem(this);
        } else if (BTN_CRACK_VAULT.equals(buttonId)) {
            if (spawnAbyssSite()) {
                setCurrentStage(Stage.ABYSS_FINALE, null, null);
            } else {
                // Fallback safety if sector somehow has no valid abyss coordinate
                finish(Stage.COMPLETED_SEALED, null);
            }
            if (ui != null) ui.updateUIForItem(this);
        } else {
            super.buttonPressConfirmed(buttonId, ui);
        }
    }

    private boolean spawnAbyssSite() {
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        if (this.abyssSystem != null && this.abyssRelay != null) return true;

        Random rng = genRandom != null ? genRandom : Misc.random;
        Vector2f pickedLoc = findAbyssCoordinate(rng);
        if (pickedLoc == null) return false;

        StarSystemAPI sys = Global.getSector().createStarSystem("Gate-Keeper Site 09");
        sys.getLocation().set(pickedLoc.x, pickedLoc.y);
        sys.addTag(Tags.SYSTEM_ABYSSAL);
        sys.addTag(Tags.THEME_HIDDEN);
        sys.addTag(Tags.THEME_SPECIAL);
        sys.setBackgroundTextureFilename("graphics/backgrounds/background4.jpg");
        sys.setLightColor(new Color(145, 165, 200, 255));

        // Match vanilla Limbo.java: initialize a dim brown dwarf so Starsector generates a valid hyperspace anchor & jump point
        PlanetAPI star = sys.initStar("skr_gatekeeper_09", StarTypes.BROWN_DWARF, 350f, 180f);

        // Dark abyssal beacon/relay orbiting the brown dwarf
        SectorEntityToken relay = sys.addCustomEntity(
                "SKR_siegfried_abyss_relay",
                "Gate-Keeper Validation Relay",
                Entities.COMM_RELAY,
                Factions.NEUTRAL
        );
        relay.setCircularOrbit(star, 45f, 1450f, 110f);
        relay.getMemoryWithoutUpdate().set("$SKR_siegfriedAbyssRelay", true);
        relay.getMemoryWithoutUpdate().set("$SKR_siegfriedSentinelsCleared", false);

        // Automated Domain Derelict sentinel battlegroup orbiting the relay
        FleetParamsV3 params = new FleetParamsV3(
                null,
                pickedLoc,
                Factions.DERELICT,
                1.2f,
                FleetTypes.TASK_FORCE,
                145f,
                0f, 0f, 0f, 0f, 0f,
                0f
        );
        params.random = rng;
        params.withOfficers = true;
        CampaignFleetAPI sentinels = FleetFactoryV3.createFleet(params);
        if (sentinels != null) {
            sentinels.setName("Domain Sentry Perimeter 09");
            sentinels.setNoFactionInName(true);
            sys.addEntity(sentinels);
            sentinels.setLocation(relay.getLocation().x + 450f, relay.getLocation().y + 300f);
            sentinels.addAssignment(FleetAssignment.DEFEND_LOCATION, relay, 1000000f);
            MemoryAPI sm = sentinels.getMemoryWithoutUpdate();
            sm.set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
            sm.set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
            sm.set(MemFlags.FLEET_DO_NOT_IGNORE_PLAYER, true);
            sm.set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);
            sm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
            sentinels.addEventListener(this);
            this.sentinelFleet = sentinels;
        }

        sys.autogenerateHyperspaceJumpPoints(true, true);

        this.abyssSystem = sys;
        this.abyssRelay = relay;
        sectorMem.set("$SKR_siegfried_abyss_spawned", true);
        makeImportant(relay, "$SKR_siegfriedAbyssRelay", Stage.ABYSS_FINALE);
        return true;
    }

    private Vector2f findAbyssCoordinate(Random rng) {
        // Derive lower-left Orion-Perseus Abyss bounds from sectorWidth/sectorHeight (matching vanilla Limbo.java)
        float w = Global.getSettings().getFloat("sectorWidth");
        float h = Global.getSettings().getFloat("sectorHeight");
        float minX = -w / 2f + 1800f;
        float maxX = -w / 2f + w * 0.35f;
        float minY = -h / 2f + 1800f;
        float maxY = -h / 2f + h * 0.35f;

        for (int attempt = 0; attempt < 250; attempt++) {
            float x = minX + rng.nextFloat() * (maxX - minX);
            float y = minY + rng.nextFloat() * (maxY - minY);
            Vector2f candidate = new Vector2f(x, y);
            if (Misc.getAbyssalDepth(candidate) <= 0.6f) continue;

            boolean tooClose = false;
            for (StarSystemAPI existing : Global.getSector().getStarSystems()) {
                if (existing == null) continue;
                if (Misc.getDistance(candidate, existing.getLocation()) < 3000f) {
                    tooClose = true;
                    break;
                }
            }
            if (!tooClose) return candidate;
        }
        return new Vector2f(-w / 2f + 5000f, -h / 2f + 5000f);
    }

    public boolean areSentinelsCleared() {
        if (sentinelFleet == null || !sentinelFleet.isAlive() || sentinelFleet.getFleetPoints() <= 15) {
            return true;
        }
        return abyssRelay != null && abyssRelay.getMemoryWithoutUpdate().is("$SKR_siegfriedSentinelsCleared", true);
    }

    public boolean playerHasSiegfried() {
        return SKR_BountyUtil.playerOwnsHull("SKR_siegfried");
    }

    public void validateWithSiegfried(TextPanelAPI text) {
        if (sentinelFleet != null && sentinelFleet.isAlive()) {
            sentinelFleet.removeEventListener(this);
            SKR_BountyUtil.sendFleetAway(sentinelFleet, abyssRelay);
        }
        if (abyssRelay != null) {
            abyssRelay.getMemoryWithoutUpdate().set("$SKR_siegfriedSentinelsCleared", true);
        }
        if (text != null) {
            text.addPara("GATE-KEEPER UNIT 09 TRANSPONDER AUTHENTICATED — AUTOMATED SENTRY PERIMETER STANDING DOWN.", Misc.getPositiveHighlightColor());
        }
    }

    public void claimAbyssVault(TextPanelAPI text) {
        if (resolved || getCurrentStage() != Stage.ABYSS_FINALE) return;
        finish(Stage.COMPLETED_ABYSS, text);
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
        sectorMem.set("$SKR_siegfried", true);

        if (next == Stage.COMPLETED_SEALED) {
            sectorMem.set("$SKR_siegfried_succeeded", true);
            SKR_BountyUtil.awardRewards(baseReward + 25000, null, Factions.HEGEMONY, 0.08f, text);
        } else if (next == Stage.COMPLETED_ABYSS) {
            sectorMem.set("$SKR_siegfried_succeeded", true);
            Map<String, Integer> loot = new LinkedHashMap<>();
            loot.put(Commodities.ALPHA_CORE, 1);
            loot.put("SKR_blackout", 1);
            SKR_BountyUtil.awardRewards(60000, loot, null, 0f, text);
            if (Global.getSector().getPlayerStats() != null) {
                Global.getSector().getPlayerStats().addStoryPoints(1, text, false);
                Global.getSector().getPlayerStats().addXP(15000L, text);
            }
            if (abyssRelay != null) {
                abyssRelay.getMemoryWithoutUpdate().unset("$SKR_siegfriedAbyssRelay");
            }
            SKR_BountyUtil.logChronicle("Followed Siegfried Unit 09's stasis telemetry into the Orion-Perseus Abyss and recovered the Domain High Admiralty validation archive.");
        } else {
            sectorMem.set("$SKR_siegfried_expired", true);
        }

        if (warlordFleet != null) warlordFleet.removeEventListener(this);
        if (sentinelFleet != null) sentinelFleet.removeEventListener(this);
    }

    @Override
    public String getBaseName() {
        return "Gate-Keeper of the Outer Dark";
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
        tags.add(Tags.INTEL_EXPLORATION);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map, Object currentStage) {
        if (currentStage == Stage.HUNT_WARLORD && warlordFleet != null && warlordFleet.getStarSystem() != null) {
            return warlordFleet.getStarSystem().getCenter();
        }
        if (currentStage == Stage.ABYSS_FINALE && abyssSystem != null) {
            return abyssSystem.getCenter();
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
        if (st == Stage.HUNT_WARLORD) {
            info.addPara("A pirate warlord seized an unearthed Siegfried-class Gate-Keeper dreadnought along with an armored Domain data server beneath its bridge. Defeat the warlord's flagship to recover the vault.", opad, tc);
            if (warlordFleet != null && warlordFleet.getStarSystem() != null) {
                info.addPara("Warband located in the %s.", opad, tc, h, warlordFleet.getStarSystem().getNameWithLowercaseType());
            }
        } else if (st == Stage.VAULT_DECISION) {
            info.addPara("You recovered the armored Domain data server from beneath the Siegfried's bridge. Your technicians detect an active Domain Admiralty stasis handshake buried inside the cipher.", opad, tc, h);
            info.addPara("You can transmit the vault sealed to your Hegemony contractor for %s + integrity bonus, OR crack the encryption yourself and trace where Unit 09's validation signal leads.", opad, tc, h, Misc.getDGSCredits(baseReward + 25000));
            addGenericButton(info, width, "Transmit Vault Sealed (" + Misc.getDGSCredits(baseReward + 25000) + " + Hegemony Rep)", BTN_TRANSMIT_SEALED);
            addGenericButton(info, width, "Crack Bridge Server Vault (Plot Abyss Coordinates)", BTN_CRACK_VAULT);
        } else if (st == Stage.ABYSS_FINALE) {
            info.addPara("Cracking the bridge server unlocked Gate-Keeper Unit 09's Collapse stasis log — and a faint validation ping echoing from deep inside the Orion-Perseus Abyss.", opad, tc, h);
            info.addPara("Travel to %s in the southern Abyss and investigate the Gate-Keeper Validation Relay. Bringing a restored %s in your fleet may allow direct transponder authentication with its automated defenses.", opad, tc, h,
                    abyssSystem != null ? abyssSystem.getName() : "Gate-Keeper Site 09", "Siegfried-class");
        } else if (st == Stage.COMPLETED_SEALED) {
            info.addPara("You transmitted the sealed vault intact. The contractor confirmed checksum integrity and transferred %s plus Hegemony standing.", opad, g, h, Misc.getDGSCredits(baseReward + 25000));
        } else if (st == Stage.COMPLETED_ABYSS) {
            info.addPara("Deep inside the Orion-Perseus Abyss, you unlocked Gate-Keeper Validation Site 09 and recovered the Domain Admiralty's sealed archive — confirming Unit 09 was held in stasis awaiting a Gate re-ignition order that never came. Recovered %s, an Alpha Core, an exotic Blackout siege cannon, and +1 Story Point.", opad, g, h, Misc.getDGSCredits(60000));
        } else {
            info.addPara("The warband disappeared before the data vault could be recovered.", opad, b);
        }
    }

    @Override
    public boolean addNextStepText(TooltipMakerAPI info, Color tc, float pad) {
        Object st = getCurrentStage();
        if (st == Stage.HUNT_WARLORD && warlordFleet != null && warlordFleet.getStarSystem() != null) {
            info.addPara("Defeat the pirate Siegfried in the " + warlordFleet.getStarSystem().getNameWithLowercaseType() + ".", tc, pad);
            return true;
        }
        if (st == Stage.VAULT_DECISION) {
            info.addPara("Decide the fate of the Siegfried bridge server in this Intel entry.", tc, pad);
            return true;
        }
        if (st == Stage.ABYSS_FINALE) {
            info.addPara("Investigate Gate-Keeper Site 09 in the Orion-Perseus Abyss.", tc, pad);
            return true;
        }
        return false;
    }
}
