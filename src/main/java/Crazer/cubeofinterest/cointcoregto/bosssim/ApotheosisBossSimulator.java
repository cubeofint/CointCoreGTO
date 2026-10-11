package Crazer.cubeofinterest.cointcoregto.bosssim;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.util.random.WeightedRandom;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class ApotheosisBossSimulator {
    private static final String APOTHEOSIS_MOD_ID = "apotheosis";

    private static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();
    private static final ConcurrentMap<Class<?>, Method> CREATE_BOSS_METHODS = new ConcurrentHashMap<>();

    private static volatile Bridge cachedBridge;

    private ApotheosisBossSimulator() {}

    public record SimulationResult(
            ResourceLocation bossDefinition,
            ResourceLocation entityType,
            String rarity,
            List<ItemStack> outputs
    ) {
        public SimulationResult {
            outputs = outputs == null ? List.of() : List.copyOf(outputs);
        }
    }

    public static boolean isAvailable() {
        return ModList.get().isLoaded(APOTHEOSIS_MOD_ID);
    }

    public static SimulationResult simulate(ServerLevel simulatedLevel, ServerPlayer contextPlayer, BlockPos pos)
            throws ReflectiveOperationException {
        if (contextPlayer == null) {
            throw new IllegalArgumentException("contextPlayer cannot be null");
        }

        Bridge bridge = bridgeChecked(simulatedLevel);
        float luck = contextPlayer.getLuck();
        Object dimensionPredicate = bridge.dimensionMatches.invoke(null, simulatedLevel);
        Object stagePredicate = bridge.stageMatches.invoke(null, contextPlayer);

        Object predicates = predicateArray(new Object[]{dimensionPredicate, stagePredicate});
        return simulateInternal(
                bridge,
                simulatedLevel,
                pos,
                contextPlayer.getRandom(),
                luck,
                predicates
        );
    }

    public static SimulationResult simulateMachine(ServerLevel simulatedLevel, float luck, BlockPos pos)
            throws ReflectiveOperationException {
        Bridge bridge = bridgeChecked(simulatedLevel);
        Object dimensionPredicate = bridge.dimensionMatches.invoke(null, simulatedLevel);

        Object predicates = predicateArray(new Object[]{dimensionPredicate});
        return simulateInternal(
                bridge,
                simulatedLevel,
                pos,
                simulatedLevel.getRandom(),
                luck,
                predicates
        );
    }

    public static List<ItemStack> simulateMachineBatch(
            ServerLevel simulatedLevel,
            float luck,
            BlockPos pos,
            int rolls
    ) throws ReflectiveOperationException {
        if (rolls <= 0) {
            return List.of();
        }

        Bridge bridge = bridgeChecked(simulatedLevel);
        Object dimensionPredicate = bridge.dimensionMatches.invoke(null, simulatedLevel);
        Object predicates = predicateArray(new Object[]{dimensionPredicate});
        RandomSource random = simulatedLevel.getRandom();
        List<ItemStack> outputs = new ArrayList<>(rolls * 2);

        for (int roll = 0; roll < rolls; roll++) {
            appendMachineRoll(bridge, simulatedLevel, pos, random, luck, predicates, outputs);
        }
        return outputs;
    }

    private static SimulationResult simulateInternal(
            Bridge bridge,
            ServerLevel simulatedLevel,
            BlockPos pos,
            RandomSource random,
            float luck,
            Object predicates
    ) throws ReflectiveOperationException {
        Object bossDefinition = selectBoss(bridge, simulatedLevel, random, luck, predicates);
        Mob root = createBoss(bossDefinition, simulatedLevel, pos, random, luck);
        if (root == null) {
            throw new IllegalStateException("Apotheosis returned null from ApothBoss#createBoss");
        }

        try {
            Mob actualBoss = root.getSelfAndPassengers()
                    .filter(Mob.class::isInstance)
                    .map(Mob.class::cast)
                    .filter(entity -> entity.getPersistentData().getBoolean("apoth.boss"))
                    .findFirst()
                    .orElse(root);

            ItemStack guaranteedAffix = findGuaranteedAffixItem(actualBoss);
            if (guaranteedAffix.isEmpty()) {
                throw new IllegalStateException(
                        "Virtual Apotheosis boss was generated without an apoth_boss equipment item"
                );
            }

            List<ItemStack> outputs = new ArrayList<>(2);
            outputs.add(guaranteedAffix.copy());

            if (actualBoss instanceof Monster) {
                ItemStack gem = bridge.rollBossGem(random, simulatedLevel, luck, predicates);
                if (!gem.isEmpty()) {
                    outputs.add(gem.copy());
                }
            }

            ResourceLocation bossKey = bridge.getBossKey(bossDefinition);
            ResourceLocation entityType = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                    .getKey(actualBoss.getType());
            String rarity = actualBoss.getPersistentData().getString("apoth.rarity");

            return new SimulationResult(bossKey, entityType, rarity, outputs);
        } finally {

            root.getSelfAndPassengers().forEach(Entity::discard);
        }
    }

    private static void appendMachineRoll(
            Bridge bridge,
            ServerLevel simulatedLevel,
            BlockPos pos,
            RandomSource random,
            float luck,
            Object predicates,
            List<ItemStack> outputs
    ) throws ReflectiveOperationException {
        Object bossDefinition = selectBoss(bridge, simulatedLevel, random, luck, predicates);

        FastDirectLootBridge direct = bridge.directLoot;
        if (direct != null) {
            try {
                if (direct.canSimulate(bossDefinition)) {
                    ItemStack guaranteedAffix = direct.generateBossItem(bossDefinition, random, luck);
                    if (guaranteedAffix.isEmpty()) {
                        throw new IllegalStateException(
                                "Direct Apotheosis boss simulation generated no affix item"
                        );
                    }

                    ItemStack gem = ItemStack.EMPTY;
                    if (direct.isMonsterBoss(bossDefinition)) {
                        gem = bridge.rollBossGem(random, simulatedLevel, luck, predicates);
                    }

                    outputs.add(guaranteedAffix);
                    if (!gem.isEmpty()) {
                        outputs.add(gem.copy());
                    }
                    return;
                }
            } catch (VirtualMachineError | ThreadDeath fatal) {
                throw fatal;
            } catch (Throwable directFailure) {
                // A custom datapack boss may rely on entity/NBT behavior that the fast path cannot reproduce.
                // Cache that definition as unsupported and transparently use the proven entity path from then on.
                direct.markUnsupported(bossDefinition);
            }
        }

        appendLegacyMachineRoll(
                bridge, simulatedLevel, pos, random, luck, predicates, outputs, bossDefinition
        );
    }

    private static void appendLegacyMachineRoll(
            Bridge bridge,
            ServerLevel simulatedLevel,
            BlockPos pos,
            RandomSource random,
            float luck,
            Object predicates,
            List<ItemStack> outputs,
            Object bossDefinition
    ) throws ReflectiveOperationException {
        Mob root = createBoss(bossDefinition, simulatedLevel, pos, random, luck);

        try {
            Mob actualBoss = root.getSelfAndPassengers()
                    .filter(Mob.class::isInstance)
                    .map(Mob.class::cast)
                    .filter(entity -> entity.getPersistentData().getBoolean("apoth.boss"))
                    .findFirst()
                    .orElse(root);

            ItemStack guaranteedAffix = findGuaranteedAffixItem(actualBoss);
            if (guaranteedAffix.isEmpty()) {
                throw new IllegalStateException(
                        "Virtual Apotheosis boss was generated without an apoth_boss equipment item"
                );
            }
            outputs.add(guaranteedAffix.copy());

            if (actualBoss instanceof Monster) {
                ItemStack gem = bridge.rollBossGem(random, simulatedLevel, luck, predicates);
                if (!gem.isEmpty()) {
                    outputs.add(gem.copy());
                }
            }
        } finally {
            root.getSelfAndPassengers().forEach(Entity::discard);
        }
    }

    private static Object selectBoss(
            Bridge bridge,
            ServerLevel simulatedLevel,
            RandomSource random,
            float luck,
            Object predicates
    ) throws ReflectiveOperationException {
        Object bossDefinition = bridge.getRandomBoss.invoke(
                bridge.bossRegistry,
                new Object[]{random, luck, predicates}
        );

        if (bossDefinition == null) {
            throw new NoEligibleBossException(
                    "Apotheosis has no eligible boss definitions for dimension "
                            + simulatedLevel.dimension().location()
            );
        }
        return bossDefinition;
    }

    private static Mob createBoss(
            Object bossDefinition,
            ServerLevel simulatedLevel,
            BlockPos pos,
            RandomSource random,
            float luck
    ) throws ReflectiveOperationException {
        Method createBoss = getCreateBossMethod(bossDefinition.getClass());
        Mob root = (Mob) createBoss.invoke(bossDefinition, simulatedLevel, pos, random, luck);
        if (root == null) {
            throw new IllegalStateException("Apotheosis returned null from ApothBoss#createBoss");
        }
        return root;
    }

    private static Bridge bridgeChecked(ServerLevel simulatedLevel) throws ReflectiveOperationException {
        if (simulatedLevel == null) {
            throw new IllegalArgumentException("simulatedLevel cannot be null");
        }
        if (!isAvailable()) {
            throw new IllegalStateException("Apotheosis is not loaded");
        }
        return bridge();
    }

    private static Object predicateArray(Object[] predicates) {
        Object array = Array.newInstance(Predicate.class, predicates.length);
        for (int i = 0; i < predicates.length; i++) {
            Array.set(array, i, predicates[i]);
        }
        return array;
    }

    private static ItemStack findGuaranteedAffixItem(Mob boss) {
        for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
            ItemStack stack = boss.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.hasTag() && stack.getTag().getBoolean("apoth_boss")) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static Method getCreateBossMethod(Class<?> bossClass) {
        return CREATE_BOSS_METHODS.computeIfAbsent(bossClass, ApotheosisBossSimulator::findCreateBossMethod);
    }

    private static Method findCreateBossMethod(Class<?> bossClass) {
        for (Method method : bossClass.getMethods()) {
            if (!method.getName().equals("createBoss") || method.getParameterCount() != 4) {
                continue;
            }
            Class<?>[] params = method.getParameterTypes();
            if (BlockPos.class.isAssignableFrom(params[1])
                    && RandomSource.class.isAssignableFrom(params[2])
                    && (params[3] == float.class || params[3] == Float.class)) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException(
                "Unable to locate Apotheosis ApothBoss#createBoss(level,pos,random,luck)"
        );
    }

    private static Bridge bridge() throws ReflectiveOperationException {
        Bridge local = cachedBridge;
        if (local != null) return local;

        synchronized (ApotheosisBossSimulator.class) {
            local = cachedBridge;
            if (local == null) {
                local = new Bridge();
                cachedBridge = local;
            }
        }
        return local;
    }

    public static final class NoEligibleBossException extends IllegalStateException {
        public NoEligibleBossException(String message) {
            super(message);
        }
    }

    private static final class Bridge {
        private final Object bossRegistry;
        private final Method getRandomBoss;
        private final Method getBossKey;
        private final Method dimensionMatches;
        private final Method stageMatches;

        private final Field gemDropChance;
        private final Field gemBossBonus;
        private final Method createRandomGemStack;
        private final FastDirectLootBridge directLoot;

        private Bridge() throws ReflectiveOperationException {
            Class<?> bossRegistryClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.boss.BossRegistry"
            );
            this.bossRegistry = readStaticField(bossRegistryClass, "INSTANCE");
            this.getRandomBoss = findRandomItemMethod(bossRegistryClass);
            this.getBossKey = findOptionalMethod(bossRegistryClass, "getKey", 1);

            Class<?> dimensionalClass = Class.forName(
                    "dev.shadowsoffire.placebo.reload.WeightedDynamicRegistry$IDimensional"
            );
            this.dimensionMatches = findStaticMethod(dimensionalClass, "matches", 1);

            Class<?> stagedClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.compat.GameStagesCompat$IStaged"
            );
            this.stageMatches = findStaticMethod(stagedClass, "matches", 1);

            Class<?> adventureConfigClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.AdventureConfig"
            );
            this.gemDropChance = findField(adventureConfigClass, "gemDropChance");
            this.gemBossBonus = findField(adventureConfigClass, "gemBossBonus");

            Class<?> gemRegistryClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.socket.gem.GemRegistry"
            );
            this.createRandomGemStack = findGemFactoryMethod(gemRegistryClass);

            FastDirectLootBridge direct = null;
            try {
                direct = new FastDirectLootBridge();
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep the legacy entity path available if Apotheosis internals differ in another pack/version.
            }
            this.directLoot = direct;
        }

        private ResourceLocation getBossKey(Object bossDefinition) {
            if (getBossKey == null) return null;
            try {
                Object key = getBossKey.invoke(bossRegistry, bossDefinition);
                return key instanceof ResourceLocation id ? id : null;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        private ItemStack rollBossGem(
                RandomSource random,
                ServerLevel level,
                float luck,
                Object predicates
        ) throws ReflectiveOperationException {
            float chance = readFloat(gemDropChance) + readFloat(gemBossBonus);
            if (chance <= 0.0F || random.nextFloat() > chance) {
                return ItemStack.EMPTY;
            }

            Object result = createRandomGemStack.invoke(
                    null,
                    new Object[]{random, level, luck, predicates}
            );
            return result instanceof ItemStack stack ? stack : ItemStack.EMPTY;
        }
    }

    /**
     * Machine-only fast path. The chamber needs the guaranteed boss item, not a live Mob.
     *
     * The direct path avoids entity creation and caches stable reflection/gear metadata.
     * reflection, ItemStack copying, and LootCategory scanning on every roll. This version keeps
     * the same useful shortcut while caching immutable Apotheosis/Placebo metadata and using
     * adapted MethodHandles for the four hot calls that still need mod-internal types.
     */
    private static final class FastDirectLootBridge {
        private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();

        private final Class<?> apothBossClass;
        private final MethodHandle rarityRandom;
        private final MethodHandle clampRarity;
        private final Field bossStats;
        private final Field bossGearSets;
        private final Field bossNbt;
        private final Method bossEntity;

        private final Object gearSetRegistry;
        private final MethodHandle getRandomSet;
        private final MethodHandle getPotentials;
        private final MethodHandle weightedStack;

        private final MethodHandle lootCategoryForItem;
        private final Object lootCategoryNone;
        // Cache immutable gear/enchantment metadata used by the fast boss-loot path.
        // Apotheosis classes are still reached through reflection/MethodHandles so this module
        // keeps no compile-time dependency on Apotheosis.
        private final MethodHandle nameSetItemName;
        private final MethodHandle enchGetMaxLevel;
        private final MethodHandle statsEnchLevels;
        private final boolean enchantModuleEnabled;
        private final boolean curseBossItemsEnabled;
        private final String ownershipFormat;

        // Fast NameHelper data. The expensive ToolAction.getActions().stream() scan is replaced
        // with a cached per-source-stack naming plan while preserving NameHelper's RNG order.
        private final MethodHandle nameGetTierNames;
        private final MethodHandle nameGetMaterialNames;
        private final String[] helms;
        private final String[] chestplates;
        private final String[] leggings;
        private final String[] boots;
        private final String[] swords;
        private final String[] axes;
        private final String[] pickaxes;
        private final String[] shovels;
        private final String[] bows;
        private final String[] shields;

        // Staged LootController#createLootItem clone. LootRule#execute remains Apotheosis-owned,
        // but the affix name is written only once with the boss-owner prefix already folded in.
        private final MethodHandle rarityGetRules;
        private final MethodHandle rarityGetColor;
        private final Object affixTypeDurability;
        private final MethodHandle lootRuleType;
        private final MethodHandle lootRuleChance;
        private final MethodHandle lootRuleExecute;
        private final MethodHandle mutableIntConstructor;
        private final MethodHandle mutableIntValue;
        private final MethodHandle socketGetSockets;
        private final MethodHandle socketSetSockets;
        private final MethodHandle rarityHolder;
        private final Object durableAffixHolder;
        private final MethodHandle affixInstanceConstructor;
        private final MethodHandle affixInstanceGetName;
        private final MethodHandle affixSetRarity;
        private final MethodHandle affixSetAffixes;
        private final MethodHandle affixSetName;
        private final Random affixShuffleRandom = new Random();

        private final String[] names;
        private final String[] nameParts;

        private final Map<Object, BossMeta> bossMetaCache = new IdentityHashMap<>();
        private final Map<Object, GearSetMeta> gearSetCache = new IdentityHashMap<>();
        private final Map<Object, ItemStack> weightedStackCache = new IdentityHashMap<>();
        private final Map<ItemStack, Boolean> affixCompatibilityCache = new IdentityHashMap<>();
        private final Map<ItemStack, Object> affixCategoryCache = new IdentityHashMap<>();
        private final Map<ItemStack, NamePlan> namePlanCache = new IdentityHashMap<>();
        private final Map<Object, Object> rarityHolderCache = new IdentityHashMap<>();
        private final Map<Object, TextColor> rarityColorCache = new IdentityHashMap<>();
        private final Map<Object, int[]> enchantLevelsCache = new IdentityHashMap<>();
        private final Map<ItemStack, EnchantPlan> enchantPlanCache = new IdentityHashMap<>();
        private final Map<Enchantment, Integer> enchantMaxLevelCache = new IdentityHashMap<>();
        private final Set<Object> unsupportedBosses = Collections.newSetFromMap(new IdentityHashMap<>());

        // Reused scratch arrays/lists: machine simulation is server-thread only.
        private final ItemStack[] selectedStacks = new ItemStack[EQUIPMENT_SLOTS.length];
        private final boolean[] selectedCompatible = new boolean[EQUIPMENT_SLOTS.length];
        private final ArrayList<EnchantmentInstance> enchantCandidateScratch = new ArrayList<>();

        private FastDirectLootBridge() throws ReflectiveOperationException {
            this.apothBossClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.boss.ApothBoss"
            );

            Class<?> lootRarityClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.loot.LootRarity"
            );
            Method rarityRandomMethod = findRarityRandomMethod(lootRarityClass);
            this.rarityRandom = unreflect(rarityRandomMethod).asType(MethodType.methodType(
                    Object.class, RandomSource.class, float.class, Object.class
            ));

            Method clampMethod = findCompatibleMethod(apothBossClass, "clamp", 1);
            this.clampRarity = unreflect(clampMethod).asType(MethodType.methodType(
                    Object.class, Object.class, Object.class
            ));

            this.bossStats = findField(apothBossClass, "stats");
            this.bossGearSets = findField(apothBossClass, "gearSets");
            this.bossNbt = findField(apothBossClass, "nbt");
            this.bossEntity = findCompatibleMethod(apothBossClass, "getEntity", 0);

            Class<?> gearSetRegistryClass = Class.forName(
                    "dev.shadowsoffire.placebo.json.GearSetRegistry"
            );
            this.gearSetRegistry = readStaticField(gearSetRegistryClass, "INSTANCE");
            Method randomSetMethod = findCompatibleMethod(gearSetRegistryClass, "getRandomSet", 3);
            this.getRandomSet = unreflect(randomSetMethod)
                    .bindTo(this.gearSetRegistry)
                    .asType(MethodType.methodType(
                            Object.class, RandomSource.class, float.class, Object.class
                    ));

            Class<?> gearSetClass = Class.forName(
                    "dev.shadowsoffire.placebo.json.GearSet"
            );
            Method potentialsMethod = findCompatibleMethod(gearSetClass, "getPotentials", 1);
            this.getPotentials = unreflect(potentialsMethod).asType(MethodType.methodType(
                    Object.class, Object.class, EquipmentSlot.class
            ));

            Class<?> weightedStackClass = Class.forName(
                    "dev.shadowsoffire.placebo.json.WeightedItemStack"
            );
            Method stackMethod = findCompatibleMethod(weightedStackClass, "getStack", 0);
            this.weightedStack = unreflect(stackMethod).asType(MethodType.methodType(
                    ItemStack.class, Object.class
            ));

            Class<?> lootCategoryClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.loot.LootCategory"
            );
            Method forItemMethod = findStaticCompatibleMethod(lootCategoryClass, "forItem", 1);
            this.lootCategoryForItem = unreflect(forItemMethod).asType(MethodType.methodType(
                    Object.class, ItemStack.class
            ));
            this.lootCategoryNone = readStaticField(lootCategoryClass, "NONE");

            Class<?> bossStatsClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.boss.BossStats"
            );
            Method enchLevelsMethod = findCompatibleMethod(bossStatsClass, "enchLevels", 0);
            this.statsEnchLevels = unreflect(enchLevelsMethod).asType(MethodType.methodType(
                    int[].class, Object.class
            ));

            Class<?> apotheosisClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.Apotheosis"
            );
            this.enchantModuleEnabled = readBoolean(findField(apotheosisClass, "enableEnch"));

            Class<?> adventureConfigClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.AdventureConfig"
            );
            this.curseBossItemsEnabled = readBoolean(findField(adventureConfigClass, "curseBossItems"));

            Class<?> nameHelperClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.util.NameHelper"
            );
            Method setItemNameMethod = findStaticCompatibleMethod(nameHelperClass, "setItemName", 2);
            this.nameSetItemName = unreflect(setItemNameMethod).asType(MethodType.methodType(
                    Component.class, RandomSource.class, ItemStack.class
            ));
            Method tierNamesMethod = findStaticCompatibleMethod(nameHelperClass, "getTierNames", 1);
            this.nameGetTierNames = unreflect(tierNamesMethod).asType(MethodType.methodType(
                    String[].class, Object.class
            ));
            Method materialNamesMethod = findStaticCompatibleMethod(nameHelperClass, "getMaterialNames", 1);
            this.nameGetMaterialNames = unreflect(materialNamesMethod).asType(MethodType.methodType(
                    String[].class, Object.class
            ));
            this.ownershipFormat = String.valueOf(findField(nameHelperClass, "ownershipFormat").get(null));
            this.names = stringArray(findField(nameHelperClass, "names").get(null));
            this.nameParts = stringArray(findField(nameHelperClass, "nameParts").get(null));
            this.helms = stringArray(findField(nameHelperClass, "helms").get(null));
            this.chestplates = stringArray(findField(nameHelperClass, "chestplates").get(null));
            this.leggings = stringArray(findField(nameHelperClass, "leggings").get(null));
            this.boots = stringArray(findField(nameHelperClass, "boots").get(null));
            this.swords = stringArray(findField(nameHelperClass, "swords").get(null));
            this.axes = stringArray(findField(nameHelperClass, "axes").get(null));
            this.pickaxes = stringArray(findField(nameHelperClass, "pickaxes").get(null));
            this.shovels = stringArray(findField(nameHelperClass, "shovels").get(null));
            this.bows = stringArray(findField(nameHelperClass, "bows").get(null));
            this.shields = stringArray(findField(nameHelperClass, "shields").get(null));

            Method getRulesMethod = findCompatibleMethod(lootRarityClass, "getRules", 0);
            this.rarityGetRules = unreflect(getRulesMethod).asType(MethodType.methodType(
                    List.class, Object.class
            ));
            Method getColorMethod = findCompatibleMethod(lootRarityClass, "getColor", 0);
            this.rarityGetColor = unreflect(getColorMethod).asType(MethodType.methodType(
                    TextColor.class, Object.class
            ));

            Class<?> lootRuleClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.loot.LootRarity$LootRule"
            );
            Method ruleTypeMethod = findCompatibleMethod(lootRuleClass, "type", 0);
            this.lootRuleType = unreflect(ruleTypeMethod).asType(MethodType.methodType(
                    Object.class, Object.class
            ));
            Method ruleChanceMethod = findCompatibleMethod(lootRuleClass, "chance", 0);
            this.lootRuleChance = unreflect(ruleChanceMethod).asType(MethodType.methodType(
                    float.class, Object.class
            ));
            Method ruleExecuteMethod = findCompatibleMethod(lootRuleClass, "execute", 5);
            this.lootRuleExecute = unreflect(ruleExecuteMethod).asType(MethodType.methodType(
                    void.class, Object.class, ItemStack.class, Object.class, Set.class, Object.class, RandomSource.class
            ));

            Class<?> affixTypeClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.affix.AffixType"
            );
            this.affixTypeDurability = readStaticField(affixTypeClass, "DURABILITY");

            Class<?> mutableIntClass = Class.forName("org.apache.commons.lang3.mutable.MutableInt");
            Constructor<?> mutableCtor = findConstructor(mutableIntClass, 1, int.class);
            this.mutableIntConstructor = unreflectConstructor(mutableCtor).asType(MethodType.methodType(
                    Object.class, int.class
            ));
            Method mutableValueMethod = findCompatibleMethod(mutableIntClass, "intValue", 0);
            this.mutableIntValue = unreflect(mutableValueMethod).asType(MethodType.methodType(
                    int.class, Object.class
            ));

            Class<?> socketHelperClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.socket.SocketHelper"
            );
            Method getSocketsMethod = findStaticCompatibleMethod(socketHelperClass, "getSockets", 1);
            this.socketGetSockets = unreflect(getSocketsMethod).asType(MethodType.methodType(
                    int.class, ItemStack.class
            ));
            Method setSocketsMethod = findStaticCompatibleMethod(socketHelperClass, "setSockets", 2);
            this.socketSetSockets = unreflect(setSocketsMethod).asType(MethodType.methodType(
                    void.class, ItemStack.class, int.class
            ));

            Class<?> rarityRegistryClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry"
            );
            Object rarityRegistry = readStaticField(rarityRegistryClass, "INSTANCE");
            Method holderMethod = findCompatibleMethodWithParameter(
                    rarityRegistryClass, "holder", lootRarityClass
            );
            this.rarityHolder = unreflect(holderMethod)
                    .bindTo(rarityRegistry)
                    .asType(MethodType.methodType(Object.class, Object.class));

            Class<?> affixesClass = Class.forName("dev.shadowsoffire.apotheosis.Apoth$Affixes");
            this.durableAffixHolder = readStaticField(affixesClass, "DURABLE");

            Class<?> affixInstanceClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.affix.AffixInstance"
            );
            Constructor<?> affixCtor = findConstructor(affixInstanceClass, 4, null);
            this.affixInstanceConstructor = unreflectConstructor(affixCtor).asType(MethodType.methodType(
                    Object.class, Object.class, ItemStack.class, Object.class, float.class
            ));
            Method getAffixNameMethod = findCompatibleMethod(affixInstanceClass, "getName", 1);
            this.affixInstanceGetName = unreflect(getAffixNameMethod).asType(MethodType.methodType(
                    Component.class, Object.class, boolean.class
            ));

            Class<?> affixHelperClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.adventure.affix.AffixHelper"
            );
            Method setRarityMethod = findStaticCompatibleMethod(affixHelperClass, "setRarity", 2);
            this.affixSetRarity = unreflect(setRarityMethod).asType(MethodType.methodType(
                    void.class, ItemStack.class, Object.class
            ));
            Method setAffixesMethod = findStaticCompatibleMethod(affixHelperClass, "setAffixes", 2);
            this.affixSetAffixes = unreflect(setAffixesMethod).asType(MethodType.methodType(
                    void.class, ItemStack.class, Map.class
            ));
            Method setNameMethod = findStaticCompatibleMethod(affixHelperClass, "setName", 2);
            this.affixSetName = unreflect(setNameMethod).asType(MethodType.methodType(
                    void.class, ItemStack.class, Component.class
            ));

            Class<?> enchHooksClass = Class.forName(
                    "dev.shadowsoffire.apotheosis.ench.asm.EnchHooks"
            );
            Method getMaxLevelMethod = findStaticCompatibleMethod(enchHooksClass, "getMaxLevel", 1);
            this.enchGetMaxLevel = unreflect(getMaxLevelMethod).asType(MethodType.methodType(
                    int.class, Enchantment.class
            ));
        }

        private boolean canSimulate(Object bossDefinition) throws ReflectiveOperationException {
            if (!apothBossClass.isInstance(bossDefinition) || unsupportedBosses.contains(bossDefinition)) {
                return false;
            }
            return meta(bossDefinition).directAllowed();
        }

        private boolean isMonsterBoss(Object bossDefinition) throws ReflectiveOperationException {
            return meta(bossDefinition).monster();
        }

        private void markUnsupported(Object bossDefinition) {
            if (bossDefinition != null) unsupportedBosses.add(bossDefinition);
        }

        private ItemStack generateBossItem(
                Object bossDefinition,
                RandomSource random,
                float luck
        ) throws Throwable {
            BossMeta meta = meta(bossDefinition);

            Object rarity = (Object) rarityRandom.invokeExact(random, luck, bossDefinition);
            rarity = (Object) clampRarity.invokeExact(bossDefinition, rarity);
            Object stats = meta.stats().get(rarity);
            if (stats == null) {
                throw new IllegalStateException("Apotheosis boss has no stats for selected rarity");
            }

            // modifyBossItem only uses the root name. Prefix/suffix generation is purely for the
            // discarded entity's display name, so the chamber intentionally does not do that work.
            String bossName = generateBossRootName(random);
            Object gearSet = (Object) getRandomSet.invokeExact(random, luck, meta.gearSets());
            if (gearSet == null) {
                throw new IllegalStateException("Apotheosis returned no gear set for boss");
            }

            GearSetMeta gearMeta = gearMeta(gearSet);
            boolean anyValid = false;
            for (int i = 0; i < EQUIPMENT_SLOTS.length; i++) {
                Object weighted = selectWeighted(
                        gearMeta.potentials()[i], gearMeta.totalWeights()[i], random
                );
                ItemStack stack = weighted == null ? ItemStack.EMPTY : sourceStack(weighted);
                boolean compatible = isAffixCompatible(stack);
                selectedStacks[i] = stack;
                selectedCompatible[i] = compatible;
                anyValid |= compatible;
            }

            if (!anyValid) {
                throw new IllegalStateException(
                        "Apotheosis gear set generated no valid affix loot item"
                );
            }

            int guaranteed = random.nextInt(EQUIPMENT_SLOTS.length);
            while (!selectedCompatible[guaranteed]) {
                guaranteed = random.nextInt(EQUIPMENT_SLOTS.length);
            }
            ItemStack source = selectedStacks[guaranteed];
            Object category = categoryForSource(source);
            NamePlan itemNamePlan = namePlan(source);
            EnchantPlan enchantPlan = enchantPlan(source);
            ItemStack base = source.copy();

            ItemStack modified = modifyBossItemFast(
                    base, random, bossName, luck, rarity, stats, category, itemNamePlan, enchantPlan
            );
            return modified == null ? ItemStack.EMPTY : modified;
        }
        /** Fast-path equivalent of Apotheosis boss item generation, preserving loot behavior. */
        private ItemStack modifyBossItemFast(
                ItemStack stack,
                RandomSource random,
                String bossName,
                float luck,
                Object rarity,
                Object stats,
                Object category,
                NamePlan itemNamePlan,
                EnchantPlan enchantPlan
        ) throws Throwable {
            int[] enchLevels = enchantLevels(stats);
            int enchantLevel = enchantModuleEnabled ? enchLevels[2] : enchLevels[3];
            enchantBossItemFast(random, stack, enchantLevel, true, enchantPlan);

            try {
                fastSetItemName(random, stack, itemNamePlan);
            } catch (Throwable fastNameFailure) {
                // Compatibility fallback for unusual modded Item implementations.
                Component ignoredItemName = (Component) nameSetItemName.invokeExact(random, stack);
            }

            // Category was already resolved once for this immutable gear-set source stack while
            // deciding which slot can receive an affix. Reuse it instead of scanning categories again.
            Object resolvedCategory = category;

            stack = createLootItemFast(stack, resolvedCategory, rarity, random, bossName);

            Map<Enchantment, Integer> enchMap = new HashMap<>();
            for (Map.Entry<Enchantment, Integer> entry : EnchantmentHelper.getEnchantments(stack).entrySet()) {
                Enchantment enchantment = entry.getKey();
                if (enchantment != null) {
                    int maxLevel = enchantMaxLevel(enchantment);
                    enchMap.put(
                            enchantment,
                            Math.min(maxLevel, entry.getValue() + random.nextInt(2))
                    );
                }
            }

            if (curseBossItemsEnabled) {
                final ItemStack stk = stack;
                List<Enchantment> curses = ForgeRegistries.ENCHANTMENTS.getValues().stream()
                        .filter(enchantment -> enchantment.canApplyAtEnchantingTable(stk) && enchantment.isCurse())
                        .collect(Collectors.toList());
                if (!curses.isEmpty()) {
                    Enchantment curse = curses.get(random.nextInt(curses.size()));
                    int maxLevel = enchantMaxLevel(curse);
                    enchMap.put(curse, Mth.nextInt(random, 1, maxLevel));
                }
            }

            EnchantmentHelper.setEnchantments(enchMap, stack);

            stack.getOrCreateTag().putBoolean("apoth_boss", true);
            return stack;
        }

        private ItemStack createLootItemFast(
                ItemStack stack,
                Object category,
                Object rarity,
                RandomSource random,
                String bossName
        ) throws Throwable {
            Set<Object> selected = new LinkedHashSet<>();
            Object sockets = (Object) mutableIntConstructor.invokeExact(0);
            float durability = 0.0F;

            List<?> rules = (List<?>) rarityGetRules.invokeExact(rarity);
            for (Object rule : rules) {
                Object type = (Object) lootRuleType.invokeExact(rule);
                if (type == affixTypeDurability) {
                    durability = (float) lootRuleChance.invokeExact(rule);
                } else {
                    lootRuleExecute.invokeExact(
                            rule, stack, rarity, (Set<?>) selected, sockets, random
                    );
                }
            }

            int socketCount = (int) mutableIntValue.invokeExact(sockets);
            int existingSockets = (int) socketGetSockets.invokeExact(stack);
            socketCount = Math.max(socketCount, existingSockets);

            Object rarityHolderObject = rarityHolderFor(rarity);
            Map<Object, Object> loaded = new HashMap<>(Math.max(4, selected.size() * 2 + 1));
            List<Object> nameList = new ArrayList<>(selected.size());
            for (Object holder : selected) {
                Object inst = (Object) affixInstanceConstructor.invokeExact(
                        holder, stack, rarityHolderObject, random.nextFloat()
                );
                loaded.put(holder, inst);
                nameList.add(inst);
            }

            if (nameList.isEmpty()) {
                throw new IllegalStateException(
                        "Apotheosis generated no affixes for " + stack.getItem() + " / " + category + " / " + rarity
                );
            }

            if (socketCount > 0) {
                socketSetSockets.invokeExact(stack, socketCount);
            }

            if (durability > 0.0F) {
                float levelRoll = random.nextFloat();
                float step = -0.07F + (int) (14 * (levelRoll + 0.5F / 14.0F)) * 0.01F;
                Object durableInst = (Object) affixInstanceConstructor.invokeExact(
                        durableAffixHolder, stack, rarityHolderObject, durability + step
                );
                loaded.put(durableAffixHolder, durableInst);
            }

            affixShuffleRandom.setSeed(random.nextLong());
            Collections.shuffle(nameList, affixShuffleRandom);

            Component prefix = (Component) affixInstanceGetName.invokeExact(nameList.get(0), true);
            Object suffix = nameList.size() > 1
                    ? (Component) affixInstanceGetName.invokeExact(nameList.get(1), false)
                    : "";
            TextColor color = rarityColorFor(rarity);

            MutableComponent finalName;
            if (!bossName.isEmpty()) {
                String owner = "%s's".equals(ownershipFormat)
                        ? bossName + "'s"
                        : String.format(ownershipFormat, bossName);
                String key = nameList.size() > 1
                        ? "misc.apotheosis.affix_name.four"
                        : "misc.apotheosis.affix_name.three";
                finalName = Component.translatable(key, owner, prefix, "", suffix)
                        .withStyle(Style.EMPTY.withColor(color).withItalic(false));
            } else {
                String key = nameList.size() > 1
                        ? "misc.apotheosis.affix_name.three"
                        : "misc.apotheosis.affix_name.two";
                finalName = Component.translatable(key, prefix, "", suffix)
                        .withStyle(Style.EMPTY.withColor(color));
            }

            affixSetRarity.invokeExact(stack, rarity);
            affixSetAffixes.invokeExact(stack, (Map<?, ?>) loaded);
            affixSetName.invokeExact(stack, (Component) finalName);
            return stack;
        }

        private int[] enchantLevels(Object stats) throws Throwable {
            int[] cached = enchantLevelsCache.get(stats);
            if (cached != null) return cached;
            int[] levels = (int[]) statsEnchLevels.invokeExact(stats);
            enchantLevelsCache.put(stats, levels);
            return levels;
        }
        /** Cached equivalent of Forge enchantment selection for immutable gear-set source items. */
        private void enchantBossItemFast(
                RandomSource random,
                ItemStack stack,
                int level,
                boolean treasure,
                EnchantPlan plan
        ) {
            int enchantability = stack.getEnchantmentValue();
            Map<Enchantment, Integer> enchantments = new HashMap<>();

            if (enchantability > 0) {
                level += 1
                        + random.nextInt(enchantability / 4 + 1)
                        + random.nextInt(enchantability / 4 + 1);
                float variance = (random.nextFloat() + random.nextFloat() - 1.0F) * 0.15F;
                level = Mth.clamp(Math.round((float) level + (float) level * variance), 1, Integer.MAX_VALUE);

                EnchantmentInstance[] cachedCandidates = plan.candidates(level, treasure);
                enchantCandidateScratch.clear();
                Collections.addAll(enchantCandidateScratch, cachedCandidates);

                if (!enchantCandidateScratch.isEmpty()) {
                    EnchantmentInstance chosen = WeightedRandom
                            .getRandomItem(random, enchantCandidateScratch)
                            .orElse(null);
                    if (chosen != null && chosen.enchantment != null && !chosen.enchantment.isCurse()) {
                        enchantments.merge(chosen.enchantment, chosen.level, Math::max);
                    }

                    while (random.nextInt(50) <= level) {
                        if (chosen != null) {
                            EnchantmentHelper.filterCompatibleEnchantments(enchantCandidateScratch, chosen);
                        }
                        if (enchantCandidateScratch.isEmpty()) break;

                        chosen = WeightedRandom
                                .getRandomItem(random, enchantCandidateScratch)
                                .orElse(null);
                        if (chosen != null && chosen.enchantment != null && !chosen.enchantment.isCurse()) {
                            enchantments.merge(chosen.enchantment, chosen.level, Math::max);
                        }
                        level /= 2;
                    }
                }
            }

            // Apotheosis intentionally lets pre-existing GearSet enchantments override newly
            // selected levels. Cache those immutable source enchantments instead of reparsing NBT
            // from every copied stack.
            for (EnchantEntry entry : plan.existing()) {
                enchantments.put(entry.enchantment(), entry.level());
            }
            EnchantmentHelper.setEnchantments(enchantments, stack);
        }

        private EnchantPlan enchantPlan(ItemStack source) {
            EnchantPlan cached = enchantPlanCache.get(source);
            if (cached != null) return cached;

            boolean book = source.is(Items.BOOK);
            List<Enchantment> eligible = new ArrayList<>();
            for (Enchantment enchantment : BuiltInRegistries.ENCHANTMENT) {
                if (enchantment == null || !enchantment.isDiscoverable()) continue;
                if ((book && enchantment.isAllowedOnBooks())
                        || enchantment.canApplyAtEnchantingTable(source)) {
                    eligible.add(enchantment);
                }
            }

            Map<Enchantment, Integer> existingMap = EnchantmentHelper.getEnchantments(source);
            EnchantEntry[] existing = new EnchantEntry[existingMap.size()];
            int idx = 0;
            for (Map.Entry<Enchantment, Integer> entry : existingMap.entrySet()) {
                existing[idx++] = new EnchantEntry(entry.getKey(), entry.getValue());
            }

            EnchantPlan created = new EnchantPlan(eligible.toArray(Enchantment[]::new), existing);
            enchantPlanCache.put(source, created);
            return created;
        }

        private int enchantMaxLevel(Enchantment enchantment) throws Throwable {
            Integer cached = enchantMaxLevelCache.get(enchantment);
            if (cached != null) return cached;
            int max = (int) enchGetMaxLevel.invokeExact(enchantment);
            enchantMaxLevelCache.put(enchantment, max);
            return max;
        }

        private Object categoryForSource(ItemStack stack) throws Throwable {
            Object cached = affixCategoryCache.get(stack);
            if (cached != null) return cached;
            Object category = (Object) lootCategoryForItem.invokeExact(stack);
            affixCategoryCache.put(stack, category);
            return category;
        }

        private Object rarityHolderFor(Object rarity) throws Throwable {
            Object cached = rarityHolderCache.get(rarity);
            if (cached != null) return cached;
            Object holder = (Object) rarityHolder.invokeExact(rarity);
            rarityHolderCache.put(rarity, holder);
            return holder;
        }

        private TextColor rarityColorFor(Object rarity) throws Throwable {
            TextColor cached = rarityColorCache.get(rarity);
            if (cached != null) return cached;
            TextColor color = (TextColor) rarityGetColor.invokeExact(rarity);
            rarityColorCache.put(rarity, color);
            return color;
        }

        private NamePlan namePlan(ItemStack source) throws Throwable {
            NamePlan cached = namePlanCache.get(source);
            if (cached != null) return cached;

            NamePlan plan;
            try {
                Item item = source.getItem();
                if (item instanceof TieredItem tiered) {
                    Object tier = tiered.getTier();
                    String[] prefixNames = (String[]) nameGetTierNames.invokeExact(tier);
                    String fallbackPrefix = prefixNames.length == 0
                            ? stripLastWord(item.getName(source).getString())
                            : "";
                    String[] typeNames = new String[]{"Tool"};
                    if (item instanceof SwordItem) {
                        typeNames = swords;
                    } else if (source.canPerformAction(ToolActions.AXE_DIG)) {
                        typeNames = axes;
                    } else if (source.canPerformAction(ToolActions.PICKAXE_DIG)) {
                        typeNames = pickaxes;
                    } else if (source.canPerformAction(ToolActions.SHOVEL_DIG)) {
                        typeNames = shovels;
                    } else if (source.canPerformAction(ToolActions.SHIELD_BLOCK)) {
                        typeNames = shields;
                    }
                    plan = new NamePlan(NamePlan.TIERED, prefixNames, fallbackPrefix, typeNames);
                } else if (item instanceof ProjectileWeaponItem) {
                    plan = new NamePlan(NamePlan.PROJECTILE, new String[0], "", bows);
                } else if (item instanceof ArmorItem armor) {
                    Object material = armor.getMaterial();
                    String[] prefixNames = (String[]) nameGetMaterialNames.invokeExact(material);
                    String fallbackPrefix = prefixNames.length == 0
                            ? stripLastWord(item.getName(source).getString())
                            : "";
                    String[] typeNames = switch (armor.getEquipmentSlot()) {
                        case HEAD -> helms;
                        case CHEST -> chestplates;
                        case LEGS -> leggings;
                        case FEET -> boots;
                        default -> new String[]{"Armor"};
                    };
                    plan = new NamePlan(NamePlan.ARMOR, prefixNames, fallbackPrefix, typeNames);
                } else {
                    plan = new NamePlan(NamePlan.GENERIC, new String[0], "", new String[0]);
                }
            } catch (Throwable ignored) {
                plan = new NamePlan(NamePlan.REFLECTIVE, new String[0], "", new String[0]);
            }
            namePlanCache.put(source, plan);
            return plan;
        }

        private void fastSetItemName(RandomSource random, ItemStack stack, NamePlan plan) throws Throwable {
            if (plan.kind() == NamePlan.REFLECTIVE) {
                Component ignored = (Component) nameSetItemName.invokeExact(random, stack);
                return;
            }
            if (plan.kind() == NamePlan.GENERIC) {
                stack.setHoverName(stack.getItem().getName(stack));
                return;
            }
            if (plan.kind() == NamePlan.PROJECTILE) {
                String[] types = plan.typeNames();
                stack.setHoverName(Component.literal(types[random.nextInt(types.length)]));
                return;
            }

            MutableComponent name;
            String[] prefixes = plan.prefixNames();
            if (prefixes.length == 0) {
                name = Component.literal(plan.fallbackPrefix());
            } else {
                name = Component.literal(prefixes[random.nextInt(prefixes.length)] + " ");
            }
            String[] types = plan.typeNames();
            name.append(types[random.nextInt(types.length)]);
            stack.setHoverName(name);
        }

        private static String stripLastWord(String baseName) {
            String[] split = baseName.split(" ");
            if (split.length <= 1) return "";
            StringBuilder rebuilt = new StringBuilder(baseName.length());
            for (int i = 0; i < split.length - 1; i++) {
                rebuilt.append(split[i]).append(' ');
            }
            return rebuilt.toString();
        }

        private BossMeta meta(Object bossDefinition) throws ReflectiveOperationException {
            BossMeta cached = bossMetaCache.get(bossDefinition);
            if (cached != null) return cached;

            Object statsObject = bossStats.get(bossDefinition);
            if (!(statsObject instanceof Map<?, ?> statsMap)) {
                throw new IllegalStateException("Apotheosis boss stats field is not a map");
            }

            Object gearSets = bossGearSets.get(bossDefinition);
            Object nbt = bossNbt.get(bossDefinition);
            Object entityObject = bossEntity.invoke(bossDefinition);
            boolean monster = entityObject instanceof EntityType<?> type
                    && type.getCategory() == MobCategory.MONSTER;

            BossMeta created = new BossMeta(nbt == null, monster, statsMap, gearSets);
            bossMetaCache.put(bossDefinition, created);
            return created;
        }

        private GearSetMeta gearMeta(Object gearSet) throws Throwable {
            GearSetMeta cached = gearSetCache.get(gearSet);
            if (cached != null) return cached;

            List<?>[] potentials = new List<?>[EQUIPMENT_SLOTS.length];
            int[] totalWeights = new int[EQUIPMENT_SLOTS.length];
            for (int i = 0; i < EQUIPMENT_SLOTS.length; i++) {
                Object raw = (Object) getPotentials.invokeExact(gearSet, EQUIPMENT_SLOTS[i]);
                List<?> list = raw instanceof List<?> value ? value : List.of();
                potentials[i] = list;
                totalWeights[i] = totalWeight(list);
            }

            GearSetMeta created = new GearSetMeta(potentials, totalWeights);
            gearSetCache.put(gearSet, created);
            return created;
        }

        private ItemStack sourceStack(Object weighted) throws Throwable {
            ItemStack cached = weightedStackCache.get(weighted);
            if (cached != null) return cached;

            ItemStack stack = (ItemStack) weightedStack.invokeExact(weighted);
            if (stack == null) stack = ItemStack.EMPTY;
            weightedStackCache.put(weighted, stack);
            return stack;
        }

        private boolean isAffixCompatible(ItemStack stack) throws Throwable {
            if (stack == null || stack.isEmpty()) return false;

            Boolean cached = affixCompatibilityCache.get(stack);
            if (cached != null) return cached;

            Object category = categoryForSource(stack);
            boolean compatible = category != null && category != lootCategoryNone;
            affixCompatibilityCache.put(stack, compatible);
            return compatible;
        }

        private String generateBossRootName(RandomSource random) {
            if (names.length > 0 && nameParts.length > 0) {
                return random.nextFloat() < 0.8F
                        ? names[random.nextInt(names.length)]
                        : nameFromParts(random);
            }
            if (names.length > 0) {
                return names[random.nextInt(names.length)];
            }
            return nameFromParts(random);
        }

        private String nameFromParts(RandomSource random) {
            if (nameParts.length == 0) return "";
            String name = nameParts[random.nextInt(nameParts.length)]
                    + nameParts[random.nextInt(nameParts.length)].toLowerCase(java.util.Locale.ROOT);
            if (random.nextFloat() < 0.4F) {
                name += nameParts[random.nextInt(nameParts.length)].toLowerCase(java.util.Locale.ROOT);
            }
            if (random.nextFloat() < 0.15F) {
                name += nameParts[random.nextInt(nameParts.length)].toLowerCase(java.util.Locale.ROOT);
            }
            return name;
        }

        private static int totalWeight(List<?> entries) {
            long total = 0L;
            for (Object entry : entries) {
                if (!(entry instanceof WeightedEntry weighted)) {
                    throw new IllegalStateException(
                            "Unexpected non-WeightedEntry in Apotheosis gear set: " + entry
                    );
                }
                int weight = weighted.getWeight().asInt();
                if (weight > 0) total += weight;
                if (total > Integer.MAX_VALUE) {
                    throw new IllegalStateException("Apotheosis gear set total weight overflow");
                }
            }
            return (int) total;
        }

        private static Object selectWeighted(List<?> entries, int totalWeight, RandomSource random) {
            if (entries == null || entries.isEmpty() || totalWeight <= 0) return null;

            int cursor = random.nextInt(totalWeight);
            for (Object entry : entries) {
                int weight = ((WeightedEntry) entry).getWeight().asInt();
                cursor -= Math.max(0, weight);
                if (cursor < 0) return entry;
            }
            return null;
        }

        private static MethodHandle unreflect(Method method) throws IllegalAccessException {
            method.setAccessible(true);
            return LOOKUP.unreflect(method);
        }

        private static String[] stringArray(Object value) {
            return value instanceof String[] array ? array : new String[0];
        }

        private record EnchantEntry(
                Enchantment enchantment,
                int level
        ) {}

        private static final class EnchantPlan {
            private final Enchantment[] eligible;
            private final EnchantEntry[] existing;
            private final Map<Long, EnchantmentInstance[]> candidatesByLevel = new HashMap<>();

            private EnchantPlan(Enchantment[] eligible, EnchantEntry[] existing) {
                this.eligible = eligible;
                this.existing = existing;
            }

            private EnchantEntry[] existing() {
                return existing;
            }

            private EnchantmentInstance[] candidates(int level, boolean treasure) {
                long key = (((long) level) << 1) | (treasure ? 1L : 0L);
                EnchantmentInstance[] cached = candidatesByLevel.get(key);
                if (cached != null) return cached;

                List<EnchantmentInstance> built = new ArrayList<>();
                for (Enchantment enchantment : eligible) {
                    if (enchantment == null || (enchantment.isTreasureOnly() && !treasure)) continue;
                    for (int enchLevel = enchantment.getMaxLevel();
                         enchLevel >= enchantment.getMinLevel();
                         enchLevel--) {
                        if (level >= enchantment.getMinCost(enchLevel)
                                && level <= enchantment.getMaxCost(enchLevel)) {
                            built.add(new EnchantmentInstance(enchantment, enchLevel));
                            break;
                        }
                    }
                }
                EnchantmentInstance[] created = built.toArray(EnchantmentInstance[]::new);
                candidatesByLevel.put(key, created);
                return created;
            }
        }

        private record NamePlan(
                int kind,
                String[] prefixNames,
                String fallbackPrefix,
                String[] typeNames
        ) {
            private static final int REFLECTIVE = -1;
            private static final int GENERIC = 0;
            private static final int TIERED = 1;
            private static final int PROJECTILE = 2;
            private static final int ARMOR = 3;
        }

        private record BossMeta(
                boolean directAllowed,
                boolean monster,
                Map<?, ?> stats,
                Object gearSets
        ) {}

        private record GearSetMeta(
                List<?>[] potentials,
                int[] totalWeights
        ) {}
    }

    private static Method findGemFactoryMethod(Class<?> type) {
        for (Method method : type.getMethods()) {
            if (isGemFactory(method)) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (isGemFactory(method)) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException(
                "Unable to locate Apotheosis GemRegistry#createRandomGemStack(RandomSource,ServerLevel,float,Predicate[])"
        );
    }

    private static boolean isGemFactory(Method method) {
        if (!method.getName().equals("createRandomGemStack")
                || method.getParameterCount() != 4
                || !Modifier.isStatic(method.getModifiers())) {
            return false;
        }
        Class<?>[] params = method.getParameterTypes();
        return RandomSource.class.isAssignableFrom(params[0])
                && ServerLevel.class.isAssignableFrom(params[1])
                && (params[2] == float.class || params[2] == Float.class)
                && params[3].isArray()
                && Predicate.class.isAssignableFrom(params[3].getComponentType());
    }

    private static Method findRandomItemMethod(Class<?> type) {
        for (Method method : type.getMethods()) {
            if (!method.getName().equals("getRandomItem") || method.getParameterCount() != 3) {
                continue;
            }
            Class<?>[] params = method.getParameterTypes();
            if (RandomSource.class.isAssignableFrom(params[0])
                    && (params[1] == float.class || params[1] == Float.class)
                    && params[2].isArray()) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException("Unable to locate Placebo WeightedDynamicRegistry#getRandomItem");
    }

    private static Method findRarityRandomMethod(Class<?> type) {
        for (Method method : type.getMethods()) {
            if (!method.getName().equals("random")
                    || method.getParameterCount() != 3
                    || !Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            Class<?>[] params = method.getParameterTypes();
            if (RandomSource.class.isAssignableFrom(params[0])
                    && (params[1] == float.class || params[1] == Float.class)) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException(
                "Unable to locate Apotheosis LootRarity#random(RandomSource,float,RarityClamp)"
        );
    }

    private static Method findCompatibleMethod(Class<?> type, String name, int parameterCount) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameterCount) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameterCount) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException("Unable to locate method " + type.getName() + "#" + name);
    }

    private static Method findCompatibleMethodWithParameter(
            Class<?> type,
            String name,
            Class<?> parameterType
    ) {
        // Prefer the exact overload first. Generic registries sometimes also expose holder(Object),
        // and picking that just because reflection returned it first makes the bridge fragile.
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == 1
                    && method.getParameterTypes()[0] == parameterType) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == 1
                    && method.getParameterTypes()[0] == parameterType) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == 1
                    && method.getParameterTypes()[0].isAssignableFrom(parameterType)) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == 1
                    && method.getParameterTypes()[0].isAssignableFrom(parameterType)) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException(
                "Unable to locate compatible method " + type.getName() + "#" + name
                        + "(" + parameterType.getName() + ")"
        );
    }

    private static Constructor<?> findConstructor(
            Class<?> type,
            int parameterCount,
            Class<?> firstParameterType
    ) {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() != parameterCount) continue;
            if (firstParameterType != null) {
                Class<?> actual = constructor.getParameterTypes()[0];
                if (actual != firstParameterType
                        && !actual.isAssignableFrom(firstParameterType)
                        && !firstParameterType.isAssignableFrom(actual)) {
                    continue;
                }
            }
            constructor.setAccessible(true);
            return constructor;
        }
        throw new IllegalStateException(
                "Unable to locate constructor " + type.getName() + " with " + parameterCount + " parameters"
        );
    }

    private static MethodHandle unreflectConstructor(Constructor<?> constructor) throws IllegalAccessException {
        constructor.setAccessible(true);
        return MethodHandles.lookup().unreflectConstructor(constructor);
    }

    private static Method findStaticCompatibleMethod(Class<?> type, String name, int parameterCount) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == parameterCount
                    && Modifier.isStatic(method.getModifiers())) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == parameterCount
                    && Modifier.isStatic(method.getModifiers())) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException(
                "Unable to locate static method " + type.getName() + "#" + name
        );
    }

    private static Method findStaticMethod(Class<?> type, String name, int parameterCount) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == parameterCount
                    && Modifier.isStatic(method.getModifiers())) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)
                    && method.getParameterCount() == parameterCount
                    && Modifier.isStatic(method.getModifiers())) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException("Unable to locate static method " + type.getName() + "#" + name);
    }

    private static Method findOptionalMethod(Class<?> type, String name, int parameterCount) {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameterCount) {
                method.setAccessible(true);
                return method;
            }
        }
        return null;
    }

    private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> cursor = type;
        while (cursor != null) {
            try {
                Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                cursor = cursor.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "#" + name);
    }

    private static Object readStaticField(Class<?> type, String name) throws ReflectiveOperationException {
        return findField(type, name).get(null);
    }

    private static float readFloat(Field field) throws IllegalAccessException {
        Object value = field.get(null);
        return value instanceof Number number ? number.floatValue() : 0.0F;
    }

    private static boolean readBoolean(Field field) throws IllegalAccessException {
        Object value = field.get(null);
        return value instanceof Boolean bool && bool;
    }
}
