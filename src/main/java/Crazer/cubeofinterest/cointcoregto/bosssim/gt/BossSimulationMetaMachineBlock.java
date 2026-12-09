package Crazer.cubeofinterest.cointcoregto.bosssim.gt;

import com.gregtechceu.gtceu.api.block.MetaMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class BossSimulationMetaMachineBlock extends MetaMachineBlock {
    public static final String DESCRIPTION_ID = "block.cointcoregto.boss_simulation_chamber";

    public BossSimulationMetaMachineBlock(
            BlockBehaviour.Properties properties,
            MultiblockMachineDefinition definition
    ) {
        super(properties, definition);
    }

    @Override
    public String getDescriptionId() {
        return DESCRIPTION_ID;
    }
}
