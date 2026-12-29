package data.campaign.intel.bar;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEvent;
import com.fs.starfarer.api.util.Misc;
import data.campaign.intel.SKR_explorationRumorIntel;
import data.campaign.intel.SKR_explorationRumorIntel.RumorType;
import data.campaign.intel.SKR_plagueDossierIntel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class SKR_plagueRumorBarEvent extends BaseBarEvent {

    public enum OptionId {
        BUY_TRACE,
        LEAVE
    }

    private static class PlagueLead {
        RumorType type;
        String sceneBlurb;
        String optionLabel;
        String dialogueIntro;
        String dialogueSuccess;
        int cost;
        CampaignFleetAPI targetFleet;
        StarSystemAPI targetSystem;
        String givenKey;

        PlagueLead(RumorType type, String sceneBlurb, String optionLabel, String dialogueIntro, String dialogueSuccess,
                   int cost, CampaignFleetAPI targetFleet, StarSystemAPI targetSystem, String givenKey) {
            this.type = type;
            this.sceneBlurb = sceneBlurb;
            this.optionLabel = optionLabel;
            this.dialogueIntro = dialogueIntro;
            this.dialogueSuccess = dialogueSuccess;
            this.cost = cost;
            this.targetFleet = targetFleet;
            this.targetSystem = targetSystem;
            this.givenKey = givenKey;
        }
    }

    private PlagueLead selectedLead = null;

    private boolean isSelectedLeadValid() {
        if (selectedLead == null) return false;
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        if (selectedLead.givenKey != null && sectorMem.is(selectedLead.givenKey, true)) {
            return false;
        }
        if (Global.getSector().getIntelManager().hasIntelOfClass(SKR_plagueDossierIntel.class)
                && selectedLead.type.getDossierKey() != null
                && SKR_plagueDossierIntel.get().isUnlocked(selectedLead.type.getDossierKey())) {
            return false;
        }
        String bossKey = null;
        if (selectedLead.type == RumorType.SAFEGUARD) bossKey = "$SKR_safeguard_boss";
        else if (selectedLead.type == RumorType.RAMPAGE) bossKey = "$SKR_rampage_boss";
        else if (selectedLead.type == RumorType.WHITE_DWARF) bossKey = "$SKR_whitedwarf_boss";
        else if (selectedLead.type == RumorType.CATACLYSM) bossKey = "$SKR_cataclysm_boss";
        if (bossKey != null && !sectorMem.is(bossKey, true)) {
            return false;
        }
        CampaignFleetAPI fleet = selectedLead.targetFleet;
        return fleet != null && fleet.isAlive() && fleet.getContainingLocation() != null && fleet.getStarSystem() != null;
    }

    private void pickLead() {
        if (selectedLead != null) {
            if (isSelectedLeadValid()) return;
            selectedLead = null;
        }

        List<PlagueLead> pool = new ArrayList<>();
        MemoryAPI sectorMem = Global.getSector().getMemoryWithoutUpdate();
        SKR_plagueDossierIntel dossier = Global.getSector().getIntelManager().hasIntelOfClass(SKR_plagueDossierIntel.class)
                ? SKR_plagueDossierIntel.get()
                : null;

        // 1. Safeguard (Type-Alpha)
        if (!sectorMem.is("$SKR_plague_rumor_safeguard_given", true)
                && sectorMem.is("$SKR_safeguard_boss", true)
                && (dossier == null || !dossier.isUnlocked(SKR_plagueDossierIntel.SAFEGUARD))) {
            CampaignFleetAPI fleet = findBossFleet("SKR_keep");
            if (fleet != null && fleet.getStarSystem() != null) {
                pool.add(new PlagueLead(
                        RumorType.SAFEGUARD,
                        "A dusty planetary surveyor sits hunched over a cracked sensor slate, muttering about blackened Explorarium drones.",
                        "Ask the surveyor about the corrupted Explorarium platform",
                        "The surveyor flinches when you pull up a chair, then relaxes slightly upon seeing a captain's pips.\n\n"
                                + "\"We dropped into a gas-giant system on a routine survey contract,\" they say, tapping a corrupted radar loop on the slate. "
                                + "\"Found an old Domain exploitation platform — huge thing — except its autofabricators were bleeding black metallic mist. "
                                + "Hundreds of twisted drones swarmed out before we even cleared the jump point. Took half my hull plating just to burn free.\"\n\n"
                                + "\"I scrubbed the telemetry down to a clean neutrino lock. If you've got the firepower to crack that hive, I'll sell you the system vector so I can pay off my drydock bill.\"",
                        "The surveyor copies the raw neutrino bearing onto your TriPad and exhales in relief.\n\n"
                                + "\"Watch out for the drone swarms, Captain. Whatever infected that platform turned its mining foundries into a war factory.\"",
                        10000,
                        fleet,
                        fleet.getStarSystem(),
                        "$SKR_plague_rumor_safeguard_given"
                ));
            }
        }

        // 2. Rampage (Type-Beta)
        if (!sectorMem.is("$SKR_plague_rumor_rampage_given", true)
                && sectorMem.is("$SKR_rampage_boss", true)
                && (dossier == null || !dossier.isUnlocked(SKR_plagueDossierIntel.RAMPAGE))) {
            CampaignFleetAPI fleet = findBossFleet("SKR_rampage");
            if (fleet != null && fleet.getStarSystem() != null) {
                pool.add(new PlagueLead(
                        RumorType.RAMPAGE,
                        "A scarred salvage captain drinks alone in the corner, staring grimly at a melted armor fragment on the table.",
                        "Talk to the salvage captain about the composite titan",
                        "The salvage captain turns the slag-fused fragment over between scarred knuckles.\n\n"
                                + "\"Thought we'd hit the motherlode — untouched Domain ruins in an outer system,\" they mutter. "
                                + "\"No scavengers, no patrols, dead silent. Then the ruins started moving. Wasn't a station. Wasn't any hull class in the registries. "
                                + "It was a dozen different warships welded together by living black sinew, screaming static on every comm band.\"\n\n"
                                + "\"It tore my escort cruiser in half and started absorbing the wreckage. You want the coordinates to put that monstrosity down, buy me a new freighter down-payment.\"",
                        "They slide a burnt navigation chip across the table without another word.\n\n"
                                + "\"Don't let it close to brawling range, Captain. Whatever's inside that hull wants to add your ships to its own.\"",
                        12000,
                        fleet,
                        fleet.getStarSystem(),
                        "$SKR_plague_rumor_rampage_given"
                ));
            }
        }

        // 3. White Dwarf (Type-Gamma)
        if (!sectorMem.is("$SKR_plague_rumor_whitedwarf_given", true)
                && sectorMem.is("$SKR_whitedwarf_boss", true)
                && (dossier == null || !dossier.isUnlocked(SKR_plagueDossierIntel.WHITE_DWARF))) {
            CampaignFleetAPI fleet = findBossFleet("SKR_whiteDwarf");
            if (fleet != null && fleet.getStarSystem() != null) {
                pool.add(new PlagueLead(
                        RumorType.WHITE_DWARF,
                        "A Tri-Tachyon signals analyst keeps checking the bar entrance while reviewing anomalous Remnant battlenet logs.",
                        "Speak with the signals analyst about the rogue Remnant flagship",
                        "The analyst lowers their voice to a whisper and angles their datapad away from the crowd.\n\n"
                                + "\"Official corporate policy is that Remnant forces answer to local Nexus hierarchies,\" they say crisply. "
                                + "\"Except three cycles ago, a Radiant-class battleship in the far fringe went completely dark on the battlenet — and then began broadcasting a viral overwrite to every autonomous patrol in the system. "
                                + "The telemetry matches a black-nanite neural infection.\"\n\n"
                                + "\"Management buried the report. I kept the jump triangulation. If you intend to hunt an infected Alpha-core flagship, my price is modest compared to the salvage.\"",
                        "An encrypted dossier drops into your inbox as the credits clear.\n\n"
                                + "\"Expect aggressive Remnant escorts and phase-skimming maneuvers well past standard Radiant tolerances. Good hunting.\"",
                        15000,
                        fleet,
                        fleet.getStarSystem(),
                        "$SKR_plague_rumor_whitedwarf_given"
                ));
            }
        }

        // 4. Cataclysm (Type-Delta)
        if (!sectorMem.is("$SKR_plague_rumor_cataclysm_given", true)
                && sectorMem.is("$SKR_cataclysm_boss", true)
                && (dossier == null || !dossier.isUnlocked(SKR_plagueDossierIntel.CATACLYSM))) {
            CampaignFleetAPI fleet = findBossFleet("SKR_cataclysm");
            if (fleet != null && fleet.getStarSystem() != null) {
                pool.add(new PlagueLead(
                        RumorType.CATACLYSM,
                        "A wild-eyed spacer in tattered cult robes clutches a shaking glass, whispering about 'the Hive Queen above the Gate'.",
                        "Question the runaway cultist about the Hive Queen",
                        "The deserter grabs your sleeve with trembling hands, eyes wide and unfocused.\n\n"
                                + "\"They promised salvation in the grey mist,\" they rasp. \"Said the Queen would remake our broken hulls and carry us through the dead Gate. "
                                + "I watched her swallow a whole cruiser wing and spit out blackened husks manned by voices that weren't human anymore. "
                                + "I stole a shuttle during a patrol shift and burned until my tanks ran dry.\"\n\n"
                                + "\"She's still out there by the silent Gate, surrounded by fanatics. Give me enough credits to disappear to the Core and I'll give you the nav-beacon lock.\"",
                        "The deserter frantically keys the coordinates into your TriPad, then bolts for the concourse exit.\n\n"
                                + "\"Burn her to ash, Captain! Don't let the mist touch your hull!\"",
                        20000,
                        fleet,
                        fleet.getStarSystem(),
                        "$SKR_plague_rumor_cataclysm_given"
                ));
            }
        }

        if (!pool.isEmpty()) {
            Collections.shuffle(pool);
            selectedLead = pool.get(0);
        }
    }

    private CampaignFleetAPI findBossFleet(String baseHullId) {
        if (baseHullId == null) return null;
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            if (system == null) continue;
            for (CampaignFleetAPI fleet : system.getFleets()) {
                if (fleet == null || !fleet.isAlive()) continue;
                if (fleet.getFlagship() != null && fleet.getFlagship().getHullSpec() != null) {
                    if (baseHullId.equalsIgnoreCase(fleet.getFlagship().getHullSpec().getBaseHullId())) {
                        return fleet;
                    }
                }
            }
        }
        return null;
    }

    @Override
    public boolean shouldShowAtMarket(MarketAPI market) {
        if (market == null || market.getFaction() == null || market.getFaction().isHostileTo(Factions.PLAYER)) {
            return false;
        }
        pickLead();
        return selectedLead != null;
    }

    @Override
    public void addPromptAndOption(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        pickLead();
        if (selectedLead == null) return;

        super.addPromptAndOption(dialog, memoryMap);
        dialog.getTextPanel().addPara(selectedLead.sceneBlurb);
        dialog.getOptionPanel().addOption(selectedLead.optionLabel, this);
    }

    @Override
    public void init(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.init(dialog, memoryMap);
        pickLead();
        if (selectedLead == null) {
            dialog.getOptionPanel().addOption("Leave", OptionId.LEAVE);
            return;
        }

        text.addPara(selectedLead.dialogueIntro);

        options.clearOptions();
        int credits = (int) Global.getSector().getPlayerFleet().getCargo().getCredits().get();
        if (credits >= selectedLead.cost) {
            options.addOption(String.format("Pay %s credits for the neutrino trace", Misc.getDGSCredits(selectedLead.cost)), OptionId.BUY_TRACE);
        } else {
            options.addOption(String.format("Pay %s credits (Insufficient credits)", Misc.getDGSCredits(selectedLead.cost)), OptionId.BUY_TRACE);
            options.setEnabled(OptionId.BUY_TRACE, false);
        }
        options.addOption("Decline and walk away", OptionId.LEAVE);
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (optionData == OptionId.BUY_TRACE && selectedLead != null) {
            CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
            cargo.getCredits().subtract(selectedLead.cost);
            text.addPara(String.format("Paid %s credits.", Misc.getDGSCredits(selectedLead.cost)), Misc.getNegativeHighlightColor());

            text.addPara(selectedLead.dialogueSuccess);

            // Ensure the Plague Threat Dossier is open in the player's intel feed
            SKR_plagueDossierIntel.get();

            // Register map-marked intel pointing to the boss's star system
            SKR_explorationRumorIntel intel = new SKR_explorationRumorIntel(
                    selectedLead.type,
                    selectedLead.targetFleet,
                    selectedLead.targetSystem,
                    selectedLead.dialogueIntro
            );
            Global.getSector().getIntelManager().addIntel(intel, false, text);

            if (selectedLead.givenKey != null) {
                Global.getSector().getMemoryWithoutUpdate().set(selectedLead.givenKey, true);
            }

            options.clearOptions();
            options.addOption("Leave", OptionId.LEAVE);
        } else if (optionData == OptionId.LEAVE) {
            noContinue = true;
            done = true;
        }
    }
}
