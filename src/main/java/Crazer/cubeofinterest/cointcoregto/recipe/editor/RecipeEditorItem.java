package Crazer.cubeofinterest.cointcoregto.recipe.editor;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;

public final class RecipeEditorItem extends Item {
    public static final String EDIT_PERMISSION = "cointcoregto.recipe_editor";

    public RecipeEditorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(
            Level level,
            Player player,
            InteractionHand hand
    ) {
        ItemStack stack = player.getItemInHand(hand);

        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (!canEdit(serverPlayer)) {
                serverPlayer.sendSystemMessage(accessDeniedMessage());
                return InteractionResultHolder.fail(stack);
            }

            openEditor(serverPlayer, RecipeEditorMenu.DEFAULT_RECIPE_TYPE);
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    public static void openCraftingEditor(ServerPlayer player) {
        NetworkHooks.openScreen(
                player,
                new SimpleMenuProvider(
                        (containerId, inventory, ignored) -> new CraftingRecipeEditorMenu(containerId, inventory),
                        Component.literal("Coint Crafting Recipe Editor")
                )
        );
    }

    public static void openEditor(ServerPlayer player, ResourceLocation recipeType) {
        openEditor(player, recipeType == null ? RecipeEditorMenu.DEFAULT_RECIPE_TYPE : recipeType.toString());
    }

    public static void openEditor(ServerPlayer player, String recipeType) {
        String normalizedType = recipeType == null || recipeType.isBlank()
                ? RecipeEditorMenu.DEFAULT_RECIPE_TYPE
                : recipeType.trim();

        NetworkHooks.openScreen(
                player,
                new SimpleMenuProvider(
                        (containerId, inventory, ignored) -> new RecipeEditorMenu(
                                containerId,
                                inventory,
                                normalizedType
                        ),
                        Component.literal("Coint Recipe Editor")
                ),
                buffer -> buffer.writeUtf(normalizedType, 160)
        );
    }

    public static boolean canEdit(ServerPlayer player) {
        if (player.isCreative() || player.hasPermissions(2)) {
            return true;
        }

        return hasLuckPermsPermission(player);
    }

    public static Component accessDeniedMessage() {
        return Component.literal(
                        "Recipe Editor: нужны Creative, OP или LuckPerms permission " + EDIT_PERMISSION
                )
                .withStyle(ChatFormatting.RED);
    }

    private static boolean hasLuckPermsPermission(ServerPlayer player) {
        try {
            Class<?> providerClass = Class.forName("net.luckperms.api.LuckPermsProvider");

            Object luckPerms = providerClass.getMethod("get").invoke(null);
            Object userManager = luckPerms.getClass().getMethod("getUserManager").invoke(luckPerms);
            Object user = userManager.getClass()
                    .getMethod("getUser", UUID.class)
                    .invoke(userManager, player.getUUID());

            if (user == null) {
                return false;
            }

            Object cachedData = user.getClass().getMethod("getCachedData").invoke(user);
            Object permissionData = cachedData.getClass().getMethod("getPermissionData").invoke(cachedData);
            Object result = permissionData.getClass()
                    .getMethod("checkPermission", String.class)
                    .invoke(permissionData, EDIT_PERMISSION);
            Object booleanResult = result.getClass().getMethod("asBoolean").invoke(result);

            return (boolean) booleanResult;
        } catch (Throwable ignored) {
            // LuckPerms is optional. Creative and OP access still work without it.
            return false;
        }
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            @Nullable Level level,
            List<Component> tooltip,
            TooltipFlag flag
    ) {
        tooltip.add(label("recipe_editor.tooltip.description")
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(label("recipe_editor.tooltip.machine")
                .withStyle(ChatFormatting.GREEN));
        tooltip.add(label("recipe_editor.tooltip.crafting")
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(label("recipe_editor.tooltip.assembler")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(label("recipe_editor.tooltip.access", EDIT_PERMISSION)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(label("recipe_editor.tooltip.directory", "config/cointcoregto/gto_recipes/editor/")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(label("recipe_editor.tooltip.crafting_sync")
                .withStyle(ChatFormatting.GREEN));
        tooltip.add(label("recipe_editor.tooltip.restart")
                .withStyle(ChatFormatting.YELLOW));
    }
}
