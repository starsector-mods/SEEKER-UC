package data.campaign.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignClockAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.CoreReputationPlugin;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent.SkillPickPreference;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.Personalities;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.plog.PLTextEntry;
import com.fs.starfarer.api.impl.campaign.plog.PlaythroughLog;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.log4j.Logger;
import org.lwjgl.util.vector.Vector2f;

/**
 * Pure vanilla helper utilities shared by SKR_VanillaBountyMission and the 5 bespoke SEEKER questlines.
 */
public final class SKR_BountyUtil {

    private static final Logger LOG = Global.getLogger(SKR_BountyUtil.class);
    public static final String BENEFACTOR_CLUES_KEY = "$SKR_benefactor_clues";
    private static final Pattern HIGHLIGHT_PATTERN = Pattern.compile("==(.*?)==");
    public static final long CAPTAIN_SEED_XOR = 0x9E3779B97F4A7C15L;
    public static final long FLAGSHIP_SEED_XOR = 0x517CC1B727220A95L;
    public static final long FLEET_SEED_XOR = 0xBF58476D1CE4E5B9L;

    private SKR_BountyUtil() {
    }

    public enum Outcome {
        ONGOING,
        SUCCEEDED,
        FAILED_SALVAGED_FLAGSHIP
    }

    public static class SpawnResult {
        public CampaignFleetAPI fleet;
        public SectorEntityToken spawnLocation;
        public PersonAPI captain;
        public String flagshipId;
        public String flagshipName;
        public int initialFP;
    }

    public static String activeFlag(String bountyId) {
        return "$SKR_mission_active_" + bountyId;
    }

    public static String completedFlag(String bountyId) {
        return "$SKR_mission_done_" + bountyId;
    }

    public static int getElapsedDays() {
        CampaignClockAPI clock = Global.getSector().getClock();
        int years = Math.max(0, clock.getCycle() - 206);
        int months = Math.max(0, clock.getMonth() - 1);
        int days = Math.max(0, clock.getDay() - 1);
        return years * 360 + months * 30 + days;
    }

    public static boolean isEligibleAtMarket(SKR_BountySpec spec, MarketAPI market) {
        if (spec == null || market == null || market.getFaction() == null) return false;
        MemoryAPI mem = Global.getSector().getMemoryWithoutUpdate();

        // Already active or resolved (note: SKR_seekerGen initializes $SKR_demeter and $SKR_nova to false at game start)
        if (mem.is(activeFlag(spec.id), true) || mem.is(completedFlag(spec.id), true)) {
            return false;
        }
        if (spec.jobMemKey != null && mem.is(spec.jobMemKey, true)) {
            return false;
        }

        // Player stats & elapsed time
        if (spec.triggerMinDaysElapsed > 0 && getElapsedDays() < spec.triggerMinDaysElapsed) {
            return false;
        }
        if (spec.triggerPlayerMinLevel > 0 && Global.getSector().getPlayerStats().getLevel() < spec.triggerPlayerMinLevel) {
            return false;
        }
        if (spec.triggerMinFleetSize > 0 && Global.getSector().getPlayerFleet() != null
                && Global.getSector().getPlayerFleet().getFleetPoints() < spec.triggerMinFleetSize) {
            return false;
        }
        if (spec.triggerMarketMinSize > 0 && market.getSize() < spec.triggerMarketMinSize) {
            return false;
        }

        // Market faction filters
        FactionAPI mf = market.getFaction();
        String mfId = mf.getId();
        if (mf.isHostileTo(Factions.PLAYER)) {
            return false;
        }
        if (!spec.triggerMarketFactionNone.isEmpty()) {
            for (String bad : spec.triggerMarketFactionNone) {
                if (mfId.equals(bad)) return false;
                if (spec.triggerMarketFactionEnemyWith) {
                    FactionAPI bf = Global.getSector().getFaction(bad);
                    if (bf != null && !mf.isAtBest(bf, RepLevel.HOSTILE)) return false;
                }
            }
        }
        if (!spec.triggerMarketFactionAny.isEmpty()) {
            boolean matched = false;
            for (String want : spec.triggerMarketFactionAny) {
                if (mfId.equals(want)) {
                    matched = true;
                    break;
                }
                if (spec.triggerMarketFactionAlliedWith) {
                    FactionAPI wf = Global.getSector().getFaction(want);
                    if (wf != null && mf.getRelationship(want) >= 0.25f) {
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) return false;
        }

        // Player faction relationship thresholds
        FactionAPI player = Global.getSector().getPlayerFaction();
        for (Map.Entry<String, Float> e : spec.triggerRelAtLeast.entrySet()) {
            if (Global.getSector().getFaction(e.getKey()) != null
                    && player.getRelationship(e.getKey()) < e.getValue()) {
                return false;
            }
        }
        for (Map.Entry<String, Float> e : spec.triggerRelAtMost.entrySet()) {
            if (Global.getSector().getFaction(e.getKey()) != null
                    && player.getRelationship(e.getKey()) > e.getValue()) {
                return false;
            }
        }

        // Memory key gates (matching MagicLib's exact semantics)
        for (Map.Entry<String, Boolean> e : spec.triggerMemKeysAll.entrySet()) {
            if (!mem.contains(e.getKey()) || mem.get(e.getKey()) == null || mem.getBoolean(e.getKey()) != e.getValue()) {
                return false;
            }
        }
        if (!spec.triggerMemKeysAny.isEmpty()) {
            boolean anyOk = false;
            for (Map.Entry<String, Boolean> e : spec.triggerMemKeysAny.entrySet()) {
                if (mem.contains(e.getKey()) && mem.get(e.getKey()) != null && mem.getBoolean(e.getKey()) == e.getValue()) {
                    anyOk = true;
                    break;
                }
            }
            if (!anyOk) return false;
        }
        for (Map.Entry<String, Boolean> e : spec.triggerMemKeysNone.entrySet()) {
            if (mem.contains(e.getKey()) && mem.get(e.getKey()) != null && mem.getBoolean(e.getKey()) == e.getValue()) {
                return false;
            }
        }

        // For existing-target bounties, target fleet must currently exist and be alive
        if (spec.existingTargetMemkey != null) {
            if (findExistingTargetFleet(spec.existingTargetMemkey) == null) {
                return false;
            }
        }

        return true;
    }

    public static CampaignFleetAPI findExistingTargetFleet(String existingMemKey) {
        if (existingMemKey == null || existingMemKey.isEmpty()) return null;

        String matchHull = null;
        String matchFlag = null;
        if ("$SKR_safeguard_boss".equals(existingMemKey)) {
            matchHull = "SKR_keep";
        } else if ("$SKR_rampage_boss".equals(existingMemKey)) {
            matchHull = "SKR_rampage";
        } else if ("$SKR_whitedwarf_boss".equals(existingMemKey)) {
            matchHull = "SKR_whiteDwarf";
        } else if ("$SKR_cataclysm_boss".equals(existingMemKey)) {
            matchHull = "SKR_cataclysm";
        } else if ("$SKR_nova".equals(existingMemKey)) {
            matchHull = "SKR_nova";
        } else if ("$SKR_demeter".equals(existingMemKey)) {
            matchHull = "CIV_demeter";
            matchFlag = "$SKR_demeterFleet";
        }

        for (StarSystemAPI sys : Global.getSector().getStarSystems()) {
            if (sys == null) continue;
            for (CampaignFleetAPI fleet : sys.getFleets()) {
                if (fleet == null || !fleet.isAlive() || fleet.isPlayerFleet()) continue;
                if (fleet.getMemoryWithoutUpdate().contains(existingMemKey)
                        || (matchFlag != null && fleet.getMemoryWithoutUpdate().is(matchFlag, true))) {
                    return fleet;
                }
                if (matchHull != null && fleet.getFlagship() != null && fleet.getFlagship().getHullSpec() != null) {
                    String baseHull = fleet.getFlagship().getHullSpec().getBaseHullId();
                    if (matchHull.equalsIgnoreCase(baseHull)) {
                        return fleet;
                    }
                }
            }
        }
        return null;
    }

    public static SectorEntityToken findSpawnLocation(SKR_BountySpec spec, Random random) {
        if (random == null) random = Misc.random;

        // 1. Explicit entity ID lookup
        if (!spec.locationEntitiesID.isEmpty()) {
            for (String eid : spec.locationEntitiesID) {
                SectorEntityToken ent = Global.getSector().getEntityById(eid);
                if (ent != null) return ent;
            }
        }

        // 2. Market faction lookup (e.g. Core/Independent/Persean populated systems)
        if (!spec.locationMarketFactions.isEmpty()) {
            List<SectorEntityToken> candidates = new ArrayList<>();
            for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
                if (m == null || m.isHidden() || m.getPrimaryEntity() == null || m.getStarSystem() == null) continue;
                if (spec.locationMarketFactions.contains(m.getFactionId())) {
                    if (!hasBlacklistedTheme(m.getStarSystem(), spec.locationThemesBlacklist)) {
                        candidates.add(m.getPrimaryEntity());
                    }
                }
            }
            if (!candidates.isEmpty()) {
                return candidates.get(random.nextInt(candidates.size()));
            }
        }

        // 3. Star system search by distance + theme
        List<StarSystemAPI> strictSystems = new ArrayList<>();
        List<StarSystemAPI> relaxedSystems = new ArrayList<>();
        Vector2f origin = new Vector2f(0f, 0f);

        for (StarSystemAPI sys : Global.getSector().getStarSystems()) {
            if (sys == null || sys.getStar() == null) continue;
            if (sys.hasTag(Tags.THEME_HIDDEN) || sys.hasTag(Tags.SYSTEM_ABYSSAL) || sys.hasTag(Tags.THEME_SPECIAL)) continue;
            if (hasBlacklistedTheme(sys, spec.locationThemesBlacklist)) continue;

            float dist = Misc.getDistance(sys.getLocation(), origin);
            boolean distanceOk = true;
            if ("CORE".equalsIgnoreCase(spec.locationDistance)) {
                distanceOk = sys.hasTag(Tags.THEME_CORE) || sys.hasTag(Tags.THEME_CORE_POPULATED) || dist < 16000f;
            } else if ("CLOSE".equalsIgnoreCase(spec.locationDistance)) {
                distanceOk = dist >= 10000f && dist <= 32000f;
            } else if ("FAR".equalsIgnoreCase(spec.locationDistance)) {
                distanceOk = dist >= 22000f;
            }

            boolean themeOk = spec.locationThemes.isEmpty();
            if (!themeOk) {
                for (String th : spec.locationThemes) {
                    if (sys.hasTag(th)) {
                        themeOk = true;
                        break;
                    }
                }
            }

            if (distanceOk && themeOk) {
                strictSystems.add(sys);
            } else if (distanceOk) {
                relaxedSystems.add(sys);
            }
        }

        List<StarSystemAPI> pool = !strictSystems.isEmpty() ? strictSystems : relaxedSystems;
        if (pool.isEmpty()) {
            for (StarSystemAPI sys : Global.getSector().getStarSystems()) {
                if (sys != null && sys.getStar() != null && !sys.hasTag(Tags.THEME_HIDDEN) && !sys.hasTag(Tags.SYSTEM_ABYSSAL)) {
                    pool.add(sys);
                }
            }
        }
        if (pool.isEmpty()) return null;

        if (spec.locationPrioritizeUnexplored) {
            List<StarSystemAPI> unexplored = new ArrayList<>();
            for (StarSystemAPI s : pool) {
                if (!s.isEnteredByPlayer()) unexplored.add(s);
            }
            if (!unexplored.isEmpty()) {
                pool = unexplored;
            }
        }

        Collections.shuffle(pool, random);
        for (StarSystemAPI sys : pool) {
            SectorEntityToken ent = pickEntityInSystem(sys, spec.locationEntities, spec.locationDefaultToAnyEntity, random);
            if (ent != null) return ent;
        }
        // If strict entity matching found nothing in preferred pool, search remaining non-hidden systems for the requested entity type
        if (!spec.locationDefaultToAnyEntity && spec.locationEntities != null && !spec.locationEntities.isEmpty()) {
            List<StarSystemAPI> allCandidates = new ArrayList<>();
            for (StarSystemAPI sys : Global.getSector().getStarSystems()) {
                if (sys == null || sys.getStar() == null) continue;
                if (sys.hasTag(Tags.THEME_HIDDEN) || sys.hasTag(Tags.SYSTEM_ABYSSAL) || sys.hasTag(Tags.THEME_SPECIAL)) continue;
                if (hasBlacklistedTheme(sys, spec.locationThemesBlacklist)) continue;
                allCandidates.add(sys);
            }
            Collections.shuffle(allCandidates, random);
            for (StarSystemAPI sys : allCandidates) {
                SectorEntityToken ent = pickEntityInSystem(sys, spec.locationEntities, false, random);
                if (ent != null) return ent;
            }
        }
        StarSystemAPI fallback = pool.get(0);
        return fallback.getStar() != null ? fallback.getStar() : fallback.getCenter();
    }

    private static boolean hasBlacklistedTheme(StarSystemAPI sys, List<String> blacklist) {
        if (sys == null || blacklist == null) return false;
        for (String b : blacklist) {
            if (sys.hasTag(b)) return true;
        }
        return false;
    }

    private static SectorEntityToken pickEntityInSystem(StarSystemAPI sys, List<String> desiredTypes, boolean defaultToAnyEntity, Random random) {
        if (desiredTypes != null && !desiredTypes.isEmpty()) {
            List<SectorEntityToken> matches = new ArrayList<>();
            for (String type : desiredTypes) {
                if ("gate".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.GATE));
                } else if ("station".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.STATION));
                } else if ("wreck".equalsIgnoreCase(type) || "debris".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.SALVAGEABLE));
                } else if ("comm_relay".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.COMM_RELAY));
                } else if ("nav_buoy".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.NAV_BUOY));
                } else if ("sensor_array".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.SENSOR_ARRAY));
                } else if ("stable_location".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getEntitiesWithTag(Tags.STABLE_LOCATION));
                } else if ("jump_point".equalsIgnoreCase(type)) {
                    matches.addAll(sys.getJumpPoints());
                } else if ("gas_giant".equalsIgnoreCase(type)) {
                    for (PlanetAPI p : sys.getPlanets()) {
                        if (p.isGasGiant()) matches.add(p);
                    }
                } else if ("planet".equalsIgnoreCase(type)) {
                    for (PlanetAPI p : sys.getPlanets()) {
                        if (!p.isStar()) matches.add(p);
                    }
                }
            }
            if (!matches.isEmpty()) {
                return matches.get(random.nextInt(matches.size()));
            }
            if (!defaultToAnyEntity) {
                return null;
            }
        }
        List<PlanetAPI> nonStars = new ArrayList<>();
        for (PlanetAPI p : sys.getPlanets()) {
            if (!p.isStar()) nonStars.add(p);
        }
        if (!nonStars.isEmpty()) {
            return nonStars.get(random.nextInt(nonStars.size()));
        }
        return sys.getStar() != null ? sys.getStar() : sys.getCenter();
    }

    public static PersonAPI createCaptain(SKR_BountySpec spec, FactionAPI faction, Random random) {
        if (random == null) random = Misc.random;
        if (faction == null) faction = Global.getSector().getFaction(Factions.INDEPENDENT);

        SkillPickPreference pref = SkillPickPreference.ANY;
        if (spec.targetSkillPreference != null) {
            try {
                pref = SkillPickPreference.valueOf(spec.targetSkillPreference);
            } catch (IllegalArgumentException ignored) {
                pref = SkillPickPreference.ANY;
            }
        }

        int level = Math.max(1, spec.targetLevel);
        int eliteOverride = spec.targetEliteSkills > 0 ? spec.targetEliteSkills : -1;
        PersonAPI captain = OfficerManagerEvent.createOfficer(
                faction, level, pref, false, null, false, true, eliteOverride, random
        );

        if (spec.targetFirstName != null || spec.targetLastName != null) {
            String fn = spec.targetFirstName != null ? spec.targetFirstName : captain.getName().getFirst();
            String ln = spec.targetLastName != null ? spec.targetLastName : captain.getName().getLast();
            FullName.Gender gender = captain.getGender();
            if ("MALE".equalsIgnoreCase(spec.targetGender)) gender = FullName.Gender.MALE;
            else if ("FEMALE".equalsIgnoreCase(spec.targetGender)) gender = FullName.Gender.FEMALE;
            else if ("ANY".equalsIgnoreCase(spec.targetGender) || "UNDEFINED".equalsIgnoreCase(spec.targetGender)) gender = FullName.Gender.ANY;
            captain.setName(new FullName(fn, ln, gender));
        }
        if (spec.targetPortrait != null) {
            captain.setPortraitSprite(spec.targetPortrait);
        }
        if (spec.targetRank != null) {
            captain.setRankId(spec.targetRank);
        }
        if (spec.targetPost != null) {
            captain.setPostId(spec.targetPost);
        }
        if (spec.targetPersonality != null) {
            captain.setPersonality(spec.targetPersonality.toLowerCase());
        } else {
            captain.setPersonality(Personalities.AGGRESSIVE);
        }
        if (spec.targetIsAI) {
            captain.setAICoreId(com.fs.starfarer.api.impl.campaign.ids.Commodities.ALPHA_CORE);
        }
        return captain;
    }

    public static String pickFlagshipVariant(SKR_BountySpec spec, Random random) {
        if (spec == null || spec.fleetFlagshipVariants.isEmpty()) return null;
        if (random == null) random = Misc.random;
        return spec.fleetFlagshipVariants.get(random.nextInt(spec.fleetFlagshipVariants.size()));
    }

    public static SpawnResult spawnBountyFleet(SKR_BountySpec spec, SectorEntityToken spawnLoc, Random random) {
        Random r = random != null ? random : Misc.random;
        return spawnBountyFleet(spec, spawnLoc, r.nextLong());
    }

    public static SpawnResult spawnBountyFleet(SKR_BountySpec spec, SectorEntityToken spawnLoc, long baseSeed) {
        Random random = new Random(baseSeed ^ FLEET_SEED_XOR);
        Random captainRandom = new Random(baseSeed ^ CAPTAIN_SEED_XOR);
        Random flagshipRandom = new Random(baseSeed ^ FLAGSHIP_SEED_XOR);
        if (spawnLoc == null || spawnLoc.getContainingLocation() == null) return null;

        String factionId = spec.fleetFaction != null ? spec.fleetFaction : Factions.PIRATES;
        String compFactionId = spec.fleetCompositionFaction != null ? spec.fleetCompositionFaction : factionId;
        FactionAPI fleetFaction = Global.getSector().getFaction(factionId);
        if (fleetFaction == null) {
            factionId = Factions.PIRATES;
            fleetFaction = Global.getSector().getFaction(factionId);
        }

        // Compute target combat FP (minFP + player scaling)
        int playerFP = Global.getSector().getPlayerFleet() != null ? Global.getSector().getPlayerFleet().getFleetPoints() : 60;
        int desiredTotalFP = Math.max(spec.fleetMinFP, Math.round(playerFP * spec.fleetScalingMultiplier));

        // Create flagship + presets first to compute remaining reinforcement FP
        List<FleetMemberAPI> presetMembers = new ArrayList<>();
        FleetMemberAPI flagship = null;
        if (!spec.fleetFlagshipVariants.isEmpty()) {
            String fv = pickFlagshipVariant(spec, flagshipRandom);
            try {
                flagship = Global.getFactory().createFleetMember(FleetMemberType.SHIP, fv);
                if (spec.fleetFlagshipName != null) {
                    flagship.setShipName(spec.fleetFlagshipName);
                }
                if (spec.fleetFlagshipRecoverable) {
                    flagship.getVariant().addTag(Tags.VARIANT_ALWAYS_RECOVERABLE);
                } else {
                    flagship.getVariant().addTag(Tags.VARIANT_UNBOARDABLE);
                }
                flagship.setFlagship(true);
            } catch (Exception e) {
                LOG.warn("Could not create flagship variant " + fv + " for " + spec.id, e);
            }
        }
        for (Map.Entry<String, Integer> entry : spec.fleetPresetShips.entrySet()) {
            for (int i = 0; i < entry.getValue(); i++) {
                try {
                    FleetMemberAPI m = Global.getFactory().createFleetMember(FleetMemberType.SHIP, entry.getKey());
                    presetMembers.add(m);
                } catch (Exception e) {
                    LOG.warn("Could not create preset variant " + entry.getKey() + " for " + spec.id, e);
                }
            }
        }

        int fixedFP = flagship != null ? flagship.getHullSpec().getFleetPoints() : 0;
        for (FleetMemberAPI m : presetMembers) {
            fixedFP += m.getHullSpec().getFleetPoints();
        }
        int extraFP = Math.max(0, desiredTotalFP - fixedFP);

        CampaignFleetAPI fleet;
        if (extraFP >= 10) {
            FleetParamsV3 params = new FleetParamsV3(
                    null,
                    spawnLoc.getLocationInHyperspace(),
                    compFactionId,
                    spec.fleetCompositionQuality,
                    FleetTypes.TASK_FORCE,
                    extraFP,
                    0f, 0f, 0f, 0f, 0f,
                    0f
            );
            params.random = random;
            params.withOfficers = true;
            fleet = FleetFactoryV3.createFleet(params);
        } else {
            fleet = FleetFactoryV3.createEmptyFleet(factionId, FleetTypes.TASK_FORCE, null);
        }

        if (fleet == null) {
            fleet = FleetFactoryV3.createEmptyFleet(factionId, FleetTypes.TASK_FORCE, null);
        }

        fleet.setFaction(factionId, true);
        if (spec.fleetName != null) {
            fleet.setName(spec.fleetName);
            fleet.setNoFactionInName(true);
        }

        // Insert flagship & presets
        if (flagship != null) {
            fleet.getFleetData().addFleetMember(flagship);
            fleet.getFleetData().setFlagship(flagship);
        }
        for (FleetMemberAPI m : presetMembers) {
            fleet.getFleetData().addFleetMember(m);
        }
        fleet.getFleetData().sort();

        PersonAPI captain = createCaptain(spec, fleetFaction, captainRandom);
        fleet.setCommander(captain);
        if (fleet.getFlagship() != null) {
            fleet.getFlagship().setCaptain(captain);
        }
        fleet.forceSync();

        // Restore full CR
        for (FleetMemberAPI m : fleet.getFleetData().getMembersListCopy()) {
            m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
        }

        // Spawn in location
        spawnLoc.getContainingLocation().addEntity(fleet);
        float angle = random.nextFloat() * 360f;
        float dist = spawnLoc.getRadius() + 250f + random.nextFloat() * 200f;
        float x = spawnLoc.getLocation().x + (float) Math.cos(Math.toRadians(angle)) * dist;
        float y = spawnLoc.getLocation().y + (float) Math.sin(Math.toRadians(angle)) * dist;
        fleet.setLocation(x, y);
        fleet.setTransponderOn(spec.fleetTransponder);

        // Behavior & mission flags
        FleetAssignment assignment = FleetAssignment.ORBIT_AGGRESSIVE;
        if ("PASSIVE".equalsIgnoreCase(spec.fleetBehavior)) {
            assignment = FleetAssignment.ORBIT_PASSIVE;
        } else if ("ROAMING".equalsIgnoreCase(spec.fleetBehavior)) {
            assignment = FleetAssignment.PATROL_SYSTEM;
        } else if ("AGGRESSIVE".equalsIgnoreCase(spec.fleetBehavior)) {
            assignment = FleetAssignment.DEFEND_LOCATION;
        }
        fleet.addAssignment(assignment, spawnLoc, 1000000f);

        MemoryAPI fm = fleet.getMemoryWithoutUpdate();
        fm.set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        fm.set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        fm.set(MemFlags.FLEET_DO_NOT_IGNORE_PLAYER, true);
        fm.set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);
        fm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);

        SpawnResult res = new SpawnResult();
        res.fleet = fleet;
        res.spawnLocation = spawnLoc;
        res.captain = captain;
        res.flagshipId = fleet.getFlagship() != null ? fleet.getFlagship().getId() : null;
        res.flagshipName = fleet.getFlagship() != null ? fleet.getFlagship().getShipName() : (spec.fleetFlagshipName != null ? spec.fleetFlagshipName : "flagship");
        res.initialFP = Math.max(1, fleet.getFleetPoints());
        return res;
    }

    public static int calculateReward(SKR_BountySpec spec, int targetFP) {
        if (spec.jobCreditReward <= 0) return 0;
        float base = spec.jobCreditReward;
        if (spec.jobRewardScaling > 0f && spec.fleetMinFP > 0 && targetFP > spec.fleetMinFP) {
            float ratio = (float) targetFP / (float) spec.fleetMinFP;
            base *= (1f + (ratio - 1f) * spec.jobRewardScaling);
        }
        int rounded = Math.round(base);
        if (rounded >= 5000) {
            rounded = Math.round(rounded / 500f) * 500;
        }
        return rounded;
    }

    public static Outcome checkBattleOutcome(CampaignFleetAPI targetFleet, String flagshipId, String jobType, int initialFP) {
        if (targetFleet == null) return Outcome.ONGOING;
        String type = jobType != null ? jobType.toLowerCase() : "assassination";

        boolean flagshipStillPresent = false;
        if (flagshipId != null) {
            for (FleetMemberAPI m : targetFleet.getFleetData().getMembersListCopy()) {
                if (flagshipId.equals(m.getId())) {
                    flagshipStillPresent = true;
                    break;
                }
            }
        } else {
            flagshipStillPresent = targetFleet.isAlive() && !targetFleet.getFleetData().getMembersListCopy().isEmpty();
        }

        boolean fleetEmpty = !targetFleet.isAlive() || targetFleet.getFleetData().getMembersListCopy().isEmpty();
        int currentFP = targetFleet.getFleetPoints();

        if ("obliteration".equals(type)) {
            return fleetEmpty ? Outcome.SUCCEEDED : Outcome.ONGOING;
        }
        if ("neutralisation".equals(type) || "neutralization".equals(type)) {
            if (fleetEmpty || (!flagshipStillPresent && currentFP <= Math.max(10, initialFP / 3))) {
                return Outcome.SUCCEEDED;
            }
            if (currentFP <= Math.max(5, initialFP / 3)) {
                return Outcome.SUCCEEDED;
            }
            return Outcome.ONGOING;
        }
        if ("destruction".equals(type)) {
            if (!flagshipStillPresent || fleetEmpty) {
                if (isFlagshipOwnedByPlayer(flagshipId)) {
                    return Outcome.FAILED_SALVAGED_FLAGSHIP;
                }
                return Outcome.SUCCEEDED;
            }
            return Outcome.ONGOING;
        }
        // Default: assassination
        if (!flagshipStillPresent || fleetEmpty) {
            return Outcome.SUCCEEDED;
        }
        return Outcome.ONGOING;
    }

    public static boolean isFlagshipOwnedByPlayer(String flagshipId) {
        if (flagshipId == null || Global.getSector().getPlayerFleet() == null) return false;
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            if (flagshipId.equals(m.getId())) {
                return true;
            }
        }
        return false;
    }

    public static boolean containsMemberId(List<FleetMemberAPI> ships, String memberId) {
        if (ships == null || memberId == null) return false;
        for (FleetMemberAPI m : ships) {
            if (m != null && memberId.equals(m.getId())) {
                return true;
            }
        }
        return false;
    }

    public static boolean playerOwnsHull(String baseHullId) {
        if (baseHullId == null || Global.getSector().getPlayerFleet() == null) return false;
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            if (!m.isFighterWing() && m.getHullSpec() != null && baseHullId.equalsIgnoreCase(m.getHullSpec().getBaseHullId())) {
                return true;
            }
        }
        return false;
    }

    public static void awardRewards(int credits, Map<String, Integer> items, String factionId, float repDelta, TextPanelAPI text) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        if (credits > 0) {
            cargo.getCredits().add(credits);
            if (text != null) {
                AddRemoveCommodity.addCreditsGainText(credits, text);
            }
        }
        if (items != null) {
            for (Map.Entry<String, Integer> e : items.entrySet()) {
                String id = e.getKey();
                int qty = e.getValue();
                if (qty <= 0) continue;
                boolean added = false;
                try {
                    if (Global.getSettings().getWeaponSpec(id) != null) {
                        cargo.addWeapons(id, qty);
                        added = true;
                    }
                } catch (Exception ignored) {
                }
                if (!added) {
                    try {
                        if (Global.getSettings().getFighterWingSpec(id) != null) {
                            cargo.addFighters(id, qty);
                            added = true;
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (!added) {
                    try {
                        if (Global.getSettings().getCommoditySpec(id) != null) {
                            cargo.addCommodity(id, qty);
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        if (factionId != null && Math.abs(repDelta) > 0.0001f) {
            adjustRep(factionId, repDelta, text);
        }
    }

    public static void adjustRep(String factionId, float delta, TextPanelAPI text) {
        if (factionId == null || Global.getSector().getFaction(factionId) == null) return;
        CoreReputationPlugin.CustomRepImpact impact = new CoreReputationPlugin.CustomRepImpact();
        impact.delta = delta;
        Global.getSector().adjustPlayerReputation(
                new CoreReputationPlugin.RepActionEnvelope(CoreReputationPlugin.RepActions.CUSTOM, impact, null, text, true),
                factionId
        );
    }

    public static void sendFleetAway(CampaignFleetAPI fleet, SectorEntityToken fallbackLoc) {
        if (fleet == null || !fleet.isAlive()) return;
        MemoryAPI fm = fleet.getMemoryWithoutUpdate();
        fm.set(MemFlags.MEMORY_KEY_MAKE_ALLOW_DISENGAGE, true);
        fm.set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_HOSTILE);
        fleet.clearAssignments();
        if (fallbackLoc != null && fallbackLoc.getContainingLocation() != null) {
            fleet.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, fallbackLoc, 1000000f);
        } else {
            fleet.despawn();
        }
    }

    public static int addBenefactorClue(String sourceId) {
        MemoryAPI mem = Global.getSector().getMemoryWithoutUpdate();
        String flag = "$SKR_benefactor_clue_" + sourceId;
        if (!mem.is(flag, true)) {
            mem.set(flag, true);
            int curr = mem.contains(BENEFACTOR_CLUES_KEY) ? (int) mem.getFloat(BENEFACTOR_CLUES_KEY) : 0;
            curr++;
            mem.set(BENEFACTOR_CLUES_KEY, (float) curr);
            return curr;
        }
        return getBenefactorClueCount();
    }

    public static int getBenefactorClueCount() {
        MemoryAPI mem = Global.getSector().getMemoryWithoutUpdate();
        return mem.contains(BENEFACTOR_CLUES_KEY) ? (int) mem.getFloat(BENEFACTOR_CLUES_KEY) : 0;
    }

    public static void logChronicle(String entry) {
        try {
            PlaythroughLog.getInstance().addEntry(new PLTextEntry(entry, true));
        } catch (Throwable ignored) {
        }
    }

    public static String formatText(
            String raw,
            CampaignFleetAPI fleet,
            PersonAPI captain,
            SectorEntityToken spawnLoc,
            FactionAPI givingFaction,
            int rewardCredits
    ) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw;

        String fullName = captain != null ? captain.getNameString() : "the target";
        String firstName = captain != null ? captain.getName().getFirst() : "Target";
        String lastName = captain != null ? captain.getName().getLast() : "";

        boolean isMale = captain != null && captain.getGender() == FullName.Gender.MALE;
        boolean isFemale = captain != null && captain.getGender() == FullName.Gender.FEMALE;
        String heSheThey = isMale ? "he" : (isFemale ? "she" : "they");
        String himHerThem = isMale ? "him" : (isFemale ? "her" : "them");
        String hisHerTheir = isMale ? "his" : (isFemale ? "her" : "their");
        String himselfHerselfThemselves = isMale ? "himself" : (isFemale ? "herself" : "themselves");
        String heIsSheIsTheyAre = isMale ? "he is" : (isFemale ? "she is" : "they are");
        String manWomanPerson = isMale ? "man" : (isFemale ? "woman" : "person");

        String shipName = (fleet != null && fleet.getFlagship() != null) ? fleet.getFlagship().getShipName() : "flagship";
        String locName = spawnLoc != null ? spawnLoc.getName() : "deep space";
        String sysName = (spawnLoc != null && spawnLoc.getStarSystem() != null)
                ? spawnLoc.getStarSystem().getBaseName()
                : (fleet != null && fleet.getStarSystem() != null ? fleet.getStarSystem().getBaseName() : "an uncharted");
        StarSystemAPI constSys = (spawnLoc != null && spawnLoc.getStarSystem() != null)
                ? spawnLoc.getStarSystem()
                : (fleet != null ? fleet.getStarSystem() : null);
        String constName = (constSys != null && constSys.getConstellation() != null)
                ? constSys.getConstellation().getName()
                : sysName;
        String factionName = fleet != null && fleet.getFaction() != null
                ? fleet.getFaction().getDisplayName()
                : (givingFaction != null ? givingFaction.getDisplayName() : "Unknown");

        // Capitalized ^$ tokens first
        s = s.replace("^$heIsSheIsTheyAre", Misc.ucFirst(heIsSheIsTheyAre));
        s = s.replace("^$heSheThey", Misc.ucFirst(heSheThey));
        s = s.replace("^$hisHerTheir", Misc.ucFirst(hisHerTheir));
        s = s.replace("^$himHerThem", Misc.ucFirst(himHerThem));
        s = s.replace("^$himselfHerselfThemselves", Misc.ucFirst(himselfHerselfThemselves));

        // Standard tokens
        s = s.replace("$name", fullName);
        s = s.replace("$firstName", firstName);
        s = s.replace("$lastName", lastName);
        s = s.replace("$heIsSheIsTheyAre", heIsSheIsTheyAre);
        s = s.replace("$heSheThey", heSheThey);
        s = s.replace("$himHerThem", himHerThem);
        s = s.replace("$hisHerTheir", hisHerTheir);
        s = s.replace("$himselfHerselfThemselves", himselfHerselfThemselves);
        s = s.replace("$manWomanPerson", manWomanPerson);
        s = s.replace("$shipName", shipName);
        s = s.replace("$location", locName);
        s = s.replace("$system", sysName);
        s = s.replace("$constellation", constName);
        s = s.replace("$faction", factionName);
        s = s.replace("$reward", Misc.getDGSCredits(rewardCredits));
        s = s.replace("%%", "%");

        return s;
    }

    public static void addFormattedPara(TextPanelAPI text, String formatted, Color baseColor, Color hlColor) {
        if (text == null || formatted == null || formatted.isEmpty()) return;
        for (String para : formatted.split("\n")) {
            String trimmed = para.trim();
            if (trimmed.isEmpty()) continue;
            ParsedHighlight ph = parseHighlights(trimmed);
            if (ph.highlights.length > 0) {
                text.addPara(ph.format, baseColor, hlColor, ph.highlights);
            } else {
                text.addPara(ph.format.replace("%%", "%"), baseColor);
            }
        }
    }

    public static void addFormattedPara(TooltipMakerAPI info, String formatted, Color baseColor, Color hlColor, float pad) {
        if (info == null || formatted == null || formatted.isEmpty()) return;
        boolean first = true;
        for (String para : formatted.split("\n")) {
            String trimmed = para.trim();
            if (trimmed.isEmpty()) continue;
            float p = first ? pad : 4f;
            first = false;
            ParsedHighlight ph = parseHighlights(trimmed);
            if (ph.highlights.length > 0) {
                info.addPara(ph.format, p, baseColor, hlColor, ph.highlights);
            } else {
                info.addPara(ph.format.replace("%%", "%"), baseColor, p);
            }
        }
    }

    private static class ParsedHighlight {
        String format;
        String[] highlights;
    }

    private static ParsedHighlight parseHighlights(String line) {
        List<String> hls = new ArrayList<>();
        String escaped = line.replace("%", "%%");
        Matcher m = HIGHLIGHT_PATTERN.matcher(escaped);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            hls.add(m.group(1).replace("%%", "%"));
            m.appendReplacement(sb, "%s");
        }
        m.appendTail(sb);
        ParsedHighlight res = new ParsedHighlight();
        res.format = sb.toString();
        res.highlights = hls.toArray(new String[0]);
        return res;
    }
}
