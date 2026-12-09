package Crazer.cubeofinterest.cointcoregto.worldtravel;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class WorldTravelSavedData extends SavedData {
    private static final Logger LOGGER = LogManager.getLogger("CointCoreGTO:WorldTravel");
    private static final String FILE = "cointcoregto-world-travel";
    static final int MAX_DESTINATIONS = 128;
    static final int ID_LENGTH = 48;
    static final int NAME_LENGTH = 80;
    static final int DIMENSION_LENGTH = 256;
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9._-]{0," + (ID_LENGTH - 1) + "}");

    private final Map<String, Destination> destinations = new LinkedHashMap<>();
    private final Map<ResourceLocation, QuestRequirement> requirements = new LinkedHashMap<>();

    static WorldTravelSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(WorldTravelSavedData::load, WorldTravelSavedData::new, FILE);
    }

    public static QuestRequirement requirement(MinecraftServer server, ResourceLocation dimension) {
        return get(server).requirements.get(dimension);
    }

    Destination destination(String id) {
        return destinations.get(id);
    }

    List<Destination> destinations() {
        return destinations.values().stream().sorted(Comparator.comparingInt(Destination::tier)
                .thenComparing(Destination::name).thenComparing(Destination::id)).toList();
    }

    Map<ResourceLocation, QuestRequirement> requirements() {
        return Collections.unmodifiableMap(requirements);
    }

    void put(Destination destination) {
        if (destinations.size() >= MAX_DESTINATIONS && !destinations.containsKey(destination.id()))
            throw new IllegalArgumentException("Достигнут лимит точек путешествий: " + MAX_DESTINATIONS);
        destinations.put(destination.id(), destination);
        setDirty();
    }

    boolean remove(String id) {
        if (destinations.remove(id) == null) return false;
        setDirty();
        return true;
    }

    void setRequirement(ResourceLocation dimension, QuestRequirement requirement) {
        if (requirement == null) requirements.remove(dimension);
        else requirements.put(dimension, requirement);
        setDirty();
    }

    static WorldTravelSavedData load(CompoundTag tag) {
        WorldTravelSavedData data = new WorldTravelSavedData();
        ListTag points = tag.getList("Destinations", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(points.size(), MAX_DESTINATIONS); i++) {
            CompoundTag entry = points.getCompound(i);
            try {
                Destination destination = Destination.load(entry);
                data.destinations.putIfAbsent(destination.id(), destination);
            } catch (IllegalArgumentException error) {
                LOGGER.warn("Skipping invalid travel destination '{}': {}", entry.getString("Id"), error.getMessage());
            }
        }
        CompoundTag locks = tag.getCompound("Requirements");
        for (String id : locks.getAllKeys()) {
            ResourceLocation dimension = ResourceLocation.tryParse(id);
            if (dimension == null) {
                LOGGER.warn("Invalid dimension in the world travel requirements: {}", id);
                continue;
            }
            String expression = locks.getString(id);
            try {
                data.requirements.put(dimension, QuestRequirement.parse(expression));
            } catch (IllegalArgumentException error) {
                LOGGER.error("Invalid quest condition for {}; access is blocked: {}", dimension, error.getMessage());
                data.requirements.put(dimension, QuestRequirement.invalid(expression));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag points = new ListTag();
        for (Destination destination : destinations.values()) points.add(destination.save());
        tag.put("Destinations", points);
        CompoundTag locks = new CompoundTag();
        requirements.forEach((dimension, requirement) -> locks.putString(dimension.toString(), requirement.expression()));
        tag.put("Requirements", locks);
        return tag;
    }

    record Destination(String id, String name, int tier, ResourceLocation dimension,
                       double x, double y, double z, float yaw, float pitch) {
        Destination {
            if (!ID.matcher(id).matches())
                throw new IllegalArgumentException("ID точки должен содержать 1–48 символов a-z, 0-9, ., _ или - и начинаться с буквы или цифры.");
            name = name.strip();
            if (name.isEmpty() || name.length() > NAME_LENGTH || name.contains("\n") || name.contains("\r"))
                throw new IllegalArgumentException("Название должно содержать от 1 до " + NAME_LENGTH + " символов в одной строке.");
            if (tier < 0) throw new IllegalArgumentException("Тир точки должен быть неотрицательным.");
            if (dimension == null || dimension.toString().length() > DIMENSION_LENGTH
                    || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || !Float.isFinite(yaw) || !Float.isFinite(pitch))
                throw new IllegalArgumentException("Некорректное измерение или положение точки.");
        }

        static Destination atPlayer(String id, String name, int tier, ServerPlayer player) {
            return new Destination(id, name, tier, player.level().dimension().location(),
                    player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        }

        private static Destination load(CompoundTag tag) {
            if (!tag.contains("X", Tag.TAG_ANY_NUMERIC) || !tag.contains("Y", Tag.TAG_ANY_NUMERIC)
                    || !tag.contains("Z", Tag.TAG_ANY_NUMERIC) || tag.getString("Dimension").isEmpty())
                throw new IllegalArgumentException("Не заданы измерение или координаты.");
            return new Destination(tag.getString("Id"), tag.getString("Name"), tag.getInt("Tier"),
                    ResourceLocation.tryParse(tag.getString("Dimension")), tag.getDouble("X"), tag.getDouble("Y"),
                    tag.getDouble("Z"), tag.getFloat("Yaw"), tag.getFloat("Pitch"));
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Id", id);
            tag.putString("Name", name);
            tag.putInt("Tier", tier);
            tag.putString("Dimension", dimension.toString());
            tag.putDouble("X", x);
            tag.putDouble("Y", y);
            tag.putDouble("Z", z);
            tag.putFloat("Yaw", yaw);
            tag.putFloat("Pitch", pitch);
            return tag;
        }
    }
}
