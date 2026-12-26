package dev.kizuna.meridian.vehicles;

import dev.kizuna.meridian.vehicles.craft.CraftSpec;
import dev.kizuna.meridian.vehicles.craft.Watercraft;
import dev.kizuna.meridian.vehicles.siege.BedCrossbow;
import dev.kizuna.meridian.vehicles.siege.HeavyBolt;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** 登记车船器械、弩枪和它们的创造标签页。 */
public final class VehiclesMod implements ModInitializer {
    public static final String MOD_ID = "meridian_vehicles";
    private static final int TRACKING_CHUNKS = 10;
    private static final int BOLT_STACK = 16;
    private static final Map<String, Item> ITEMS = new LinkedHashMap<>();
    private static final Map<String, EntityType<? extends Rig>> RIGS = new LinkedHashMap<>();
    private static EntityType<HeavyBolt> bolt;

    @Override
    public void onInitialize() {
        craft("raft", CraftSpec.RAFT);
        craft("fishing_boat", CraftSpec.FISHING_BOAT);
        VehiclePack crossbow = VehiclePack.load("bed_crossbow");
        VehiclesMod.<BedCrossbow>rig("bed_crossbow", (type, level) -> new BedCrossbow(type, level, crossbow), 2, 2);
        var key = entityKey("siege_bolt");
        bolt = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder
                .<HeavyBolt>of(HeavyBolt::new, MobCategory.MISC).sized(0.4F, 0.4F)
                .clientTrackingRange(TRACKING_CHUNKS).updateInterval(1).noLootTable().build(key));
        for (String name : RIGS.keySet()) {
            item(name, properties -> new VehicleItem(() -> RIGS.get(name), properties.stacksTo(1)));
        }
        item("siege_bolt", properties -> new Item(properties.stacksTo(BOLT_STACK)));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("vehicles"), FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup.meridian_vehicles"))
                .icon(() -> new ItemStack(item("fishing_boat")))
                .displayItems((context, output) -> ITEMS.values().forEach(output::accept))
                .build());
        CrewOrders.register();
    }

    private static void craft(String name, CraftSpec spec) {
        VehiclePack pack = VehiclePack.load(name);
        VehiclesMod.<Watercraft>rig(name, (type, level) -> new Watercraft(type, level, pack, spec), 1.4F, 0.8F);
    }

    private static <T extends Rig> void rig(String name, EntityType.EntityFactory<T> factory, float width,
                                            float height) {
        var key = entityKey(name);
        RIGS.put(name, Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder
                .of(factory, MobCategory.MISC).sized(width, height).clientTrackingRange(TRACKING_CHUNKS)
                .updateInterval(1).noLootTable().build(key)));
    }

    private static ResourceKey<EntityType<?>> entityKey(String name) {
        return ResourceKey.create(Registries.ENTITY_TYPE, id(name));
    }

    private static void item(String name, Function<Item.Properties, Item> factory) {
        String key = "item." + MOD_ID + "." + name;
        var gray = Component.translatable(key + ".description")
                .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false));
        var properties = new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)))
                .overrideDescription(key)
                .component(DataComponents.LORE, new ItemLore(List.of(gray)));
        ITEMS.put(name, Registry.register(BuiltInRegistries.ITEM, id(name), factory.apply(properties)));
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    public static Item item(String name) {
        return ITEMS.get(name);
    }

    public static Map<String, Item> items() {
        return Map.copyOf(ITEMS);
    }

    public static EntityType<? extends Rig> rig(String name) {
        return RIGS.get(name);
    }

    public static EntityType<HeavyBolt> boltType() {
        return bolt;
    }
}
