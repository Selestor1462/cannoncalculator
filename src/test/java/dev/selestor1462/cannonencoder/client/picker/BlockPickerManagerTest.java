package dev.selestor1462.cannonencoder.client.picker;

import dev.selestor1462.cannonencoder.calc.CodingSlot;
import dev.selestor1462.cannonencoder.client.WorldHighlightRenderer;
import dev.selestor1462.cannonencoder.template.HighlightType;
import dev.selestor1462.cannonencoder.template.HighlightedBlock;
import java.util.Arrays;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WoolCarpetBlock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class BlockPickerManagerTest {
    @BeforeAll
    static void loadMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createWorldLookup())
            .forEach(DataComponentInitializers.PendingComponents::apply);
    }

    @ParameterizedTest
    @EnumSource(value = HighlightType.class, names = {"GLASS", "STAINED_GLASS"})
    void choosesAnyFullGlassVariant(HighlightType type) {
        for (Item glass : new Item[]{Items.GLASS, Items.TINTED_GLASS, Blocks.STAINED_GLASS.white().asItem(), Blocks.STAINED_GLASS.cyan().asItem()}) {
            assertTrue(BlockPickerManager.matchesPlacementItem(type, new ItemStack(glass), Blocks.STAINED_GLASS.black().asItem()));
        }
    }

    @ParameterizedTest
    @EnumSource(value = HighlightType.class, names = {"GLASS", "STAINED_GLASS"})
    void rejectsPanesAndUnrelatedItemsForFullGlassGhost(HighlightType type) {
        for (Item item : new Item[]{Items.GLASS_PANE, Blocks.STAINED_GLASS_PANE.blue().asItem(), Items.OBSERVER, Items.NOTE_BLOCK}) {
            assertFalse(BlockPickerManager.matchesPlacementItem(type, new ItemStack(item), Blocks.STAINED_GLASS.black().asItem()));
        }
        assertFalse(BlockPickerManager.matchesPlacementItem(type, ItemStack.EMPTY, Blocks.STAINED_GLASS.black().asItem()));
    }

    @Test
    void catcherAcceptsFullCubesAndHoney() {
        for (Item catcher : new Item[]{Items.STONE, Items.DIRT, Items.OAK_PLANKS, Items.GLASS, Items.HONEY_BLOCK, Items.SLIME_BLOCK}) {
            assertTrue(BlockPickerManager.isCatcherItem(new ItemStack(catcher)));
        }
    }

    @Test
    void catcherRejectsPartialBlocksAndNonBlockItems() {
        for (Item item : new Item[]{Items.STONE_SLAB, Items.GLASS_PANE, Items.OAK_FENCE, Items.CHEST, Items.STICK}) {
            assertFalse(BlockPickerManager.isCatcherItem(new ItemStack(item)));
        }
        assertFalse(WorldHighlightRenderer.isCatcherBlock(Blocks.AIR.defaultBlockState()));
    }

    @Test
    void catcherPlacementPrefersRedGlassEvenWhenAFallbackIsHeld() {
        Item red = Blocks.STAINED_GLASS.red().asItem();
        Map<Integer, ItemStack> inventory = Map.of(0, new ItemStack(Items.STONE), 20, new ItemStack(red));
        assertEquals(20, BlockPickerManager.findMaterialSlot(0,
            slot -> inventory.getOrDefault(slot, ItemStack.EMPTY), HighlightType.CATCHER_BLOCK, red, false));
    }

    @Test
    void catcherPickBlockRequiresRedGlassWhilePlacementAcceptsOtherCubes() {
        Item red = Blocks.STAINED_GLASS.red().asItem();
        assertEquals(-1, BlockPickerManager.findMaterialSlot(0,
            slot -> slot == 0 ? new ItemStack(Items.STONE) : ItemStack.EMPTY, HighlightType.CATCHER_BLOCK, red, true));
        assertEquals(0, BlockPickerManager.findMaterialSlot(0,
            slot -> slot == 0 ? new ItemStack(Items.STONE) : ItemStack.EMPTY, HighlightType.CATCHER_BLOCK, red, false));
    }

    @ParameterizedTest
    @EnumSource(value = HighlightType.class, names = {"GLASS", "STAINED_GLASS"})
    void encodingPrefersBlackGlassWithOtherFullGlassAsFallback(HighlightType type) {
        HighlightedBlock target = new HighlightedBlock(BlockPos.ZERO, CodingSlot.DIRECTION, type, null, 0, 0, 0);
        Item black = Blocks.STAINED_GLASS.black().asItem();
        assertSame(black, BlockPickerManager.resolveRequiredItem(target));

        Map<Integer, ItemStack> inventory = Map.of(0, new ItemStack(Items.GLASS), 45, new ItemStack(black));
        assertEquals(45, BlockPickerManager.findMaterialSlot(0,
            slot -> inventory.getOrDefault(slot, ItemStack.EMPTY), type, black, false));
        assertEquals(0, BlockPickerManager.findMaterialSlot(0,
            slot -> slot == 0 ? new ItemStack(Items.GLASS) : ItemStack.EMPTY, type, black, false));
    }

    @Test
    void acceptsAllSixteenWoolCarpetColors() {
        var carpets = BuiltInRegistries.BLOCK.stream().filter(WoolCarpetBlock.class::isInstance).toList();
        assertEquals(16, carpets.size());
        for (var carpet : carpets) {
            assertTrue(WorldHighlightRenderer.isColoredCarpet(carpet));
            assertTrue(BlockPickerManager.matchesPlacementItem(HighlightType.GRAY_CARPET,
                new ItemStack(carpet), Blocks.CARPET.gray().asItem()));
        }
        assertFalse(BlockPickerManager.matchesPlacementItem(HighlightType.GRAY_CARPET,
            new ItemStack(Items.MOSS_CARPET), Blocks.CARPET.gray().asItem()));
    }

    @Test
    void missingMaterialNamesUsePlacementItemAndListAlternatives() {
        HighlightedBlock target = new HighlightedBlock(BlockPos.ZERO, CodingSlot.FTL_ANGLE,
            HighlightType.LANDING_BLOCK, null, 0, 0, 0);
        Item item = BlockPickerManager.resolveRequiredItem(target);
        assertSame(Items.POWDER_SNOW_BUCKET, item);
        assertEquals(Items.POWDER_SNOW_BUCKET.getDefaultInstance().getHoverName(),
            BlockPickerManager.placementItemName(target.type(), item));
        assertEquals("cannoncalculator.gui.any_glass_block", assertInstanceOf(TranslatableContents.class,
            BlockPickerManager.placementItemName(HighlightType.GLASS, Blocks.STAINED_GLASS.black().asItem()).getContents()).getKey());
        assertEquals("cannoncalculator.gui.catcher_materials", assertInstanceOf(TranslatableContents.class,
            BlockPickerManager.placementItemName(HighlightType.CATCHER_BLOCK, Blocks.STAINED_GLASS.red().asItem()).getContents()).getKey());
        assertEquals("cannoncalculator.gui.any_wool_carpet", assertInstanceOf(TranslatableContents.class,
            BlockPickerManager.placementItemName(HighlightType.GRAY_CARPET, Blocks.CARPET.gray().asItem()).getContents()).getKey());
    }

    @Test
    void prefersEmptySlotOverSelectedToolOrOtherStacks() {
        ItemStack[] hotbar = filledHotbar(Items.DIRT);
        hotbar[2] = new ItemStack(Items.DIAMOND_PICKAXE);
        hotbar[7] = ItemStack.EMPTY;
        assertEquals(7, BlockPickerManager.findSafeHotbarSlot(2, slot -> hotbar[slot]));
    }

    @Test
    void skipsToolsAndFireworksWhenNoSlotIsEmpty() {
        ItemStack[] hotbar = filledHotbar(Items.FIREWORK_ROCKET);
        hotbar[1] = new ItemStack(Items.NETHERITE_SWORD);
        hotbar[2] = new ItemStack(Items.FIREWORK_STAR);
        hotbar[4] = new ItemStack(Items.STONE);
        assertEquals(4, BlockPickerManager.findSafeHotbarSlot(0, slot -> hotbar[slot]));
        assertEquals(4, BlockPickerManager.findSafeHotbarSlot(1, slot -> hotbar[slot]));
        assertEquals(4, BlockPickerManager.findSafeHotbarSlot(2, slot -> hotbar[slot]));
    }

    @Test
    void refusesToReplaceAnySlotInProtectedHotbar() {
        ItemStack[] hotbar = filledHotbar(Items.FIREWORK_ROCKET);
        hotbar[3] = new ItemStack(Items.BOW);
        hotbar[8] = new ItemStack(Items.SHEARS);
        assertEquals(-1, BlockPickerManager.findSafeHotbarSlot(8, slot -> hotbar[slot]));
    }

    @Test
    void keepsUsingSelectedSlotWhenItIsSafeAndTheHotbarIsFull() {
        ItemStack[] hotbar = filledHotbar(Items.DIRT);
        assertEquals(6, BlockPickerManager.findSafeHotbarSlot(6, slot -> hotbar[slot]));
    }

    private static ItemStack[] filledHotbar(Item item) {
        ItemStack[] hotbar = new ItemStack[9];
        Arrays.setAll(hotbar, i -> new ItemStack(item));
        return hotbar;
    }
}
