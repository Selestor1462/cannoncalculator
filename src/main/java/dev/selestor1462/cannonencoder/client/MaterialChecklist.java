package dev.selestor1462.cannonencoder.client;

import dev.selestor1462.cannonencoder.client.picker.BlockPickerManager;
import dev.selestor1462.cannonencoder.template.HighlightType;
import dev.selestor1462.cannonencoder.template.HighlightedBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

public final class MaterialChecklist {

    public record Entry(Item item, String name, int required, int available) {
        public boolean hasEnough() {
            return available >= required;
        }

        public String formatted() {
            String color = hasEnough() ? "§a" : "§c";
            String symbol = hasEnough() ? "✔" : "✘";
            return String.format(java.util.Locale.ROOT, "%s%s: %d (Have: %d %s)", color, name, required, available, symbol);
        }
    }

    public static List<Entry> compute(Level level, List<HighlightedBlock> blocks, Player player) {
        List<Entry> result = new ArrayList<>();
        if (blocks == null || blocks.isEmpty()) return result;

        Map<Item, Integer> neededCounts = new LinkedHashMap<>();

        for (HighlightedBlock hb : blocks) {
            // Only count placeable, unsatisfied blocks
            if (!dev.selestor1462.cannonencoder.client.easyplace.EasyPlaceManager.isPlaceableHighlight(hb.type())) {
                continue;
            }
            if (level != null && WorldHighlightRenderer.isBlockSatisfied(level, hb)) {
                continue;
            }

            Item item = resolveItemForHighlight(hb.type());
            if (item != null) {
                neededCounts.put(item, neededCounts.getOrDefault(item, 0) + 1);
            }
        }

        for (Map.Entry<Item, Integer> e : neededCounts.entrySet()) {
            Item item = e.getKey();
            int req = e.getValue();
            HighlightType material = groupedMaterial(item);
            int avail = (player != null) ? countItemInInventory(player, item, material) : 0;
            String name = material != null
                ? BlockPickerManager.placementItemName(material, item).getString()
                : new ItemStack(item).getHoverName().getString();
            result.add(new Entry(item, name, req, avail));
        }

        return result;
    }

    private static Item resolveItemForHighlight(HighlightType type) {
        return switch (type) {
            case OBSERVER, TARGET_OBSERVER -> Items.OBSERVER;
            case RAIL -> Items.ACTIVATOR_RAIL;
            case GLASS, STAINED_GLASS -> Blocks.STAINED_GLASS.black().asItem();
            case REDSTONE_DUST -> Items.REDSTONE;
            case NOTE_BLOCK -> Items.NOTE_BLOCK;
            case CATCHER_BLOCK -> Blocks.STAINED_GLASS.red().asItem();
            case TWISTING_VINES -> Items.TWISTING_VINES;
            case LANDING_BLOCK -> Items.POWDER_SNOW_BUCKET;
            case GRAY_CARPET -> Blocks.CARPET.gray().asItem();
            default -> null;
        };
    }

    private static HighlightType groupedMaterial(Item item) {
        if (item == Blocks.STAINED_GLASS.black().asItem()) return HighlightType.GLASS;
        if (item == Blocks.STAINED_GLASS.red().asItem()) return HighlightType.CATCHER_BLOCK;
        if (item == Blocks.CARPET.gray().asItem()) return HighlightType.GRAY_CARPET;
        return null;
    }

    private static int countItemInInventory(Player player, Item item, HighlightType material) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            boolean matches = material != null ? BlockPickerManager.matchesPlacementItem(material, stack, item)
                : stack.is(item) || (item == Items.ACTIVATOR_RAIL && stack.is(Items.POWERED_RAIL));
            if (matches) {
                count += stack.getCount();
            }
        }
        return count;
    }
}
