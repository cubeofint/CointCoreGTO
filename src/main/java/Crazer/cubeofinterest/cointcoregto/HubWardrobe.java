package Crazer.cubeofinterest.cointcoregto;

import com.google.gson.Gson;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class HubWardrobe {
    static final String NAMESPACE = "coint_cosmetics:";
    static final int MAX_OPTIONS = 128;
    static final int MAX_ID_LENGTH = 64;
    private static final Gson JSON = new Gson();
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]{1," + MAX_ID_LENGTH + "}");
    private static final Pattern SLOT = Pattern.compile("[a-z0-9_]{1,32}");
    private static final Pattern VARIANT = Pattern.compile("[a-z0-9_.-]{1,32}");

    private HubWardrobe() {}

    record Choice(String slot, List<String> variants, String defaultVariant, boolean trail) {
        Choice {
            variants = List.copyOf(variants);
            if (!SLOT.matcher(slot).matches() || variants.size() > 32
                    || variants.stream().anyMatch(variant -> !VARIANT.matcher(variant).matches())
                    || !(variants.isEmpty() ? defaultVariant.isEmpty() : variants.contains(defaultVariant))) {
                throw new IllegalArgumentException("Invalid cosmetic choice");
            }
        }
    }

    record Catalog(List<String> medals, Map<String, Choice> choices) {
        static final Catalog EMPTY = new Catalog(List.of(), Map.of());

        Catalog {
            medals = List.copyOf(medals);
            choices = Map.copyOf(choices);
            if (medals.size() > MAX_OPTIONS || choices.size() > MAX_OPTIONS || medals.stream().anyMatch(id -> !ID.matcher(id).matches())
                    || choices.keySet().stream().anyMatch(id -> !ID.matcher(id).matches())) {
                throw new IllegalArgumentException("Invalid cosmetic catalog");
            }
        }

        List<String> usable() {
            return choices.keySet().stream().sorted().toList();
        }

        String encode() {
            return JSON.toJson(this);
        }

        static Catalog decode(String encoded) {
            Catalog catalog = JSON.fromJson(encoded, Catalog.class);
            if (catalog == null) throw new IllegalArgumentException("Missing cosmetic catalog");
            return catalog;
        }

        String edit(String existing, HubWardrobeNetwork.Request request) throws HubStore.Unavailable {
            CompoundTag worn = HubCosmeticLook.decode(existing);
            String id = request.id();
            switch (request.action()) {
                case WEAR -> {
                    id = itemPath(id);
                    Choice choice = requireChoice(id);
                    String variant = request.variant().isEmpty() ? choice.defaultVariant() : request.variant();
                    if (!variant.isEmpty() && !choice.variants().contains(variant)) throw unavailable();
                    CompoundTag stack = new CompoundTag();
                    stack.putString("id", NAMESPACE + id);
                    stack.putByte("Count", (byte) 1);
                    if (!variant.isEmpty()) {
                        CompoundTag options = new CompoundTag();
                        options.putString("CosmeticVariant", variant);
                        stack.put("tag", options);
                    }
                    worn.put(choice.slot(), stack);
                }
                case UNEQUIP -> {
                    if (id.isEmpty()) return HubCosmeticLook.EMPTY;
                    if (!SLOT.matcher(id).matches()) throw unavailable();
                    worn.remove(id);
                }
                case TRAIL -> {
                    id = itemPath(id);
                    Choice choice = requireChoice(id);
                    CompoundTag stack = worn.getCompound(choice.slot());
                    if (!choice.trail() || !stack.getString("id").equals(NAMESPACE + id)) throw unavailable();
                    CompoundTag options = stack.getCompound("tag");
                    options.putBoolean("coint_trail", request.enabled());
                    stack.put("tag", options);
                }
                default -> throw new IllegalArgumentException("Expected a cosmetic edit");
            }
            if (worn.toString().length() > HubCosmeticLook.MAX_LENGTH) throw unavailable();
            return worn.toString();
        }

        String validate(String current, String requested) {
            CompoundTag previous = HubCosmeticLook.decode(current);
            CompoundTag worn = HubCosmeticLook.decode(requested);
            for (String slot : List.copyOf(worn.getAllKeys())) {
                CompoundTag stack = worn.getCompound(slot);
                if (stack.equals(previous.getCompound(slot))) continue;
                Choice choice = choices.get(itemPath(stack.getString("id")));
                CompoundTag options = stack.getCompound("tag");
                String variant = options.getString("CosmeticVariant");
                if (choice == null || !slot.equals(choice.slot()) || (!variant.isEmpty() && !choice.variants().contains(variant))
                        || (!choice.trail() && options.contains("coint_trail"))) {
                    if (previous.contains(slot)) worn.put(slot, previous.getCompound(slot));
                    else worn.remove(slot);
                }
            }
            return worn.toString();
        }

        private Choice requireChoice(String id) throws HubStore.Unavailable {
            Choice choice = choices.get(id);
            if (choice == null) throw unavailable();
            return choice;
        }
    }

    private static String itemPath(String id) {
        return id.startsWith(NAMESPACE) ? id.substring(NAMESPACE.length()) : id;
    }

    private static HubStore.Unavailable unavailable() {
        return new HubStore.Unavailable("Эта косметика недоступна для выбранного профиля.");
    }
}
