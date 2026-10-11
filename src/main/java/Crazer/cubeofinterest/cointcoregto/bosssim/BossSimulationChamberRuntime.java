package Crazer.cubeofinterest.cointcoregto.bosssim;

import Crazer.cubeofinterest.cointcoregto.bosssim.gt.BossSimulationChamberMachine;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeDefinition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.handler.RecipeHandlerUnit;
import com.gregtechceu.gtceu.api.recipe.ingredient.ItemIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.utils.GTUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class BossSimulationChamberRuntime {
    private static final ResourceLocation RUNTIME_RECIPE_ID =
            new ResourceLocation(BossSimulationMode.MOD_ID, "boss_simulation_chamber_runtime");

    private static final Map<Object, MachineState> STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<String> REPORTED_ERRORS = ConcurrentHashMap.newKeySet();

    private BossSimulationChamberRuntime() {}

    public static GTRecipeDefinition createCustomRecipe(
            WorkableElectricMultiblockMachine machine,
            RecipeHandlerUnit recipeHandlerUnit
    ) {
        if (machine == null || recipeHandlerUnit == null) return null;

        try {
            long voltage = machine.getOverclockVoltage();
            if (voltage < 1L) {
                clearState(machine);
                return null;
            }

            int hatchTier = machine.getTier();
            if (hatchTier < GTValues.LV) {
                clearState(machine);
                return null;
            }

            BossSimulationSelectorProbe.Selection selection =
                    BossSimulationSelectorProbe.detect(machine, recipeHandlerUnit);
            if (!selection.valid()) {
                clearState(machine);
                return null;
            }

            if (!(machine.getLevel() instanceof ServerLevel physicalLevel)) {
                return null;
            }

            BossSimulationMode mode = selection.mode();
            ServerLevel simulatedLevel = mode.resolve(physicalLevel);
            if (simulatedLevel == null) {
                clearState(machine);
                return null;
            }

            int powerTier = Math.max(0, GTUtil.getFloorTierByVoltage(voltage));
            int lootMultiplier = Math.max(1, hatchTier - GTValues.LV + 1);
            ResourceLocation simulatedDimension = simulatedLevel.dimension().location();
            int duration = Math.max(5, 400 / (powerTier + 1));

            MachineState state = state(machine);
            state.session = new Session(
                    mode,
                    voltage,
                    powerTier,
                    hatchTier,
                    lootMultiplier,
                    simulatedDimension
            );

            return GTRecipeTypes.DUMMY_RECIPES
                    .recipeBuilder(RUNTIME_RECIPE_ID)
                    .notConsumable(selection.selector())
                    .duration(duration)
                    .EUt(voltage)
                    .build();
        } catch (Throwable throwable) {
            reportOnce("createCustomRecipe", throwable);
            clearState(machine);
            return null;
        }
    }

    public static GTRecipe prepareRuntimeRecipe(BossSimulationChamberMachine machine, GTRecipe recipe) {
        if (machine == null || recipe == null) return null;

        try {
            MachineState state = getState(machine);
            Session session = state == null ? null : state.session;
            if (session == null || !session.matches(machine)) {
                return null;
            }

            if (!(machine.getLevel() instanceof ServerLevel physicalLevel)) {
                return null;
            }

            ServerLevel simulatedLevel = session.mode.resolve(physicalLevel);
            if (simulatedLevel == null
                    || !session.dimension.equals(simulatedLevel.dimension().location())) {
                return null;
            }

            float luck = (float) (session.powerTier << 2);
            BlockPos pos = machine.getPos();
            boolean autoSalvage = machine.isAutoSalvage();
            List<ItemStack> outputs = new ArrayList<>(session.lootMultiplier * 2);

            List<ItemStack> generatedOutputs = ApotheosisBossSimulator.simulateMachineBatch(
                    simulatedLevel,
                    luck,
                    pos,
                    session.lootMultiplier
            );

            for (ItemStack generated : generatedOutputs) {
                appendOutput(physicalLevel, generated, autoSalvage, outputs);
            }

            if (outputs.isEmpty()) return null;

            List<Content<ItemIngredient>> recipeOutputs = new ArrayList<>(outputs.size());
            for (ItemStack output : outputs) {
                if (output == null || output.isEmpty()) continue;
                recipeOutputs.add(new Content<>(ItemIngredient.of(output.copy())));
            }
            if (recipeOutputs.isEmpty()) return null;

            recipe.itemOutputs = recipeOutputs;
            return recipe;
        } catch (ApotheosisBossSimulator.NoEligibleBossException noBoss) {
            return null;
        } catch (Throwable throwable) {
            reportOnce("prepareRuntimeRecipe", throwable);
            return null;
        }
    }

    private static void appendOutput(
            ServerLevel level,
            ItemStack generated,
            boolean autoSalvage,
            List<ItemStack> target
    ) {
        if (generated == null || generated.isEmpty()) return;

        if (autoSalvage) {
            // salvageItem already performs the recipe lookup; avoid a second pre-scan.
            List<ItemStack> salvaged = ApotheosisSalvageBridge.salvage(level, generated);
            if (!salvaged.isEmpty()) {
                target.addAll(salvaged);
                return;
            }
        }

        // The generated list is ephemeral; copy only when creating GT recipe content.
        target.add(generated);
    }

    public static void onAutoSalvageChanged(Object machine) {}

    public static void onStructureInvalid(Object machine) {
        if (machine != null) clearState(machine);
    }

    private static MachineState state(Object machine) {
        synchronized (STATES) {
            return STATES.computeIfAbsent(machine, ignored -> new MachineState());
        }
    }

    private static MachineState getState(Object machine) {
        synchronized (STATES) {
            return STATES.get(machine);
        }
    }

    private static void clearState(Object machine) {
        synchronized (STATES) {
            STATES.remove(machine);
        }
    }



    private static void reportOnce(String stage, Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String key = stage + ":" + root.getClass().getName() + ":" + String.valueOf(root.getMessage());
        if (REPORTED_ERRORS.add(key)) {
            System.err.println("[CointCoreGTO] Boss Simulation Chamber error at " + stage
                    + ": " + root.getClass().getSimpleName() + ": " + root.getMessage());
        }
    }

    private static final class MachineState {
        private Session session;
    }

    private record Session(
            BossSimulationMode mode,
            long voltage,
            int powerTier,
            int hatchTier,
            int lootMultiplier,
            ResourceLocation dimension
    ) {
        private boolean matches(WorkableElectricMultiblockMachine machine) {
            if (machine == null) return false;
            long currentVoltage = machine.getOverclockVoltage();
            int currentHatchTier = machine.getTier();
            int currentPowerTier = Math.max(0, GTUtil.getFloorTierByVoltage(currentVoltage));
            return currentVoltage == voltage
                    && currentPowerTier == powerTier
                    && currentHatchTier == hatchTier
                    && Math.max(1, currentHatchTier - GTValues.LV + 1) == lootMultiplier;
        }
    }
}
