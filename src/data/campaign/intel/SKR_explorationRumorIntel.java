package data.campaign.intel;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.Set;

public class SKR_explorationRumorIntel extends BaseIntelPlugin {

    public enum RumorType {
        TITANIC("The Black Hole Cruise Tragedy", "CIV_titanic", false, null),
        VOULGE("Ghost of the Silver Line", "SKR_voulge", false, null),
        SIEGFRIED("The Gate-Keeper of the Outer Dark", "SKR_siegfried", false, null),
        DAWN("The Ceramic Prototype", "SKR_dawn", false, null),
        ONYX("The Anomaly Beneath NOVA", "SKR_onyx", false, null),
        DEMETER("The Floating Garden of Demeter", "CIV_demeter", false, null),
        GAWON("The Shipyard Secession Prototype", "SKR_gawon", false, null),
        QUICKSILVER("The Apollo Skunkworks Phase Demonstrator", "SKR_quicksilver", false, null),
        SAFEGUARD("Plague Trace: Type-Alpha (Safeguard)", "SKR_keep", true, SKR_plagueDossierIntel.SAFEGUARD),
        RAMPAGE("Plague Trace: Type-Beta (Rampage)", "SKR_rampage", true, SKR_plagueDossierIntel.RAMPAGE),
        WHITE_DWARF("Plague Trace: Type-Gamma (White Dwarf)", "SKR_whiteDwarf", true, SKR_plagueDossierIntel.WHITE_DWARF),
        CATACLYSM("Plague Trace: Type-Delta (Cataclysm)", "SKR_cataclysm", true, SKR_plagueDossierIntel.CATACLYSM);

        private final String defaultTitle;
        private final String shipId;
        private final boolean plagueBoss;
        private final String dossierKey;

        RumorType(String defaultTitle, String shipId, boolean plagueBoss, String dossierKey) {
            this.defaultTitle = defaultTitle;
            this.shipId = shipId;
            this.plagueBoss = plagueBoss;
            this.dossierKey = dossierKey;
        }

        public String getDefaultTitle() {
            return defaultTitle;
        }

        public String getShipId() {
            return shipId;
        }

        public boolean isPlagueBoss() {
            return plagueBoss;
        }

        public String getDossierKey() {
            return dossierKey;
        }
    }

    private final RumorType rumorType;
    private final SectorEntityToken targetEntity;
    private final StarSystemAPI targetSystem;
    private final String narrativeText;
    private boolean completed = false;

    public SKR_explorationRumorIntel(RumorType rumorType, SectorEntityToken targetEntity, StarSystemAPI targetSystem, String narrativeText) {
        this.rumorType = rumorType;
        this.targetEntity = targetEntity;
        this.targetSystem = targetSystem;
        this.narrativeText = narrativeText;
    }

    @Override
    protected void advanceImpl(float amount) {
        if (completed) {
            return;
        }

        // Complete when entity is salvaged, un-derelicted, or destroyed/despawned
        if (targetEntity != null) {
            boolean isFleet = targetEntity instanceof CampaignFleetAPI;
            boolean noLongerSalvageable = !isFleet && !targetEntity.hasTag(Tags.SALVAGEABLE);
            if (!targetEntity.isAlive() || targetEntity.hasTag("salvaged") || targetEntity.hasTag("recovered") || targetEntity.getContainingLocation() == null || noLongerSalvageable) {
                markCompleted();
                return;
            }
        }

        if (rumorType.isPlagueBoss()) {
            if (rumorType.getDossierKey() != null
                    && Global.getSector().getIntelManager().hasIntelOfClass(SKR_plagueDossierIntel.class)
                    && SKR_plagueDossierIntel.get().isUnlocked(rumorType.getDossierKey())) {
                markCompleted();
                return;
            }
            return;
        }

        // Also check if Codex unlocked this ship or player recovered/owns it
        if (Global.getSector().getIntelManager().hasIntelOfClass(SKR_derelictCodexIntel.class)
                && SKR_derelictCodexIntel.get().isUnlocked(rumorType.name())) {
            markCompleted();
            return;
        }

        if (Global.getSector() != null && Global.getSector().getPlayerFleet() != null) {
            for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
                if (member.getHullSpec() != null && member.getHullSpec().getBaseHullId().equals(rumorType.getShipId())) {
                    markCompleted();
                    return;
                }
            }
        }
    }

    private void markCompleted() {
        completed = true;
        sendUpdateIfPlayerHasIntel(IntelInfoPlugin.ListInfoMode.INTEL, false);
        endAfterDelay();
    }

    @Override
    public String getName() {
        if (isEnding() || isEnded()) {
            return rumorType.getDefaultTitle() + (rumorType.isPlagueBoss() ? " - Purged" : " - Explored");
        }
        return rumorType.getDefaultTitle();
    }

    @Override
    public String getIcon() {
        return Global.getSettings().getSpriteName("intel", "fleet_log");
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        if (targetEntity != null && targetEntity.isInCurrentLocation()) {
            return targetEntity;
        }
        if (targetSystem != null) {
            return targetSystem.getCenter();
        }
        return null;
    }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(Tags.INTEL_EXPLORATION);
        tags.add(Tags.INTEL_STORY);
        return tags;
    }

    @Override
    public void createSmallDescription(TooltipMakerAPI info, float width, float height) {
        Color highlight = Misc.getHighlightColor();
        Color gray = Misc.getGrayColor();
        float pad = 10f;

        info.addPara(narrativeText, pad);

        if (targetSystem != null) {
            info.addPara("Reported Location: %s (%s)",
                    pad,
                    highlight,
                    targetSystem.getNameWithLowercaseType(),
                    targetSystem.getStar() != null ? targetSystem.getStar().getName() : "Deep Space");
        }

        if (isEnding() || isEnded()) {
            if (rumorType.isPlagueBoss()) {
                info.addPara("The Plague-Bearer colossus has been neutralized and its telemetry logged in the Plague Threat Dossier.",
                        Misc.getPositiveHighlightColor(), pad);
            } else {
                info.addPara("You have investigated the coordinates and recorded what remained of the vessel.",
                        Misc.getPositiveHighlightColor(), pad);
            }
        } else {
            if (rumorType.isPlagueBoss()) {
                info.addPara("WARNING: Extreme capital-class threat. Prepare a heavy combat fleet before intercepting the neutrino source in this system.",
                        Misc.getNegativeHighlightColor(), pad);
            } else {
                info.addPara("The coordinates are recorded in your fleet log. Travel to the star system to investigate the anomaly.",
                        gray, pad);
            }
        }
    }

    @Override
    public boolean hasSmallDescription() {
        return true;
    }

    @Override
    public boolean isImportant() {
        return true;
    }
}
