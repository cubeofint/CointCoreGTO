package Crazer.cubeofinterest.cointcoregto.recipe;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLModContainer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.lang.reflect.Field;
import java.util.Optional;
import java.util.function.Consumer;













public final class GtoEarlyRecipeBootstrap {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:GtoEarlyRecipeBootstrap");
    private static boolean busHookInstallAttempted;
    private static boolean gtoCommonSetupSeen;
    private static boolean buildCallbackInstalled;
    private static boolean customRecipesLoadAttempted;

    private GtoEarlyRecipeBootstrap() {
    }

    





    public static synchronized void installGtoCorePreCommonSetupHook() {
        if (busHookInstallAttempted) {
            return;
        }
        busHookInstallAttempted = true;

        try {
            Optional<? extends ModContainer> optionalContainer =
                    ModList.get().getModContainerById("gtocore");

            if (optionalContainer.isEmpty()) {
                return;
            }

            ModContainer container = optionalContainer.get();
            if (!(container instanceof FMLModContainer fmlContainer)) {
                return;
            }

            // GT rebuilds the maps at HIGHEST and initializes search at NORMAL.
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, GtoCustomRecipeLoader::beforeServerStart);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, GtoCustomRecipeLoader::verifyAssemblerIndex);
            MinecraftForge.EVENT_BUS.addListener(GtoCustomRecipeLoader::removeAssemblerFallbacks);
            MinecraftForge.EVENT_BUS.addListener(GtoCustomRecipeLoader::registerIndexCheck);
            IEventBus gtoCoreModBus = fmlContainer.getEventBus();
            gtoCoreModBus.addListener(
                    EventPriority.HIGHEST,
                    GtoEarlyRecipeBootstrap::beforeGtoCoreCommonSetup
            );

        } catch (Throwable throwable) {
            LOGGER.warn("Could not attach the GTO recipe setup listener", throwable);
        }
    }

    private static synchronized void beforeGtoCoreCommonSetup(FMLCommonSetupEvent event) {
        if (gtoCommonSetupSeen) {
            return;
        }
        gtoCommonSetupSeen = true;

        try {
            installAssemblerBuildCallbackByField();
            buildCallbackInstalled = true;
        } catch (Throwable throwable) {
            LOGGER.warn("Could not attach the GT assembler recipe callback", throwable);
        }
    }

    @SuppressWarnings("unchecked")
    private static void installAssemblerBuildCallbackByField() throws Exception {
        ClassLoader loader = GtoEarlyRecipeBootstrap.class.getClassLoader();

        Class<?> gtRecipeTypesClass = Class.forName(
                "com.gregtechceu.gtceu.common.data.GTRecipeTypes",
                true,
                loader
        );

        Field assemblerField = gtRecipeTypesClass.getField("ASSEMBLER_RECIPES");
        Object assemblerRecipeType = assemblerField.get(null);
        if (assemblerRecipeType == null) {
            throw new IllegalStateException("GTRecipeTypes.ASSEMBLER_RECIPES is null");
        }

        Class<?> gtRecipeTypeClass = Class.forName(
                "com.gregtechceu.gtceu.api.recipe.GTRecipeType",
                false,
                loader
        );

        Field recipeBuilderField = gtRecipeTypeClass.getDeclaredField("recipeBuilder");
        recipeBuilderField.setAccessible(true);

        Object templateBuilder = recipeBuilderField.get(assemblerRecipeType);
        if (templateBuilder == null) {
            throw new IllegalStateException("Assembler recipeBuilder template is null");
        }

        // GTCEu moved GTRecipeBuilder from
        // com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder (1.8.0) to
        // com.gregtechceu.gtceu.api.recipe.GTRecipeBuilder (26.x), and onSave became protected.
        // Resolve the field from the actual runtime builder class instead of hard-coding either API.
        Field onSaveField = findField(templateBuilder.getClass(), "onSave");
        if (onSaveField == null) {
            throw new NoSuchFieldException(templateBuilder.getClass().getName() + ".onSave");
        }
        onSaveField.setAccessible(true);
        Object previousOnSaveObject = onSaveField.get(templateBuilder);

        final Consumer<Object> previousOnSave;
        if (previousOnSaveObject == null) {
            previousOnSave = null;
        } else if (previousOnSaveObject instanceof Consumer<?>) {
            previousOnSave = (Consumer<Object>) previousOnSaveObject;
        } else {
            throw new IllegalStateException(
                    "Existing assembler onSave is not a Consumer: " + previousOnSaveObject.getClass().getName()
            );
        }

        Consumer<Object> chainedCallback = triggerBuilder -> {
            
            if (previousOnSave != null) {
                previousOnSave.accept(triggerBuilder);
            }

            loadOnce();
        };

        onSaveField.set(templateBuilder, chainedCallback);

        if (onSaveField.get(templateBuilder) == null) {
            throw new IllegalStateException("Assembler template onSave remained null after callback installation");
        }
    }

    static synchronized void loadOnce() {
        if (customRecipesLoadAttempted) return;
        customRecipesLoadAttempted = true;

        try {
            CraftingRecipeLoader.loadIntoGTRecipeMap();
        } catch (Throwable throwable) {
            LOGGER.warn("Failed to load custom crafting recipes into GT", throwable);
        }
        try {
            GtoCustomRecipeLoader.LoadResult result = GtoCustomRecipeLoader.loadAndRegisterAll();
            if (result.files() > 0) {
                LOGGER.info("Custom GT/GTO recipes: {} registered, {} disabled, {} failed in {} files",
                        result.loaded(), result.skipped(), result.failed(), result.files());
            }
        } catch (Throwable throwable) {
            LOGGER.warn("Failed to load custom GT/GTO recipes", throwable);
        }
    }

    public static synchronized boolean isBuildCallbackInstalled() {
        return buildCallbackInstalled;
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
