package data.campaign.intel.bar;

import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEventCreator;

public class SKR_BountyBoardBarEventCreator extends BaseBarEventCreator {

    @Override
    public PortsideBarEvent createBarEvent() {
        return new SKR_BountyBoardBarEvent();
    }

    @Override
    public float getBarEventAcceptedTimeoutDuration() {
        return 1f;
    }

    @Override
    public float getBarEventFrequencyWeight() {
        return 25f;
    }

    @Override
    public boolean isPriority() {
        return true;
    }
}
