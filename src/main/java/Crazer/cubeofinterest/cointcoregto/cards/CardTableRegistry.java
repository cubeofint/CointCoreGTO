package Crazer.cubeofinterest.cointcoregto.cards;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class CardTableRegistry {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, CointCoreGTO.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CointCoreGTO.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CointCoreGTO.MODID);

    public static final RegistryObject<Block> TABLE = BLOCKS.register("card_table", TableBlock::new);
    public static final RegistryObject<BlockEntityType<TileCardTable>> TABLE_ENTITY = ENTITIES.register("card_table",
            () -> BlockEntityType.Builder.of(TileCardTable::new, TABLE.get()).build(null));

    static {
        ITEMS.register("card_table", () -> new BlockItem(TABLE.get(), new Item.Properties()));
    }

    private CardTableRegistry() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
    }

    private static final class TableBlock extends BaseEntityBlock {
        TableBlock() {
            super(BlockBehaviour.Properties.of().strength(2F, 5F).sound(SoundType.WOOD));
        }

        @Override
        public RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new TileCardTable(pos, state);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer) CardTables.use(serverPlayer, pos.getX(), pos.getY(), pos.getZ());
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void onRemove(BlockState old, Level level, BlockPos pos, BlockState replacement, boolean moving) {
            if (!level.isClientSide && !old.is(replacement.getBlock()))
                CardTables.removed(level.dimension().location(), pos.getX(), pos.getY(), pos.getZ());
            super.onRemove(old, level, pos, replacement, moving);
        }
    }
}
