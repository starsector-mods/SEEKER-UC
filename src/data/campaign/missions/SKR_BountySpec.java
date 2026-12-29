package data.campaign.missions;

import com.fs.starfarer.api.Global;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure vanilla specification loaded from data/config/skr_bounties.json.
 * Powers all 32 SEEKER contracts natively on BaseHubMission.
 */
public class SKR_BountySpec {

    private static final Logger LOG = Global.getLogger(SKR_BountySpec.class);
    public static final String DATA_PATH = "data/config/skr_bounties.json";

    public static final Set<String> BESPOKE_QUEST_IDS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "SKR_demeter",
            "SKR_siegfried",
            "SKR_dawn",
            "SKR_gawon",
            "SKR_quicksilver"
    )));

    private static Map<String, SKR_BountySpec> CACHE = null;

    public String id;
    public String existingTargetMemkey;

    // Triggers
    public List<String> triggerMarketFactionAny = new ArrayList<>();
    public List<String> triggerMarketFactionNone = new ArrayList<>();
    public boolean triggerMarketFactionAlliedWith = false;
    public boolean triggerMarketFactionEnemyWith = false;
    public int triggerMarketMinSize = 0;
    public int triggerPlayerMinLevel = 0;
    public int triggerMinFleetSize = 0;
    public int triggerMinDaysElapsed = 0;
    public float triggerWeightMult = 1f;
    public Map<String, Boolean> triggerMemKeysAll = new LinkedHashMap<>();
    public Map<String, Boolean> triggerMemKeysAny = new LinkedHashMap<>();
    public Map<String, Boolean> triggerMemKeysNone = new LinkedHashMap<>();
    public Map<String, Float> triggerRelAtLeast = new LinkedHashMap<>();
    public Map<String, Float> triggerRelAtMost = new LinkedHashMap<>();

    // Job details
    public String jobName = "Contract";
    public String jobDescription = "";
    public String jobCommReply = "";
    public String jobIntelSuccess = "";
    public String jobIntelFailure = "";
    public String jobIntelExpired = "";
    public String jobForFaction = null;
    public String jobPickOption = null;
    public String jobMemKey;
    public String jobType = "assassination";
    public int jobDeadline = 180;
    public int jobCreditReward = 0;
    public float jobRewardScaling = 0f;
    public float jobReputationReward = 0.05f;
    public Map<String, Integer> jobItemReward = new LinkedHashMap<>();
    public boolean jobShowCaptain = true;
    public boolean jobShowType = true;
    public boolean jobShowArrow = true;
    public String jobShowFleet = "vanilla";
    public String jobShowDistance = "vanillaDistance";
    public String jobDifficultyDescription = "auto";

    // Target captain
    public String targetFirstName = null;
    public String targetLastName = null;
    public String targetGender = null;
    public String targetPortrait = null;
    public String targetRank = null;
    public String targetPost = null;
    public String targetPersonality = null;
    public int targetLevel = 5;
    public int targetEliteSkills = 0;
    public boolean targetIsAI = false;
    public String targetSkillPreference = "ANY";

    // Target fleet
    public String fleetName = null;
    public String fleetFaction = null;
    public String fleetCompositionFaction = null;
    public String fleetFlagshipName = null;
    public List<String> fleetFlagshipVariants = new ArrayList<>();
    public boolean fleetFlagshipRecoverable = true;
    public Map<String, Integer> fleetPresetShips = new LinkedHashMap<>();
    public int fleetMinFP = 0;
    public float fleetScalingMultiplier = 0f;
    public float fleetCompositionQuality = 1f;
    public String fleetBehavior = "GUARDED";
    public boolean fleetTransponder = false;

    // Location
    public List<String> locationEntitiesID = new ArrayList<>();
    public List<String> locationMarketFactions = new ArrayList<>();
    public String locationDistance = null;
    public List<String> locationThemes = new ArrayList<>();
    public List<String> locationThemesBlacklist = new ArrayList<>();
    public List<String> locationEntities = new ArrayList<>();
    public boolean locationPrioritizeUnexplored = false;
    public boolean locationDefaultToAnyEntity = true;

    public boolean isBespokeQuest() {
        return BESPOKE_QUEST_IDS.contains(id);
    }

    public static synchronized void clearCache() {
        CACHE = null;
    }

    public static synchronized Map<String, SKR_BountySpec> getAll() {
        if (CACHE != null) {
            return CACHE;
        }
        Map<String, SKR_BountySpec> map = new LinkedHashMap<>();
        try {
            JSONObject root = Global.getSettings().loadJSON(DATA_PATH, "SEEKER");
            Iterator<?> it = root.keys();
            while (it.hasNext()) {
                String key = String.valueOf(it.next());
                JSONObject obj = root.optJSONObject(key);
                if (obj == null) continue;
                SKR_BountySpec spec = parseSpec(key, obj);
                map.put(key, spec);
            }
        } catch (Exception e) {
            LOG.error("Failed to load " + DATA_PATH, e);
        }
        CACHE = Collections.unmodifiableMap(map);
        return CACHE;
    }

    public static SKR_BountySpec get(String id) {
        return getAll().get(id);
    }

    private static SKR_BountySpec parseSpec(String id, JSONObject o) {
        SKR_BountySpec s = new SKR_BountySpec();
        s.id = id;
        s.existingTargetMemkey = optNonEmpty(o, "existing_target_memkey");

        s.triggerMarketFactionAny = readStringList(o, "trigger_marketFaction_any");
        s.triggerMarketFactionNone = readStringList(o, "trigger_marketFaction_none");
        s.triggerMarketFactionAlliedWith = o.optBoolean("trigger_marketFaction_alliedWith", false);
        s.triggerMarketFactionEnemyWith = o.optBoolean("trigger_marketFaction_enemyWith", false);
        s.triggerMarketMinSize = o.optInt("trigger_market_minSize", 0);
        s.triggerPlayerMinLevel = o.optInt("trigger_player_minLevel", 0);
        s.triggerMinFleetSize = o.optInt("trigger_min_fleet_size", 0);
        s.triggerMinDaysElapsed = o.optInt("trigger_min_days_elapsed", 0);
        s.triggerWeightMult = (float) o.optDouble("trigger_weight_mult", 1.0);
        s.triggerMemKeysAll = readBoolMap(o, "trigger_memKeys_all");
        s.triggerMemKeysAny = readBoolMap(o, "trigger_memKeys_any");
        if (o.has("trigger_memkey_any")) {
            s.triggerMemKeysAny.putAll(readBoolMap(o, "trigger_memkey_any"));
        }
        s.triggerMemKeysNone = readBoolMap(o, "trigger_memKeys_none");
        s.triggerRelAtLeast = readFloatMap(o, "trigger_playerRelationship_atLeast");
        if (o.has("trigger_relationships_atLeast")) {
            s.triggerRelAtLeast.putAll(readFloatMap(o, "trigger_relationships_atLeast"));
        }
        s.triggerRelAtMost = readFloatMap(o, "trigger_playerRelationship_atMost");
        if (o.has("trigger_relationships_atMost")) {
            s.triggerRelAtMost.putAll(readFloatMap(o, "trigger_relationships_atMost"));
        }

        s.jobName = o.optString("job_name", id);
        s.jobDescription = o.optString("job_description", "");
        s.jobCommReply = o.optString("job_comm_reply", "");
        s.jobIntelSuccess = o.optString("job_intel_success", "");
        s.jobIntelFailure = o.optString("job_intel_failure", "");
        s.jobIntelExpired = o.optString("job_intel_expired", "");
        s.jobForFaction = optNonEmpty(o, "job_forFaction");
        s.jobPickOption = optNonEmpty(o, "job_pick_option");
        String customMemKey = optNonEmpty(o, "job_memKey");
        s.jobMemKey = customMemKey != null ? customMemKey : ("$" + id);
        String jt = optNonEmpty(o, "job_type");
        s.jobType = jt != null ? jt.toLowerCase() : "assassination";
        s.jobDeadline = o.optInt("job_deadline", 180);
        s.jobCreditReward = o.optInt("job_credit_reward", 0);
        s.jobRewardScaling = (float) o.optDouble("job_reward_scaling", 0.0);
        if (o.has("job_reputation_reward")) {
            s.jobReputationReward = (float) o.optDouble("job_reputation_reward", 5.0) / 100f;
        } else {
            s.jobReputationReward = 0.05f;
        }
        s.jobItemReward = readIntMap(o, "job_item_reward");
        s.jobShowCaptain = o.optBoolean("job_show_captain", true);
        s.jobShowType = o.optBoolean("job_show_type", true);
        s.jobShowArrow = o.optBoolean("job_show_arrow", true);
        s.jobShowFleet = o.optString("job_show_fleet", "vanilla");
        s.jobShowDistance = o.optString("job_show_distance", "vanillaDistance");
        s.jobDifficultyDescription = o.optString("job_difficultyDescription", "auto");

        s.targetFirstName = optNonEmpty(o, "target_first_name");
        s.targetLastName = optNonEmpty(o, "target_last_name");
        s.targetGender = optNonEmpty(o, "target_gender");
        s.targetPortrait = optNonEmpty(o, "target_portrait");
        s.targetRank = optNonEmpty(o, "target_rank");
        s.targetPost = optNonEmpty(o, "target_post");
        s.targetPersonality = optNonEmpty(o, "target_personality");
        s.targetLevel = o.optInt("target_level", 5);
        s.targetEliteSkills = o.optInt("target_elite_skills", 0);
        s.targetIsAI = o.optBoolean("target_isAI", false);
        s.targetSkillPreference = o.optString("target_skill_preference", "ANY");

        s.fleetName = optNonEmpty(o, "fleet_name");
        s.fleetFaction = optNonEmpty(o, "fleet_faction");
        s.fleetCompositionFaction = optNonEmpty(o, "fleet_composition_faction");
        s.fleetFlagshipName = optNonEmpty(o, "fleet_flagship_name");
        if (o.has("fleet_flagship_variant")) {
            Object fv = o.opt("fleet_flagship_variant");
            if (fv instanceof JSONArray) {
                JSONArray arr = (JSONArray) fv;
                for (int i = 0; i < arr.length(); i++) {
                    String val = arr.optString(i, null);
                    if (val != null && !val.isEmpty()) s.fleetFlagshipVariants.add(val);
                }
            } else if (fv instanceof String && !((String) fv).isEmpty()) {
                s.fleetFlagshipVariants.add((String) fv);
            }
        }
        s.fleetFlagshipRecoverable = o.optBoolean("fleet_flagship_recoverable", true);
        s.fleetPresetShips = readIntMap(o, "fleet_preset_ships");
        s.fleetMinFP = o.optInt("fleet_min_FP", 0);
        s.fleetScalingMultiplier = (float) o.optDouble("fleet_scaling_multiplier", 0.0);
        s.fleetCompositionQuality = (float) o.optDouble("fleet_composition_quality", 1.0);
        s.fleetBehavior = o.optString("fleet_behavior", "GUARDED");
        s.fleetTransponder = o.optBoolean("fleet_transponder", false);

        s.locationEntitiesID = readStringList(o, "location_entitiesID");
        s.locationMarketFactions = readStringList(o, "location_marketFactions");
        s.locationDistance = optNonEmpty(o, "location_distance");
        s.locationThemes = readStringList(o, "location_themes");
        s.locationThemesBlacklist = readStringList(o, "location_themes_blacklist");
        s.locationEntities = readStringList(o, "location_entities");
        s.locationPrioritizeUnexplored = o.optBoolean("location_prioritizeUnexplored", false);
        s.locationDefaultToAnyEntity = o.optBoolean("location_defaultToAnyEntity", true);

        return s;
    }

    private static String optNonEmpty(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        String s = o.optString(key, null);
        return (s != null && !s.trim().isEmpty()) ? s.trim() : null;
    }

    private static List<String> readStringList(JSONObject o, String key) {
        List<String> list = new ArrayList<>();
        JSONArray arr = o.optJSONArray(key);
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String v = arr.optString(i, null);
                if (v != null && !v.isEmpty()) list.add(v);
            }
        }
        return list;
    }

    private static Map<String, Boolean> readBoolMap(JSONObject o, String key) {
        Map<String, Boolean> map = new LinkedHashMap<>();
        JSONObject sub = o.optJSONObject(key);
        if (sub != null) {
            Iterator<?> it = sub.keys();
            while (it.hasNext()) {
                String k = String.valueOf(it.next());
                map.put(k, sub.optBoolean(k, false));
            }
        }
        return map;
    }

    private static Map<String, Float> readFloatMap(JSONObject o, String key) {
        Map<String, Float> map = new LinkedHashMap<>();
        JSONObject sub = o.optJSONObject(key);
        if (sub != null) {
            Iterator<?> it = sub.keys();
            while (it.hasNext()) {
                String k = String.valueOf(it.next());
                map.put(k, (float) sub.optDouble(k, 0.0));
            }
        }
        return map;
    }

    private static Map<String, Integer> readIntMap(JSONObject o, String key) {
        Map<String, Integer> map = new LinkedHashMap<>();
        JSONObject sub = o.optJSONObject(key);
        if (sub != null) {
            Iterator<?> it = sub.keys();
            while (it.hasNext()) {
                String k = String.valueOf(it.next());
                map.put(k, sub.optInt(k, 1));
            }
        }
        return map;
    }
}
